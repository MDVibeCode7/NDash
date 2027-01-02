// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import java.util.ArrayList;
import java.util.List;

import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;

/** A bounded, local, opt-in drive report. No I/O, wall clock, or raw frame storage. */
final class GearFeedback {
    static final String HEADER = "NDash gear feedback v1\n";
    static final String APP_VERSION = "1.0.1";
    static final int DURATION_MINUTES = 20;
    static final long DURATION_MS = 60_000L * DURATION_MINUTES;
    private static final float TEST_STOPPED_KMH = 0.5f;
    private static final long TEST_SPEED_AGE_MS = 500;
    private static final long GEAR_STEP_MS = 125;
    private static final long POLL_STEP_MS = 250;
    static final int ROW_LIMIT = (int) (DURATION_MS / GEAR_STEP_MS + DURATION_MS / POLL_STEP_MS);
    private static final int[] GEAR_FIELDS = {8, 4, 5, 14, 13, 15, 16, 17, 18};
    private static final String EMPTY_PACKET_FIELDS = ",,,,,,,,,,,,,,";
    private static final Metric[] EXTRA_FIELDS = {Metric.BOOST, Metric.OIL_TEMP, Metric.COOLANT_TEMP, Metric.PEDAL_INPUT,
            Metric.BRAKE_INPUT, Metric.STEERING_ANGLE, Metric.G_LONGITUDINAL, Metric.G_LATERAL, Metric.POWER,
            Metric.TORQUE, Metric.BATTERY_CHARGE};
    private static final String EXTRA_COLUMNS = ",boost_psi_x1000,oil_c_x1000,coolant_c_x1000,pedal_raw_x1000,brake_raw_x1000,steering_deg_x1000,"
            + "g_long_x1000,g_lat_x1000,power_hp_x1000,torque_lbft_x1000,battery_soc_pct_x1000,"
            + "drive_mode_raw,drive_profile_mask,drive_profile_age_ms,gear_callback_age_ms,dct_qualification,dct_readout";
    enum Transmission {
        DCT("dct", "DCT"), MANUAL("manual", "6MT (clutch pedal)"), UNSPECIFIED("unspecified", "Automatic / not sure");
        final String id, label;
        Transmission(String id, String label) { this.id = id; this.label = label; }
        @Override public String toString() { return label; }
    }
    enum End {
        USER("user"), BACKGROUND("background"), TIME_LIMIT("time_limit"), ROW_LIMIT("row_limit");
        final String id;
        End(String id) { this.id = id; }
    }
    /** A callback may return a raw code only to the capture that authorized the read. */
    static final class ModeScope { private ModeScope() {} }

    // Publish one identity only after the consumer is ready. A gear-only report
    // has its own scope too; null always means no selector consumer at entry.
    static final class SelectorScope {
        final AdvancedLog log;
        final ConfirmedDctSelector.Receipt.Owner receiptOwner;
        private final ManualGearCapture manual;

        private SelectorScope(AdvancedLog log, ManualGearCapture manual) {
            this.log = log;
            this.manual = manual;
            receiptOwner = log == null ? new ConfirmedDctSelector.Receipt.Owner() : log.receiptOwner;
        }
    }

    private volatile SelectorScope selectorScope;
    SelectorScope selectorScope() { return selectorScope; }

    private volatile boolean capturing;
    private long started, lastPacket, lastGearAt, lastPoll;
    private int packets, rows;
    private String product, build, lastGear, finished;
    private Transmission transmission;
    private boolean decodeGear;
    private boolean expanded;
    private ModeScope modeScope;
    private ConfirmedDctSelector.ProfileEvent modeProfile;
    private int modeRaw = -1;
    private StringBuilder body;
    private volatile ManualGearCapture manualTest;
    private OctaneEvidence octane;
    private volatile AdvancedLog advanced;

    // Input to the foreground selector, not capture state. The factory observation and
    // its qualified range can be delivered separately. Consume the original stamp
    // once, even if qualification spans clock ticks. No frame or history is retained.
    interface FactoryInput { void begin(long at, Frame frame); }

