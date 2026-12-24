package one.ndash;

import static one.ndash.NDashSettingsTest.require;
import static one.ndash.ConfirmedDctSelector.Detection.*;
import one.ndash.ConfirmedDctSelector.Readout;

/** Exercises the selector and the two factory-backed, session-local eligibility signals. */
final class ConfirmedSelectorTest {
    private static final float MISSING = Float.NaN;

    private static byte[] packet(int selector, int scu) {
        byte[] bytes = new byte[41];
        bytes[19] = (byte) selector;
        bytes[8] = (byte) scu;
        bytes[4] = 1;
        bytes[14] = 1;
        return bytes;
    }

    private static byte[] dctProfile() {
        byte[] deviceOnStatus = new byte[16];
        deviceOnStatus[12] = deviceOnStatus[13] = deviceOnStatus[14] = deviceOnStatus[15] = 1;
        return deviceOnStatus;
    }

    private static String show(ConfirmedDctSelector probe, long now, float previous, boolean fresh, boolean parked) {
        return PerformanceTelemetry.Unit.SELECTOR.display(probe.dashboardSelector(now, previous, fresh, parked));
    }

    public static void main(String[] args) {
        firmwareAndUnknown();
        showsOnlyReceiveEvidenceOnUnverifiedFirmware();
        automaticFactoryProfile();
        automaticParkCorroboration();
        liveDisplay();
        previewTargets();
        previewRefusals();
        manualParkConflict();
        manualAfterParkExpires();
        independentParkSurvivesModeChange();
        System.out.println("PASS: automatic selector and M1–M8, with independent Park retained across mode changes and no stale readings.");
    }

    private static void firmwareAndUnknown() {
        String referenceBuild = "eng.vmadmin.20260507.105519";
        require(ConfirmedDctSelector.matchesFirmware("wp_daudioplus_cn7npe_ca", referenceBuild), "verified firmware may detect DCT");
        require(!ConfirmedDctSelector.matchesFirmware("wp_daudioplus_cn7npe_us", referenceBuild), "US install eligibility is not selector eligibility");
        for (String build : new String[] {"V014.010.250818", "V016.010.260903", "", null}) {
            require(!ConfirmedDctSelector.matchesFirmware("wp_daudioplus_cn7npe_ca", build), "different firmware is not verified");
        }
        ConfirmedDctSelector unsupported = new ConfirmedDctSelector(false);
        unsupported.accept(packet(0, 255), 10);
        require(!unsupported.observePark(10) && unsupported.acceptProfile(1, dctProfile(), 10) == null, "other builds never auto-enable");
        unsupported.accept(packet(7, 255), 20);
        require(unsupported.detection() == UNSUPPORTED && show(unsupported, 20, MISSING, false, false).equals("—"), "wrong firmware stays blank");
        require(show(unsupported, 20, 2, true, false).equals("N"), "retain legacy selector on other firmware");
        ConfirmedDctSelector unknown = new ConfirmedDctSelector(true);
        unknown.accept(packet(0, 255), 30);
        require(show(unknown, 30, 0, true, false).equals("—"), "stopped or default zero never shows Park");
        unknown.accept(packet(5, 255), 40);
        require(unknown.detection() == WAITING && show(unknown, 40, MISSING, false, false).equals("—"), "packet shape, Drive and target alone do not detect DCT");
    }

    private static void showsOnlyReceiveEvidenceOnUnverifiedFirmware() {
        ConfirmedDctSelector other = new ConfirmedDctSelector(false);
        require(other.compatibilityStatus(90).contains("Waiting for factory gear data"), "diagnostic is on automatically for an unverified build");
        other.accept(targetPacket(8, 4, 4), 100);
        require(other.compatibilityStatus(100).contains("41 bytes") && !other.compatibilityStatus(100).contains("not verified"), "report fresh callback shape without claiming a mapping");
        require(other.dashboardReadout(100, MISSING, false, false) == Readout.UNAVAILABLE, "same-looking packet never enables speculative M4");
        require(other.dashboardReadout(100, 3, true, false) == Readout.DRIVE, "existing factory Drive fallback still works");
        require(other.compatibilityStatus(600).contains("No fresh factory gear data"), "metadata expires rather than implying a live bus");
        other.accept(new byte[32], 700);
        other.accept(new byte[41], 699);
        require(other.compatibilityStatus(700).contains("32 bytes"), "out-of-order metadata cannot replace the latest frame shape");
        other.accept(null, 710);
        require(other.compatibilityStatus(710).contains("No fresh factory gear data"), "a missing packet is not a signal");
    }

