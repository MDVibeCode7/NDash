package android.os;
public class Binder implements IBinder {
    private String descriptor;
    public void attachInterface(IInterface owner, String name) { descriptor = name; }
    public String getInterfaceDescriptor() { return descriptor; }
    protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException { return false; }
    public void deliver(int code, Parcel data) throws RemoteException {
        if (!onTransact(code, data, new Parcel(), 0)) throw new AssertionError("callback not handled");
    }
}
