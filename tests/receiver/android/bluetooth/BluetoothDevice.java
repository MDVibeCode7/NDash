// Test methods intentionally exclude pairing, discovery and insecure sockets.
package android.bluetooth;

import java.util.UUID;

public final class BluetoothDevice {
    public static final int BOND_BONDED = 12, DEVICE_TYPE_CLASSIC = 1, DEVICE_TYPE_DUAL = 3;
    private final String address;
    private final int type;
    public int bond = BOND_BONDED;
    public final BluetoothSocket socket = new BluetoothSocket();
    public UUID uuid;
    public Runnable creating;
    public BluetoothDevice(String address, int type) { this.address = address; this.type = type; }
    public String getAddress() { return address; }
    public int getType() { return type; }
    public int getBondState() { return bond; }
    public BluetoothSocket createRfcommSocketToServiceRecord(UUID id) {
        uuid = id;
        if (creating != null) creating.run();
        return socket;
    }
}
