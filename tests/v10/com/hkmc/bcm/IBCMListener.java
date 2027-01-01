package com.hkmc.bcm;
import android.os.IBinder;
import android.os.IInterface;

/** Deliberately synthetic, nonsequential callback IDs. No service transaction table. */
public interface IBCMListener extends IInterface {
    void onGearStatusInfoChanged(int a, int b);
    void onDriveModeChanged(int mode);
    void onSpeedChanged(int speed);
    void onContactsChanged(int unrelated);
    class Stub implements IBCMListener {
        public static final int TRANSACTION_onGearStatusInfoChanged = 517, TRANSACTION_onDriveModeChanged = 336,
                TRANSACTION_onSpeedChanged = 842, TRANSACTION_onContactsChanged = 928;
        private final IBinder binder;
        Stub(IBinder binder) { this.binder = binder; }
        public static IBCMListener asInterface(IBinder binder) { return new Stub(binder); }
        public IBinder asBinder() { return binder; }
        public void onGearStatusInfoChanged(int a, int b) { throw new AssertionError(); }
        public void onDriveModeChanged(int mode) { throw new AssertionError(); }
        public void onSpeedChanged(int speed) { throw new AssertionError(); }
        public void onContactsChanged(int unrelated) { throw new AssertionError(); }
    }
}
