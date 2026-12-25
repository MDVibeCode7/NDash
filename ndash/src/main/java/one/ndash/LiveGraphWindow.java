// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;
/** Foreground snapshot presets, independent of dashboard sparklines and saved drives. */
enum LiveGraphWindow {
    SECONDS_20(20, "20 seconds"), SECONDS_30(30, "30 seconds"), MINUTE_1(60, "1 minute"),
    MINUTES_2(120, "2 minutes"), MINUTES_5(300, "5 minutes"), MINUTES_10(600, "10 minutes"),
    MINUTES_15(900, "15 minutes"), MINUTES_30(1800, "30 minutes");

    static final LiveGraphWindow DEFAULT = SECONDS_20;
    final int millis;
    final String label;

    LiveGraphWindow(int seconds, String label) {
        this.millis = seconds * 1000;
        this.label = label;
    }

    static LiveGraphWindow restore(String id) {
        for (LiveGraphWindow choice : values()) if (choice.name().equals(id)) return choice;
        return DEFAULT;
    }

    static PerformanceHistory newHistory() {
        return new PerformanceHistory(MINUTES_30.millis, PerformanceHistory.SAMPLE_INTERVAL_MS);
    }

    long startAt(long end) { return Math.max(0, end - millis); }
}