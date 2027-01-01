// Synthetic host framework only. No real Bluetooth access.
package android.bluetooth;

import java.util.HashSet;
import java.util.Set;

public final class BluetoothAdapter {
    public static BluetoothAdapter instance;
    public boolean denied, enabled = true;
    public final Set<BluetoothDevice> devices = new HashSet<>();
    public static BluetoothAdapter getDefaultAdapter() { return instance; }
    public boolean isEnabled() { return enabled; }
    public Set<BluetoothDevice> getBondedDevices() {
        if (denied) throw new SecurityException("denied");
        return devices;
    }
}
