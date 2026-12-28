package com.demerstech.openfit.protocol;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.security.MessageDigest;
import java.util.Random;

/**
 * Pure-Java WebSocket Hixie-76 (Draft-76) client matching
 * com.strumsoft.phonegap.websocket.WebSocket used by iFit 2.19.5.
 * Wire framing: 0x00 <UTF-8 payload> 0xFF.
 */
public class Draft76WebSocket {
    public interface Listener {
        void onOpen();
        void onMessage(String text);
        void onClose(String reason);
        void onError(String message);
        void onRawLog(String direction, String summary);
    }

    private final String host;
    private final int port;
    private final String path;
    private final Listener listener;

    private volatile boolean closed = false;
    private volatile boolean connected = false;
    private Socket socket;
    private OutputStream out;
    private final Object writeLock = new Object();

    public Draft76WebSocket(String host, int port, String path, Listener listener) {
        this.host = host;
        this.port = port;
        this.path = path.startsWith("/") ? path : ("/" + path);
        this.listener = listener;
    }

    public boolean isConnected() {
        return connected && !closed;
    }

    public void connectAsync() {
        Thread t = new Thread(new Runnable() {
            public void run() {
                runLoop();
            }
        }, "openFit-WS");
        t.setDaemon(true);
        t.start();
    }

    private void runLoop() {
        try {
            System.setProperty("java.net.preferIPv4Stack", "true");
            System.setProperty("java.net.preferIPv6Addresses", "false");
            socket = new Socket();
            socket.setTcpNoDelay(true);
            socket.connect(new InetSocketAddress(host, port), 5000);
            out = socket.getOutputStream();
            BufferedInputStream in = new BufferedInputStream(socket.getInputStream(), 4096);

            // Generate Draft-76 handshake keys
            Random rng = new Random();
            int[] num1Holder = new int[1];
            int[] num2Holder = new int[1];
            String key1 = generateKey(rng, num1Holder);
            String key2 = generateKey(rng, num2Holder);
            byte[] key3 = new byte[8];
            rng.nextBytes(key3);

            String hostHeader = (port == 80) ? host : (host + ":" + port);
            String reqHeaders = "GET " + path + " HTTP/1.1\r\n"
                    + "Upgrade: WebSocket\r\n"
                    + "Connection: Upgrade\r\n"
                    + "Host: " + hostHeader + "\r\n"
                    + "Origin: *\r\n"
                    + "Sec-WebSocket-Key1: " + key1 + "\r\n"
                    + "Sec-WebSocket-Key2: " + key2 + "\r\n"
                    + "\r\n";

            byte[] headerBytes = reqHeaders.getBytes("UTF-8");
            byte[] handshake = new byte[headerBytes.length + 8];
            System.arraycopy(headerBytes, 0, handshake, 0, headerBytes.length);
            System.arraycopy(key3, 0, handshake, headerBytes.length, 8);

            synchronized (writeLock) {
                out.write(handshake);
                out.flush();
            }
            if (listener != null) {
                listener.onRawLog("TX", "HANDSHAKE GET " + path + " Host=" + hostHeader + " (" + handshake.length + "B)");
            }

            // Read HTTP response headers until \r\n\r\n
            ByteArrayOutputStream hdrBuf = new ByteArrayOutputStream();
            int state = 0; // tracks \r\n\r\n
            int b;
            while ((b = in.read()) != -1) {
                hdrBuf.write(b);
                if (state == 0 && b == '\r') state = 1;
                else if (state == 1 && b == '\n') state = 2;
                else if (state == 2 && b == '\r') state = 3;
                else if (state == 3 && b == '\n') break;
                else state = (b == '\r') ? 1 : 0;
                if (hdrBuf.size() > 8192) {
                    throw new IOException("Handshake header too large");
                }
            }
            if (b == -1) {
                throw new IOException("EOF during WebSocket handshake");
            }
            String respHeaders = new String(hdrBuf.toByteArray(), "UTF-8");
            if (listener != null) {
                String firstLine = respHeaders.split("\r\n")[0];
                listener.onRawLog("RX", "HANDSHAKE " + firstLine + " (" + hdrBuf.size() + "B)");
            }

            // Draft-76 sends a 16-byte MD5 challenge response after \r\n\r\n
            if (respHeaders.contains("Sec-WebSocket") || respHeaders.contains("101")) {
                in.mark(32);
                int peek = in.read();
                if (peek == 0x00) {
                    // Draft-75 server that immediately began a 0x00 frame
                    in.reset();
                } else if (peek != -1) {
                    byte[] challenge = new byte[16];
                    challenge[0] = (byte) peek;
                    int got = 1;
                    while (got < 16) {
                        int n = in.read(challenge, got, 16 - got);
                        if (n == -1) break;
                        got += n;
                    }
                    if (listener != null) {
                        listener.onRawLog("RX", "CHALLENGE " + toHex(challenge, got));
                    }
                }
            }

            connected = true;
            if (listener != null) listener.onOpen();

            // Read Draft-76 frames: 0x00 <UTF-8 bytes> 0xFF
            ByteArrayOutputStream frameBuf = new ByteArrayOutputStream(512);
            boolean inFrame = false;
            while (!closed && (b = in.read()) != -1) {
                if (b == 0x00) {
                    frameBuf.reset();
                    inFrame = true;
                } else if (b == 0xFF) {
                    if (inFrame) {
                        String msg = new String(frameBuf.toByteArray(), "UTF-8");
                        frameBuf.reset();
                        inFrame = false;
                        if (listener != null) {
                            listener.onRawLog("RX", msg);
                            listener.onMessage(msg);
                        }
                    }
                } else if (inFrame) {
                    frameBuf.write(b);
                }
            }
            closeInternal("EOF");
        } catch (Exception e) {
            if (!closed && listener != null) {
                listener.onError(e.getClass().getSimpleName() + ": " + e.getMessage());
            }
            closeInternal(e.getMessage() != null ? e.getMessage() : "IO error");
        }
    }

