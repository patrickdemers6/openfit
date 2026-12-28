import com.demerstech.openfit.protocol.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

public class ProtocolTest {
    private static int passed = 0;

    private static void check(boolean cond, String msg) {
        if (!cond) {
            throw new AssertionError("FAIL: " + msg);
        }
        passed++;
    }

    public static void main(String[] args) throws Exception {
        // 1. Outgoing command encoding
        Map<String, String> resVals = MachineProtocol.buildResistanceValues(15, 22);
        String cmd = MachineProtocol.encodeSetCommand(123456L, resVals);
        check(cmd.contains("\"id\":\"123456\""), "id field");
        check(cmd.contains("\"origin\":\"m1\""), "origin=m1");
        check(cmd.contains("\"target\":\"m2\""), "target=m2");
        check(cmd.contains("\"type\":\"set\""), "type=set");
        check(cmd.contains("\"Resistance\":\"15\""), "Resistance=15 as string");

        // Clamping checks
        check("1".equals(MachineProtocol.buildResistanceValues(0, 22).get("Resistance")), "clamp min resistance=1");
        check("22".equals(MachineProtocol.buildResistanceValues(30, 22).get("Resistance")), "clamp max resistance=22");
        check("0.0".equals(MachineProtocol.buildInclineValues(-5.0, 0.0, 20.0).get("Incline")), "clamp min incline=0.0");
        check("15.5".equals(MachineProtocol.buildInclineValues(15.54, 0.0, 20.0).get("Incline")), "format 1 decimal incline");

        // Stop command
        Map<String, String> stopVals = MachineProtocol.buildStopValues(true, 0.0, 15.0);
        check("1".equals(stopVals.get("Resistance")), "stop sets Resistance=1");
        check("0.0".equals(stopVals.get("MPH")), "stop sets MPH=0.0");
        check("0.0".equals(stopVals.get("Incline")), "stop resets Incline=0.0");
        check("None".equals(stopVals.get("Workout Type")), "stop sets Workout Type=None");

        // 2. Incoming telemetry parsing (including trailing comma quirk and key event)
        MachineTelemetry st = new MachineTelemetry();
        String pkt1 = "{\"values\": {\"Machine Type\": \"Elliptical\", \"Model\": \"FreeMotion 845\", "
                + "\"Part Number\": \"345678\", \"Brainboard Version\": \"4.12\", "
                + "\"Maximum Resistance\": \"24\", \"Minimum Incline\": \"0.0\", \"Maximum Incline\": \"20.0\", "
                + "\"Features\": [\"FAN\", \"CHEST PULSE RECEIVER\"], "
                + "\"RPM\": \"64\", \"Current MPH\": \"5.2\", \"MPH\": \"0.0\", "
                + "\"Resistance\": \"8\", \"Incline\": \"4.5\", \"Current Watts\": \"185.0\", "
                + "\"Hand Pulse\": \"128\", \"Chest Pulse\": \"132\", \"Hands Present\": \"true\", "
                + "\"Safety Key\": \"In\", }}";
        MachineProtocol.ParseResult r1 = MachineProtocol.parseTelemetry(pkt1, st);
        check(r1.error == null && r1.updated && !r1.isHeartbeat, "pkt1 parsed cleanly: " + r1.error);
        check("Elliptical".equals(st.machineType), "machineType=Elliptical");
        check("FreeMotion 845".equals(st.model), "model=FreeMotion 845");
        check(st.maxResistance == 24, "maxResistance=24");
        check(Math.abs(st.maxIncline - 20.0) < 0.01, "maxIncline=20.0");
        check(st.rpm == 64, "rpm=64");
        check(Math.abs(st.mph - 5.2) < 0.01, "Elliptical uses Current MPH (5.2), not MPH (0.0)");
        check(st.resistance == 8, "resistance=8");
        check(Math.abs(st.incline - 4.5) < 0.01, "incline=4.5");
        check(st.hasWatts && Math.abs(st.watts - 185.0) < 0.01, "watts=185");
        check(st.getBestHeartRate() == 128 && "Grip".equals(st.getHeartRateSource()), "Heart rate comes from Hand Pulse (grip sensors) only");
        check(st.features.size() == 2, "features array parsed");

        // Heartbeat & key press
        check(MachineProtocol.parseTelemetry("{}", st).isHeartbeat, "empty {} heartbeat");
        check(MachineProtocol.parseTelemetry("{ }", st).isHeartbeat, "spaced { } heartbeat");
        MachineProtocol.ParseResult rk = MachineProtocol.parseTelemetry("{\"values\":{\"key\":{\"code\":\"7\",\"held\":\"0\"},}}", st);
        check(rk.keyEvent != null && rk.keyEvent.code == 7 && rk.keyEvent.held == 0, "key event parsed");

        // 3. Calorie formula
        check(MachineProtocol.calsPerSecElliptical(0, 10) == 0.0, "0 rpm = 0 cals");
        double cps = MachineProtocol.calsPerSecElliptical(60, 11);
        check(cps > 0.15 && cps < 0.50, "reasonable cals/sec at 60 rpm, res 11: " + cps);

        // 4. Workout programs
        WorkoutProgram iv = WorkoutProgram.intervals();
        check(iv.totalDurationSec() == 1200, "intervals = 20 min");
        check(iv.segmentIndexAt(0) == 0, "seg 0 at t=0");
        check(iv.segmentIndexAt(180) == 1, "seg 1 at t=180");
        check(iv.segmentIndexAt(1200) == -1, "finished at t=1200");

        // 5. Live loopback Draft-76 WebSocket test
        ServerSocket ss = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
        int port = ss.getLocalPort();
        final CountDownLatch openLatch = new CountDownLatch(1);
        final CountDownLatch rxLatch = new CountDownLatch(1);
        final CountDownLatch serverGotTx = new CountDownLatch(1);
        final String[] clientReceived = new String[1];
        final String[] serverReceived = new String[1];

        Thread srv = new Thread(new Runnable() {
            public void run() {
                try {
                    Socket s = ss.accept();
                    InputStream in = s.getInputStream();
                    OutputStream out = s.getOutputStream();
                    ByteArrayOutputStream hdr = new ByteArrayOutputStream();
                    int stt = 0, b;
                    while ((b = in.read()) != -1) {
                        hdr.write(b);
                        if (stt == 0 && b == '\r') stt = 1;
                        else if (stt == 1 && b == '\n') stt = 2;
                        else if (stt == 2 && b == '\r') stt = 3;
                        else if (stt == 3 && b == '\n') break;
                        else stt = (b == '\r') ? 1 : 0;
                    }
                    byte[] key3 = new byte[8];
                    int got = 0;
                    while (got < 8) got += in.read(key3, got, 8 - got);
                    String resp = "HTTP/1.1 101 WebSocket Protocol Handshake\r\n"
                            + "Upgrade: WebSocket\r\nConnection: Upgrade\r\n"
                            + "Sec-WebSocket-Origin: *\r\n"
                            + "Sec-WebSocket-Location: ws://127.0.0.1:" + port + "/control\r\n\r\n";
                    out.write(resp.getBytes("UTF-8"));
                    out.write(new byte[16]); // 16-byte challenge response
                    // Send a framed telemetry packet
                    String telem = "{\"values\":{\"RPM\":\"72\",\"Resistance\":\"6\",}}";
                    out.write(0x00);
                    out.write(telem.getBytes("UTF-8"));
                    out.write(0xFF);
                    out.flush();
                    // Read client TX frame
                    ByteArrayOutputStream txBuf = new ByteArrayOutputStream();
                    boolean inF = false;
                    while ((b = in.read()) != -1) {
                        if (b == 0x00) { txBuf.reset(); inF = true; }
                        else if (b == 0xFF && inF) {
                            serverReceived[0] = new String(txBuf.toByteArray(), "UTF-8");
                            serverGotTx.countDown();
                            break;
                        } else if (inF) txBuf.write(b);
                    }
                    s.close();
                    ss.close();
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }
        });
        srv.start();

        Draft76WebSocket ws = new Draft76WebSocket("127.0.0.1", port, "/control", new Draft76WebSocket.Listener() {
            public void onOpen() { openLatch.countDown(); }
            public void onMessage(String text) { clientReceived[0] = text; rxLatch.countDown(); }
            public void onClose(String reason) {}
            public void onError(String message) { System.err.println("WS ERR: " + message); }
            public void onRawLog(String dir, String summary) {}
        });
        ws.connectAsync();
        check(openLatch.await(3, TimeUnit.SECONDS), "WS opened");
        check(rxLatch.await(3, TimeUnit.SECONDS), "WS received server frame");
        MachineTelemetry liveSt = new MachineTelemetry();
        MachineProtocol.parseTelemetry(clientReceived[0], liveSt);
        check(liveSt.rpm == 72 && liveSt.resistance == 6, "WS telemetry decoded (RPM=72, Res=6)");

        String outCmd = MachineProtocol.encodeSetCommand(999L, MachineProtocol.buildResistanceValues(10, 24));
        check(ws.send(outCmd), "WS send returned true");
        check(serverGotTx.await(3, TimeUnit.SECONDS), "Server received TX frame");
        check(serverReceived[0].contains("\"Resistance\":\"10\""), "Server received exact Resistance=10 JSON");
        ws.close();

        System.out.println("ALL " + passed + " PROTOCOL & WEBSOCKET TESTS PASSED!");
    }
}
