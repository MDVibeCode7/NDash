package one.ndash;

import static one.ndash.NDashSettingsTest.require;
import static one.ndash.ConfirmedDctSelector.Detection.*;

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
        automaticFactoryProfile();
        automaticParkCorroboration();
        liveDisplay();
        System.out.println("PASS: automatic selector, firmware and factory evidence, Park, manual/unknown, freshness and conflicts.");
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
        require(!unsupported.observePark(10) && !unsupported.acceptProfile(1, dctProfile(), 10), "other builds never auto-enable");
        unsupported.accept(packet(7, 255), 20);
        require(unsupported.detection() == UNSUPPORTED && show(unsupported, 20, MISSING, false, false).equals("—"), "wrong firmware stays blank");
        require(show(unsupported, 20, 2, true, false).equals("N"), "retain legacy selector on other firmware");
        ConfirmedDctSelector unknown = new ConfirmedDctSelector(true);
        unknown.accept(packet(0, 255), 30);
        require(show(unknown, 30, 0, true, false).equals("—"), "stopped or default zero never shows Park");
        unknown.accept(packet(5, 255), 40);
        require(unknown.detection() == WAITING && show(unknown, 40, MISSING, false, false).equals("—"), "packet shape, Drive and target alone do not detect DCT");
    }

    private static void automaticFactoryProfile() {
        ConfirmedDctSelector probe = new ConfirmedDctSelector(true);
        byte[] invalid = dctProfile();
        invalid[15] = 3; // Would alias the same aggregate under a loose bitwise OR.
        for (byte[] shape : new byte[][] {null, new byte[15], new byte[17], invalid}) {
            require(!probe.acceptProfile(1, shape, 10) && probe.detection() == WAITING, "invalid profile cannot enable");
        }
        require(!probe.acceptProfile(0, dctProfile(), 10) && probe.detection() == WAITING, "factory validity flag required");
        require(probe.acceptProfile(1, dctProfile(), 20) && probe.detection() == FACTORY_PROFILE, "valid profile enables with no parking transition or preference");
        require(!probe.acceptProfile(1, new byte[16], 19) && probe.detection() == FACTORY_PROFILE, "out-of-order profile not accepted");
        probe.accept(packet(7, 255), 21);
        require(show(probe, 21, MISSING, false, false).equals("R"), "fresh R after automatic profile detection");
        require(probe.acceptProfile(1, new byte[16], 30) && probe.detection() == OTHER_PROFILE, "nonmatching factory profile revokes auto selector");
        probe.accept(packet(0, 255), 31);
        require(!probe.observePark(32), "Park fallback cannot override a valid negative profile");
        probe.accept(packet(7, 255), 33);
        require(show(probe, 33, MISSING, false, false).equals("—"), "no selector mapping on a negative profile");
        require(show(probe, 33, 2, true, false).equals("N"), "legacy display survives negative profile");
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
}
