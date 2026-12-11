package com.hkmc.micom;

import android.content.Context;

// Compile-only declarations. The head unit supplies the manager at runtime.
public class NModeManager {
    public NModeManager(Context context) {}
    public void registerNModeListener(NModeListener listener) {}
    public void unregisterNModeListener(NModeListener listener) {}
}
