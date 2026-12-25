// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import one.ndash.PerformanceTelemetry.Frame;
import static one.ndash.PerformanceTelemetry.Metric.*;

/** Selector and thermal evidence since V5. Capture-relative ms; never used by the dashboard or Park gate. */
final class CaptureEvidence {
    private static final String SELECTOR = "# selector_check,elapsed_ms,hscan_status,gear_age_ms,gear_bytes,selector_raw,target_raw,alternate_raw,type_raw,confirm_raw,display_label,selector_status,paddle_candidate\n";
    private static final String THERMAL = "# thermal_delta,change,count\n";
    private static final long QUIET_MS = 10_000;
    private enum Check {
        NO_RECEIPT, FUTURE_RECEIPT, STALE_RECEIPT, UNVALIDATED_LAYOUT, UNSUPPORTED_SHAPE,
        ZERO_CODE, RANGE_CODE, UNKNOWN_CODE, PARK_CONFLICT, RANGE_CONFLICT, GEAR_TYPE_UNCONFIRMED, TARGET_CONFLICT,
        TARGET_OUT_OF_RANGE, M_TARGET, PADDLE_CONTEXT_UNCONFIRMED, PADDLE_CANDIDATE
    }

    private final StringBuilder selectorRows = new StringBuilder();
    private final boolean matched;
    private long gearAt = -1, minimumGearAt = -1;
    private int length, selector, target, alternate, type, confirmation;
    private final DctSelectorPreview.PaddleRun paddles = new DctSelectorPreview.PaddleRun();
    private boolean paddleContext;
    private long lastThermalReceiptAt = -1;
    private int checks, paddleCandidates;
    private int thermalUnseenWithRpm, thermalSilentWithRpmGear, thermalInvalidWithRpm;
    private int pairBaselines, samePair, onlyOil, onlyCoolant, bothChanged;
    private float lastOil, lastCoolant;
    private boolean previousPairValid;

    CaptureEvidence(boolean matched) { this.matched = matched; }

    long gearGeneration() { return paddles.generation(); }

    DctSelectorPreview.Veto check(long at, long generation) { return paddles.check(at, generation); }

    void interruptDrive() {
        paddles.clear();
        paddleContext = false;
    }

    void rangeDelivered(long now, long oppositionAt) {
        paddles.deliver(now, oppositionAt);
        if (oppositionAt >= 0) paddleContext = false;
    }

    void rangeMissing(long now) { paddles.missing(now); }

    void reconnect(long at, boolean temperatureGap) {
        minimumGearAt = Math.max(minimumGearAt, at);
        gearAt = -1;
        paddleContext = false;
        paddles.renew(at, temperatureGap);
        previousPairValid = false;
    }

    void gear(long at, int length, int selector, int target, int alternate, int type, int confirmation,
              DctSelectorPreview.Veto veto, boolean interrupted) {
        if (at >= gearAt) receive(at, length, selector, target, alternate, type, confirmation, veto, interrupted);
    }

    // AdvancedLog has already ordered listener entries, independently of their sample times.
    void receive(long at, int length, int selector, int target, int alternate, int type, int confirmation,
                 DctSelectorPreview.Veto veto, boolean interrupted) {
        if (at < minimumGearAt) return;
        int code = matched && length == 41 && confirmed(type, confirmation) ? selector : -1;
        // Only post-consent, firmware-qualified packets can establish this scope's Drive.
        paddleContext = paddles.observe(at, code, target == alternate && target >= 1 && target <= 8, veto, interrupted);
        gearAt = at;
        this.length = length;
        this.selector = selector; this.target = target; this.alternate = alternate;
        this.type = type; this.confirmation = confirmation;
    }

    private static boolean confirmed(int type, int confirmation) { return type == 8 && confirmation == 1; }

    void temperature(long at, Frame frame) {
        // The connection's current-reading state can reset. The last actual receipt in this capture does not.
        lastThermalReceiptAt = Math.max(lastThermalReceiptAt, at);
        float oil = frame.get(OIL_TEMP), coolant = frame.get(COOLANT_TEMP);
        if (!finite(oil) || !finite(coolant)) {
            previousPairValid = false;
            return;
        }
        if (!previousPairValid) pairBaselines++;
        else if (oil != lastOil && coolant != lastCoolant) bothChanged++;
        else if (oil != lastOil) onlyOil++;
        else if (coolant != lastCoolant) onlyCoolant++;
        else samePair++;
        previousPairValid = true;
        lastOil = oil;
        lastCoolant = coolant;
    }

    private static boolean finite(float value) { return !Float.isNaN(value) && !Float.isInfinite(value); }

