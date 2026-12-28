package com.demerstech.mockconsole;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.*;

/**
 * Controllable mock of the FreeMotion 845 console daemon (Hixie-76 WebSocket, 127.0.0.1:80/control).
 * Runs inside the emulator via dalvikvm.
 *
 * Control file /mnt/sdcard/mock.cmd (one command per line, consumed and deleted):
 *   rpm N        set cadence (0 = stopped pedaling)
 *   mph X        set speed
 *   key CODE [HELD]  send a console key event (default held 4, then release -1)
 *   miles X      set board miles
 *   drop         close all client sockets
 *   pause / resume   stop/start accepting+sending (simulate daemon down)
 */
public class MockConsoleServer2 {
    static volatile int res = 3;
    static volatile double inc = 1.0;
    static volatile int rpm = 0;
    static volatile double mph = 0.0;
    static volatile double miles = 0.0;
    static volatile boolean paused = false;
    static volatile int pulse = 0;
    static volatile int chest = 0;
    static final List<OutputStream> clients = Collections.synchronizedList(new ArrayList<OutputStream>());
    static final List<Socket> sockets = Collections.synchronizedList(new ArrayList<Socket>());
    static final List<String> pendingKeys = Collections.synchronizedList(new ArrayList<String>());
    static PrintWriter log;

    static synchronized void log(String s) {
        String line = System.currentTimeMillis() + " " + s;
        System.out.println(line);
        if (log != null) { log.println(line); log.flush(); }
    }

    public static void main(String[] args) throws Exception {
        log = new PrintWriter(new FileWriter("/mnt/sdcard/mock-console.log", false));
        final ServerSocket ss = new ServerSocket(8080, 8, InetAddress.getByName("127.0.0.1"));
        log("MOCK_READY");

        Thread cmd = new Thread(new Runnable() { public void run() {
            File f = new File("/mnt/sdcard/mock.cmd");
            while (true) {
                try { Thread.sleep(150); } catch (Exception ignored) {}
                if (!f.exists()) continue;
                try {
                    BufferedReader br = new BufferedReader(new FileReader(f));
                    String l;
                    List<String> lines = new ArrayList<String>();
                    while ((l = br.readLine()) != null) lines.add(l.trim());
                    br.close();
                    f.delete();
                    for (String c : lines) handleCmd(c);
                } catch (Exception e) { log("CMD_ERR " + e); }
            }
        }});
        cmd.setDaemon(true);
        cmd.start();

        Thread tick = new Thread(new Runnable() { public void run() {
            int t = 0;
            while (true) {
                try { Thread.sleep(1000); } catch (Exception ignored) {}
                t++;
                if (paused) continue;
                if (rpm > 0) miles += mph / 3600.0;
                List<String> keys = new ArrayList<String>();
                synchronized (pendingKeys) { keys.addAll(pendingKeys); pendingKeys.clear(); }
                synchronized (clients) {
                    for (OutputStream out : new ArrayList<OutputStream>(clients)) {
                        try {
                            for (String k : keys) sendFrame(out, k);
                            if (t % 4 == 0) { sendFrame(out, "{}"); continue; }
                            String pkt = "{\"values\": {\"RPM\": \"" + rpm + "\", "
                                + "\"Current MPH\": \"" + String.format(Locale.US, "%.1f", mph) + "\", "
                                + "\"Miles\": \"" + String.format(Locale.US, "%.3f", miles) + "\", "
                                + "\"Resistance\": \"" + res + "\", "
                                + "\"Incline\": \"" + String.format(Locale.US, "%.1f", inc) + "\", "
                                + "\"Actual Incline\": \"" + String.format(Locale.US, "%.1f", inc) + "\", "
                                + "\"Current Watts\": \"" + (rpm > 0 ? (60 + res * 8) : 0) + "\", "
                                + "\"Hand Pulse\": \"" + pulse + "\", "
                                + "\"Chest Pulse\": \"" + chest + "\", }}";
                            sendFrame(out, pkt);
                        } catch (Exception e) {
                            clients.remove(out);
                        }
                    }
                }
            }
        }});
        tick.setDaemon(true);
        tick.start();

        while (true) {
            final Socket c = ss.accept();
            log("MOCK_ACCEPT " + c.getRemoteSocketAddress());
            sockets.add(c);
            new Thread(new Runnable() { public void run() { handle(c); } }).start();
        }
    }

    static void handleCmd(String c) {
        if (c.length() == 0) return;
        String[] p = c.split("\\s+");
        try {
            if (p[0].equals("rpm")) rpm = Integer.parseInt(p[1]);
            else if (p[0].equals("mph")) mph = Double.parseDouble(p[1]);
            else if (p[0].equals("miles")) miles = Double.parseDouble(p[1]);
            else if (p[0].equals("res")) res = Integer.parseInt(p[1]);
            else if (p[0].equals("pulse")) pulse = Integer.parseInt(p[1]);
            else if (p[0].equals("chest")) chest = Integer.parseInt(p[1]);
            else if (p[0].equals("pause")) paused = true;
            else if (p[0].equals("resume")) paused = false;
            else if (p[0].equals("drop")) {
                synchronized (sockets) { for (Socket s : sockets) try { s.close(); } catch (Exception ignored) {} }
            } else if (p[0].equals("key")) {
                int held = p.length > 2 ? Integer.parseInt(p[2]) : 4;
                pendingKeys.add("{\"values\": {\"key\": {\"code\": \"" + p[1] + "\", \"held\": \"" + held + "\"}, }}");
                if (held >= 0) pendingKeys.add("{\"values\": {\"key\": {\"code\": \"" + p[1] + "\", \"held\": \"-1\"}, }}");
            }
            log("MOCK_CMD " + c + " -> rpm=" + rpm + " mph=" + mph + " miles=" + miles);
        } catch (Exception e) { log("CMD_BAD " + c); }
    }

