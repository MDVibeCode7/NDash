// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import one.ndash.ConfirmedDctSelector.Readout;
import one.ndash.PerformanceTelemetry.Frame;
import one.ndash.PerformanceTelemetry.Metric;

/** One explicitly armed foreground session. Keeps decoded values, NOT packets or wall-clock time.
 * Callers snapshot this token before the receiver lock. Never call back into a feed while holding it. */
final class AdvancedLog {
    static final String HEADER = "NDash Advanced Log v9\n";
    static final String SIGNAL_NOTE = "# Boost is estimated, pedal/brake raw, 12V charge not voltage. Engine raw codes are candidates only.";
    static final String V8_HEADER = "NDash Advanced Log v8\n";
    static final String V7_HEADER = "NDash Advanced Log v7\n";
    static final String V6_HEADER = "NDash Advanced Log v6\n";
    static final String V5_HEADER = "NDash Advanced Log v5\n";
    static final String V4_HEADER = "NDash Advanced Log v4\n";
    private final CaptureCoverage coverage = new CaptureCoverage();
    private final ComparisonEvidence comparison = new ComparisonEvidence();
    static final String V3_HEADER = "NDash Advanced Log v3\n";
    static final String V2_HEADER = "NDash Advanced Log v2\n";
    private final AdvancedTrace trace = new AdvancedTrace();
    static final String V1_HEADER = "NDash Advanced Log v1\n";
    private static final String MODE_COLUMNS = "# mode,elapsed_ms,raw,decoded\n";
    // Even a noisy callback cannot exhaust the shared 2 MiB store. Finish instead of silently dropping events.
    static final int MODE_LIMIT = 12000;
    static final long LIMIT_MS = 600_000L;
    static final int STEP = 250;
    static final int AGE = 500;
    static final String V1_COLUMNS = "# poll,elapsed_ms,hscan_age_ms,speed_kmh_x10,pedal_raw_x1000,brake_raw_x1000,steering_deg_x10,charge_pct_x10,selector_raw,park_raw,"
            + "power_age_ms,power_bytes,rpm,boost_est_psi_x1000,power_page,power_b3_raw,"
            + "temperature_age_ms,oil_c_x100,coolant_c_x100,chassis_age_ms,g_long_x1000,g_lat_x1000,"
            + "gear_age_ms,gear_bytes,gear_selector_raw,tcu_target_raw,tcu_alt_raw,at_word_raw,mode_age_ms,mode_raw";
    static final String COLUMNS = V1_COLUMNS + ",display_age_ms,display_label,display_selector,display_target,display_source";
    private long displayedAt = -1, evidenceAt = -1;
    final ConfirmedDctSelector.Receipt.Owner receiptOwner = new ConfirmedDctSelector.Receipt.Owner();
    private Readout displayed;
    private boolean automatic;
    private ConfirmedDctSelector.Receipt.Presentation mainPresentation, previewPresentation;
    private int displayRows;
    static final String DEEP = "# Deep signal discovery: public metadata only; no new reads or subscriptions.\n";
    static final String FOOT = "# end advanced v9\n";
    static final String V8_FOOT = "# end advanced v8\n";
    static final String V7_FOOT = "# end advanced v7\n";
    static final String V6_FOOT = "# end advanced v6\n";
    private VehicleDiscovery discovery = new VehicleDiscovery();
    private final HscanEvidence rounds = new HscanEvidence();
    private final GearFeedback.FactoryInput factoryInput;
    private long lastHscanAt = -1;
    private Readout lastHscanPosition;
    private final StringBuilder events = new StringBuilder(256);
    private static final Frame EMPTY = PerformanceTelemetry.vehicleUnavailable();
    private final StringBuilder body = new StringBuilder(8192);
    private final long start;
    private final boolean matched;
    private final CaptureEvidence evidence;
    private final UnifiedEvidence unified;
    private final GearFeedback.Transmission choice;
    private PerformanceTelemetry.NModeOutput output = new PerformanceTelemetry.NModeOutput();
    private long outputInputAt = -1;
    private final String identity;
    private final VolunteerHealth health = new VolunteerHealth();
    private final String notes;
    private String inventory, deepInventory;
    private CaptureCandidates candidates;
    private volatile boolean sealed;
    final DiagSurvey survey;
    private Frame power = EMPTY, temperature = EMPTY, chassis = EMPTY;
    private long powerAt = -1, gearAt = -1, tempAt = -1, chassisAt = -1, modeAt = -1, last = -1;
    private long gearHistoryAt = -1;
    private long modeAtNs = -1;
    // A few accepted events from this consent session only. Never parse a report on the live path.
    private static final int RECENT = 4;
    private final int[] recentCodes = new int[RECENT], recentTimes = new int[RECENT];
    private int powerCount, gearCount, tempCount, chassisCount, modeCount, rows, speedRows, rpmRows;
    private final boolean[] seen = new boolean[256];
    private int distinct, lowest = 256, highest = -1;
    private int powerSize, gearSize, page, fourth, selector, target, alternate, word, driveMode;

