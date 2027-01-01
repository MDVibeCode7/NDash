// Copyright (C) 2026 TheStarLordz (MDVibeCode7) and NDash contributors.  SPDX-License-Identifier: GPL-3.0-only
package one.ndash;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** One optional adapter session. No discovery, reconnect or polling here. */
final class ObdLink implements Closeable {
    private static final int CONNECT_MS = 5000, MAX_EXCHANGE_MS = 15000, MAX_REPLY = 4096;
    // Reserve cleanup capacity before opening. A stuck vendor close cannot strand
    // another session on the UI thread or grow a task queue on repeated retries.
    private static final int LIMIT = 2;
    private static final Semaphore SLOTS = new Semaphore(LIMIT);
    private static final Executor IO = pool("OBD I/O"), RELEASE = pool("OBD close");
    private final Connector connector;
    private final byte[] reply = new byte[MAX_REPLY + 1];
    private InputStream previousInput;
    private volatile boolean closed;
    private boolean opened;
    private FutureTask<String> active;

    interface Connector extends Closeable {
        void connect() throws IOException;
        InputStream input() throws IOException;
        OutputStream output() throws IOException;
    }

    private static Executor pool(String name) {
        ThreadPoolExecutor workers = new ThreadPoolExecutor(LIMIT, LIMIT, 15, TimeUnit.SECONDS,
                new ArrayBlockingQueue<Runnable>(LIMIT), new ThreadFactory() {
                    public Thread newThread(Runnable task) {
                        Thread thread = new Thread(task, name);
                        thread.setDaemon(true);
                        return thread;
                    }
                });
        workers.allowCoreThreadTimeOut(true);
        return workers;
    }

