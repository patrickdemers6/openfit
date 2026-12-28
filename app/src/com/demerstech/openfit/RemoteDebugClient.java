package com.demerstech.openfit;

import android.os.Environment;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileReader;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * Outbound plain-TCP Remote Debug client for Android 2.2 (no modern TLS required).
 * Off by default; never auto-starts.
 * Endpoint loaded from /sdcard/openfit/remote.txt (host:port) if present,
 * otherwise falls back to RemoteConfig baked in at build time.
 */
public class RemoteDebugClient implements DiagLogger.LogSink {
    public interface Listener {
        void onRemoteStateChanged(boolean enabled, boolean connected, String endpointDisplay, String detail);
        void onRemoteCommand(String verb, String arg);
        void onRemoteUpdate(byte[] apk, String sha256, int versionCode, int announcedSize);
    }

    private final DiagLogger logger;
    private final Listener listener;
    private final BlockingQueue<String> outQueue = new LinkedBlockingQueue<String>(256);

    private volatile boolean enabled = false;
    private volatile boolean connected = false;
    private volatile String activeEndpoint = RemoteConfig.DEFAULT_HOST + ":" + RemoteConfig.DEFAULT_PORT;
    private volatile String endpointSource = "built-in";
    private volatile String statusDetail = "Off";
    private volatile Socket currentSocket;
    private Thread workerThread;

    public RemoteDebugClient(DiagLogger logger, Listener listener) {
        this.logger = logger;
        this.listener = listener;
    }

    public boolean isEnabled() { return enabled; }
    public boolean isConnected() { return connected; }
    public String getRawEndpoint() {
        resolveEndpoint();
        return activeEndpoint;
    }

    public boolean saveCustomEndpoint(String hostPort) {
        try {
            File extDir = Environment.getExternalStorageDirectory();
            File dir = new File(extDir != null ? extDir : new File("/sdcard"), "openfit");
            if (!dir.exists()) dir.mkdirs();
            File cfg = new File(dir, "remote.txt");
            String trimmed = hostPort == null ? "" : hostPort.trim();
            if (trimmed.length() == 0) {
                if (cfg.exists()) cfg.delete();
            } else {
                java.io.FileWriter fw = new java.io.FileWriter(cfg, false);
                fw.write(trimmed + "\n");
                fw.close();
            }
            resolveEndpoint();
            logger.log("REMOTE", "Endpoint updated: " + getEndpointDisplay());
            if (enabled) {
                closeSocket();
            } else {
                notifyState("Endpoint: " + activeEndpoint);
            }
            return true;
        } catch (Exception e) {
            logger.log("REMOTE", "Save endpoint failed: " + e.getMessage());
            return false;
        }
    }

    public String getEndpointDisplay() { return activeEndpoint + " (" + endpointSource + ")"; }
    public String getStatusDetail() { return statusDetail; }

    public synchronized void setEnabled(boolean on) {
        if (on == enabled) return;
        enabled = on;
        if (on) {
            resolveEndpoint();
            outQueue.clear();
            logger.setLogSink(this);
            notifyState("Connecting to " + activeEndpoint);
            workerThread = new Thread(new Runnable() {
                public void run() { runLoop(); }
            }, "openFit-Remote");
            workerThread.setDaemon(true);
            workerThread.start();
        } else {
            logger.setLogSink(null);
            connected = false;
            closeSocket();
            if (workerThread != null) {
                workerThread.interrupt();
                workerThread = null;
            }
            notifyState("Off");
        }
    }

    public void shutdown() {
        setEnabled(false);
    }

    private void resolveEndpoint() {
        String host = RemoteConfig.DEFAULT_HOST;
        int port = RemoteConfig.DEFAULT_PORT;
        String src = "built-in";
        try {
            File extDir = Environment.getExternalStorageDirectory();
            File cfg = new File(new File(extDir != null ? extDir : new File("/sdcard"), "openfit"), "remote.txt");
            if (cfg.exists() && cfg.isFile()) {
                BufferedReader br = new BufferedReader(new FileReader(cfg));
                try {
                    String line;
                    while ((line = br.readLine()) != null) {
                        line = line.trim();
                        if (line.length() == 0 || line.startsWith("#")) continue;
                        if (line.startsWith("tcp://")) line = line.substring(6);
                        int colon = line.lastIndexOf(':');
                        if (colon > 0 && colon < line.length() - 1) {
                            host = line.substring(0, colon).trim();
                            port = Integer.parseInt(line.substring(colon + 1).trim());
                            src = "remote.txt";
                        }
                        break;
                    }
                } finally {
                    br.close();
                }
            }
        } catch (Exception e) {
            logger.log("REMOTE", "remote.txt read error (using built-in): " + e.getMessage());
        }
        activeEndpoint = host + ":" + port;
        endpointSource = src;
    }

    public void sendLine(String line) {
        if (!enabled || !connected || line == null) return;
        String clean = line.replace('\r', ' ').replace('\n', ' ');
        if (!outQueue.offer(clean)) {
            outQueue.poll();
            outQueue.offer(clean);
        }
    }

    public void onLogLine(String formattedLine) {
        sendLine("LOG " + formattedLine);
    }

    public void sendTelemetryJson(String json) {
        sendLine("TELEM " + json);
    }

    public void sendStatusJson(String json) {
        sendLine("STATUS " + json);
    }

    public void sendAck(String cmd, String result) {
        sendLine("ACK " + cmd + " " + result);
    }

    public void sendLogDump(String path, List<String> lines) {
        sendLine("LOGDUMP_BEGIN " + path + " (" + lines.size() + " lines)");
        int start = Math.max(0, lines.size() - 200);
        for (int i = start; i < lines.size(); i++) {
            sendLine("LOGDUMP_LINE " + lines.get(i));
        }
        sendLine("LOGDUMP_END");
    }