    public boolean send(String text) {
        if (!isConnected() || text == null) return false;
        try {
            byte[] payload = text.getBytes("UTF-8");
            byte[] frame = new byte[payload.length + 2];
            frame[0] = 0x00;
            System.arraycopy(payload, 0, frame, 1, payload.length);
            frame[frame.length - 1] = (byte) 0xFF;
            synchronized (writeLock) {
                if (out == null) return false;
                out.write(frame);
                out.flush();
            }
            if (listener != null) {
                listener.onRawLog("TX", text);
            }
            return true;
        } catch (Exception e) {
            if (listener != null) {
                listener.onError("Send failed: " + e.getMessage());
            }
            closeInternal("Send failed");
            return false;
        }
    }

    public void close() {
        closeInternal("Client closed");
    }

    private void closeInternal(String reason) {
        boolean wasOpen = connected;
        connected = false;
        closed = true;
        try {
            if (socket != null) socket.close();
        } catch (Exception ignored) {
        }
        if (wasOpen && listener != null) {
            listener.onClose(reason);
        }
    }

    public static String generateKey(Random rng, int[] numberOut) {
        int spaces = rng.nextInt(12) + 1;
        long maxNum = 4294967295L / spaces;
        int num = rng.nextInt((int) Math.min(Integer.MAX_VALUE - 1, maxNum)) + 1;
        if (numberOut != null && numberOut.length > 0) {
            numberOut[0] = num;
        }
        StringBuilder sb = new StringBuilder(Long.toString(((long) num) * spaces));
        int noiseCount = rng.nextInt(12) + 1;
        for (int i = 0; i < noiseCount; i++) {
            int pos = rng.nextInt(sb.length() + 1);
            char c = (char) (rng.nextInt(94) + 33);
            if (c >= '0' && c <= '9') {
                c = (char) (c + 16);
            }
            sb.insert(pos, c);
        }
        for (int i = 0; i < spaces; i++) {
            int pos = rng.nextInt(Math.max(1, sb.length() - 1)) + 1;
            sb.insert(pos, ' ');
        }
        return sb.toString();
    }

    public static byte[] computeDraft76Challenge(int num1, int num2, byte[] key3) throws Exception {
        byte[] buf = new byte[16];
        buf[0] = (byte) ((num1 >>> 24) & 0xFF);
        buf[1] = (byte) ((num1 >>> 16) & 0xFF);
        buf[2] = (byte) ((num1 >>> 8) & 0xFF);
        buf[3] = (byte) (num1 & 0xFF);
        buf[4] = (byte) ((num2 >>> 24) & 0xFF);
        buf[5] = (byte) ((num2 >>> 16) & 0xFF);
        buf[6] = (byte) ((num2 >>> 8) & 0xFF);
        buf[7] = (byte) (num2 & 0xFF);
        System.arraycopy(key3, 0, buf, 8, 8);
        return MessageDigest.getInstance("MD5").digest(buf);
    }

    private static String toHex(byte[] data, int len) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < len; i++) {
            if (i > 0) sb.append(' ');
            int v = data[i] & 0xFF;
            if (v < 16) sb.append('0');
            sb.append(Integer.toHexString(v).toUpperCase());
        }
        return sb.toString();
    }
}
