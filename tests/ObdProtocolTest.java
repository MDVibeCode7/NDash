// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import one.ndash.ObdProtocol.Pid;

final class ObdProtocolTest {
    private static final class Elm implements ObdProtocol.Port, ObdProtocol.Clock {
        final ObdProtocol obd = new ObdProtocol(this, this);
        final List<String> sent = new ArrayList<>();
        final Map<String, String> replies = new HashMap<>();
        String timeoutOn;
        long time;

        Elm(String first) {
            for (String command : Arrays.asList("ATD", "ATE0", "ATL0", "ATH1", "ATS1", "ATM0", "ATTP0")) {
                replies.put(command, command + "\r\nOK\r\n");
            }
            replies.put("0100", first);
        }

        @Override public long now() { return time; }

        @Override public String exchange(String command, int timeoutMs) throws IOException {
            require(timeoutMs > 0, "no timeout for " + command);
            require(replies.containsKey(command), "unexpected command: " + command);
            sent.add(command);
            time += 100;
            if (command.equals(timeoutOn)) throw new InterruptedIOException("timeout");
            return replies.get(command);
        }
    }

    public static void main(String[] args) throws IOException {
        speedOnly();
        continuationBits();
        metricScaling();
        oneResponder();
        extendedCan();
        framePadding();
        badSamplesAreGaps();
        unsupportedLinks();
        negativeResponder();
        pollFairness();
        timeoutAndRediscovery();
        System.out.println("NDash read-only OBD protocol checks passed.");
    }

    private static void speedOnly() throws IOException {
        Elm e = new Elm("0100\rSEARCHING...\r\n7E8 06 41 00 00 08 00 00\r");
        e.replies.put("010D", "7E8 03 41 0D 3C\r");
        e.obd.discover();
        require(e.obd.supported(Pid.SPEED), "0100 bit 13 did not enable speed");
        require(!e.obd.supported(Pid.RPM), "unadvertised RPM");
        require(e.sent.equals(Arrays.asList("ATD", "ATE0", "ATL0", "ATH1", "ATS1", "ATM0", "ATTP0", "0100")),
                "temporary adapter setup, no unadvertised page: " + e.sent);
        missing(e, Pid.SPEED);
        long before = e.time;
        require(e.obd.poll() == Pid.SPEED, "poll did not return speed");
        require(e.obd.value(Pid.SPEED) == 60 && e.obd.sampledAt(Pid.SPEED) == before,
                "speed in km/h, timestamped before exchange");
    }

    private static Elm allSensors() throws IOException {
        Elm e = new Elm("7E8 06 41 00 1F BF 80 01");
        e.replies.put("0120", "7E8 06 41 20 20 02 20 01");
        e.replies.put("0140", "7E8 06 41 40 44 00 00 14");
        e.obd.discover();
        only(e, Pid.values());
        return e;
    }

    private static void only(Elm e, Pid... pids) {
        EnumSet<Pid> expected = EnumSet.noneOf(Pid.class);
        expected.addAll(Arrays.asList(pids));
        for (Pid pid : Pid.values()) {
            require(e.obd.supported(pid) == expected.contains(pid), "wrong support for " + pid);
            missing(e, pid);
        }
    }

    private static void continuationBits() throws IOException {
        Elm e = new Elm("7E8 06 41 00 00 00 00 01");
        e.replies.put("0120", "7E8 06 41 20 20 00 20 00");
        e.obd.discover();
        only(e, Pid.RAIL, Pid.BARO);
        e.replies.put("0120", "7E8 06 41 20 00 00 00 01");
        e.replies.put("0140", "7E8 06 41 40 40 00 00 15");
        e.obd.discover();
        only(e, Pid.VOLTS, Pid.OIL, Pid.FUEL_RATE);
        require(e.sent.get(e.sent.size() - 1).equals("0140"), "stop at last relevant bitmap");
    }

