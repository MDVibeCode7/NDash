package one.ndash;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

final class ObdLinkTest {
    public static void main(String[] args) throws Exception {
        endpoints();
        rapidReplacement();
        factories();
        commands();
        loopback();
        frameLimits();
        staleResponse();
        malformed();
        lifecycle();
        abortConnect();
        abortRead();
        stalledOperation(true);
        stalledOperation(false);
        readDeadline();
        System.out.println("PASS: OBD link endpoints, allowlist, loopback framing, deadlines and cancellation");
    }

    private static void endpoints() {
        for (String host : new String[]{"10.0.0.1", "10.255.254.1", "172.16.0.1", "172.31.255.1", "192.168.0.10"}) {
            require(ObdLink.validHost(host), "private IPv4 " + host);
        }
        for (String host : new String[]{null, "", "localhost", "adapter.local", "0.0.0.0", "127.0.0.1",
                "8.8.8.8", "169.254.1.2", "100.64.0.1", "172.15.1.1", "172.32.1.1", "192.169.0.1",
                "::1", "::ffff:10.1.2.3", "10.1", "10.0..1", "10.1.2.3.", "10.0.0.1:35000", "10.1.2.3\n",
                "10.0.0.01", "010.2.3.4", "10.1.2.+3", "10.1.2.-3", "10.0.0.256", "10.1.2.\u0661", " 10.0.0.1"}) {
            require(!ObdLink.validHost(host), "rejected host " + host);
        }
        require(ObdLink.validPort(1) && ObdLink.validPort(35000) && ObdLink.validPort(65535), "ports");
        require(!ObdLink.validPort(-1) && !ObdLink.validPort(0) && !ObdLink.validPort(65536), "port limits");
        require(ObdLink.validAddress("10:02:AF:CD:0E:99"), "Bluetooth address");
        for (String mac : new String[]{null, "", "00:00:00:00:00:00", "02:00:00:00:00:00", "FF:FF:FF:FF:FF:FF",
                "10:02:af:CD:0E:99", "10:02:AG:CD:0E:99", "10-02-AF-CD-0E-99", "10:2:AF:CD:0E:99",
                "10:02:AF:CD:0E:99\n", "10:02:AF:CD:0E"}) {
            require(!ObdLink.validAddress(mac), "rejected MAC " + mac);
        }
    }

    private interface Operation { void run() throws IOException; }

    private static void rejected(Operation operation) {
        try {
            operation.run();
            throw new AssertionError("expected IOException");
        } catch (IOException expected) {
            String message = String.valueOf(expected.getMessage());
            require(expected.getCause() == null && !message.contains("secret") && !message.contains("127.0.0.1"), "sanitized");
        }
    }

    private static void factories() throws Exception {
        rejected(() -> ObdLink.wifi("127.0.0.1", 35000));
        ObdLink.wifi("192.168.0.10", 35000).close(); // construct only; tests never dial off loopback
        rejected(() -> ObdLink.wifi("8.8.8.8", 35000));
        rejected(() -> ObdLink.wifi("10.0.0.1", 0));
        rejected(() -> ObdLink.tcp(InetAddress.getByAddress(new byte[]{8, 8, 8, 8}), 35000));
        ObdLink refused;
        try (ServerSocket server = listener()) { refused = client(server); }
        rejected(refused::open); // closed loopback port
        rejected(refused::open);
        refused.close();
    }

    private static class Adapter implements ObdLink.Connector {
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        public void connect() throws IOException { }
        public InputStream input() { return new ByteArrayInputStream(new byte[]{'O','K','>'}); }
        public OutputStream output() { return bytes; }
        final CountDownLatch closed = new CountDownLatch(1);
        final AtomicInteger closes = new AtomicInteger();
        public void close() throws IOException { closes.incrementAndGet(); closed.countDown(); }
    }

