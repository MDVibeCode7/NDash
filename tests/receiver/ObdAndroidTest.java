// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import java.io.IOException;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Ordinary app calls against host-only stand-ins. Never opens a real Bluetooth socket. */
public final class ObdAndroidTest {
    interface Attempt { void run() throws IOException; }
    static void require(boolean ok, String why) { if (!ok) throw new AssertionError(why); }
    static void refused(Attempt action) {
        try { action.run(); throw new AssertionError("expected refusal"); }
        catch (IOException expected) { }
    }
    static void connect(String address) throws IOException {
        try (ObdLink link = ObdAndroid.bluetooth(address)) { link.open(); }
    }
    static void awaitClose(BluetoothDevice device) throws InterruptedException {
        for (int i = 0; !device.socket.closed && i < 100; i++) Thread.sleep(10);
        require(device.socket.closed, "discard an abandoned socket");
    }
    public static void main(String[] args) throws Exception {
        refused(ObdAndroid::paired);
        BluetoothAdapter adapter = BluetoothAdapter.instance = new BluetoothAdapter();
        adapter.enabled = false; refused(ObdAndroid::paired);
        adapter.enabled = true; adapter.denied = true; refused(ObdAndroid::paired); adapter.denied = false;
        BluetoothDevice classic = new BluetoothDevice("10:00:00:00:00:01", 1);
        BluetoothDevice dual = new BluetoothDevice("10:00:00:00:00:02", 3);
        BluetoothDevice le = new BluetoothDevice("10:00:00:00:00:03", 2);
        BluetoothDevice notPaired = new BluetoothDevice("10:00:00:00:00:04", 1); notPaired.bond = 10;
        adapter.devices.addAll(Arrays.asList(le, dual, classic, notPaired));
        require(Arrays.equals(ObdAndroid.paired(), new String[]{classic.getAddress(), dual.getAddress()}),"bonded Classic only");
        refused(() -> connect(le.getAddress())); refused(() -> connect(notPaired.getAddress()));
        require(le.uuid == null && notPaired.uuid == null,"no unpaired or BLE RFCOMM attempts");
        try (ObdLink link = ObdAndroid.bluetooth(classic.getAddress())) {
            link.open();
            require(classic.socket.connected && "00001101-0000-1000-8000-00805f9b34fb".equals(classic.uuid.toString()),"secure serial profile");
            require("OK\r".equals(link.exchange("ATD",500)) && "ATD\r".equals(classic.socket.sent.toString("US-ASCII")),"streams");
        }
        awaitClose(classic);
        dual.creating = () -> dual.bond = 10;
        refused(() -> connect(dual.getAddress())); awaitClose(dual);
        require(!dual.socket.connected,"recheck bond at connect");
        System.out.println("PASS: simulated Classic, dual-mode, denial, unpaired, BLE, SPP and lost bond");
        BluetoothDevice slow = new BluetoothDevice("10:00:00:00:00:05",1); adapter.devices.add(slow);
        CountDownLatch started = new CountDownLatch(1), release = new CountDownLatch(1), wifi = new CountDownLatch(1);
        slow.creating = () -> {
            started.countDown();
            try { release.await(6,TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        };
        ObdSession session = new ObdSession(target -> {
            if (target.classic) return ObdAndroid.bluetooth(target.address);
            wifi.countDown(); throw new IOException("fixture stopped before any network access");
        }, () -> System.nanoTime()/1000000L);
        try {
            session.start(ObdTarget.classic(slow.getAddress()), true);
            require(started.await(2,TimeUnit.SECONDS),"slow socket started");
            session.start(ObdTarget.wifi("192.168.0.10",35000),true);
            require(wifi.await(2,TimeUnit.SECONDS),"retired Classic socket construction blocked Wi-Fi");
        } finally { release.countDown(); session.close(); }
        awaitClose(slow); require(!slow.socket.connected,"cancelled creation must never connect");
        System.out.println("PASS: stalled Bluetooth service cannot hold a replacement Wi-Fi session");
    }
}
