package one.ndash;

import android.os.Build;
import android.os.Handler;
import com.hkmc.micom.DriveMode;
import com.hkmc.micom.NModeListener;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import one.ndash.ConfirmedDctSelector.Receipt;
import one.ndash.ConfirmedDctSelector.Readout;
import one.ndash.DctSelectorPreview.Sample;
import one.ndash.FactoryNModeFeed.ManualReading;
import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;
import static android.os.SystemClock.ms;
import static com.hkmc.micom.NModeManager.*;
import static one.ndash.RecoveryTest.*;

/** Replay identical changing speed, RPM and gear callbacks through the production listener. */
final class ManualGearFallbackTest {
    private static final String US = "wp_daudioplus_cn7npe_us", CA = "wp_daudioplus_cn7npe_ca";
    private static final String MAY = "eng.vmadmin.20260507.105519", SEPT = "eng.vmadmin.20260903.174430";
    private static final String DASH = PerformanceTelemetry.UNAVAILABLE;
    private static final float NONE = Float.NaN;

    private static void start(String product, String build) {
        feed.setManualGearEnabled(false);
        Build.PRODUCT = product;
        Build.VERSION.INCREMENTAL = build;
        begin();
        feed.setManualGearEnabled(true);
    }

    private static void fallback(boolean on) {
        feed.setManualFallbackEnabled(on);
        require(feed.manualFallbackEnabled() == on, "known-layout fallback setting");
    }

    private static void power(int rpm) {
        int word = rpm * 4;
        current.onPowerTorqueTurboBoostReceived(new byte[]{0,(byte)(word >>> 8),(byte)word,0,0,0,0,0});
    }

    private static byte[] gear(int code) {
        byte[] packet = new byte[41];
        packet[4] = (byte)code;
        return packet;
    }

    private static void pair(int speed, int rpm, int code) {
        ms += 240;
        power(rpm);
        feed.manualGearPoll(ms, ms, speed, 0, NONE);
        current.onNAddInfoReceived(gear(code));
    }

    private static void run(int speed, float ratio, String wanted) {
        for (int i = 0; i < 4; i++) {
            pair(speed + i, Math.round((speed + i) * ratio), 0);
            String actual = feed.manualGear(ms), expected = i == 3 ? wanted : DASH;
            require(expected.equals(actual), Build.PRODUCT + " B4=0 pair " + (i + 1) + ": expected " + expected + ", got " + actual);
        }
        require(calls == 1 && !reports.active(), "display neither subscribes nor starts a recording");
    }

    private static void zeroCode() {
        start(US, "unmatched");
        run(41, 43.7f, "3?");
        feed.setManualFallbackEnabled(true);
        require(!feed.manualFallbackEnabled() && "3?".equals(feed.manualGear(ms)), "unmatched estimate uses the main switch");
        for (String[] profile : new String[][]{{US,MAY},{US,SEPT},{CA,MAY}}) {
            start(profile[0], profile[1]);
            require(!feed.manualFallbackEnabled(), "native consent does not imply estimate consent");
            run(41, 43.7f, DASH);
            fallback(true);
            run(41, 43.7f, "3?");
            fallback(false);
            require(DASH.equals(feed.manualGear(ms)), "fallback opt-out takes effect immediately");
            fallback(true);
            run(41, 43.7f, "3?");
            feed.setManualGearEnabled(false);
            feed.setManualFallbackEnabled(true);
            require(!feed.manualFallbackEnabled() && feed.manualGear(ms) == null, "main off suppresses both");
            feed.setManualGearEnabled(true);
            run(41, 43.7f, DASH);
        }
    }

    private static void silentRun(String expected) {
        for (int i = 0; i < 4; i++) {
            ms += 240;
            power((40 + i) * 65);
            feed.manualGearPoll(ms, ms, 40 + i, 0, NONE);
            String want = i == 3 ? expected : DASH;
            require(want.equals(feed.manualGear(ms)), "missing gear stream with valid pairs: expected " + want
                    + ", got " + feed.manualGear(ms) + " (" + feed.manualReading(ms).reason + ")");
        }
    }