    static final class FactoryObservation implements FactoryInput {
        private long observation = -1;
        private float range = Float.NaN;
        private boolean awaitingRange;

        @Override public synchronized void begin(long at, Frame frame) {
            observation = at;
            range = frame.get(Metric.GEAR_SELECTOR);
            awaitingRange = DctSelectorPreview.knownRange(range);
        }

        synchronized boolean deferToRange() {
            boolean pending = awaitingRange;
            awaitingRange = false;
            return pending;
        }

        synchronized long take(long now, float legacy) {
            // A synchronous range without a preceding observation is fresh on arrival.
            long at = legacy == range ? observation : now;
            clear();
            return at;
        }

        synchronized void clear() {
            observation = -1;
            range = Float.NaN;
            awaitingRange = false;
        }
    }

    final FactoryObservation factoryObservation = new FactoryObservation();

    AdvancedLog advancedScope() { return advanced; }

    AdvancedLog startAdvanced(OctaneEvidence.Phase phase, OctaneEvidence.CalibrationNote calibration,
                             String product, String build, long now) {
        return startAdvanced(phase, calibration, product, build, now, null, -1);
    }
    synchronized AdvancedLog startAdvanced(OctaneEvidence.Phase phase, OctaneEvidence.CalibrationNote calibration,
                                           String product, String build, long now, String appPackage, int appBuild) {
        return startAdvanced(phase, OctaneEvidence.DriveModeNote.UNKNOWN, calibration, product, build, now,
                appPackage, appBuild, Transmission.UNSPECIFIED, UnifiedEvidence.Device.UNKNOWN);
    }

    synchronized AdvancedLog startAdvanced(OctaneEvidence.Phase phase, OctaneEvidence.DriveModeNote mode,
                                           OctaneEvidence.CalibrationNote calibration, String product, String build,
                                           long now, String appPackage, int appBuild, Transmission choice, UnifiedEvidence.Device device) {
        // V9 core for historical format and receiver fixtures. The Activity only starts the V10 overload.
        return startAdvancedCore(phase, mode, calibration, product, build, now, appPackage, appBuild, choice, device, null);
    }

    synchronized AdvancedLog startAdvanced(OctaneEvidence.Phase phase, OctaneEvidence.DriveModeNote mode,
                                           OctaneEvidence.CalibrationNote calibration, String product, String build,
                                           long now, String appPackage, int appBuild, Transmission choice, UnifiedEvidence.Device device,
                                           DiagReport.Purpose purpose, VehicleProfile vehicle) {
        if (purpose == null || vehicle == null || now < 0 || !"one.ndash".equals(appPackage)) return null;
        return startAdvancedCore(phase, mode, calibration, product, build, now, appPackage, appBuild, choice, device,
                new DiagSurvey(now, purpose, vehicle));
    }

    private AdvancedLog startAdvancedCore(OctaneEvidence.Phase phase, OctaneEvidence.DriveModeNote mode,
                                          OctaneEvidence.CalibrationNote calibration, String product, String build,
                                          long now, String appPackage, int appBuild, Transmission choice,
                                          UnifiedEvidence.Device device, DiagSurvey survey) {
        if (phase == null || mode == null || calibration == null || choice == null || device == null
                || !begin(choice, product, build, now, false)) return null;
        modeScope = new ModeScope(); // Named factory mode field is independent of raw gearbox layout.
        advanced = new AdvancedLog(now, decodeGear && choice != Transmission.MANUAL,
                phase, mode, calibration, appPackage, appBuild, choice, this.product, this.build, device, factoryObservation, survey);
        selectorScope = new SelectorScope(advanced, null);
        return advanced;
    }

    synchronized void pollAdvanced(long now, Frame frame, long at, float rawSelector, float park) {
        pollAdvanced(now, frame, at, rawSelector, park, null, null, null);
    }

    synchronized void pollAdvanced(long now, Frame frame, long at, float rawSelector, float park,
                                   FactoryGetter.Status selectorStatus, FactoryGetter.Status parkStatus, FactoryGetter.Status batteryStatus) {
        pollAdvanced(now, frame, at, rawSelector, park, selectorStatus, parkStatus, batteryStatus, null);
    }

