package android.bluetooth;

import java.io.*;
import java.nio.charset.StandardCharsets;

public final class BluetoothSocket {
    public volatile boolean connected, closed;
    public final ByteArrayOutputStream sent = new ByteArrayOutputStream();
    public void connect() { connected = true; }
    public InputStream getInputStream() {
        return new ByteArrayInputStream("OK\r>".getBytes(StandardCharsets.US_ASCII));
    }
    public OutputStream getOutputStream() { return sent; }
    public void close() { closed = true; }
}