    private static void missingGearStream() {
        for (String[] profile : new String[][]{{US,MAY},{US,SEPT},{CA,MAY}}) {
            start(profile[0],profile[1]);
            silentRun(DASH);
            fallback(true);
            silentRun("2?");
            reading("2?",true,"no gear samples","speed/RPM agree");
            require(DASH.equals(feed.manualGear(ms+500)),"a silent run also expires");
            feed.manualGearPoll(ms,ms,43,1,NONE);
            reading(DASH,false,"selector conflict");
            silentRun("2?");
            byte[] reverse = gear(0); reverse[5] = 1;
            current.onNAddInfoReceived(reverse);
            reading(DASH,false,"possible reverse");
            silentRun(DASH);
            // A gap in a previously observed feed is not the same as a never-present feed.
            ms += 550;
            silentRun(DASH);
            fallback(false); fallback(true);
            silentRun(DASH);
            run(41,43.7f,"3?");
            current.onNAddInfoReceived(gear(2));
            reading(DASH,false,"second");
            ms++; current.onNAddInfoReceived(gear(2));
            reading("2?",false,"agree");
            ms+=501; silentRun(DASH);
        }
    }

    private static void nativeFirst() {
        start(US, SEPT);
        fallback(true);
        run(41, 43.7f, "3?");
        for (int code = 1; code <= 6; code++) {
            current.onNAddInfoReceived(gear(code));
            require(DASH.equals(feed.manualGear(ms)), "a new native number must interrupt the estimate: " + code);
            current.onNAddInfoReceived(gear(code));
            require(DASH.equals(feed.manualGear(ms)), "same tick is not native agreement");
            pair(44, 1923, code);
            require((code + "?").equals(feed.manualGear(ms)), "immediate native precedence, even against the ratio");
            fallback(false);
            require((code + "?").equals(feed.manualGear(ms)), "fallback toggle preserves native agreement");
            fallback(true);
        }
        current.onNAddInfoReceived(gear(0));
        run(41, 43.7f, "3?");
        for (int i = 0; i < 8; i++) {
            pair(41 + i, Math.round((41 + i) * 43.7f), 1 + i % 2);
            require(DASH.equals(feed.manualGear(ms)), "oscillating native numbers must never expose the estimate");
        }
        current.onNAddInfoReceived(gear(0));
        require(DASH.equals(feed.manualGear(ms)), "no cached fallback after a conflicting native run");
        run(41, 43.7f, "3?");
    }

    private static void third() {
        start(CA, MAY);
        fallback(true);
        run(41, 43.7f, "3?");
    }

    private static void callbackVetoes() throws Exception {
        byte[] reverse = gear(0), eight = gear(0);
        reverse[5] = 1;
        eight[38] = 8;
        for (byte[] bad : new byte[][]{reverse, eight, null, new byte[40], new byte[42], gear(7), gear(255)}) {
            third();
            current.onNAddInfoReceived(bad);
            reading(DASH, false, bad == reverse ? "possible reverse" : bad == eight ? "8-speed" : "invalid gear packet");
            current.onNAddInfoReceived(gear(0));
            require(DASH.equals(feed.manualGear(ms)), "a clean callback cannot undo an intervening veto");
            run(41, 43.7f, "3?");
        }
        third();
        FutureTask<Void> delayed;
        synchronized (session()) {
            delayed = queueSelector(reverse);
            current.onNAddInfoReceived(gear(0));
            reading(DASH, false, "gap");
        }
        delayed.get(3, TimeUnit.SECONDS);
        run(41, 43.7f, "3?");
        synchronized (session()) {
            delayed = queueSelector(gear(6));
            feed.manualGearPoll(ms, ms, 40, 7, NONE);
            feed.manualGearPoll(ms, ms, 40, 0, NONE);
            current.onNAddInfoReceived(gear(0));
        }
        delayed.get(3, TimeUnit.SECONDS);
        run(41, 43.7f, "3?");
    }

