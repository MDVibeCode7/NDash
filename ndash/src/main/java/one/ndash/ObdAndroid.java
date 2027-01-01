// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/** Worker-only, authenticated Classic SPP. Pairing and discovery belong to the OS. */
final class ObdAndroid {
    private static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805f9b34fb");

    private ObdAndroid() { }

    static String[] paired() throws IOException {
        Set<String> addresses = bonded().keySet();
        return addresses.toArray(new String[addresses.size()]);
    }

    private static Map<String, BluetoothDevice> bonded() throws IOException {
        try {
            BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
            Set<BluetoothDevice> devices = adapter != null && adapter.isEnabled() ? adapter.getBondedDevices() : null;
            if (devices == null) throw new IOException("Bluetooth unavailable");
            Map<String, BluetoothDevice> result = new TreeMap<>();
            for (BluetoothDevice device : devices) {
                String address = device == null ? null : device.getAddress();
                if (!ObdLink.validAddress(address)) continue;
                int type = device.getType();
                if ((type == BluetoothDevice.DEVICE_TYPE_CLASSIC || type == BluetoothDevice.DEVICE_TYPE_DUAL)
                        && device.getBondState() == BluetoothDevice.BOND_BONDED) result.put(address, device);
            }
            return result;
        } catch (RuntimeException | LinkageError unavailable) {
            throw new IOException("Bluetooth unavailable");
        }
    }

    static ObdLink bluetooth(String mac) throws IOException {
        BluetoothDevice device = ObdLink.validAddress(mac) ? bonded().get(mac) : null;
        if (device == null) throw new IOException("Paired Classic adapter required");
        try {
            BluetoothSocket socket = device.createRfcommSocketToServiceRecord(SPP);
            if (socket == null) throw new IOException("Missing socket");
            return new ObdLink(new ObdLink.Connector() {
                public void connect() throws IOException {
                    // A bond may have disappeared between selection and open. Never try
                    // RFCOMM on an unpaired device: Android could prompt for pairing.
                    if (!bonded().containsKey(mac) || device.getBondState() != BluetoothDevice.BOND_BONDED) {
                        throw new IOException("Bond lost");
                    }
                    socket.connect();
                }
                public InputStream input() throws IOException { return socket.getInputStream(); }
                public OutputStream output() throws IOException { return socket.getOutputStream(); }
                public void close() throws IOException { socket.close(); }
            });
        } catch (IOException | RuntimeException | LinkageError unavailable) {
            throw new IOException("Bluetooth serial unavailable");
        }
    }
}
