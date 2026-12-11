package com.hkmc.micom;

// Compile-only declarations. The head unit supplies the listener at runtime.
public class NModeListener {
    public void onPowerTorqueTurboBoostReceived(byte[] packet) {}
    public void onGForceDataReceived(byte[] packet) {}
    public void onOilCoolantTemperature(byte[] packet) {}
}
