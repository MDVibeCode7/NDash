package com.hkmc.bcm;
import android.os.IBinder;
import android.os.IInterface;

public interface IBCMService extends IInterface {
    void registerBCMListener(IBCMListener listener, IBinder token);
    void unregisterBCMListener(IBCMListener listener, IBinder token);
    abstract class Stub {
        public static IBCMService asInterface(IBinder binder) { return (IBCMService)binder; }
    }
}