    synchronized void pollAdvanced(long now, Frame frame, long at, float rawSelector, float park,
                                   FactoryGetter.Status selectorStatus, FactoryGetter.Status parkStatus,
                                   FactoryGetter.Status batteryStatus, String hscanStatus) {
        pollAdvanced(now, frame, at, rawSelector, park, selectorStatus, parkStatus, batteryStatus, hscanStatus, null);
    }

    synchronized void pollAdvanced(long now, Frame frame, long at, float rawSelector, float park,
                                   FactoryGetter.Status selectorStatus, FactoryGetter.Status parkStatus,
                                   FactoryGetter.Status batteryStatus, String hscanStatus, ConfirmedDctSelector.Detection detection) {
        if (advanced != null && advanced.full()) stop(now, End.ROW_LIMIT);
        else if (advanced != null && inside(now)) advanced.poll(now, frame, at, rawSelector, park,
                selectorStatus, parkStatus, batteryStatus, hscanStatus, detection);
    }

    boolean active() { return capturing; }
    String passengerStatus(long now) {
        AdvancedLog current;
        String name;
        long elapsed;
        synchronized (this) {
            if (!capturing) return finished == null ? "No private capture running" : "Private report ready  ·  Review when parked";
            current = advanced;
            name = manualTest != null ? "6MT" : octane != null ? "Octane test" : "Gear";
            elapsed = manualTest != null ? manualTest.elapsedSeconds(now) * 1000L
                    : Math.max(0, Math.min(now - started, DURATION_MS));
        }
        return current == null ? name + "  ·  " + DashTime.elapsed(elapsed) : current.passengerStatus(now);
    }

    synchronized boolean legacyActive() { return capturing && manualTest == null && octane == null && advanced == null; }
    synchronized boolean manualTestActive() { return manualTest != null; }
    synchronized boolean octaneActive() { return octane != null; }
    synchronized boolean expanded() { return legacyActive() && expanded; }
    synchronized String text() { return finished; }
    ManualGearCapture manualTestScope() { return manualTest; }

    void sealManualTest(long now) {
        ManualGearCapture scope = manualTest;
        if (scope != null) scope.seal(now);
    }

    synchronized ModeScope modeScope(long now) {
        return modeScope != null && inside(now) ? modeScope : null;
    }

    void recordMode(ModeScope scope, ConfirmedDctSelector.ProfileEvent profile, int raw) {
        if (profile != null) recordMode(scope, profile, raw, profile.observedAt);
    }

    void recordMode(ModeScope scope, ConfirmedDctSelector.ProfileEvent profile, int raw, long receivedAt) {
        recordMode(scope, profile, raw, receivedAt, false);
    }

    synchronized void rejectedProfile(ModeScope scope, long at) {
        if (scope != null && scope == modeScope && advanced != null) advanced.rejectedProfile(at);
    }

    void recordModeNs(ModeScope scope, ConfirmedDctSelector.ProfileEvent profile, int raw, long receivedNs) {
        recordMode(scope, profile, raw, receivedNs, true);
    }

    private synchronized void recordMode(ModeScope scope, ConfirmedDctSelector.ProfileEvent profile, int raw,
                                         long receivedAt, boolean nanos) {
        if (scope == null || scope != modeScope || profile == null || !inside(profile.observedAt)) return;
        if (advanced != null) {
            advanced.mode(receivedAt, raw, profile.mask, nanos);
            return;
        }
        modeRaw = raw >= 0 && raw <= 255 ? raw : -1;
        modeProfile = modeRaw >= 0 ? profile : null;
    }

    private void clearMode() {
        modeScope = null;
        modeProfile = null;
        modeRaw = -1;
    }

    synchronized void restore(String report) {
        if (!capturing && finished == null) finished = report;
    }

    static final class Preview {
        private static final int PAGE_CHARS = 4096;
        private final String report;
        private final List<Integer> offsets = new ArrayList<>();

        Preview(String report) {
            this.report = report;
            offsets.add(0);
            for (int start = 0; start < report.length(); ) {
                int end = Math.min(start + PAGE_CHARS, report.length());
                if (end < report.length()) {
                    int newline = report.lastIndexOf('\n', end - 1);
                    if (newline >= start) end = newline + 1;
                }
                offsets.add(end);
                start = end;
            }
        }