    private static void automaticFactoryProfile() {
        ConfirmedDctSelector probe = new ConfirmedDctSelector(true);
        byte[] invalid = dctProfile();
        invalid[15] = 3; // Would alias the same aggregate under a loose bitwise OR.
        for (byte[] shape : new byte[][] {null, new byte[15], new byte[17], invalid}) {
            require(probe.acceptProfile(1, shape, 10) == null && probe.detection() == WAITING, "invalid profile cannot enable");
        }
        require(probe.acceptProfile(0, dctProfile(), 10) == null && probe.detection() == WAITING, "factory validity flag required");
        ConfirmedDctSelector.ProfileEvent event = probe.acceptProfile(1, dctProfile(), 20);
        require(event != null && event.qualificationChanged && probe.detection() == FACTORY_PROFILE, "valid profile enables with no parking transition or preference");
        require(probe.acceptProfile(1, new byte[16], 19) == null && probe.detection() == FACTORY_PROFILE, "out-of-order profile not accepted");
        probe.accept(packet(7, 255), 21);
        require(show(probe, 21, MISSING, false, false).equals("R"), "fresh R after automatic profile detection");
        event = probe.acceptProfile(1, new byte[16], 30);
        require(event != null && event.qualificationChanged && probe.detection() == OTHER_PROFILE, "nonmatching factory profile revokes auto selector");
        probe.accept(packet(0, 255), 31);
        require(!probe.observePark(531), "a stale zero cannot qualify after a negative mode profile");
        probe.accept(packet(7, 255), 532);
        require(show(probe, 532, MISSING, false, false).equals("—"), "no selector mapping on a negative profile alone");
        require(show(probe, 532, 2, true, false).equals("N"), "legacy display survives negative profile");
        probe.accept(targetPacket(8, 1, 1), 533);
        require(target(probe, 533) == Readout.UNAVAILABLE, "never infer DCT from a target with no positive evidence");
    }

    private static void automaticParkCorroboration() {
        ConfirmedDctSelector probe = new ConfirmedDctSelector(true);
        require(!probe.observePark(0), "do not enable the overlay on Park without matching OEM signal");
        probe.accept(packet(0, 255), 100);
        require(!probe.observePark(600), "a stale zero cannot corroborate Park");
        probe.accept(packet(5, 255), 700);
        require(!probe.observePark(701), "contradiction cannot qualify the fallback");
        probe.accept(packet(0, 255), 800);
        require(probe.observePark(801) && probe.detection() == CONFIRMED_PARK, "same fresh 41-byte observation corroborates independent Park");
        require(show(probe, 801, 0, true, true).equals("P"), "P still requires live independent Park");
        probe.accept(packet(5, 255), 802);
        require(show(probe, 802, 0, true, false).equals("D"), "normal departure from Park shows Drive without a toggle");
        require(new ConfirmedDctSelector(true).detection() == WAITING, "no detection persisted into a different session");
    }

    private static void liveDisplay() {
        ConfirmedDctSelector probe = new ConfirmedDctSelector(true);
        probe.acceptProfile(1, dctProfile(), 999);
        probe.accept(packet(7, 255), 1000);
        require(show(probe, 1000, 3, true, false).equals("—"), "two fresh contradictory sources suppress display");
        require(show(probe, 1000, 0, true, true).equals("—"), "independent Park contradiction suppresses display");
        probe.accept(packet(6, 255), 1100);
        require(show(probe, 1100, MISSING, false, false).equals("N"), "confirmed fresh neutral");
        probe.accept(packet(5, 255), 1200);
        require(show(probe, 1699, MISSING, false, false).equals("D"), "inside the display freshness window");
        require(show(probe, 1700, 3, true, false).equals("—"), "expired overlay doesn't fall through to D");
        for (int code : new int[] {0, 4, 8, 12, 255}) {
            probe.accept(packet(code, 7), 1800);
            require(show(probe, 1800, 3, true, false).equals("—"), "never infer a number, sport or SCU mapping for " + code);
        }
        probe.accept(packet(0, 255), 1900);
        require(show(probe, 1900, 0, true, true).equals("P") && show(probe, 1900, 0, false, false).equals("—"), "require current independent Park for display");
        probe.accept(new byte[40], 2000);
        require(show(probe, 2000, MISSING, false, false).equals("—"), "malformed selector clears the primary");
    }