    private static void pollVetoes() {
        for (float range : new float[]{1, 2, 3, 5, 6, 7, NONE, 0}) {
            third();
            ms += 20; power(1966);
            feed.manualGearPoll(ms, ms, 45, range, range == 0 ? 1 : NONE);
            reading(DASH, false, range == 0 ? "Park" : Float.isNaN(range) ? "missing selector" : "selector conflict");
            ms += 20;
            feed.manualGearPoll(ms, ms, 45, 0, NONE);
            current.onNAddInfoReceived(gear(0));
            run(46, 43.7f, "3?"); // Pre-veto RPM plus three new pairs would qualify too early.
        }
        third();
        feed.manualGearPoll(ms, ms, NONE, 0, NONE);
        reading(DASH, false, "missing speed");
        run(41, 43.7f, "3?");
        feed.manualGearPoll(ms, ms - 1, 44, 0, NONE);
        reading(DASH, false, "out-of-order speed");
        run(41, 43.7f, "3?");
        feed.manualGearPoll(ms, ms - 500, 44, 0, NONE);
        reading(DASH, false, "stale speed");
        run(41, 43.7f, "3?");
        feed.manualGearPoll(ms, ms, 44, 0, 2);
        reading(DASH, false, "invalid Park");
        run(41, 43.7f, "3?");
    }

    private static void expiry() {
        third();
        ms += 400; power(1966);
        feed.manualGearPoll(ms, ms, 45, 0, NONE);
        require("3?".equals(feed.manualGear(ms + 99)) && DASH.equals(feed.manualGear(ms + 100)),
                "fresh speed and RPM cannot mask a stale companion");
        ms += 100;
        reading(DASH, false, "stale gear");
        current.onNAddInfoReceived(gear(0));
        require(DASH.equals(feed.manualGear(ms)), "one returning packet cannot restore a pre-gap estimate");
        run(41, 43.7f, "3?");
        ms += 400;
        current.onNAddInfoReceived(gear(0));
        require("3?".equals(feed.manualGear(ms + 99)) && DASH.equals(feed.manualGear(ms + 100)),
                "fresh gear packet cannot renew an estimate");
    }

    private static ManualReading reading(String expected, boolean estimate, String... details) {
        ManualReading sample = feed.manualReading(ms);
        require(sample != null && sample.reason != null && !sample.reason.isEmpty(), "always return a diagnostic");
        require(java.util.Objects.equals(sample.label, feed.manualGear(ms)), "same selection as the label API");
        require(java.util.Objects.equals(expected, sample.label) && estimate == sample.estimated,
                "wanted " + expected + " estimate=" + estimate + ", got " + sample.label + " estimate=" + sample.estimated + ": " + sample.reason);
        for (String detail : details) require(sample.reason.contains(detail), "missing '" + detail + "' in '" + sample.reason + "'");
        return sample;
    }

    private static void source() {
        third();
        ManualReading before = reading("3?", true, "N Mode", "no 1–6", "Estimate", "speed/RPM");
        require(feed.manualReading(ms + 1) == before, "unchanged redraw reuses the immutable result");
        current.onNAddInfoReceived(gear(3));
        reading(DASH, false, "second", "Estimate: held for N Mode");
        ms++; current.onNAddInfoReceived(gear(3));
        reading("3?", false, "N Mode", "agree");
        require(before.estimated && before.reason.contains("Estimate"), "a matching native digit cannot relabel the old frame");
        ms++; current.onNAddInfoReceived(gear(5));
        reading(DASH, false, "changed", "Estimate: held for N Mode");
        current.onNAddInfoReceived(gear(5));
        reading(DASH, false, "same", "Estimate");
        fallback(false);
        current.onNAddInfoReceived(gear(0));
        reading(DASH, false, "no 1–6", "Estimate", "off");
        feed.setManualGearEnabled(false);
        reading(null, false, "off");
        start(US, "unmatched");
        run(41, 43.7f, "3?");
        reading("3?", true, "layout not recognized", "Estimate", "speed/RPM");
        feed.setManualGearEnabled(false);
        reading(null, false, "layout not recognized", "Estimate: off");
    }