    private static void metricScaling() throws IOException {
        Elm e = allSensors();
        // One fixture per Pid, in contract order. Check both wire codes and physical units.
        String[] data = {"0D 3C", "0C 1A F9", "05 83", "5C 96", "0B B7", "33 62", "0F 1F", "04 40",
                "11 CC", "06 86", "07 72", "08 80", "09 FF", "0E 6D", "42 35 A1", "23 AB CD",
                "10 07 5B", "2F 5E", "46 10", "5E 01 5F"};
        float[] metric = {60, 1726.25f, 91, 110, 183, 98, -9, 25.09804f, 80, 4.6875f, -10.9375f,
                0, 99.21875f, -9.5f, 13.729f, 439810, 18.83f, 36.86275f, -24, 17.55f};
        require(data.length == Pid.values().length && metric.length == data.length, "PID coverage");
        for (Pid pid : Pid.values()) {
            String body = data[pid.ordinal()];
            String hex = body.substring(0, 2);
            require(pid.code == Integer.parseInt(hex, 16), "wrong service 01 code for " + pid);
            e.replies.put("01" + hex, "7E8 " + (body.length() == 5 ? "03" : "04") + " 41 " + body);
        }
        EnumSet<Pid> seen = EnumSet.noneOf(Pid.class);
        for (int i = 0; i < 40 && seen.size() < data.length; i++) {
            long before = e.time;
            int count = e.sent.size();
            Pid pid = e.obd.poll();
            require(e.sent.size() == count + 1 && e.sent.get(count).equals("01" + data[pid.ordinal()].substring(0, 2)),
                    "poll needs one matching request: " + pid);
            require(e.obd.sampledAt(pid) == before, "timestamp for " + pid);
            require(Math.abs(e.obd.value(pid) - metric[pid.ordinal()]) < 0.0001f,
                    "wrong metric scaling for " + pid + ": " + e.obd.value(pid));
            seen.add(pid);
        }
        require(seen.size() == data.length, "missing polls: " + EnumSet.complementOf(seen));
    }

    private static void oneResponder() throws IOException {
        String engine = "7E8 06 41 00 00 10 00 01";
        String other = "7E9 06 41 00 1F BF 80 01";
        for (String first : Arrays.asList(engine + "\r" + other, other + "\r\n" + engine)) {
            Elm e = new Elm(first);
            e.replies.put("0120", "7E9 06 41 20 20 02 20 01\n7E8 06 41 20 00 00 00 00");
            e.obd.discover();
            only(e, Pid.RPM);
            e.replies.put("010C", "7E9 04 41 0C 40 00\r7E8 04 41 0C 1A F9");
            require(e.obd.poll() == Pid.RPM && e.obd.value(Pid.RPM) == 1726.25f, "engine only");
            e.replies.put("010C", "7E9 04 41 0C 40 00");
            require(e.obd.poll() == Pid.RPM, "still polling engine");
            missing(e, Pid.RPM);
        }
        // No conventional engine address: RPM support wins, then a stable address tie-break.
        Elm e = new Elm("7EF 06 41 00 00 10 00 00\r7E9 06 41 00 00 08 00 01\r7EB 06 41 00 00 10 00 00");
        e.obd.discover();
        only(e, Pid.RPM);
        e.replies.put("010C", "7EB 04 41 0C 1A F9\r7EF 04 41 0C 00 00");
        require(e.obd.poll() == Pid.RPM && e.obd.value(Pid.RPM) == 1726.25f, "stable fallback");
    }

    private static void extendedCan() throws IOException {
        Elm e = new Elm("18 DA F1 01 06 41 00 1F BF 80 01\r18 DA F1 10 06 41 00 00 08 00 01");
        e.replies.put("0120", "18DAF110 06 41 20 00 00 00 00\r18DAF101 06 41 20 20 02 20 01");
        e.obd.discover();
        only(e, Pid.SPEED);
        for (String frame : Arrays.asList("18 DA F1 10 03 41 0D 3C", "18daf110  03 41 0d 3c", "18DAF11003410D3C")) {
            e.replies.put("010D", "18DAF101 03 41 0D 00\n" + frame + "\r");
            require(e.obd.poll() == Pid.SPEED && e.obd.value(Pid.SPEED) == 60, "29-bit engine: " + frame);
        }
        e.replies.put("010D", "18 DA F1 01 03 41 0D 00\r");
        e.obd.poll();
        missing(e, Pid.SPEED);
        e.replies.put("0100", "7e806410000080000\r");
        e.replies.put("010D", "7E803410D3C");
        e.obd.discover();
        require(e.obd.poll() == Pid.SPEED && e.obd.value(Pid.SPEED) == 60, "compact 11-bit");
    }

    private static void framePadding() throws IOException {
        Elm e = new Elm("7E8 06 41 00 00 10 00 00 00\r");
        e.obd.discover();
        String frame = "7E8 04 41 0C 1A F9";
        for (String tail : Arrays.asList("", " 00 00 00", " AA AA AA", " 55 55 55", " FF FF FF", " CC CC CC")) {
            e.replies.put("010C", frame + tail + "\r" + frame + "\r\n");
            require(e.obd.poll() == Pid.RPM && e.obd.value(Pid.RPM) == 1726.25f, "padding or duplicate: " + tail);
        }
        for (String tail : Arrays.asList(" 00", " 00 00", " 00 00 00 00", " AA AA AB", " 12 12 12", " 00 00 FF")) {
            e.replies.put("010C", frame + tail);
            e.obd.poll();
            missing(e, Pid.RPM);
        }
        e.replies.put("010C", "7E8 03 41 0C 1A 00 00 00 00");
        e.obd.poll();
        missing(e, Pid.RPM); // padding is never a missing low byte
        e.replies.put("0100", "18 DA F1 10 06 41 00 00 08 00 00 AA");
        e.replies.put("010D", "18DAF11003410D3CAAAAAAAA");
        e.obd.discover();
        require(e.obd.poll() == Pid.SPEED && e.obd.value(Pid.SPEED) == 60, "padded extended CAN");
    }