    private static void rapidReplacement() throws Exception {
        // A UI replacement can land while the last transports are still unwinding.
        class Draining extends Adapter {
            public void close() throws IOException {
                super.close();
                try { Thread.sleep(30); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
            }
        }
        try (ObdLink first = new ObdLink(new Draining()); ObdLink second = new ObdLink(new Draining())) {
            first.open();
            second.open();
        }
        try (ObdLink next = new ObdLink(new Adapter())) { next.open(); }
    }

    private static void commands() throws Exception {
        Adapter adapter = new Adapter();
        try (ObdLink link = new ObdLink(adapter)) {
            link.open();
            for (String command : new String[]{null, "", "\r", "010C\r04", "010C\n", "01 0C", "010c", "01FF", "010C1",
                    "03", "04", "0902", "22F190", "ATSH7E0", "ATMA", "ATAT9", "ATZ\u0000", "\uFF10\uFF11\uFF10C",
                    "ATSP0", "ATZ", "ATS0", "ATH0", "ATTP1", "ATM1", "0101", "0160"}) {
                rejected(() -> link.exchange(command, 100));
            }
            rejected(() -> link.exchange("0100", 0));
            rejected(() -> link.exchange("0100", -1));
            rejected(() -> link.exchange("0100", Integer.MAX_VALUE));
            require(adapter.bytes.size() == 0, "no bytes for rejected commands or invalid budgets");
            for (String command : new String[]{"ATD", "ATE0", "ATL0", "ATH1", "ATS1", "ATM0", "ATTP0",
                    "0100", "0104", "0105", "0106", "0107", "0108", "0109", "010B", "010C", "010D", "010E", "010F",
                    "0110", "0111", "0120", "0123", "012F", "0133", "0140", "0142", "0146", "015C", "015E"}) {
                require("OK".equals(link.exchange(command, 10000)), "allow " + command);
            }
        }
    }

    private static void loopback() throws Exception {
        try (ServerSocket server = listener(); ObdLink link = client(server)) {
            link.open();
            try (Socket peer = server.accept()) {
                peer.setSoTimeout(1500);
                FutureTask<String> init = start(() -> link.exchange("ATE0", 1500));
                expectCommand(peer, "ATE0");
                send(peer, "ATE0\rOK\r\n");
                try {
                    init.get(30, TimeUnit.MILLISECONDS);
                    throw new AssertionError("completed before prompt");
                } catch (TimeoutException waiting) { /* fragment */ }
                send(peer, ">");
                require("ATE0\rOK\r\n".equals(init.get(2, TimeUnit.SECONDS)), "preserve framing before prompt");
                FutureTask<String> rpm = start(() -> link.exchange("010C", 1500));
                expectCommand(peer, "010C");
                send(peer, "41 0");
                send(peer, "C 1A F8\r>");
                require("41 0C 1A F8\r".equals(rpm.get(2, TimeUnit.SECONDS)), "second request same socket");
                closeTwice(link);
                require(peer.getInputStream().read() == -1, "close reaches peer");
            }
        }
    }

    private static void frameLimits() throws Exception {
        String limit = new String(new char[4096]).replace('\0', 'A');
        for (String frame : new String[]{limit + ">", limit + "B>", "OK>>", "OK>410C"}) {
            Adapter adapter = new Adapter() {
                public InputStream input() { return new ByteArrayInputStream(frame.getBytes(StandardCharsets.US_ASCII)); }
            };
            try (ObdLink link = new ObdLink(adapter)) {
                link.open();
                if (frame.equals(limit + ">")) require(limit.equals(link.exchange("0100", 1000)), "response at limit");
                else rejected(() -> link.exchange("0100", 1000));
            }
        }
    }

    private static void staleResponse() throws Exception {
        ByteArrayInputStream frame = new ByteArrayInputStream(new byte[]{'O', 'K', '>'});
        Adapter adapter = new Adapter() { public InputStream input() { return frame; } };
        try (ObdLink link = new ObdLink(adapter)) {
            link.open();
            require("OK".equals(link.exchange("ATD", 1000)), "first setup response");
            frame.reset(); // unsolicited second OK already pending before the next command
            rejected(() -> link.exchange("ATE0", 1000));
            require(adapter.closed.await(1, TimeUnit.SECONDS), "stale prompt closes link");
            require("ATD\r".equals(adapter.bytes.toString("US-ASCII")), "no write over a stale response");
        }
    }

    private static void malformed() throws Exception {
        for (String reply : new String[]{">", "\r \n>", "OK\t>", "4\u00001>", "\u001b>", "A\u007f>", "\u0080>", "\u00ff>",
                new String(new char[4097]).replace('\0', '1'), "41 0C\r", ""}) {
            try (ServerSocket server = listener(); ObdLink link = client(server)) {
                link.open();
                try (Socket peer = server.accept()) {
                    peer.setSoTimeout(1500);
                    FutureTask<?> read = start(() -> {
                        rejected(() -> link.exchange("010C", 1000));
                        return null;
                    });
                    expectCommand(peer, "010C");
                    peer.getOutputStream().write(reply.getBytes(StandardCharsets.ISO_8859_1));
                    if (reply.isEmpty() || reply.endsWith("\r")) peer.shutdownOutput();
                    read.get(2, TimeUnit.SECONDS);
                    require(peer.getInputStream().read() == -1, "malformed or partial frame closes peer");
                    rejected(() -> link.exchange("0100", 100));
                }
            }
        }
    }

    private static void lifecycle() throws Exception {
        Adapter unstarted = new Adapter();
        ObdLink link = new ObdLink(unstarted);
        rejected(() -> link.exchange("0100", 100));
        closeTwice(link);
        rejected(link::open);
        require(unstarted.bytes.size() == 0, "no IO before open");
        Adapter denied = new Adapter() {
            public void connect() { throw new SecurityException("secret"); }
            public void close() { closed.countDown(); throw new IllegalStateException("secret"); }
        };
        ObdLink failed = new ObdLink(denied);
        rejected(failed::open);
        require(denied.closed.await(1, TimeUnit.SECONDS), "failed open closed");
        rejected(failed::open);
        rejected(() -> failed.exchange("010C", 50));
        Adapter adapter = new Adapter();
        ObdLink once = new ObdLink(adapter);
        once.open();
        rejected(once::open);
        closeTwice(once);
        require(adapter.closed.await(1, TimeUnit.SECONDS) && adapter.closes.get() == 1, "idempotent close");
        rejected(() -> once.exchange("010C", 50));
    }

    private static void await(CountDownLatch signal) throws IOException {
        try {
            if (!signal.await(8, TimeUnit.SECONDS)) throw new AssertionError("adapter never released");
        } catch (InterruptedException unexpected) {
            throw new IOException("interrupted");
        }
    }

    private static void abortConnect() throws Exception {
        CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
        Adapter stalled = new Adapter() {
            public void connect() throws IOException { entered.countDown(); await(closed); }
            public void close() throws IOException { super.close(); await(release); }
        };
        ObdLink link = new ObdLink(stalled);
        FutureTask<?> opening = start(() -> { rejected(link::open); return null; });
        try {
            require(entered.await(1, TimeUnit.SECONDS), "connect started");
            rejected(() -> link.exchange("010C", 500));
            FutureTask<?> cancel = start(() -> { closeTwice(link); return null; });
            require(stalled.closed.await(1, TimeUnit.SECONDS), "close reaches blocked connector");
            cancel.get(500, TimeUnit.MILLISECONDS); // even a slow vendor close must not hold the caller
            opening.get(500, TimeUnit.MILLISECONDS);
            require(stalled.closes.get() == 1, "only one physical close");
        } finally { release.countDown(); }
    }

    private static void abortRead() throws Exception {
        try (ServerSocket server = listener(); ObdLink link = client(server)) {
            link.open();
            try (Socket peer = server.accept()) {
                peer.setSoTimeout(1500);
                FutureTask<?> reading = start(() -> { rejected(() -> link.exchange("010C", 5000)); return null; });
                expectCommand(peer, "010C");
                rejected(() -> link.exchange("0100", 500)); // no concurrent exchange or queued write
                closeTwice(link);
                reading.get(500, TimeUnit.MILLISECONDS);
                require(peer.getInputStream().read() == -1, "close aborts read without second write");
            }
        }
    }

    // Deliberately ignore close until released; neither user deadlines nor the caller
    // waiting on open may depend on a well-behaved driver.
    private static void stalledOperation(boolean connect) throws Exception {
        CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
        Adapter stalled = new Adapter() {
            private void stall() throws IOException { entered.countDown(); await(release); }
            public void connect() throws IOException { if (connect) stall(); }
            public OutputStream output() {
                return new OutputStream() {
                    public void write(int b) throws IOException { stall(); }
                };
            }
        };
        try (ObdLink link = new ObdLink(stalled)) {
            if (!connect) link.open();
            FutureTask<?> result = start(() -> {
                if (connect) rejected(link::open);
                else rejected(() -> link.exchange("010C", 150));
                return null;
            });
            require(entered.await(1, TimeUnit.SECONDS), "blocked inside operation");
            result.get(connect ? 6500 : 1000, TimeUnit.MILLISECONDS);
            require(stalled.closed.await(1, TimeUnit.SECONDS), "timeout closed connector");
            rejected(() -> link.exchange("0100", 100));
        } finally { release.countDown(); }
    }

    private static void readDeadline() throws Exception {
        try (ServerSocket server = listener(); ObdLink link = client(server)) {
            link.open();
            try (Socket peer = server.accept()) {
                peer.setSoTimeout(1500);
                FutureTask<Long> read = start(() -> {
                    long start = System.nanoTime();
                    rejected(() -> link.exchange("010C", 400));
                    return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
                });
                expectCommand(peer, "010C");
                try {
                    for (int i = 0; i < 30 && !read.isDone(); i++) {
                        send(peer, "4");
                        try { read.get(50, TimeUnit.MILLISECONDS); }
                        catch (TimeoutException pending) { /* trickle, no prompt */ }
                    }
                    require(peer.getInputStream().read() == -1, "read timeout closes TCP");
                } catch (SocketException reset) { /* close raced the last fragment */ }
                long elapsed = read.get(1, TimeUnit.SECONDS);
                require(elapsed >= 350 && elapsed < 1200, "deadline measured from dispatch: " + elapsed);
                rejected(() -> link.exchange("010C", 100));
            }
        }
    }

    private static void closeTwice(ObdLink link) {
        link.close();
        link.close();
    }

    private static ServerSocket listener() throws IOException {
        ServerSocket server = new ServerSocket(0, 1, InetAddress.getByAddress(new byte[]{127, 0, 0, 1}));
        server.setSoTimeout(1500);
        return server;
    }

    private static ObdLink client(ServerSocket server) throws IOException {
        return new ObdLink(ObdLink.tcp(server.getInetAddress(), server.getLocalPort()));
    }

    private static void expectCommand(Socket peer, String command) throws IOException {
        InputStream in = peer.getInputStream();
        for (char c : (command + '\r').toCharArray()) require(in.read() == c, "exact command + CR");
    }

    private static void send(Socket peer, String text) throws IOException {
        peer.getOutputStream().write(text.getBytes(StandardCharsets.US_ASCII));
    }

    private static <T> FutureTask<T> start(Callable<T> action) {
        FutureTask<T> task = new FutureTask<>(action);
        Thread worker = new Thread(task, "OBD test");
        worker.setDaemon(true);
        worker.start();
        return task;
    }

    private static void require(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
    }
}
