// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import one.ndash.ObdProtocol.Pid;

/** One worker publication. A new response never renews any other PID's timestamp. */
final class ObdSample {
    static final Pid[] PIDS = Pid.values();
    static final ObdSample OFF = new ObdSample("OBD disconnected");
    final String status;
    private final long[] at;
    private final float[] values;
    private final int supported, attempted;
    private final long lastGood;

    ObdSample(String status) {
        this.status = status;
        at = null; values = null; supported = attempted = 0; lastGood = -1;
    }

    ObdSample(ObdProtocol protocol, int attempted, long lastGood) {
        this.status = "Checking reported readings…";
        this.attempted = attempted;
        this.lastGood = lastGood;
        at = new long[PIDS.length]; values = new float[PIDS.length];
        int mask = 0;
        for (Pid pid : PIDS) {
            int i = pid.ordinal();
            if (protocol.supported(pid)) mask |= 1 << i;
            at[i] = protocol.sampledAt(pid); values[i] = protocol.value(pid);
        }
        supported = mask;
    }

    boolean discovered() { return at != null; }
    boolean supports(Pid p) { return (supported & (1 << p.ordinal())) != 0; }
    boolean checked(Pid p) { return (attempted & (1 << p.ordinal())) != 0; }
    int supportedCount() { return Integer.bitCount(supported); }
    int liveCount(long now) {
        int count = 0;
        for (Pid pid : PIDS) if (!Float.isNaN(value(pid, now))) count++;
        return count;
    }

    private static long lease(Pid p) {
        switch (p) {
            case SPEED: case RPM: case MAP: return 1500;
            default: return 9500;
        }
    }

    float value(Pid p, long now) {
        if (!supports(p) || !checked(p) || lastGood < 0 || now < lastGood || now - lastGood >= 2500) return Float.NaN;
        int i = p.ordinal();
        return at[i] >= 0 && at[i] <= now && now - at[i] < lease(p) ? values[i] : Float.NaN;
    }

    // Confined to the UI reader. Reuse one normalized frame even when OEM callbacks arrive much faster.
    private ObdGauges cached;
    private long from, until;
    ObdGauges gauges(long now) {
        if (!discovered()) return ObdGauges.EMPTY;
        if (cached != null && from <= now && now < until) return cached;
        if (liveCount(now) == 0) return ObdGauges.EMPTY;
        from = now;
        until = lastGood + 2500;
        for (Pid p : PIDS) if (!Float.isNaN(value(p, now))) until = Math.min(until, at[p.ordinal()] + lease(p));
        return cached = new ObdGauges(value(Pid.SPEED, now), value(Pid.RPM, now), value(Pid.OIL, now),
                value(Pid.COOLANT, now), value(Pid.MAP, now), value(Pid.BARO, now),
                at[Pid.OIL.ordinal()], at[Pid.COOLANT.ordinal()]);
    }
}