    private static void badSamplesAreGaps() throws IOException {
        Elm e = new Elm("7E8 06 41 00 00 08 00 00");
        e.obd.discover();
        String frame = "7E8 03 41 0D 3C";
        for (String invalid : Arrays.asList("NO DATA", "", "?", "UNABLE TO CONNECT", "CAN ERROR", "STOPPED",
                "41 0D 3C", "7E8 41 0D 3C", "7E8 03 41 0D", "7E8 03 41 0D 3X", "7E8 03 41 0D +3",
                "7E8 03 41 0D 3 C", "7E8 03 41 0B 3C", "7E8 03 42 0D 3C", "7E8 03 7F 01 12",
                "7E8 04 41 0D 3C 00", "7E8 10 03 41 0D 3C", "7E8 03 41\r0D 3C", "7E9 03 41 0D 3C",
                "010C\r" + frame, "NO DATA\r" + frame, frame + "\rSTOPPED", frame + "\r7E8 03 7F 01 31",
                frame + "\r7E8 03 41 0D 3D", frame + "\r7E8 03 41 0D", frame + ">", "\0" + frame,
                frame + "\u001b", new String(new char[8192]).replace('\0', ' ') + frame)) {
            e.replies.put("010D", "010d\r" + frame);
            require(e.obd.poll() == Pid.SPEED && e.obd.value(Pid.SPEED) == 60, "seed before bad reply");
            e.replies.put("010D", invalid);
            require(e.obd.poll() == Pid.SPEED && e.obd.supported(Pid.SPEED), "poll/bitmap changed on error");
            require(Float.isNaN(e.obd.value(Pid.SPEED)), "accepted bad frame: " + invalid);
            missing(e, Pid.SPEED);
        }
        e.replies.put("010D", "7E8 03 41 0D 00 00 00 00 00");
        long start = e.now();
        e.obd.poll();
        e.time += 100000;
        require(e.obd.value(Pid.SPEED) == 0 && e.obd.sampledAt(Pid.SPEED) == start, "real zero; age belongs to caller");
    }

    private static void rejected(Elm e, String reason) throws IOException {
        try { e.obd.discover(); throw new AssertionError("accepted " + reason); }
        catch (IOException expected) { only(e); }
        int sent = e.sent.size();
        try { e.obd.poll(); throw new AssertionError("poll after failed discovery"); }
        catch (IOException expected) { require(e.sent.size() == sent, "sent poll without capabilities"); }
    }

    private static void unsupportedLinks() throws IOException {
        String good = "7E8 06 41 00 00 08 00 00";
        for (String ack : Arrays.asList("", "?", "ERROR", "ATH0\rOK", "OK\r?", "NOT OK", "OK\0")) {
            Elm e = new Elm(good);
            e.replies.put("ATH1", ack);
            rejected(e, "setup ACK " + ack);
            require(!e.sent.contains("0100"), "OBD before adapter ready");
        }
        for (String bad : Arrays.asList("NO DATA", "SEARCHING...\rUNABLE TO CONNECT", "41 00 00 08 00 00",
                "48 6B 10 41 00 00 08 00 00 40", "7E0 06 41 00 00 08 00 00", "7DF 06 41 00 00 08 00 00",
                "18DA10F1 06 41 00 00 08 00 00", "18DBF110 06 41 00 00 08 00 00", "7E8 06 41 00 00 00 00 00",
                "7E8 06 41 00 80 00 00 00", "7E8 06 41 20 00 08 00 00", "7E8 06 41 00 00 08 00",
                "7E8 05 41 00 00 08 00 00", good + " 12", good + "\r7E8 06 41 00 00 10 00 00",
                good + "\r18DAF110 06 41 00 00 08 00 00", "18DAF1F1 06 41 00 00 08 00 00",
                "18 DA F1 FF 06 41 00 00 08 00 00", "18DAF1FE 06 41 00 00 08 00 00")) {
            rejected(new Elm(bad), bad);
        }
        Elm empty = new Elm("7E8 06 41 00 00 00 00 01");
        empty.replies.put("0120", "7E9 06 41 20 20 02 20 01");
        rejected(empty, "second page from unbound ECU");
    }

