package android.os;

/** Host stand-ins for the passive subscription test only. */
public interface IBinder {
    int FIRST_CALL_TRANSACTION = 1, LAST_CALL_TRANSACTION = 0xffffff;
    String getInterfaceDescriptor() throws RemoteException;
}
