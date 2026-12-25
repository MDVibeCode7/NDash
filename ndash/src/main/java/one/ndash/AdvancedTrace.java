// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
/** Only called under the consenting AdvancedLog's lock. No packet references or vehicle calls. */
final class AdvancedTrace {
    static final String SHIFT = "# shift,elapsed_ms,selector_raw,target_raw,alternate_raw,type_raw,confirm_raw\n";
    private static final String POWER = "# engine,elapsed_ms,rpm,boost_est_psi_x1000,power_page,power_b3_raw,output_b0_raw,reference_code_raw\n";
    private static final String TEMP = "# thermal,elapsed_ms,oil_c_x100,coolant_c_x100\n";
    private final StringBuilder engines = new StringBuilder(), temps = new StringBuilder();
    private int engineRows, thermalRows;
    private final Intervals oil = new Intervals(), coolant = new Intervals();

    static boolean tablesPresent(String s) {
        return s.contains("\n" + SHIFT) && s.contains("\n" + POWER) && s.contains("\n" + TEMP);
    }

    private static final class Intervals {
        private long last = -1, longest = -1;
        void update(long elapsed, float value) {
            if (Float.isNaN(value) || Float.isInfinite(value)) return;
            if (last >= 0) longest = Math.max(longest, elapsed - last);
            last = elapsed;
        }
        String maximum() { return longest < 0 ? "" : Long.toString(longest); }
    }

    private static void scaled(StringBuilder out, float value, int scale) {
        out.append(',');
        if (!Float.isNaN(value) && !Float.isInfinite(value)) out.append(Math.round(value * scale));
    }

    void thermal(long elapsed, float oilC, float coolantC) {
        oil.update(elapsed, oilC);
        coolant.update(elapsed, coolantC);
        if (!room()) return;
        int old = temps.length();
        temps.append("thermal,").append(elapsed);
        scaled(temps, oilC, 100);
        scaled(temps, coolantC, 100);
        temps.append('\n');
        used += temps.length() - old;
        thermalRows++;
    }

    void engine(long elapsed, float rpm, float boost, int page, int fourth, byte[] eligible) {
        if (!room()) return;
        int old = engines.length();
        engines.append("engine,").append(elapsed);
        scaled(engines, rpm, 1);
        scaled(engines, boost, 1000);
        if (eligible == null) engines.append(",,,,");
        else {
            engines.append(',').append(page).append(',').append(fourth).append(',').append(eligible[0] & 255).append(',');
            if (page == 3) engines.append(((eligible[6] & 15) << 2) | ((eligible[7] & 255) >>> 6));
        }
        engines.append('\n');
        used += engines.length() - old;
        engineRows++;
    }

    int length() { return used; }

    // Reserve space for the original 2,400 polls, all 12,000 mode events and metadata.
    static final int CAP = 512 * 1024;
    private final StringBuilder shifts = new StringBuilder();
    private int used, omitted, shiftRows, code12;
    private long first12 = -1;
    private boolean sawShape;

    private boolean room() {
        // A detail line has fewer than 128 ASCII characters, including separators.
        if (used <= CAP - 128) return true;
        omitted++;
        return false;
    }

    void shift(long elapsed, int selector, int target, int alternate, int type, int confirm) {
        sawShape = true;
        if (selector == 12) {
            if (code12 == 0) first12 = elapsed;
            code12++;
        }
        if (!room()) return;
        int old = shifts.length();
        shifts.append("shift,").append(elapsed).append(',').append(selector).append(',').append(target)
                .append(',').append(alternate).append(',').append(type).append(',').append(confirm).append('\n');
        used += shifts.length() - old;
        shiftRows++;
    }

    String counts() {
        return "engine_rows=" + engineRows + "\nthermal_rows=" + thermalRows
                + "\noil_max_interval_ms=" + oil.maximum() + "\ncoolant_max_interval_ms=" + coolant.maximum()
                + "\nshift_rows=" + shiftRows + "\nselector12_callbacks=" + (sawShape ? Integer.toString(code12) : "")
                + "\nselector12_first_ms=" + (first12 < 0 ? "" : Long.toString(first12))
                + "\ndetail_rows_omitted=" + omitted + "\n";
    }

    void appendTo(StringBuilder out) {
        out.append("# Details: elapsed since consent in ms. Raw selector 12 is unconfirmed. Targets do not prove engagement.\n")
                .append("# Intervals between valid receipts exclude startup and the quiet tail. Blank = fewer than two readings.\n")
                .append(SHIFT).append(shifts).append(POWER).append(engines).append(TEMP).append(temps);
    }
}