    private static void estimateProblems() {
        for (boolean known : new boolean[]{true, false}) {
            start(US, known ? MAY : "unmatched");
            if (known) fallback(true);
            String why = known ? "no 1–6" : "layout not recognized";
            reading(DASH, !known, "missing speed");
            ms += 10; feed.manualGearPoll(ms, ms, 40, 0, NONE);
            if (known) reading(DASH, false, "no gear samples");
            current.onNAddInfoReceived(gear(0));
            reading(DASH, true, why, "missing RPM");
            pair(11, 1450, 0);
            reading(DASH, true, why, "below 12");
            pair(40, 900, 0);
            reading(DASH, true, why, "RPM outside");
            pair(40, 1750, 0);
            reading(DASH, true, why, "4 pairs");
            pair(40, 1840, 0); // Both match third, but the spread exceeds the limit.
            reading(DASH, true, why, "unstable ratio");
            pair(40, 2100, 0);
            reading(DASH, true, why, "ratio outside");
            ms += 10; power(1750);
            ms += 151; feed.manualGearPoll(ms, ms, 40, 0, NONE);
            reading(DASH, true, why, "skew");
            ms += 500; feed.manualGearPoll(ms, ms, 40, 0, NONE);
            current.onNAddInfoReceived(gear(0));
            reading(DASH, true, why, "stale RPM");
            for (int i = 0; i < 4; i++) {
                ms += 110; power(1750);
                feed.manualGearPoll(ms, ms, 40, 0, NONE);
                current.onNAddInfoReceived(gear(0));
            }
            reading(DASH, true, why, "650 ms");
            pair(40, 1750, 0); pair(40, 1750, 0);
            reading(DASH, true, why, "paired change");
            pair(43, 1879, 0);
            reading("3?", true, why, "speed/RPM");
            ms++; power(2500);
            reading(DASH, true, why, "contradict");
            run(41, 43.7f, "3?");
            ms++; current.onPowerTorqueTurboBoostReceived(null);
            reading(DASH, true, why, "invalid RPM");
            run(41, 43.7f, "3?");
            ms += 500;
            reading(DASH, !known, "stale speed");
        }
    }

    private static void stockBands() {
        float[] bands = {104, 65, 43.7f, 32.9f, 26.5f, 22};
        for (String[] profile : new String[][]{{US,MAY},{US,SEPT},{CA,MAY},{CA,"unmatched"}}) {
            for (int i = 0; i < bands.length; i++) {
                start(profile[0], profile[1]);
                if (FactoryNModeFeed.manualGearNativeProfile()) fallback(true);
                String expected = (i + 1) + "?";
                run(25 + i * 9, bands[i], expected);
                reading(expected, true, "Estimate", "speed/RPM");
                require(!feed.automaticDetected() && feed.displaySelector(ms, NONE, false, new Receipt()) == Readout.UNAVAILABLE
                        && feed.dctPreview(ms, NONE, new Receipt()) == Sample.OFF,
                        "estimate never supplies automatic evidence, a selector, or a target");
            }
        }
    }

    private static void automatic() {
        third();
        feed.updateDctPreview(ms, ms, NONE);
        feed.updateDctPreview(++ms, -1, NONE);
        reading(null, false, "Park");
        for (int i = 0; i < 4; i++) pair(28 + i, 65 * (28 + i), 0);
        reading(null, false, "Park");

        third();
        byte[] paddle = gear(0);
        paddle[19] = 12; paddle[13] = paddle[14] = 3; paddle[38] = 8; paddle[39] = 1;
        current.onNAddInfoReceived(paddle);
        reading(null, false, "DCT");
        require(!feed.automaticDetected() && feed.dctPreview(ms, NONE, new Receipt()) == Sample.OFF,
                "estimate veto cannot grant automatic evidence or qualify a paddle without Drive");
        byte[] drive = paddle.clone(); drive[19] = 5;
        current.onNAddInfoReceived(drive);
        current.onNAddInfoReceived(paddle);
        require(feed.dctPreview(ms, NONE, new Receipt()) == Sample.D3 && feed.automaticDetected(), "qualified DCT still wins");
        reading(null, false, "DCT");

        third();
        DriveMode mode = new DriveMode();
        mode.mIsValid = 1; mode.mDeviceOnStatus = new byte[16];
        java.util.Arrays.fill(mode.mDeviceOnStatus, 12, 16, (byte)1);
        current.onIndividualDriveModeChanged(mode);
        reading(null, false, "DCT");
        mode.mDeviceOnStatus = new byte[16];
        current.onIndividualDriveModeChanged(mode);
        for (int i = 0; i < 4; i++) pair(28 + i, 65 * (28 + i), 0);
        reading(DASH, false, "DCT profile");
        require(feed.automaticDetected(), "the edit veto is independent of display consent");
        // A mode availability mask can change while the transmission is still automatic.
        for (boolean consent : new boolean[]{true, false}) {
            fallback(consent);
            pair(42, 2730, 2); pair(43, 2795, 2);
            require(DASH.equals(feed.manualGear(ms)), "DCT profile must also veto a later native pair: " + feed.manualGear(ms));
            reading(DASH, false, "DCT profile");
        }
        start(CA,MAY); pair(42,2730,2); pair(43,2795,2);
        reading("2?",false,"samples agree");
    }