        int size() { return offsets.size() - 1; }
        String page(int index) { return report.substring(offsets.get(index), offsets.get(index + 1)); }
        // Only the legacy explanatory line changes on screen. Keep raw pages and USB copies intact.
        String displayPage(int index) {
            String text = page(index);
            if (!text.contains("# Boost scale ")) return text;
            return text.replaceFirst("(?m)^# Boost scale \\w+, pedal/brake raw, 12V charge not voltage\\. "
                    + "Engine raw codes are \\w+ candidates\\.$", AdvancedLog.SIGNAL_NOTE);
        }
    }

    synchronized boolean start(Transmission type, String product, String build, long now) {
        return start(type, product, build, now, false);
    }

    synchronized boolean start(Transmission type, String product, String build, long now, boolean includeExpanded) {
        if (!begin(type, product, build, now, includeExpanded)) return false;
        selectorScope = new SelectorScope(null, null);
        return true;
    }

    private boolean begin(Transmission type, String product, String build, long now, boolean includeExpanded) {
        if (capturing || finished != null || type == null || now < 0) return false;
        started = now;
        lastPacket = lastGearAt = lastPoll = -1;
        packets = rows = 0;
        transmission = type;
        expanded = includeExpanded;
        this.product = firmwareToken(product);
        this.build = firmwareToken(build);
        decodeGear = ConfirmedDctSelector.matchesFirmware(this.product, this.build);
        modeScope = expanded && decodeGear ? new ModeScope() : null;
        finished = lastGear = null;
        body = new StringBuilder(2048);
        capturing = true;
        return true;
    }

    static boolean manualTestStopped(float kmh, long observedAt, long now) {
        return kmh >= 0 && kmh <= TEST_STOPPED_KMH
                && observedAt >= 0 && observedAt <= now && now - observedAt < TEST_SPEED_AGE_MS;
    }

    synchronized boolean startManualTest(String product, String build, long now, int appBuild) {
        if (capturing || finished != null || now < 0) return false;
        manualTest = new ManualGearCapture(now, product, build, appBuild);
        selectorScope = new SelectorScope(null, manualTest);
        capturing = true;
        return true;
    }

    synchronized ManualGearCapture.Snapshot manualTestSnapshot(long now) {
        if (manualTest == null) return null;
        ManualGearCapture.Snapshot snapshot = manualTest.snapshot(now);
        return snapshot.feed == ManualGearCapture.Feed.ENDED ? null : snapshot;
    }

    synchronized int manualElapsedSeconds(long now) {
        return manualTest == null ? -1 : manualTest.elapsedSeconds(now);
    }

    synchronized void pollManual(long now, float kmh, long speedAt, float rpm, long rpmAt) {
        if (manualTest == null) return;
        manualTest.poll(now, kmh, speedAt, rpm, rpmAt);
    }

    synchronized void selectorPacket(SelectorScope owner, long now, long receivedAt, byte[] packet) {
        if (owner == null || owner != selectorScope || owner.log != null || receivedAt > now) return;
        if (owner.manual == null && receivedAt <= started) return;
        packet(owner.manual == null ? receivedAt : now, receivedAt, packet, owner.manual);
    }

    void packet(long now, byte[] packet) { packet(now, now, packet); }

    void packet(long now, long receivedAt, byte[] packet) { packet(now, receivedAt, packet, manualTestScope()); }

    synchronized void packet(long now, long receivedAt, byte[] packet, ManualGearCapture scope) {
        if (octane != null || advanced != null) return;
        if (scope != null || manualTest != null) {
            if (scope != null && scope == manualTest && receivedAt <= now) scope.accept(packet, receivedAt);
            return;
        }
        if (now < lastPacket || !inside(now)) return;
        lastPacket = now;
        if (packets < Integer.MAX_VALUE) packets++;
        if (lastGearAt >= 0 && now - lastGearAt < GEAR_STEP_MS) return;
        int length = packet == null ? 0 : packet.length;
        StringBuilder row = new StringBuilder().append(length);
        appendGearFields(row, decodeGear, packet);
        String sample = row.toString();
        if (sample.equals(lastGear)) return;
        lastGear = sample;
        lastGearAt = now;
        if (reserve(now)) body.append("gear,").append(now - started).append(',').append(sample).append('\n');
    }

