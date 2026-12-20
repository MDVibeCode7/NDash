package com.hkmc.micom;

// Compile-only fields of the optional factory receive event; no OEM implementation.
public class DriveMode { public byte mCurrentDrviceMode;
    public byte mIsValid;
    public volatile byte[] mDeviceOnStatus;
}