    private static void listener() {
        start(CA, MAY);
        fallback(true);
        temp();
        ms += 9100;
        run(41, 43.7f, "3?");
        NModeListener retired = current;
        tick(1, false, true);
        require(calls == 2 && current != retired, "real temperature renewal");
        reading(DASH, false, "missing speed");
        ms++;
        feed.manualGearPoll(ms, ms, 44, 0, NONE);
        retired.onNAddInfoReceived(gear(0));
        reading(DASH, false, "no gear samples");
        current.onNAddInfoReceived(gear(0));
        reading(DASH, true, "missing RPM");
        for (int i = 0; i < 4; i++) {
            pair(28 + i, 65 * (28 + i), 0);
            reading(i == 3 ? "2?" : DASH, true, "Estimate");
        }
        feed.suspendRecovery();
        reading(null, false, "paused");
        feed.stop();
        reading(null, false, "session");
        denied = true;
        try {
            begin();
            require(current == null, "denied listener was not registered");
            reading(null, false, "denied");
        } finally { denied = false; }
    }

    private static String report(boolean main, boolean estimate, boolean v10) {
        start(US, MAY);
        if (!main) feed.setManualGearEnabled(false);
        if (estimate) fallback(true);
        AdvancedLog log = v10 ? reports.startAdvanced(OctaneEvidence.Phase.UNMARKED, OctaneEvidence.DriveModeNote.UNKNOWN,
                OctaneEvidence.CalibrationNote.UNKNOWN, US, MAY, ms, "one.ndash", 60,
                GearFeedback.Transmission.MANUAL, UnifiedEvidence.Device.UNKNOWN, DiagReport.Purpose.ISSUE, VehicleProfile.EMPTY)
                : reports.startAdvanced(OctaneEvidence.Phase.UNMARKED, OctaneEvidence.DriveModeNote.UNKNOWN,
                OctaneEvidence.CalibrationNote.UNKNOWN, US, MAY, ms, "one.ndash", 59,
                GearFeedback.Transmission.MANUAL, UnifiedEvidence.Device.UNKNOWN);
        require(log != null, "independent recording consent");
        for (int i = 0; i < 6; i++) {
            int speed = 41 + i;
            pair(speed, Math.round(speed * 43.7f), i < 4 ? 0 : 4);
            if (i == 3) reading(!main ? null : estimate ? "3?" : DASH, estimate, estimate ? "Estimate" : "off");
            log.poll(ms, Frame.fromValues(new Metric[]{Metric.SPEED}, new float[]{speed}), ms, 0, NONE);
        }
        reading(main ? "4?" : null, false, main ? "N Mode" : "off");
        reports.stop(ms + 1, GearFeedback.End.USER);
        String text = reports.text(); reports.discard();
        require(GearReportStore.complete(text) && text.contains("\nmanual_b4_samples=6\n"), "complete raw manual capture");
        require(v10 ? DiagReport.complete(text) : AdvancedLog.isV9(text), "expected report version");
        require(!text.contains("3?") && !text.contains("4?") && !text.contains("6MT estimate"), "no display guesses in reports");
        return text;
    }

    public static void main(String[] args) throws Exception {
        try {
            zeroCode(); nativeFirst(); callbackVetoes(); pollVetoes(); expiry(); source(); estimateProblems();
            stockBands(); automatic(); listener(); missingGearStream();
            for (boolean v10 : new boolean[] {false,true}) {
                String off = report(false, false, v10);
                require(off.equals(report(true, false, v10)) && off.equals(report(true, true, v10)),
                        "identical complete exports with either opt-in, v10=" + v10);
            }
        }
        finally { feed.setManualGearEnabled(false); feed.stop(); Handler.drain(); }
        System.out.println("PASS: 6MT native priority, consented US/CA + unmatched estimates, vetoes, reasons, renewal and identical captures");
    }
}