    void poll(long now, boolean park, float hscanRange, String display, String hscanStatus,
              boolean freshRpm, long tempAt, boolean validTemp) {
        Check check = classify(now, park, hscanRange);
        boolean fresh = gearAt >= 0 && now >= gearAt && now - gearAt < ConfirmedDctSelector.DISPLAY_AGE_MS;
        if (freshRpm) {
            if (lastThermalReceiptAt < 0) thermalUnseenWithRpm++;
            else if (fresh && length > 0 && now - lastThermalReceiptAt >= QUIET_MS) thermalSilentWithRpmGear++;
            if (tempAt >= 0 && now >= tempAt && !validTemp && now - tempAt < ConfirmedDctSelector.DISPLAY_AGE_MS) thermalInvalidWithRpm++;
        }
        selectorRows.append("selector_check,").append(now).append(',').append(hscanStatus == null ? "NOT_REPORTED" : hscanStatus);
        number(gearAt >= 0 && now >= gearAt ? now - gearAt : -1);
        number(fresh ? length : -1);
        number(fresh ? selector : -1); number(fresh ? target : -1); number(fresh ? alternate : -1);
        number(fresh ? type : -1); number(fresh ? confirmation : -1);
        selectorRows.append(',').append(display == null ? "" : display).append(',').append(check).append(',');
        if (check == Check.PADDLE_CANDIDATE) {
            paddleCandidates++;
            selectorRows.append('D').append(target);
        }
        selectorRows.append('\n');
        checks++;
    }

    private Check classify(long now, boolean park, float hscanRange) {
        if (gearAt < 0) return Check.NO_RECEIPT;
        if (now < gearAt) return Check.FUTURE_RECEIPT;
        if (now - gearAt >= ConfirmedDctSelector.DISPLAY_AGE_MS) return Check.STALE_RECEIPT;
        if (!matched) return Check.UNVALIDATED_LAYOUT;
        if (length != 41) return Check.UNSUPPORTED_SHAPE;
        if (selector == 0) return Check.ZERO_CODE;
        if (selector >= 5 && selector <= 7) return park ? Check.PARK_CONFLICT : Check.RANGE_CODE;
        if (selector != DctSelectorPreview.PADDLE_CODE && selector != ConfirmedDctSelector.M_MODE_CANDIDATE) return Check.UNKNOWN_CODE;
        if (park) return Check.PARK_CONFLICT;
        if (hscanRange == 1 || hscanRange == 2) return Check.RANGE_CONFLICT;
        if (!confirmed(type, confirmation)) return Check.GEAR_TYPE_UNCONFIRMED;
        if (target != alternate) return Check.TARGET_CONFLICT;
        if (target < 1 || target > 8) return Check.TARGET_OUT_OF_RANGE;
        if (selector == ConfirmedDctSelector.M_MODE_CANDIDATE) return Check.M_TARGET;
        return paddleContext ? Check.PADDLE_CANDIDATE : Check.PADDLE_CONTEXT_UNCONFIRMED;
    }

    private void number(long value) {
        selectorRows.append(',');
        if (value >= 0) selectorRows.append(value);
    }

    String counts() {
        return "selector_check_rows=" + checks + "\npaddle_candidate_rows=" + paddleCandidates
                + "\nthermal_unseen_with_rpm=" + thermalUnseenWithRpm
                + "\nthermal_silent_10s_with_rpm_and_gear=" + thermalSilentWithRpmGear
                + "\nthermal_invalid_recent_with_rpm=" + thermalInvalidWithRpm + "\n";
    }

    static boolean present(String report) {
        return report.contains("\n" + SELECTOR) && report.contains("\n" + THERMAL)
                && report.contains("\n" + CaptureCandidates.HEADER);
    }

    static boolean anyTable(String report) {
        return report.contains("\n" + SELECTOR) || report.contains("\n" + THERMAL)
                || report.contains("\n" + CaptureCandidates.HEADER);
    }

    void appendTo(StringBuilder out, CaptureCandidates candidates) {
        out.append("# Selector reasons describe logger evidence, not vehicle range. Only matched, fresh 41-byte packets expose selected fields.\n")
                .append("# Paddle candidates require Drive context. Only display_label records a visible readout; targets are not engagement or Park evidence.\n")
                .append(SELECTOR).append(selectorRows)
                .append("# Adjacent valid thermal pairs only; unusable pairs and reconnects break the comparison. Overlap counts are poll ticks, not seconds.\n")
                .append(THERMAL);
        delta(out, "valid_pair_baseline", pairBaselines);
        delta(out, "unchanged", samePair);
        delta(out, "oil_only", onlyOil);
        delta(out, "coolant_only", onlyCoolant);
        delta(out, "both", bothChanged);
        CaptureCandidates.appendTo(out, candidates);
    }

    private static void delta(StringBuilder out, String name, int count) {
        out.append("thermal_delta,").append(name).append(',').append(count).append('\n');
    }
}
