package com.hkmc.micom;
import android.content.Context;

/** Host only. Reject overlapping subscriptions; allow controlled vendor failures. */
public class NModeManager {
    public static NModeListener current;
    public static int calls, failures;
    public static boolean denied, failDetach;
    public NModeManager(Context c) {}
    public void registerNModeListener(NModeListener next) {
        calls++;
        if (current != null) throw new AssertionError("two listeners");
        if (denied) throw new SecurityException();
        if (failures > 0) { failures--; throw new IllegalStateException(); }
        current = next;
    }
    public void unregisterNModeListener(NModeListener old) {
        if (failDetach) throw new IllegalStateException();
        if (old == current) current = null;
    }
}
