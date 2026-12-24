package com.hkmc.bcm;

import android.os.IBinder;

/** Test-only shape of the registered factory interface. */
public interface IBCMService {
    int getBatSoc_M();
    int getSocStatus();
    int getBatSocSegment();
    int getSocStatus(int unused);
    abstract class Stub {
        public static int bindings;
        public static IBCMService asInterface(IBinder binder) {
            ++bindings;
            return binder instanceof IBCMService ? (IBCMService) binder : null;
        }
    }
}