    private void runLoop() {
        while (enabled) {
            Socket sock = null;
            Thread writerThread = null;
            try {
                resolveEndpoint();
                int colon = activeEndpoint.lastIndexOf(':');
                String host = activeEndpoint.substring(0, colon);
                int port = Integer.parseInt(activeEndpoint.substring(colon + 1));

                notifyState("Connecting to " + activeEndpoint);
                sock = new Socket();
                sock.setTcpNoDelay(true);
                sock.connect(new InetSocketAddress(host, port), 8000);
                currentSocket = sock;

                final BufferedWriter out = new BufferedWriter(new OutputStreamWriter(sock.getOutputStream(), "UTF-8"));
                InputStream in = sock.getInputStream();

                out.write("AUTH " + RemoteConfig.SHARED_SECRET + "\n");
                out.flush();

                sock.setSoTimeout(10000);
                String authResp = readLineRaw(in);
                if (!"AUTH_OK".equals(authResp)) {
                    throw new Exception("Auth rejected: " + authResp);
                }
                sock.setSoTimeout(0);

                connected = true;
                notifyState("Connected to " + activeEndpoint);
                logger.log("REMOTE", "Authenticated to relay " + activeEndpoint);

                final boolean[] writerAlive = new boolean[] { true };
                final Socket fSock = sock;
                writerThread = new Thread(new Runnable() {
                    public void run() {
                        try {
                            while (enabled && connected && writerAlive[0]) {
                                String item = outQueue.poll(20, java.util.concurrent.TimeUnit.SECONDS);
                                if (!enabled || !connected) break;
                                if (item == null) {
                                    out.write("PING\n");
                                } else {
                                    out.write(item);
                                    out.write("\n");
                                }
                                out.flush();
                            }
                        } catch (Exception ignored) {
                            try { fSock.close(); } catch (Exception ignored2) {}
                        }
                    }
                }, "openFit-RemoteTx");
                writerThread.setDaemon(true);
                writerThread.start();

                String line;
                while (enabled && (line = readLineRaw(in)) != null) {
                    line = line.trim();
                    if (line.length() == 0 || "PONG".equals(line)) continue;
                    if (line.regionMatches(true, 0, "UPDATE ", 0, 7)) {
                        receiveUpdate(in, line);
                        continue;
                    }
                    if ("NO_UPDATE".equalsIgnoreCase(line)) {
                        sendAck("CHECK_UPDATE", "NO_UPDATE");
                        logger.log("UPDATE", "Server has no update staged");
                        continue;
                    }
                    dispatchCommand(line);
                }
                writerAlive[0] = false;
                throw new Exception("Relay closed connection");
            } catch (Exception e) {
                connected = false;
                closeSocket();
                if (writerThread != null) writerThread.interrupt();
                if (!enabled) break;
                notifyState("Disconnected (" + e.getMessage() + "), retrying in 5s");
                logger.log("REMOTE", "Relay error: " + e.getMessage());
                try {
                    Thread.sleep(5000);
                } catch (InterruptedException ie) {
                    break;
                }
            }
        }
        connected = false;
        closeSocket();
    }

    private void dispatchCommand(String line) {
        String verb;
        String arg = "";
        int sp = line.indexOf(' ');
        if (sp < 0) {
            verb = line.toUpperCase();
        } else {
            verb = line.substring(0, sp).toUpperCase();
            arg = line.substring(sp + 1).trim();
        }
        if ("STATUS".equals(verb) || "RECONNECT".equals(verb) || "STOP".equals(verb)
                || "RES1".equals(verb) || "DUMPLOG".equals(verb) || "RAW".equals(verb)) {
            if (listener != null) {
                listener.onRemoteCommand(verb, arg);
            }
        } else {
            sendAck(verb, "REJECTED_NOT_WHITELISTED");
        }
    }


    public void requestUpdateCheck() {
        sendLine("CHECK_UPDATE");
    }

    private void receiveUpdate(InputStream in, String header) throws Exception {
        String[] parts = header.split(" ");
        if (parts.length < 3) {
            sendAck("UPDATE", "REJECTED_HEADER");
            return;
        }
        int size = Integer.parseInt(parts[1].trim());
        String sha = parts[2].trim();
        int version = parts.length >= 4 ? Integer.parseInt(parts[3].trim()) : -1;
        if (size <= 0 || size > 8 * 1024 * 1024) {
            sendAck("UPDATE", "REJECTED_SIZE");
            return;
        }
        byte[] data = new byte[size];
        int got = 0;
        while (got < size) {
            int n = in.read(data, got, size - got);
            if (n < 0) throw new Exception("EOF during update payload");
            got += n;
        }
        logger.log("UPDATE", "Received " + got + " bytes sha=" + sha + " versionCode=" + version);
        if (listener != null) {
            listener.onRemoteUpdate(data, sha, version, size);
        }
    }

    private static String readLineRaw(InputStream in) throws Exception {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        int b;
        while ((b = in.read()) != -1) {
            if (b == '\n') break;
            if (b != '\r') buf.write(b);
        }
        if (b == -1 && buf.size() == 0) return null;
        return new String(buf.toByteArray(), "UTF-8");
    }

    private void closeSocket() {
        Socket s = currentSocket;
        currentSocket = null;
        if (s != null) {
            try { s.close(); } catch (Exception ignored) {}
        }
    }

    private void notifyState(String detail) {
        statusDetail = detail;
        if (listener != null) {
            listener.onRemoteStateChanged(enabled, connected, getEndpointDisplay(), detail);
        }
    }
}
