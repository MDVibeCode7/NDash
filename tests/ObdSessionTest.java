// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import one.ndash.ObdProtocol.Pid;
import one.ndash.PerformanceTelemetry.Metric;

/** Test-only virtual ELM. Real loopback TCP, synthetic CAN responses, never connects to a car. */
public final class ObdSessionTest {
    static void check(boolean condition, String why) { if (!condition) throw new AssertionError(why); }
    static long now() { return System.nanoTime() / 1000000; }
    interface Condition { boolean met(); }
    static void await(Condition condition, String why) throws Exception {
        long end = now() + 9000;
        while (!condition.met() && now() < end) Thread.sleep(10);
        check(condition.met(), why);
    }

    static final class VirtualCar implements AutoCloseable {
        final ServerSocket server;
        final Thread thread;
        final AtomicInteger connections = new AtomicInteger();
        final List<String> requests = Collections.synchronizedList(new ArrayList<String>());
        volatile boolean quit, missingSpeed, hold;
        volatile Socket client;
        volatile Throwable error;
        VirtualCar() throws IOException {
            server = new ServerSocket(0, 2, InetAddress.getLoopbackAddress());
            thread = new Thread(this::serve, "Simulated adapter"); thread.setDaemon(true); thread.start();
        }
        ObdLink link(ObdTarget target) throws IOException {
            return new ObdLink(ObdLink.tcp(server.getInetAddress(), server.getLocalPort()));
        }
        void serve() {
            while (!quit) {
                try (Socket socket = server.accept()) {
                    socket.setTcpNoDelay(true);
                    client = socket; connections.incrementAndGet();
                    BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), "US-ASCII"));
                    OutputStream out = socket.getOutputStream();
                    String command;
                    while ((command = in.readLine()) != null) {
                        command = command.replace(" ", ""); requests.add(command);
                        if (hold) continue;
                        String result = answer(command);
                        out.write((result + "\r").getBytes("US-ASCII")); out.flush();
                        out.write('>'); out.flush();
                    }
                } catch (SocketException closed) { /* client cancellation or test cleanup */ }
                catch (Throwable failed) { error = failed; return; }
            }
        }
        String answer(String q) {
            if (q.equals("ATZ") || q.equals("ATI") || q.equals("ATWS")) return "ELM327 v1.5";
            if (q.equals("ATDPN")) return "A6";
            if (q.startsWith("AT")) return "OK";
            switch (q) {
                case "0100": return "7E9 06 41 00 00 08 00 00\r7E8 06 41 00 0C 38 00 01";
                case "0120": return "7E8 06 41 20 00 00 20 01";
                case "0140": return "7E8 06 41 40 40 00 00 10";
                case "0105": return "7E8 03 41 05 7D";
                case "0106": return "NO DATA";
                case "010B": return "7E8 03 41 0B 96";
                case "010C": return "7E8 04 41 0C 2E E0";
                case "010D": return missingSpeed ? "NO DATA" : "7E9 03 41 0D 63\r7E8 03 41 0D 36";
                case "0133": return "7E8 03 41 33 64";
                case "0142": return "7E8 04 41 42 36 B0";
                case "015C": return "7E8 03 41 5C 75";
                default: throw new AssertionError("unexpected vehicle request " + q);
            }
        }
        @Override public void close() throws Exception {
            quit = true; server.close(); if (client != null) client.close(); thread.join(2000);
            check(!thread.isAlive() && error == null, "virtual server: " + error);
        }
    }

    public static void main(String[] args) throws Exception {
        ObdTarget profile = ObdTarget.wifi("192.168.0.10", 35000);
        check(profile != null && ObdTarget.wifi("127.0.0.1",35000) == null, "production address policy");
        Map<String,Object> invalid = new HashMap<>();
        invalid.put("wifi", profile.address); invalid.put("port", profile.port);
        check(ObdTarget.restore(invalid) != null, "Wi-Fi restoration");
        invalid.put("classic","AA:BB:CC:DD:EE:FF");
        check(ObdTarget.restore(invalid) == null, "ambiguous target not allowed");
        try (VirtualCar car = new VirtualCar()) {
            ObdSession s = new ObdSession(car::link, ObdSessionTest::now);
            try {
                check(s.latest() == ObdSample.OFF && car.connections.get() == 0, "no contact by default");
                s.start(profile, true);
                await(() -> s.latest().checked(Pid.STFT1) && s.latest().liveCount(now()) == 7, "support is not a reading: " + s.latest().status);
                ObdSample first = s.latest(); long at = now();
                check(first.supportedCount() == 8 && Float.isNaN(first.value(Pid.STFT1,at)) && !first.supports(Pid.RAIL), "supported vs returned");
                check(first.value(Pid.RPM,at) == 3000 && first.value(Pid.SPEED,at) == 54, "single ECU engine data");
                check(first.value(Pid.OIL,at) == 77 && first.value(Pid.COOLANT,at) == 85 && first.value(Pid.VOLTS,at) == 14, "slow fields");
                check(first.gauges(at).frame.get(Metric.BOOST)>7 && first.gauges(at).frame.get(Metric.BOOST)<8,"estimated boost");
                check(Float.isNaN(first.gauges(at+1500).frame.get(Metric.SPEED)),"fast reading expires even if oil remains");
                check(first.gauges(at+2500)==ObdGauges.EMPTY && first.gauges(0)==ObdGauges.EMPTY, "expired and future samples");
                car.missingSpeed=true;
                await(() -> Float.isNaN(s.latest().value(Pid.SPEED,now())) && s.latest().value(Pid.RPM,now()) == 3000, "individual field gap");
                car.client.close();
                await(() -> !s.latest().discovered(), "lost socket clears all");
                check(s.latest().gauges(now()) == ObdGauges.EMPTY && car.connections.get()==1,"no silent test retry");
                car.hold=true; s.start(profile,true); await(() -> car.connections.get()==2,"second test");
                s.stop(); car.hold=false; car.missingSpeed=false; s.start(profile,false);
                await(() -> s.latest().value(Pid.SPEED,now())==54,"cancel stuck test and start live");
                car.client.close(); await(() -> !s.latest().discovered(),"loss during live");
                await(() -> car.connections.get()==4 && s.latest().value(Pid.RPM,now())==3000,"live reconnect and rediscover");
                s.stop(); Thread.sleep(130);
                check(s.latest()==ObdSample.OFF && car.error==null,"stop and ignore old generation");
                check(car.requests.contains("0100") && car.requests.contains("0140"),"advertised ranges only");
            } finally { s.close(); }
        }
        System.out.println("PASS simulated ECU over loopback TCP: discovery, readings, leases, gaps, re-test, reconnect and stop");
        java.util.concurrent.CountDownLatch looking = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch accepted = new java.util.concurrent.CountDownLatch(1);
        ObdSession blocked = new ObdSession(t -> { accepted.countDown(); throw new IOException(); }, ObdSessionTest::now);
        try {
            blocked.lookup(() -> {
                looking.countDown();
                try { release.await(6, java.util.concurrent.TimeUnit.SECONDS); }
                catch (InterruptedException ended) { Thread.currentThread().interrupt(); }
            });
            check(looking.await(2, java.util.concurrent.TimeUnit.SECONDS),"Classic list started");
            blocked.start(profile, true);
            check(accepted.await(2, java.util.concurrent.TimeUnit.SECONDS),"stalled paired list blocked Wi-Fi");
        } finally { release.countDown(); blocked.close(); }
    }
}