    AdvancedLog(long start, boolean matched, OctaneEvidence.Phase phase, OctaneEvidence.DriveModeNote mode,
                OctaneEvidence.CalibrationNote calibration, String appPackage, int appBuild,
                GearFeedback.Transmission choice, String product, String build, UnifiedEvidence.Device device,
                GearFeedback.FactoryInput factoryInput, DiagSurvey survey) {
        this.survey = survey;
        this.start = start;
        this.factoryInput = factoryInput;
        this.matched = matched;
        this.choice = choice;
        evidence = new CaptureEvidence(matched);
        unified = new UnifiedEvidence(matched, choice, product, build);
        String safePackage = appPackage != null && appPackage.length() <= 100
                && appPackage.matches("[A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z][A-Za-z0-9_]*)+") ? appPackage : "";
        identity = "\napp_package=" + safePackage + "\napp_build=" + (appBuild > 0 ? Integer.toString(appBuild) : "") + device.fields();
        notes = "\nrefuel_context=" + phase.id + "\ntester_drive_mode=" + mode.id + "\ntester_calibration=" + calibration.id;
    }

    boolean manual() { return choice == GearFeedback.Transmission.MANUAL; }
    static boolean isV10(String s) { return s != null && s.startsWith(DiagReport.HEADER); }
    static boolean isV9(String s) { return s != null && s.startsWith(HEADER); }
    static boolean isV8(String s) { return s != null && s.startsWith(V8_HEADER); }
    static boolean hasDeep(String s) { return isV10(s) || isV9(s) || isV8(s); }
    static boolean isV7(String s) { return s != null && s.startsWith(V7_HEADER); }
    static boolean hasDiscovery(String s) { return hasDeep(s) || isV7(s); }
    static boolean isUnified(String s) { return hasDiscovery(s) || s != null && s.startsWith(V6_HEADER); }
    static boolean manualReport(String s) {
        if (!isUnified(s)) return false;
        String field = "\ncapture_rule=";
        int pos = s.indexOf(field);
        return pos >= 0 && s.startsWith("manual_stopped\n", pos + field.length());
    }

    static boolean isReport(String s) { return s != null && (hasHistory(s) || s.startsWith(V1_HEADER)); }
    static boolean hasHistory(String s) { return hasTrace(s) || s.startsWith(V2_HEADER); }
    private static boolean hasEvidence(String s) { return isUnified(s) || s.startsWith(V5_HEADER); }
    private static boolean hasCoverage(String s) { return hasEvidence(s) || s.startsWith(V4_HEADER); }
    private static boolean hasTrace(String s) { return hasCoverage(s) || s.startsWith(V3_HEADER); }
    static boolean complete(String s) {
        if (isV10(s)) return DiagReport.complete(s);
        if (!isReport(s)) return false;
        if (!isV9(s) && ComparisonEvidence.present(s)) return false;
        if (!hasDeep(s) && (s.contains("\n# Deep signal discovery:") || s.contains("\ndeep_") || s.contains("\n# deep_")
                || s.contains("\n# packet_change,") || s.contains("\npacket_change,")
                || s.contains("\n# activity,") || s.contains("\nactivity,"))) return false;
        if (!hasDiscovery(s) && (s.contains("\ndiscovery_state=") || s.contains("\n# discovery,") || s.contains("\n# hscan_read,"))) return false;
        if ((!hasEvidence(s) && CaptureEvidence.anyTable(s)) || (!isUnified(s) && UnifiedEvidence.anyTable(s))) return false;
        if (s.startsWith(V1_HEADER)) return s.endsWith("# end advanced v1\n") && s.contains("\n" + V1_COLUMNS + "\n");
        if (!s.contains("\n" + MODE_COLUMNS) || !s.contains("\n" + COLUMNS + "\n")) return false;
        if (s.startsWith(V2_HEADER)) return s.endsWith("# end advanced v2\n") && !s.contains("\n" + AdvancedTrace.SHIFT);
        if (!AdvancedTrace.tablesPresent(s)) return false;
        if (s.startsWith(V3_HEADER)) return s.endsWith("# end advanced v3\n") && !CaptureCoverage.present(s);
        if (!CaptureCoverage.present(s)) return false;
        if (s.startsWith(V4_HEADER)) return s.endsWith("# end advanced v4\n");
        if (!CaptureEvidence.present(s)) return false;
        if (s.startsWith(V5_HEADER)) return s.endsWith("# end advanced v5\n");
        return UnifiedEvidence.complete(s, COLUMNS + '\n');
    }