    static void appendGearFields(StringBuilder row, boolean matched, byte[] packet) {
        int length = packet == null ? 0 : packet.length;
        if (matched && (length == 19 || length == 41)) {
            row.append(',').append(packet[length == 19 ? 3 : 19] & 255);
            for (int offset : GEAR_FIELDS) row.append(',').append(packet[offset] & 255);
            if (length == 41) {
                // The OEM substitutes a temperature sentinel when this word is invalid, then still reads type/confirm.
                int atWord = (packet[36] & 255) << 8 | (packet[37] & 255);
                row.append(',').append(atWord).append(',').append(packet[38] & 255).append(',')
                        .append(packet[39] & 255).append(',').append(atWord < 255 ? 1 : 0);
            } else row.append(",,,,");
        } else row.append(EMPTY_PACKET_FIELDS);
    }

    void poll(long now, float rawSelector, float rawPark, float kmh, float rpm, long rpmAge) {
        poll(now, rawSelector, rawPark, kmh, rpm, rpmAge, null, null);
    }

    void poll(long now, float rawSelector, float rawPark, float kmh, float rpm, long rpmAge, Frame extra) {
        poll(now, rawSelector, rawPark, kmh, rpm, rpmAge, extra, null);
    }

    synchronized void poll(long now, float rawSelector, float rawPark, float kmh, float rpm, long rpmAge, Frame extra,
                           ConfirmedDctSelector.Diagnostic diagnostic) {
        if (octane != null || advanced != null || !inside(now) || (lastPoll >= 0 && now - lastPoll < POLL_STEP_MS)) return;
        lastPoll = now;
        if (!reserve(now)) return;
        body.append("poll,").append(now - started).append(',');
        appendCode(body, rawSelector);
        body.append(',');
        appendCode(body, rawPark);
        body.append(',');
        if (PerformanceTelemetry.isSpeedSample(kmh)) body.append(Math.round(kmh * 10));
        body.append(',');
        boolean validRpm = rpm >= 0 && rpm <= 10000 && rpmAge >= 0 && rpmAge <= 500;
        if (validRpm) body.append(Math.round(rpm));
        body.append(',');
        if (validRpm) body.append(rpmAge);
        if (expanded) {
            for (Metric channel : EXTRA_FIELDS) {
                body.append(',');
                float v = extra == null ? Float.NaN : extra.get(channel);
                if (!Float.isNaN(v) && !Float.isInfinite(v)) body.append(Math.round(v * 1000));
            }
            if (!decodeGear || diagnostic == null) body.append(",,,,,,");
            else {
                // Timestamp equality is not enough: each callback has its own profile identity.
                appendKnown(body, modeProfile != null && modeProfile == diagnostic.profile ? modeRaw : -1);
                appendKnown(body, diagnostic.profile == null ? -1 : diagnostic.profile.mask);
                appendKnown(body, diagnostic.profileAgeMs);
                boolean owned = diagnostic.receiptOwner == null || (selectorScope != null
                        && diagnostic.receiptOwner == selectorScope.receiptOwner && diagnostic.callbackAt > started);
                appendKnown(body, owned ? diagnostic.callbackAgeMs : -1);
                body.append(',').append(diagnostic.qualification.name()).append(',');
                if (owned) body.append(diagnostic.readout.label);
            }
        }
        body.append('\n');
    }

    synchronized OctaneEvidence startOctane(OctaneEvidence.Phase phase, OctaneEvidence.DriveModeNote driveMode,
                                            OctaneEvidence.CalibrationNote calibration, String product, String build, long now) {
        if (phase == null || driveMode == null || calibration == null
                || !begin(Transmission.UNSPECIFIED, product, build, now, false)) return null;
        return octane = new OctaneEvidence(phase, driveMode, calibration);
    }