    private static void negativeResponder() throws IOException {
        Elm e = new Elm("7E9 03 7F 01 11\r7E8 06 41 00 00 08 00 01");
        e.replies.put("0120", "7E8 03 7F 01 12\r7E9 06 41 20 20 02 20 01");
        e.obd.discover();
        only(e, Pid.SPEED);
        String valid = "7E8 03 41 0D 3C";
        e.replies.put("010D", valid + "\r7E9 03 7F 01 31 00 00 00 00");
        require(e.obd.poll() == Pid.SPEED && e.obd.value(Pid.SPEED) == 60, "another ECU's refusal");
        e.replies.put("010D", "7E8 03 7F 01 12\r" + valid);
        e.obd.poll();
        missing(e, Pid.SPEED);
        e.replies.put("010D", "7E8 03 7F 01 31\r7E9 03 41 0D 3C");
        e.obd.poll();
        missing(e, Pid.SPEED);
    }

    private static void fair(Elm e, int fastLimit, int slowLimit) throws IOException {
        EnumSet<Pid> fast = EnumSet.of(Pid.SPEED, Pid.RPM, Pid.MAP);
        Pid[] fields = Pid.values();
        int[] last = new int[fields.length];
        for (Pid pid : fields) {
            if (e.obd.supported(pid)) e.replies.put(String.format(Locale.US, "01%02X", pid.code), "NO DATA");
        }
        int start = e.sent.size();
        for (int i = 1; i <= 204; i++) {
            Pid polled = e.obd.poll();
            require(e.sent.size() == start + i, "hidden retry");
            last[polled.ordinal()] = i;
            for (Pid pid : fields) {
                int limit = fast.contains(pid) ? fastLimit : slowLimit;
                if (e.obd.supported(pid) && i - last[pid.ordinal()] >= limit) {
                    throw new AssertionError(pid + " absent for " + limit + " calls at poll " + i);
                }
            }
        }
    }

    private static void pollFairness() throws IOException {
        fair(allSensors(), 6, 34);
        Elm e = new Elm("7E8 06 41 00 08 38 00 00");
        e.obd.discover();
        fair(e, 4, 4); // Three fast sensors and only one other: do not over-poll that one.
        e.replies.put("0100", "7E8 06 41 00 18 12 00 00");
        e.obd.discover();
        fair(e, 2, 6); // One fast, three others.
        e.replies.put("0100", "7E8 06 41 00 08 02 00 00");
        e.obd.discover();
        fair(e, 0, 2); // No fast fields.
        e.replies.put("0100", "7E8 06 41 00 00 38 00 00");
        e.obd.discover();
        fair(e, 3, 0); // Only fast fields.
    }

    private static void timeoutAndRediscovery() throws IOException {
        Elm e = new Elm("7E8 06 41 00 00 18 00 00");
        only(e);
        e.replies.put("010C", "7E8 04 41 0C 1A F9");
        e.replies.put("010D", "7E8 03 41 0D 3C");
        e.obd.discover();
        Pid first = e.obd.poll();
        Pid second = e.obd.poll();
        long at = e.obd.sampledAt(second);
        require(first != second && e.obd.sampledAt(first) >= 0 && at >= 0, "both samples seeded");
        e.timeoutOn = first == Pid.SPEED ? "010D" : "010C";
        try { e.obd.poll(); throw new AssertionError("poll timeout swallowed"); }
        catch (InterruptedIOException expected) { missing(e, first); }
        require(e.obd.sampledAt(second) == at && !Float.isNaN(e.obd.value(second)), "unrelated PID changed");

        e.replies.put("0100", "7E8 06 41 00 00 18 00 01");
        e.replies.put("0120", "7E8 06 41 20 20 02 20 01");
        e.timeoutOn = "0120";
        try { e.obd.discover(); throw new AssertionError("discovery timeout swallowed"); }
        catch (InterruptedIOException expected) { only(e); }
        e.timeoutOn = null;
        e.replies.put("ATD", "\rOK\r");
        e.replies.put("0100", " SEARCHING...  \r\n 7EA 06 41 00 00 08 00 00 \r");
        e.replies.put("010D", "7EA 03 41 0D 00");
        e.obd.discover();
        only(e, Pid.SPEED);
        require(e.obd.poll() == Pid.SPEED && e.obd.value(Pid.SPEED) == 0, "new responder after timeout");
        e.replies.put("ATD", "?");
        rejected(e, "setup error on reconnect");
    }

    private static void missing(Elm e, Pid pid) {
        require(Float.isNaN(e.obd.value(pid)) && e.obd.sampledAt(pid) == -1, "expected missing " + pid);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