    private static byte[] targetPacket(int mode, int primary, int alternate) {
        byte[] bytes = packet(mode, 255);
        bytes[13] = (byte) alternate;
        bytes[14] = (byte) primary;
        bytes[36] = bytes[37] = (byte) 255; // Invalid AT word doesn't invalidate unrelated gear fields.
        bytes[38] = 8;
        bytes[39] = 1;
        return bytes;
    }

    private static Readout target(ConfirmedDctSelector probe, long now) {
        return probe.dashboardReadout(now, MISSING, false, false);
    }

    private static void previewTargets() {
        ConfirmedDctSelector probe = new ConfirmedDctSelector(true);
        probe.accept(targetPacket(8, 1, 1), 100);
        require(target(probe, 100) == Readout.UNAVAILABLE, "matching firmware alone doesn't prove DCT");
        probe.acceptProfile(1, dctProfile(), 101);
        require(target(probe, 101) == Readout.M1, "agreed target 1 appears automatically with factory qualification");
        for (int number = 2; number <= 8; number++) {
            long now = 100 + number;
            require(probe.accept(targetPacket(8, number, number), now), "changed number requests refresh even with the same selector");
            Readout shown = probe.dashboardReadout(now, 3, true, false);
            require(shown.targetGear && shown.label.equals("M" + number), "M target increments even when legacy range is Drive");
            require(Float.isNaN(probe.dashboardSelector(now, MISSING, false, false)), "numeric selector path cannot encode an M target");
        }
        require(!probe.accept(targetPacket(8, 8, 8), 110), "unchanged target does not request another frame");
        require(!probe.accept(targetPacket(8, 1, 1), 109) && target(probe, 110) == Readout.M8, "out-of-order packet cannot change target");
        require(target(probe, 609) == Readout.M8 && target(probe, 610) == Readout.UNAVAILABLE, "clear at exact stale boundary");
        require(probe.accept(targetPacket(8, 8, 8), 610) && target(probe, 610) == Readout.M8, "same gear can become fresh again");
        probe.accept(targetPacket(5, 1, 1), 611);
        require(target(probe, 611) == Readout.DRIVE, "Drive with target 1 remains D");
        probe.accept(targetPacket(12, 3, 3), 612);
        require(target(probe, 612) == Readout.UNAVAILABLE && Float.isNaN(probe.dashboardSelector(612, 3, true, false)),
                "only the automatic reader may qualify a paddle target, even on matched firmware");
    }

    private static void previewRefusals() {
        ConfirmedDctSelector unsupported = new ConfirmedDctSelector(false);
        unsupported.acceptProfile(1, dctProfile(), 20);
        unsupported.accept(targetPacket(8, 1, 1), 21);
        require(target(unsupported, 21) == Readout.UNAVAILABLE, "other firmware never shows M gear");
        ConfirmedDctSelector probe = new ConfirmedDctSelector(true);
        probe.accept(packet(0, 255), 30);
        require(probe.observePark(31), "existing independent Park qualification also permits this preview");
        byte[] valid = targetPacket(8, 3, 3);
        probe.accept(valid, 32);
        require(target(probe, 32) == Readout.M3, "fresh corroborated M target");
        for (int conflict : new int[] {1, 2}) {
            require(probe.dashboardReadout(32, conflict, true, false) == Readout.UNAVAILABLE,
                    "fresh contradictory range suppresses M");
        }
        byte[] wrongType = valid.clone(), wrongFlag = valid.clone();
        wrongType[38] = 7;
        wrongFlag[39] = 0;
        long now = 40;
        for (byte[] bad : new byte[][] {null, new byte[19], new byte[40], wrongType, wrongFlag,
                targetPacket(8, 1, 2), targetPacket(8, 0, 0), targetPacket(8, 9, 9),
                targetPacket(8, 255, 255), targetPacket(12, 3, 3)}) {
            probe.accept(valid, now++);
            require(probe.accept(bad, now) && target(probe, now++) == Readout.UNAVAILABLE,
                    "wrong length, disagreement, invalid flags or range clear a displayed M target");
        }
        probe.accept(valid, now);
        ConfirmedDctSelector.ProfileEvent event = probe.acceptProfile(1, new byte[16], now);
        require(event != null && !event.qualificationChanged && target(probe, now) == Readout.M3,
                "missing mode availability cannot disprove independent Park");
    }