    static void handle(Socket s) {
        OutputStream out = null;
        try {
            InputStream in = new BufferedInputStream(s.getInputStream());
            out = s.getOutputStream();
            ByteArrayOutputStream hb = new ByteArrayOutputStream();
            int st = 0, b;
            while ((b = in.read()) != -1) {
                hb.write(b);
                if (st == 0 && b == '\r') st = 1;
                else if (st == 1 && b == '\n') st = 2;
                else if (st == 2 && b == '\r') st = 3;
                else if (st == 3 && b == '\n') break;
                else st = (b == '\r') ? 1 : 0;
            }
            String headers = new String(hb.toByteArray(), "UTF-8");
            byte[] key3 = new byte[8];
            int got = 0;
            while (got < 8) { int n = in.read(key3, got, 8 - got); if (n == -1) break; got += n; }
            int n1 = parseKey(headers, "Sec-WebSocket-Key1:");
            int n2 = parseKey(headers, "Sec-WebSocket-Key2:");
            byte[] ci = new byte[16];
            ci[0] = (byte) (n1 >>> 24); ci[1] = (byte) (n1 >>> 16); ci[2] = (byte) (n1 >>> 8); ci[3] = (byte) n1;
            ci[4] = (byte) (n2 >>> 24); ci[5] = (byte) (n2 >>> 16); ci[6] = (byte) (n2 >>> 8); ci[7] = (byte) n2;
            System.arraycopy(key3, 0, ci, 8, 8);
            byte[] md5 = MessageDigest.getInstance("MD5").digest(ci);
            String resp = "HTTP/1.1 101 WebSocket Protocol Handshake\r\nUpgrade: WebSocket\r\nConnection: Upgrade\r\n"
                + "Sec-WebSocket-Origin: *\r\nSec-WebSocket-Location: ws://127.0.0.1/control\r\n\r\n";
            synchronized (out) { out.write(resp.getBytes("UTF-8")); out.write(md5); out.flush(); }
            sendFrame(out, "{\"values\": {\"Machine Type\": \"Elliptical\", \"Model\": \"FreeMotion 845\", "
                + "\"Part Number\": \"SFEL51213.0\", \"Maximum Resistance\": \"24\", \"Minimum Incline\": \"0.0\", "
                + "\"Maximum Incline\": \"20.0\", \"Safety Key\": \"In\", \"Default Units\": \"English\", }}");
            clients.add(out);
            log("MOCK_HANDSHAKE_OK");

            ByteArrayOutputStream fb = new ByteArrayOutputStream();
            boolean inF = false;
            while ((b = in.read()) != -1) {
                if (b == 0x00) { fb.reset(); inF = true; }
                else if (b == 0xFF && inF) {
                    String msg = new String(fb.toByteArray(), "UTF-8");
                    inF = false;
                    log("MOCK_RX " + msg.replace("\n", " "));
                    String r = ex(msg, "Resistance"); if (r != null) try { res = Integer.parseInt(r); } catch (Exception ignored) {}
                    String i = ex(msg, "Incline"); if (i != null) try { inc = Double.parseDouble(i); } catch (Exception ignored) {}
                    String m = ex(msg, "Miles"); if (m != null) try { miles = Double.parseDouble(m); } catch (Exception ignored) {}
                } else if (inF) fb.write(b);
            }
        } catch (Exception e) {
            log("MOCK_ERR " + e);
        } finally {
            if (out != null) clients.remove(out);
            sockets.remove(s);
            try { s.close(); } catch (Exception ignored) {}
            log("MOCK_CLIENT_CLOSED");
        }
    }

    static String ex(String json, String key) {
        String pat = "\"" + key + "\":\"";
        int idx = json.indexOf(pat);
        if (idx < 0) return null;
        int start = idx + pat.length();
        int end = json.indexOf('"', start);
        return end < 0 ? null : json.substring(start, end);
    }

    static void sendFrame(OutputStream out, String payload) throws IOException {
        byte[] bytes = payload.getBytes("UTF-8");
        synchronized (out) { out.write(0x00); out.write(bytes); out.write(0xFF); out.flush(); }
    }

    static int parseKey(String headers, String name) {
        for (String line : headers.split("\r\n")) {
            if (line.toLowerCase(Locale.US).startsWith(name.toLowerCase(Locale.US))) {
                String val = line.substring(name.length()).trim();
                StringBuilder d = new StringBuilder();
                int spaces = 0;
                for (int j = 0; j < val.length(); j++) {
                    char ch = val.charAt(j);
                    if (ch >= '0' && ch <= '9') d.append(ch);
                    else if (ch == ' ') spaces++;
                }
                if (spaces == 0 || d.length() == 0) return 0;
                return (int) (Long.parseLong(d.toString()) / spaces);
            }
        }
        return 0;
    }
}