    private static String value(String report, String name) {
        String key = "\n" + name + "=";
        int start = report.indexOf(key);
        if (start < 0) return "—";
        start += key.length();
        int end = report.indexOf('\n', start);
        return end <= start || end - start > 28 ? "—" : report.substring(start, end);
    }
    static int validateDeep(String report, int at) {
        if (!report.startsWith(DEEP, at) || report.indexOf("\n# Deep signal discovery:") != at-1) return -1;
        int start = at + DEEP.length();
        int end = report.indexOf("\n# packet_change,") + 1;
        if (end <= start || end-start > 32*1024) return -1;
        for (String prefix : new String[]{"\ndeep_", "\n# deep_"}) {
            int first = report.indexOf(prefix);
            if (first >= 0 && (first < start-1 || report.lastIndexOf(prefix) >= end-1)) return -1;
        }
        return DeepInventory.valid(report.substring(start,end)) ? end : -1;
    }
    private static String deepSummary(String report) {
        int start = report.indexOf(DEEP), end = report.indexOf("\n# packet_change,") + 1;
        if (start < 0 || end <= start + DEEP.length() || end-start > 33*1024) return "";
        return "Deep discovery · " + DeepInventory.summary(report.substring(start+DEEP.length(),end)) + "\n";
    }
    private static String powerIssues(String report) {
        if ("0".equals(value(report,"power_callbacks"))) return "No power messages received during this log.\n";
        String shape = value(report,"power_shape_other"), rpm = value(report,"power_invalid_rpm");
        String unavailable = value(report,"boost_unavailable_code"), rejected = value(report,"boost_rejected_range");
        String issues = "";
        if (!"0".equals(shape) || !"0".equals(rpm)) issues += "Wrong size: " + shape + "  ·  Invalid RPM: " + rpm + "\n";
        if (!"0".equals(unavailable) || !"0".equals(rejected)) {
            issues += "Pressure unavailable: " + unavailable + "  ·  Out of range: " + rejected + "\n";
        }
        return issues;
    }
    static String summary(String report) {
        boolean comparison = isV10(report) || isV9(report);
        return (isV10(report) ? DiagReport.summary(report) : "")
                + (comparison ? ComparisonEvidence.summary(report) : "")
                + (hasDeep(report) ? SignalActivity.summary(report) + powerIssues(report) + deepSummary(report) : "")
                + (hasDiscovery(report) ? "Signal discovery: " + value(report, "discovery_interfaces") + " interfaces visible · "
                + value(report,"discovery_rows") + " names · " + value(report,"discovery_omitted") + " omitted\n"
                + "Rail pressure: " + value(report,"fuel_rail_pressure").replace('_',' ') + " (not sampled) · "
                + value(report,"hscan_rounds") + " HSCAN rounds\n" + timingSummary(report) : "")
                + value(report, "rows") + " samples  ·  " + value(report, "power_callbacks") + " power / "
                + value(report, "gear_callbacks") + " gear callbacks\nFresh speed: " + value(report, "speed_rows")
                + " rows  ·  RPM: " + value(report, "rpm_rows") + " rows  ·  Faults not checked"
                + (hasHistory(report) ? (isV10(report) ? "\nV10  ·  " : isV9(report) ? "\nV9  ·  " : isV8(report) ? "\nV8  ·  " : isV7(report) ? "\nV7  ·  " : isUnified(report) ? "\nV6  ·  " : report.startsWith(V5_HEADER) ? "\nV5  ·  " : report.startsWith(V4_HEADER) ? "\nV4  ·  "
                : report.startsWith(V3_HEADER) ? "\nV3  ·  " : "\nV2  ·  ") + value(report, "mode_events") + " mode events  ·  "
                + value(report, "display_rows") + " selector samples" : "")
                + (hasCoverage(report) ? "\nValid oil / coolant: " + value(report,"oil_valid") + " / " + value(report,"coolant_valid")
                + "  ·  Both missing in " + value(report,"thermal_neither") + " thermal callbacks"
                + "\nGear packets (19 / 41 / other): " + value(report,"gear_19") + " / " + value(report,"gear_41")
                + " / " + value(report,"gear_other")
                + (comparison ? "\nZero selector at raw speed > 0 km/h (distinct fresh polls): " : "  ·  Zero selector while moving: ")
                + value(report,"moving_selector_zero") : "")
                + (isUnified(report) ? "\nGear detail: " + value(report, "gear_detail_rows") + " rows ("
                + value(report, "gear_evidence") + ")  ·  6MT raw candidates: " + value(report, "manual_b4_rows") : "")
                + (hasEvidence(report) ? "\nD-paddle candidates: " + value(report, "paddle_candidate_rows")
                + " samples (unconfirmed targets)\nThermal silence with fresh RPM and gear: "
                + value(report, "thermal_silent_10s_with_rpm_and_gear") + " samples" : "")
                + (hasTrace(report) ? "\nCode 12: " + value(report,"selector12_callbacks")
                + " callbacks (unconfirmed)  ·  First (ms): " + value(report,"selector12_first_ms")
                + "\nDetail rows omitted: " + value(report,"detail_rows_omitted")
                + "\nLongest valid intervals (ms)  ·  Oil: " + value(report,"oil_max_interval_ms")
                + "  ·  Coolant: " + value(report,"coolant_max_interval_ms") : "")
                + (!"—".equals(value(report, "auto_retries")) ? "\nAuto retries: " + value(report,"auto_retries")
                + "  ·  Manual: " + value(report,"manual_reconnects") + "  ·  Temp returns: " + value(report,"temp_returns") : "")
                + ("1".equals(value(report, "compatibility_stats")) ? boostSummary(report) : "");
    }

    private static String timingSummary(String report) {
        String gap = value(report, "hscan_mean_round_gap_ms");
        String age = value(report, "hscan_mean_delivery_age_ms");
        if (!gap.matches("[0-9]{1,6}") || !age.matches("[0-9]{1,3}")) return "";
        return "Mean round gap " + gap + " ms  ·  Mean delivery age " + age + " ms (local)\n";
    }

    private static String boostSummary(String report) {
        if ("0".equals(value(report, "power_callbacks"))) return "\nNo power callbacks";
        return "\nBoost: " + value(report, "boost_positive") + " positive / " + value(report, "boost_zero")
                + " zero estimates  ·  See report for rejected samples";
    }

