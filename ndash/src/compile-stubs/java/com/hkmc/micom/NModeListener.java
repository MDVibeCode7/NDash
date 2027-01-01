package com.hkmc.micom;

// Compile-only declarations. The head unit supplies the listener at runtime.
public class NModeListener {
    public void onPowerTorqueTurboBoostReceived(byte[] packet) {}
    public void onGForceDataReceived(byte[] packet) {}
    public void onOilCoolantTemperature(byte[] packet) {}
    public void onNAddInfoReceived(byte[] packet) {}
    public void onSpeedTempUnitTempReceived(byte[] packet) {}
    public void onNModeZeroSpeedChanged(byte[] packet) {}
    public void onNewMyDriveModeReceived(byte[] packet) {}
    public void onIndividualDriveModeChanged(DriveMode mode) {}
}