    synchronized void acceptOctaneInventory(OctaneEvidence scope, String inventory, long now) {
        if (scope != null && scope == octane && inside(now) && scope.inventory == null) scope.inventory = inventory;
    }

    synchronized void pollOctane(long now, Frame hscan, long hscanAt, Frame power, long powerAt) {
        if (octane == null || !inside(now) || (lastPoll >= 0 && now - lastPoll < OctaneEvidence.CADENCE_MS) || !reserve(now)) return;
        lastPoll = now;
        OctaneEvidence.appendPoll(body, started, now, hscan, hscanAt, power, powerAt);
    }

    synchronized void tick(long now) {
        if (advanced != null && advanced.full()) stop(now, End.ROW_LIMIT);
        else if (manualTest == null) inside(now);
        else {
            manualTest.tick(now);
            finishClosedManualTest();
        }
    }

    synchronized void stop(long now, End reason) {
        if (!capturing) return;
        if (manualTest != null) {
            manualTest.finish(reason, now);
            finishClosedManualTest();
            return;
        }
        selectorScope = null;
        long elapsed = Math.max(0, Math.min(DURATION_MS, now - started));
        if (advanced != null) {
            finished = advanced.report(product, build, now, advanced.full() ? End.ROW_LIMIT : advanced.expired(now) ? End.TIME_LIMIT : reason);
            advanced = null;
        } else if (octane != null) finished = octane.report(product, build, elapsed, reason, rows, body);
        else finished = HEADER + "app_version=" + APP_VERSION + "\nproduct=" + product + "\nfirmware=" + build
                + "\ntransmission=" + transmission.id + "\nscope=" + (expanded ? "expanded" : "gear")
                + "\noem_gear_decode=" + (decodeGear ? "matched" : "length_only")
                + "\nduration_ms=" + elapsed + "\nstop=" + reason.id + "\npackets=" + packets + "\nrows=" + rows
                + "\n# Elapsed times are local observations, not sensor timestamps. Empty fields are unavailable.\n"
                + "# Gear/temperature codes and estimated values are not calibration data.\n"
                + (expanded ? "# Mode fields are the last accepted profile callback and its age, not a named drive mode.\n" : "")
                + "# gear,elapsed_ms,bytes,sel,scu,ems_current,reverse,tcu_target,tcu_alternate,tcu_drive_warning_raw,ems_up,ems_down,ems_desired,at_word_raw,gear_type,target_confirm,at_word_below_sentinel\n"
                + "# poll,elapsed_ms,hscan_selector_raw,park_raw,speed_kmh_x10,rpm,rpm_age_ms"
                + (expanded ? EXTRA_COLUMNS : "") + "\n"
                + body;
        body = null;
        lastGear = null;
        octane = null;
        clearMode();
        capturing = false;
    }

    private void finishClosedManualTest() {
        if (manualTest.isOpen()) return;
        selectorScope = null;
        finished = manualTest.report();
        manualTest = null;
        capturing = false;
    }

    private static void appendKnown(StringBuilder out, long value) {
        out.append(',');
        if (value >= 0) out.append(value);
    }

    synchronized void discard() {
        selectorScope = null;
        if (advanced != null) advanced.seal();
        advanced = null;
        capturing = false;
        manualTest = null;
        octane = null;
        body = null;
        lastGear = null;
        clearMode();
        finished = null;
    }

    private boolean inside(long now) {
        if (!capturing || manualTest != null || now < started) return false;
        if (advanced != null ? !advanced.expired(now) : now - started < DURATION_MS) return true;
        stop(now, End.TIME_LIMIT);
        return false;
    }

    private boolean reserve(long now) {
        if (rows >= ROW_LIMIT) { stop(now, End.ROW_LIMIT); return false; }
        rows++;
        return true;
    }

    private static String firmwareToken(String token) {
        return token != null && token.matches("[A-Za-z0-9][A-Za-z0-9_.-]{0,79}") ? token : "unavailable";
    }

    private static void appendCode(StringBuilder out, float raw) {
        if (raw >= -128 && raw <= 255 && raw == (int) raw) out.append((int) raw);
    }
}