    /** Bounded parked overview. All events, including repeats, remain in the report. */
    static String history(String report) {
        int pos = report.indexOf(MODE_COLUMNS);
        if (pos < 0 || !hasHistory(report)) return "";
        pos += MODE_COLUMNS.length();
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < 8 && report.startsWith("mode,", pos); i++) {
            int end = report.indexOf('\n', pos);
            if (end < 0 || end - pos > 50) break;
            String[] fields = report.substring(pos, end).split(",", -1);
            if (fields.length != 4) break;
            try {
                long ms = Long.parseLong(fields[1]);
                int raw = fields[2].length() == 0 ? -1 : Integer.parseInt(fields[2]);
                DriveModeLink.Mode mode = DriveModeLink.Mode.decode(raw);
                out.append(ms).append(" ms   ·   ").append(mode == null ? "Unknown" : mode.title)
                        .append("   ·   ").append(raw < 0 ? "No code" : "Code " + raw).append('\n');
            } catch (NumberFormatException badRow) { break; }
            pos = end + 1;
        }
        if (out.length() == 0) return "No drive mode callbacks captured.";
        if (report.startsWith("mode,", pos)) out.append("More events in the full report.");
        return out.toString().trim();
    }

    private final StringBuilder listenerTrail = new StringBuilder();
    private int retries, manualReconnects, returns, trailOmitted;
    private boolean pendingTemp;
    private long manualAt = -1;
    private String initialState = "unknown";

    private int sessionAttempts = -1;

    synchronized void initialListener(FeedRecovery.State state, int attempts) {
        if (sealed || sessionAttempts >= 0) return;
        initialState = state.name();
        sessionAttempts = attempts;
    }

    // Fixed internal event names only. A successful subscription isn't evidence of resumed data.
    void listener(long at, String event, boolean automatic) { listener(at, event, automatic, false); }

    synchronized void listener(long at, String event, boolean automatic, boolean interrupted) {
        if (!accepts(at)) return;
        if (automatic) {
            retries++;
            comparison.automaticAttempt(at - start);
        }
        if (automatic || event.equals("MANUAL")) {
            if (!automatic || (displayed != null && displayed.targetGear && displayed.label.charAt(0) == 'D')) hideDisplay();
            evidence.reconnect(at - start, automatic && !interrupted && FeedRecovery.Reason.TEMP_GAP.name().equals(event));
            output = new PerformanceTelemetry.NModeOutput();
            outputInputAt = -1;
        }
        if (event.equals("MANUAL")) {
            manualReconnects++;
            manualAt = at;
            tempAt = -1;
            temperature = EMPTY;
            coverage.resetListener();
            pendingTemp = true;
        } else if (automatic) pendingTemp = true;
        if (event.equals("TEMP_RETURN")) {
            if (!pendingTemp || at < manualAt) return;
            pendingTemp = false;
            returns++;
        }
        if (listenerTrail.length() >= 2048) { trailOmitted++; return; }
        if (listenerTrail.length() > 0) listenerTrail.append(';');
        listenerTrail.append(at - start).append(':').append(event);
    }

    private String listenerReport() {
        return "listener_at_start=" + initialState
                + "\nlistener_session_attempts_at_snapshot=" + (sessionAttempts < 0 ? "" : Integer.toString(sessionAttempts))
                + "\nauto_retries=" + retries
                + "\nmanual_reconnects=" + manualReconnects + "\ntemp_returns=" + returns
                + "\nlistener_events_omitted=" + trailOmitted + "\nlistener_events_ms=" + listenerTrail + "\n";
    }

    void seal() {
        sealed = true;
        if (survey != null) survey.close();
    }
    boolean full() { return modeCount >= MODE_LIMIT; }
    boolean expired(long now) { return now - start >= LIMIT_MS; }
    private boolean accepts(long at) { return !sealed && at > start && !expired(at); }
    private boolean fresh(long at, long now) { return at > start && at <= now && now - at < AGE; }
    void inventory(String names, long at) { inventory(names, null, at); }
    void inventory(String names, CaptureCandidates scan, long at) { inventory(names,scan,null,at); }
    void inventory(String names, CaptureCandidates scan, VehicleDiscovery catalog, long at) {
        inventory(names, scan, catalog, null, at);
    }
    synchronized void inventory(String names, CaptureCandidates scan, VehicleDiscovery catalog, String deep, long at) {
        if (sealed || at < start || expired(at) || inventory != null) return;
        inventory = names;
        deepInventory = deep;
        candidates = scan;
        if (catalog != null) discovery = catalog;
    }

    synchronized void factoryRound(long now, long at, Frame frame, FactoryGetter.Status pedal, FactoryGetter.Status brake,
                                   FactoryGetter.Status angle, FactoryGetter.Status selector, FactoryGetter.Status park,
                                   float parkRaw, FactoryGetter.Status battery, float batteryRaw) {
        // Split-delivery clients supply both the original observation and the capture
        // details here. The Activity publishes the observation even without a capture.
        if (sealed) return;
        factoryInput.begin(at, frame);
        recordFactoryRound(now, at, frame, pedal, brake, angle, selector, park, parkRaw, battery, batteryRaw);
        if (accepts(now) && fresh(at, now) && at >= lastHscanAt) observeRange(now, at, frame, selector, park, parkRaw, false);
    }

    // The live receiver publishes range decisions with gear receipts. Count the paired
    // factory data independently; never replay it as a second change of range.
    synchronized void recordFactoryRound(long now, long at, Frame frame, FactoryGetter.Status pedal, FactoryGetter.Status brake,
                                         FactoryGetter.Status angle, FactoryGetter.Status selector, FactoryGetter.Status park,
                                         float parkRaw, FactoryGetter.Status battery, float batteryRaw) {
        if (!accepts(at) || !accepts(now)) return;
        rounds.add(now,at,frame,pedal,brake,angle,selector,park,parkRaw,battery,batteryRaw,AGE);
    }

    // No observation, time or value crosses the consent boundary with this refusal.
    synchronized void rejectDrive() { if (!sealed) evidence.interruptDrive(); }

    // The live receiver has already qualified this delivery. It can only revoke
    // evidence, never supply a displayed label, extend a lease or add a raw row.
    synchronized void deliveredRange(boolean parked, float range) {
        if (sealed) return;
        if (parked || range == 1 || range == 2) evidence.interruptDrive();
        retireDisplay(parked, range);
    }

    private void observeRange(long now, long at, Frame frame, FactoryGetter.Status selector,
                              FactoryGetter.Status park, float parkRaw, boolean sampling) {
        float range = frame.get(Metric.GEAR_SELECTOR);
        boolean parked = (park == null || park == FactoryGetter.Status.VALUE) && parkRaw == 1 && range == 0
                && PerformanceTelemetry.canConfirmPark(frame.get(Metric.SPEED), Float.NaN);
        boolean known = selector == FactoryGetter.Status.VALUE && DctSelectorPreview.knownRange(range);
        retireDisplay(parked || (park == null && parkRaw == 1), known ? range : Float.NaN);
        // A direct sampler may deliver a different position in the same millisecond,
        // but sampling a round already delivered must not fence queued receipts again.
        Readout position = parked ? Readout.PARK : known ? Readout.position(range) : Readout.UNAVAILABLE;
        if (sampling && at == lastHscanAt && position == lastHscanPosition) return;
        lastHscanAt = at;
        lastHscanPosition = position;
        if (parked || known) {
            evidence.rangeDelivered(now - start, range == 3 ? -1 : at - start);
        } else evidence.rangeMissing(now - start);
    }

    void power(long at, Frame f, byte[] packet) { powerNs(at * 1_000_000L, f, packet, true, at); }
    synchronized void powerNs(long receivedNs, Frame f, byte[] packet, boolean newest, long now) {
        long at = receivedNs / 1_000_000L;
        if (!accepts(at) || at > now) return;
        boolean newestAccepted = newest && at >= powerAt;
        // The reference page has an independent receipt age, even when a later RPM won the feed lock.
        float rpm = packet != null && packet.length == 8 ? f.get(Metric.RPM) : Float.NaN;
        if (output.acceptPower(packet, rpm, newestAccepted, receivedNs, now)) {
            outputInputAt = Math.max(outputInputAt, at);
        }
        if (!newestAccepted) return;
        powerAt = at; powerCount++;
        powerSize = packet == null ? 0 : packet.length;
        power = powerSize == 8 ? f : EMPTY;
        health.power(at, power, packet);
        comparison.power(at - start, power.get(Metric.RPM), power.get(Metric.BOOST));
        coverage.power(at - start, power, packet == null ? -1 : powerSize, packet);
        boolean candidate = matched && powerSize == 8 && !Float.isNaN(power.get(Metric.RPM));
        page = candidate ? packet[4] & 3 : -1;
        fourth = candidate ? packet[3] & 255 : -1;
        if (!Float.isNaN(power.get(Metric.RPM))) trace.engine(at - start, power.get(Metric.RPM),
                power.get(Metric.BOOST), page, fourth, candidate ? packet : null);
        if (candidate && !seen[fourth]) {
            seen[fourth] = true;
            distinct++;
            lowest = Math.min(lowest, fourth);
            highest = Math.max(highest, fourth);
        }
    }
    long gearGeneration() { return evidence.gearGeneration(); }
    void gear(long at, byte[] packet) { gear(at, packet, true, gearGeneration(), false); }
    // Direct receipt clients use the same fence on this capture's own delivered rounds.
    synchronized void gear(long at, byte[] packet, boolean newest, long generation, boolean interrupted) {
        DctSelectorPreview.Veto veto = at < gearHistoryAt ? DctSelectorPreview.Veto.SUPERSEDED
                : evidence.check(at - start, generation);
        gear(at, packet, newest, veto, interrupted);
    }
    synchronized void gear(long at, byte[] packet, boolean newest, DctSelectorPreview.Veto veto, boolean interrupted) {
        // A break or expired winner can end a run even on the consent tick. It may
        // not disclose the packet or the timestamp unless this capture accepts it.
        if (newest && at < gearHistoryAt && (interrupted || veto == DctSelectorPreview.Veto.EXPIRED)) rejectDrive();
        if (!accepts(at)) return;
        // A delayed clutch-pedal candidate is still evidence. It must not rewind the current gear state.
        unified.manualReceipt(at - start, packet);
        if (!newest) return;
        if (at < gearHistoryAt && veto == DctSelectorPreview.Veto.SUPERSEDED) return;
        // The latest admitted ordinal owns all current sample fields and their real age,
        // even if its clock was read before the preceding callback's clock.
        gearAt = at;
        gearSize = packet == null ? 0 : packet.length;
        boolean candidate = matched && gearSize == 41;
        selector = candidate ? packet[19] & 255 : -1;
        target = candidate ? packet[14] & 255 : -1;
        alternate = candidate ? packet[13] & 255 : -1;
        word = candidate ? ((packet[36] & 255) << 8) | (packet[37] & 255) : -1;
        int type = candidate ? packet[38] & 255 : -1, confirmation = candidate ? packet[39] & 255 : -1;
        evidence.receive(at - start, packet == null ? -1 : gearSize, selector, target, alternate, type, confirmation, veto, interrupted);
        // Historical rows are chronological. Never backdate them or invent a later receipt.
        if (at < gearHistoryAt) return;
        gearHistoryAt = at; gearCount++;
        comparison.gear(at - start, gearSize, health.gear(at - start, packet));
        coverage.gear(at - start, packet == null ? -1 : gearSize, packet);
        unified.gear(at - start, packet);
        if (candidate) trace.shift(at - start, selector, target, alternate, type, confirmation);
    }
    void temperature(long at, Frame frame) { temperature(at,frame,-1); }
    void temperature(long at, Frame frame, int bytes) { temperature(at,frame,bytes,null); }
    synchronized void temperature(long at, Frame frame, int bytes, byte[] packet) {
        if (!accepts(at) || at < manualAt || at < tempAt) return;
        tempAt = at; tempCount++; temperature = frame;
        coverage.temperatures(at - start, frame, bytes, packet);
        evidence.temperature(at - start, frame);
        comparison.thermal(at - start, !Float.isNaN(frame.get(Metric.OIL_TEMP)) || !Float.isNaN(frame.get(Metric.COOLANT_TEMP)));
        if (pendingTemp && frame.hasReadings()) listener(at, "TEMP_RETURN", false);
        trace.thermal(at - start, frame.get(Metric.OIL_TEMP), frame.get(Metric.COOLANT_TEMP));
    }
    void chassis(long at, Frame frame) { chassis(at,frame,-1); }
    synchronized void chassis(long at, Frame frame, int bytes) {
        chassis(at, frame, bytes, null);
    }
    synchronized void chassis(long at, Frame frame, int bytes, byte[] packet) {
        if (!accepts(at) || at < chassisAt) return;
        chassisAt = at; chassisCount++; chassis = frame;
        output.acceptFriction(packet, at);
        outputInputAt = Math.max(outputInputAt, at);
        coverage.chassis(at - start, frame, bytes, packet);
        comparison.chassis(at - start);
    }
    void mode(long at, int raw) { recordMode(at, -1, raw, -1); }

    private int rejectedProfiles, latestProfileMask = -1;
    synchronized void rejectedProfile(long at) {
        if (accepts(at)) rejectedProfiles++;
    }

    void modeNs(long receivedNs, int raw) { mode(receivedNs, raw, -1, true); }
    void mode(long receipt, int raw, int profileMask, boolean nanos) {
        recordMode(nanos ? receipt / 1_000_000L : receipt, nanos ? receipt : -1, raw, profileMask);
    }

    private synchronized void recordMode(long at, long receivedNs, int raw, int profileMask) {
        if (!accepts(at) || at < modeAt) return;
        // A callback can lose the receiver lock to a later receipt in the same report millisecond.
        if (at == modeAt && modeAtNs >= 0 && receivedNs <= modeAtNs) return;
        modeAtNs = receivedNs;
        modeAt = at; modeCount++; driveMode = raw >= 0 && raw <= 255 ? raw : -1;
        latestProfileMask = profileMask;
        int slot = (modeCount - 1) % RECENT;
        recentCodes[slot] = driveMode;
        recentTimes[slot] = (int) (at - start);
        DriveModeLink.Mode known = DriveModeLink.Mode.decode(driveMode);
        coverage.mode(at - start, known != null);
        comparison.mode(at - start);
        events.append("mode,").append(at - start).append(',');
        if (driveMode >= 0) events.append(driveMode);
        events.append(',').append(known == null ? "UNKNOWN" : known.name()).append('\n');
        if (full()) seal();
    }
    // Only after Street, Track or a live My Dash DCT tile receives this frame. Never from the editor.
    // UNAVAILABLE masks the main reading; OFF alone falls through. Never decode a packet here.
    synchronized void display(long now, ConfirmedDctSelector.Readout main, DctSelectorPreview.Sample preview,
                              long pairedPollAt, ConfirmedDctSelector.Receipt mainReceipt,
                              ConfirmedDctSelector.Receipt previewReceipt) {
        if (!accepts(now) || now < displayedAt) return;
        displayedAt = now;
        automatic = preview != DctSelectorPreview.Sample.OFF;
        Readout shown = automatic ? preview.readout : main;
        hideDisplay();
        evidenceAt = -1;
        if (shown == Readout.UNAVAILABLE) return;
        // A callback can supersede the sampled frame before display() takes the
        // recorder lock. An agreeing factory stamp cannot undo that revocation.
        previewPresentation = previewReceipt.forDisplay(shown);
        if (!automatic) mainPresentation = mainReceipt.forDisplay(shown);
        if (retired()) return;
        if (shown.targetGear && shown.label.charAt(0) == 'D' && (!automatic || previewPresentation == null)) return;
        // An agreeing preview is folded into main on screen; its original receipt still counts.
        long previewAt = previewReceipt.forCapture(shown.label, receiptOwner);
        if (fresh(previewAt, now)) evidenceAt = previewAt;
        if (!automatic) {
            long mainAt = mainReceipt.forCapture(shown.label, receiptOwner);
            if (fresh(mainAt, now)) evidenceAt = Math.max(evidenceAt, mainAt);
            if (!main.targetGear && fresh(pairedPollAt, now)) evidenceAt = Math.max(evidenceAt, pairedPollAt);
        }
        if (evidenceAt >= 0) displayed = shown;
    }

    synchronized void hideDisplay() { displayed = null; mainPresentation = previewPresentation = null; }

    private boolean retired() {
        return (mainPresentation != null && mainPresentation.retired)
                || (previewPresentation != null && previewPresentation.retired);
    }

    private void retireDisplay(boolean parked, float range) {
        if (displayed == null) return;
        Readout position = displayed.targetGear ? Readout.DRIVE : displayed;
        if ((position == Readout.PARK) != parked || (DctSelectorPreview.knownRange(range) && Readout.position(range) != position)
                || retired()) hideDisplay();
    }

    private String appendDisplay(long now, boolean parked, float range) {
        retireDisplay(parked, range);
        if (displayed == null || !fresh(displayedAt, now) || !fresh(evidenceAt, now)) {
            body.append(",,,,,");
            return null;
        }
        displayRows++;
        field(now - displayedAt);
        String displayedLabel = displayed.label;
        body.append(',').append(displayedLabel).append(',').append(displayedLabel.charAt(0)).append(',');
        if (displayed.targetGear) body.append(displayedLabel.charAt(1));
        body.append(automatic ? ",automatic" : ",main");
        return displayedLabel;
    }

    private void field(long value) { body.append(','); if (value >= 0) body.append(value); }
    private int number(float v, int scale) {
        body.append(',');
        if (Float.isNaN(v) || Float.isInfinite(v)) return -1;
        int cell = Math.round(v * scale);
        body.append(cell);
        return cell;
    }
    private boolean age(long now, long at) {
        boolean valid = fresh(at, now);
        field(valid ? now - at : -1);
        return valid;
    }
    void poll(long now, Frame hscan, long at, float rawSelector, float park) {
        poll(now,hscan,at,rawSelector,park,null,null,null,null);
    }
    synchronized void poll(long now, Frame hscan, long at, float rawSelector, float park,
                           FactoryGetter.Status selectorStatus, FactoryGetter.Status parkStatus, FactoryGetter.Status batteryStatus,
                           String hscanStatus) {
        if (!accepts(now) || now < last) return;
        // Standalone clients can submit an observation and sample together, including
        // changes between rows. Live sampling below is deliberately observation-free.
        if (at < 0) {
            evidence.rangeMissing(now - start);
            retireDisplay(false, Float.NaN);
        }
        else if (fresh(at, now) && at >= lastHscanAt) {
            observeRange(now, at, hscan, selectorStatus == null ? FactoryGetter.Status.VALUE : selectorStatus,
                    parkStatus, park, true);
            // A raw diagnostic contradiction can invalidate a run, but only a qualified
            // same-round Park and stopped speed can keep opposing subsequent Drive receipts.
            if (park == 1 && parkStatus == null) evidence.interruptDrive();
        }
        poll(now, hscan, at, rawSelector, park, selectorStatus, parkStatus, batteryStatus, hscanStatus, null);
    }

    // The live feed already processed every delivery, including failed reads. Sampling
    // may describe current opposition but cannot change the eligibility of a receipt.
    synchronized void poll(long now, Frame hscan, long at, float rawSelector, float park,
                           FactoryGetter.Status selectorStatus, FactoryGetter.Status parkStatus, FactoryGetter.Status batteryStatus,
                           String hscanStatus, ConfirmedDctSelector.Detection detection) {
        if (!accepts(now) || (last >= 0 && now - last < STEP)) return;
        boolean freshBasic = fresh(at, now);
        boolean parked = freshBasic && park == 1;
        float range = freshBasic ? hscan.get(Metric.GEAR_SELECTOR) : Float.NaN;
        last = now;
        rows++;
        unified.poll(now - start, hscanStatus, gearAt > start && gearAt <= now ? now - gearAt : -1,
                detection, latestProfileMask, modeAt >= 0 && modeAt <= now ? now - modeAt : -1,
                outputInputAt <= now ? output.readings(now) : EMPTY);
        coverage.poll(now - start, fresh(at, now) ? at - start : -1, hscan, rawSelector, park,
                selectorStatus, parkStatus, batteryStatus);
        body.append("poll,").append(now - start);
        int speedCell = -1, rpmCell = -1, boostCell = -1;
        if (age(now, at)) {
            health.hscanRow(hscan, park);
            float speed = hscan.get(Metric.SPEED);
            if (PerformanceTelemetry.isSpeedSample(speed)) {
                speedRows++;
                speedCell = number(speed, 10);
            } else body.append(',');
            number(hscan.get(Metric.PEDAL_INPUT), 1000);
            number(hscan.get(Metric.BRAKE_INPUT), 1000);
            number(hscan.get(Metric.STEERING_ANGLE), 10);
            number(hscan.get(Metric.BATTERY_CHARGE), 10);
            number(rawSelector, 1); number(park, 1);
        } else body.append(",,,,,,,");
        if (age(now, powerAt)) {
            health.powerRow(power);
            field(powerSize);
            float rpm = power.get(Metric.RPM);
            if (!Float.isNaN(rpm)) rpmRows++;
            rpmCell = number(rpm, 1); boostCell = number(power.get(Metric.BOOST), 1000);
            field(page); field(fourth);
        } else body.append(",,,,,");
        comparison.poll(now - start, speedCell, rpmCell, boostCell);
        if (age(now, tempAt)) {
            health.thermalRow(temperature);
            number(temperature.get(Metric.OIL_TEMP), 100); number(temperature.get(Metric.COOLANT_TEMP), 100);
        } else body.append(",,");
        if (age(now, chassisAt)) {
            health.chassisRow(chassis);
            number(chassis.get(Metric.G_LONGITUDINAL), 1000); number(chassis.get(Metric.G_LATERAL), 1000);
        } else body.append(",,");
        if (age(now, gearAt)) {
            field(gearSize); field(selector); field(target); field(alternate); field(word);
        } else body.append(",,,,,");
        if (age(now, modeAt)) field(driveMode); else body.append(',');
        String display = appendDisplay(now, parked, range);
        float rpm = power.get(Metric.RPM);
        evidence.poll(now - start, parked, range, display, hscanStatus,
                fresh(powerAt, now) && rpm > 0 && !Float.isInfinite(rpm), tempAt < 0 ? -1 : tempAt - start,
                temperature.hasReadings());
        body.append('\n');
    }
    int elapsedSeconds(long now) { return (int) (Math.max(0, Math.min(now - start, LIMIT_MS)) / 1000); }
    String passengerStatus(long now) {
        int[] times = new int[RECENT], codes = new int[RECENT];
        int count, samples, n;
        synchronized (this) {
            if (sealed) return "Finishing private capture…";
            count = modeCount;
            samples = rows;
            n = Math.min(RECENT, count);
            for (int i = 0; i < n; i++) {
                int slot = (count - 1 - i) % RECENT;
                times[i] = recentTimes[slot];
                codes[i] = recentCodes[slot];
            }
        }
        // Format away from the factory callback lock. The event list is not the live badge.
        StringBuilder text = new StringBuilder("Advanced  ·  ").append(DashTime.elapsed(elapsedSeconds(now) * 1000L))
                .append("  ·  ").append(samples).append(" samples  ·  ").append(count)
                .append(count == 1 ? " mode event" : " mode events");
        for (int i = 0; i < n; i++) {
            DriveModeLink.Mode mode = DriveModeLink.Mode.decode(codes[i]);
            text.append('\n').append(DashTime.precise(times[i])).append("  ·  ");
            if (mode != null) text.append(mode.title);
            else if (codes[i] >= 0) text.append("Unknown (").append(codes[i]).append(')');
            else text.append("Unknown");
        }
        return text.toString();
    }

    synchronized String status(long now) {
        return DashTime.elapsed(Math.max(0, Math.min(now - start, LIMIT_MS))) + "  ·  " + rows + " samples  ·  "
                + powerCount + " power / " + gearCount + " gear callbacks";
    }
    synchronized String report(String product, String build, long now, GearFeedback.End reason) {
        seal();
        health.clearComparison();
        long duration = Math.max(0, Math.min(now - start, LIMIT_MS));
        unified.finishManual(duration);
        String header = HEADER + "app_version=" + GearFeedback.APP_VERSION + identity + "\nproduct=" + product + "\nfirmware=" + build + notes
                + "\n" + discovery.summary() + rounds.summary() + coverage.summary()
                + "duration_ms=" + duration + "\nstop=" + reason.id
                + "\nrows=" + rows + "\nspeed_rows=" + speedRows + "\nrpm_rows=" + rpmRows
                + "\npower_callbacks=" + powerCount + "\ngear_callbacks=" + gearCount + "\ntemperature_callbacks=" + tempCount
                + "\nchassis_callbacks=" + chassisCount + "\nmode_events=" + modeCount
                + "\nmode_last_raw=" + (modeAt >= 0 && driveMode >= 0 ? Integer.toString(driveMode) : "")
                + "\nmode_last_elapsed_ms=" + (modeAt >= 0 ? Long.toString(modeAt - start) : "")
                + "\nmode_source=factory_callback_if_compatible\ndisplay_rows=" + displayRows
                + "\nraw_candidates=" + (matched ? "shape_gated" : "not_matched")
                + "\npower_b3_distinct=" + (matched ? Integer.toString(distinct) : "")
                + "\npower_b3_min=" + (distinct > 0 ? Integer.toString(lowest) : "")
                + "\npower_b3_max=" + (distinct > 0 ? Integer.toString(highest) : "")
                + "\ndtc_status=not_checked\necu_learning_status=unavailable\n"
                + "mode_rejected_profiles=" + rejectedProfiles + "\n"
                + unified.counts() + listenerReport() + coverage.counts() + evidence.counts() + health.counts() + trace.counts()
                + "api_inventory=" + (inventory == null ? "not_completed\n" : "names_and_declarations\n" + inventory)
                + "# Public names and selected declarations are leads, not values or fault codes. No diagnostic requests. Calibration/refuel are tester notes.\n"
                + "# Poll rows >=250 ms apart. Ages since local receipt, not sensor time; blank = unavailable or >=500 ms old.\n"
                + "# Repeated rows may use the same observation. Callback counts cover accepted events, not unique samples.\n"
                + SIGNAL_NOTE + "\n"
                + "# TCU targets are not engaged gear. AT word is not degrees. No learning percentage or octane rating.\n"
                + "# display_* = sampled Street/Track or configured My Dash readout and render age. M1-M8 and D1-D8 are targets, not engagement. Hidden, editing or expired = blank.\n"
                + "# Drive mode history in receipt order. UNKNOWN is not a dashboard mode.\n";
        StringBuilder out = new StringBuilder(header.length() + events.length() + body.length() + trace.length() + 1024);
        out.append(header).append("# Discovery is public metadata only. No candidate read or OBD request. No match is not proof of absence.\n")
                .append(VehicleDiscovery.HEADER).append(discovery.rows());
        rounds.appendTo(out);
        coverage.appendTo(out, Math.max(0,Math.min(now - start,LIMIT_MS)));
        evidence.appendTo(out, candidates);
        trace.appendTo(out);
        unified.appendTo(out);
        out.append(MODE_COLUMNS).append(events).append(COLUMNS).append('\n').append(body);
        out.append(DEEP).append(deepInventory == null ? DeepInventory.pending() : deepInventory);
        coverage.appendPacketChanges(out);
        out.append(SignalActivity.HEADER);
        rounds.appendActivity(out, start, duration);
        coverage.appendActivity(out, duration);
        comparison.appendTo(out, duration);
        return survey == null ? out.append(FOOT).toString() : survey.finish(out, now);
    }
}