    // Like the factories, construction runs on the connection worker, never on UI.
    ObdLink(Connector connector) {
        this.connector = connector;
        try {
            // Give a just-canceled session a short, bounded handoff, not a retry queue.
            if (SLOTS.tryAcquire(250, TimeUnit.MILLISECONDS)) return;
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
        closed = true;
        dispose();
    }

    static ObdLink wifi(String host, int port) throws IOException {
        byte[] bytes = privateAddress(host);
        if (bytes == null) throw new IOException("Private IPv4 address required");
        return new ObdLink(socket(InetAddress.getByAddress(bytes), port));
    }

    // Only the JVM fixture can substitute a loopback endpoint for a private adapter.
    static Connector tcp(InetAddress address, int port) throws IOException {
        if (address == null || !address.isLoopbackAddress()) throw new IOException("Loopback required");
        return socket(address, port);
    }

    private static Connector socket(InetAddress address, int port) throws IOException {
        if (!validPort(port)) throw new IOException("Invalid adapter port");
        final Socket socket;
        try { socket = new Socket(Proxy.NO_PROXY); }
        catch (RuntimeException denied) { throw new IOException("TCP unavailable"); }
        return new Connector() {
            public void connect() throws IOException { socket.connect(new InetSocketAddress(address, port), CONNECT_MS); }
            public InputStream input() throws IOException { return socket.getInputStream(); }
            public OutputStream output() throws IOException { return socket.getOutputStream(); }
            public void close() throws IOException { socket.close(); }
        };
    }

    void open() throws IOException { perform(null, CONNECT_MS); }

    // Mirror only ObdProtocol SETUP, PAGES and its literal single-PID Service 01 queries.
    private static boolean allowed(String command) {
        if (command == null || command.length() > 5) return false;
        switch (command) {
            case "ATD": case "ATE0": case "ATL0": case "ATH1": case "ATS1": case "ATM0": case "ATTP0":
            case "0100": case "0104": case "0105": case "0106": case "0107": case "0108": case "0109":
            case "010B": case "010C": case "010D": case "010E": case "010F": case "0110": case "0111":
            case "0120": case "0123": case "012F": case "0133": case "0140": case "0142": case "0146":
            case "015C": case "015E":
                return true;
            default: return false;
        }
    }

    String exchange(String command, int timeoutMs) throws IOException {
        if (!allowed(command) || timeoutMs <= 0 || timeoutMs > MAX_EXCHANGE_MS) throw new IOException("Invalid request");
        return perform(command, timeoutMs);
    }

    // A null command denotes connect. One deadline covers dispatch, connect or
    // write + flush + all response fragments, even if the driver ignores close.
    private String perform(String command, int timeoutMs) throws IOException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);
        FutureTask<String> task = new FutureTask<>(new Callable<String>() {
            public String call() throws IOException {
                check(deadline);
                if (command == null) {
                    connector.connect();
                    return null;
                }
                // Only one request is outstanding. Bytes already waiting after its
                // prompt are unsolicited, not an answer to the next command.
                if (previousInput != null && previousInput.available() > 0) throw new IOException("Unexpected data");
                OutputStream output = connector.output();
                check(deadline);
                output.write((command + '\r').getBytes(StandardCharsets.US_ASCII));
                check(deadline);
                output.flush();
                check(deadline);
                previousInput = connector.input();
                return readPrompt(previousInput, deadline);
            }
        });
        synchronized (this) {
            if (closed || active != null || (command == null ? opened : !opened)) throw new IOException("Link unavailable");
            active = task;
        }
        try {
            IO.execute(task);
            String result = task.get(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
            synchronized (this) {
                check(deadline);
                opened = true;
                active = null;
                return result;
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException | RuntimeException | IOException failed) {
            // Never propagate driver details, endpoint identifiers or partial data.
        }
        close();
        throw new IOException("Adapter unavailable");
    }

    private void check(long deadline) throws IOException {
        if (closed || System.nanoTime() - deadline >= 0) throw new IOException("Adapter operation ended");
    }

    private String readPrompt(InputStream input, long deadline) throws IOException {
        byte[] bytes = reply;
        int size = 0;
        boolean content = false;
        while (size < bytes.length) {
            check(deadline);
            int count = input.read(bytes, size, bytes.length - size);
            if (count <= 0) throw new IOException("Missing adapter prompt");
            int end = size + count;
            for (; size < end; size++) {
                int c = bytes[size];
                if (c == '>') {
                    if (!content || size + 1 != end) throw new IOException("Unexpected adapter prompt");
                    return new String(bytes, 0, size, StandardCharsets.US_ASCII);
                }
                if (c == '\r' || c == '\n') continue;
                if (c < ' ' || c > '~') throw new IOException("Invalid adapter byte");
                if (c != ' ') content = true;
            }
        }
        throw new IOException("Adapter response too long");
    }

    @Override public void close() {
        synchronized (this) {
            if (closed) return;
            closed = true;
            if (active != null) active.cancel(false); // wake the caller; socket close aborts real I/O
            active = null;
        }
        RELEASE.execute(new Runnable() {
            public void run() {
                try { dispose(); } finally { SLOTS.release(); }
            }
        });
    }

    private void dispose() {
        try { connector.close(); } catch (IOException | RuntimeException | LinkageError ignored) { }
    }

    static boolean validHost(String host) { return privateAddress(host) != null; }
    static boolean validPort(int port) { return port > 0 && port <= 65535; }

    static boolean validAddress(String mac) {
        return mac != null && mac.length() == 17 && mac.matches("(?:[0-9A-F]{2}:){5}[0-9A-F]{2}")
                && !mac.equals("00:00:00:00:00:00") && !mac.equals("FF:FF:FF:FF:FF:FF")
                && !mac.equals("02:00:00:00:00:00");
    }

    // Parse once, without DNS, shorthand IP literals, octal or Unicode digits.
    private static byte[] privateAddress(String host) {
        if (host == null || host.length() > 15) return null;
        String[] parts = host.split("\\.", -1);
        if (parts.length != 4) return null;
        byte[] bytes = new byte[4];
        for (int i = 0; i < 4; i++) {
            if (!parts[i].matches("0|[1-9][0-9]{0,2}")) return null;
            int octet = Integer.parseInt(parts[i]);
            if (octet > 255) return null;
            bytes[i] = (byte) octet;
        }
        int a = bytes[0] & 255, b = bytes[1] & 255;
        if (a == 10 || (a == 172 && b >= 16 && b <= 31) || (a == 192 && b == 168)) return bytes;
        return null;
    }
}
