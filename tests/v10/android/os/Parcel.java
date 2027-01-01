package android.os;
public final class Parcel {
    private final int[] fields;
    public int reads;
    public Parcel(int... fields) { this.fields = fields; }
    public void enforceInterface(String name) {
        if (!"com.hkmc.bcm.IBCMListener".equals(name)) throw new SecurityException();
    }
    public int dataAvail() { return (fields.length - reads) * 4; }
    public int readInt() { return fields[reads++]; }
    public void writeNoException() { }
}