    private static void manualParkConflict() {
        ConfirmedDctSelector probe = new ConfirmedDctSelector(true);
        probe.accept(packet(0, 255), 1000);
        require(probe.observePark(1000) && probe.dashboardReadout(1000, 0, true, true) == Readout.PARK,
                "start with independent Park");
        probe.accept(targetPacket(8, 3, 3), 1100);
        require(probe.dashboardReadout(1100, 0, true, true) == Readout.UNAVAILABLE,
                "a fresh qualified M target contradicts current independent Park");
        require(probe.dashboardReadout(1599, MISSING, false, true) == Readout.UNAVAILABLE
                        && Float.isNaN(probe.dashboardSelector(1599, MISSING, false, true)),
                "independent Park and M still conflict at the last fresh target millisecond");
        require(probe.dashboardReadout(1600, 0, true, true) == Readout.PARK,
                "a target at the stale boundary no longer contradicts independent Park");
        probe.accept(targetPacket(8, 3, 2), 1600);
        require(probe.dashboardReadout(1600, 0, true, true) == Readout.PARK,
                "an invalid target cannot contradict independent Park");
        ConfirmedDctSelector unqualified = new ConfirmedDctSelector(true);
        unqualified.accept(targetPacket(8, 3, 3), 1600);
        require(unqualified.dashboardReadout(1600, 0, true, true) == Readout.PARK,
                "an unqualified target cannot contradict independent Park");
    }

    private static void manualAfterParkExpires() {
        ConfirmedDctSelector probe = new ConfirmedDctSelector(true);
        probe.accept(packet(0, 255), 1000);
        require(probe.observePark(1000), "start with independently corroborated Park");
        probe.accept(targetPacket(8, 3, 3), 1100);
        require(probe.dashboardReadout(1499, 0, true, true) == Readout.UNAVAILABLE, "Park is still current");
        require(probe.dashboardReadout(1500, 0, true, false) == Readout.M3,
                "cached legacy zero cannot veto a fresh M target when independent Park expires");
        require(probe.dashboardReadout(1500, 3, true, false) == Readout.M3
                        && probe.dashboardReadout(1500, 1, false, false) == Readout.M3,
                "legacy Drive and stale Reverse do not veto a fresh M target");
        require(probe.dashboardReadout(1599, 0, true, false) == Readout.M3
                        && probe.dashboardReadout(1600, 0, true, false) == Readout.UNAVAILABLE,
                "removing the zero veto does not extend target freshness");
    }

    private static void independentParkSurvivesModeChange() {
        ConfirmedDctSelector probe = new ConfirmedDctSelector(true);
        probe.acceptProfile(1, dctProfile(), 100);
        probe.accept(packet(0, 255), 101);
        probe.observePark(102); // Independent factory Park and stopped speed while the positive profile is present.
        probe.accept(targetPacket(8, 1, 1), 110);
        require(target(probe, 110) == Readout.M1, "M1 is visible before the factory mode notification");
        probe.acceptProfile(1, new byte[16], 120); // A synthetic change in mode availability, not a claimed vehicle mask.
        probe.accept(targetPacket(8, 1, 1), 130);
        require(target(probe, 130) == Readout.M1, "mode availability must not erase independent Park evidence with fresh M1");
        probe.accept(targetPacket(8, 2, 2), 140);
        require(target(probe, 140) == Readout.M2, "update the gear without a restart through the changed mode");
        require(target(probe, 640) == Readout.UNAVAILABLE, "retaining transmission identity does not keep a stale gear visible");
        ConfirmedDctSelector restarted = new ConfirmedDctSelector(true);
        restarted.acceptProfile(1, new byte[16], 1000);
        restarted.accept(targetPacket(8, 1, 1), 1001);
        require(target(restarted, 1001) == Readout.UNAVAILABLE, "no mode or gear confirmation carried into a new receive session");
        restarted.accept(packet(0, 255), 1010);
        require(restarted.observePark(1011), "negative availability as first event does not prevent independent qualification");
        restarted.accept(targetPacket(8, 1, 1), 1012);
        require(target(restarted, 1012) == Readout.M1, "auto requalification after fresh Park without a settings toggle");
    }
}