// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
import java.util.Locale;

final class DashTime {
    static String elapsed(long millis) {
        long secs = Math.max(0, millis) / 1000;
        return String.format(Locale.CANADA, "%02d:%02d", secs / 60, secs % 60);
    }

    static String scrub(long millis) { return elapsed(millis) + "." + (Math.max(0, millis) % 1000 / 100); }
    static String precise(long millis) {
        return millis < 0 ? "—" : String.format(Locale.CANADA, "%02d:%02d.%03d", millis / 60000, millis / 1000 % 60, millis % 1000);
    }
    static String seconds(long millis) {
        if (millis < 0) return "—";
        long tenths = (millis + 50) / 100;
        return tenths / 10 + "." + tenths % 10 + " s";
    }
    private DashTime() {}
}
