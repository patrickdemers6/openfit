package com.demerstech.openfit;

import android.os.SystemClock;
import com.demerstech.openfit.protocol.Draft76WebSocket;
import com.demerstech.openfit.protocol.MachineProtocol;
import com.demerstech.openfit.protocol.MachineTelemetry;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class MachineClient implements Draft76WebSocket.Listener {
    public static final String DEFAULT_HOST = "127.0.0.1";
    public static final int DEFAULT_PORT = 80;
    public static final String DEFAULT_PATH = "/control";

    public static final int STATE_DISCONNECTED = 0;
    public static final int STATE_CONNECTING = 1;
    public static final int STATE_CONNECTED = 2;

    public interface Callback {
        void onConnectionStateChanged(int state, String detail);
        void onTelemetryUpdated(MachineTelemetry snapshot);
        void onConsoleKey(MachineProtocol.KeyEventData keyEvent);
        void onLogUpdated();
    }

    private final DiagLogger logger;
    private final Callback callback;
    private final MachineTelemetry telemetry = new MachineTelemetry();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();

    private volatile Draft76WebSocket socket;
    private volatile int state = STATE_DISCONNECTED;
    private volatile boolean running = false;
    private volatile long lastRxTimeMs = 0;
    private volatile long txCount = 0;
    private volatile long rxCount = 0;
    private volatile String lastStatusDetail = "Idle";

    private final Object pendingLock = new Object();
    private final Map<String, String> pendingValues = new LinkedHashMap<String, String>();

    public MachineClient(DiagLogger logger, Callback callback) {
        this.logger = logger;
        this.callback = callback;
    }

    public int getState() { return state; }
    public long getTxCount() { return txCount; }
    public long getRxCount() { return rxCount; }
    public String getLastStatusDetail() { return lastStatusDetail; }

    public MachineTelemetry getTelemetrySnapshot() {
        return telemetry.copy();
    }

    public synchronized void start() {
        if (running) return;
        running = true;
        connectNow();
        // Flush pending commands every 50 ms (matches MachineController.sendChangedValues)
        scheduler.scheduleAtFixedRate(new Runnable() {
            public void run() {
                flushPending();
            }
        }, 50, 50, TimeUnit.MILLISECONDS);
        // Watchdog every 5 s: reconnect if >15 s without RX or disconnected
        scheduler.scheduleAtFixedRate(new Runnable() {
            public void run() {
                watchdogTick();
            }
        }, 5, 5, TimeUnit.SECONDS);
    }

    public synchronized void reconnectNow() {
        logger.log("SYS", "Manual reconnect requested");
        closeSocketOnly();
        connectNow();
    }

    private synchronized void connectNow() {
        if (!running) return;
        closeSocketOnly();
        setState(STATE_CONNECTING, "Connecting to ws://" + DEFAULT_HOST + ":" + DEFAULT_PORT + DEFAULT_PATH);
        lastRxTimeMs = SystemClock.elapsedRealtime();
        socket = new Draft76WebSocket(DEFAULT_HOST, DEFAULT_PORT, DEFAULT_PATH, this);
        socket.connectAsync();
    }

    private void closeSocketOnly() {
        Draft76WebSocket s = socket;
        socket = null;
        if (s != null) {
            s.close();
        }
    }

    private void watchdogTick() {
        if (!running) return;
        long age = SystemClock.elapsedRealtime() - lastRxTimeMs;
        if (state == STATE_DISCONNECTED) {
            logger.log("SYS", "Watchdog: disconnected, retrying...");
            connectNow();
        } else if (state == STATE_CONNECTED && age > 15000) {
            logger.log("SYS", "Watchdog: no RX for " + age + "ms (>15s), reconnecting...");
            connectNow();
        } else if (state == STATE_CONNECTING && age > 10000) {
            logger.log("SYS", "Watchdog: connect timeout (" + age + "ms), retrying...");
            connectNow();
        }
    }

    public void queueValues(Map<String, String> values) {
        synchronized (pendingLock) {
            pendingValues.putAll(values);
        }
    }

    public void setResistance(int level) {
        int maxR;
        synchronized (telemetry) {
            maxR = telemetry.maxResistance;
        }
        queueValues(MachineProtocol.buildResistanceValues(level, maxR));
    }

    public void setIncline(double incline) {
        double minI, maxI;
        synchronized (telemetry) {
            minI = telemetry.minIncline;
            maxI = telemetry.maxIncline;
        }
        queueValues(MachineProtocol.buildInclineValues(incline, minI, maxI));
    }

    public void sendStopImmediate() {
        boolean resetInc;
        double minI, maxI;
        synchronized (telemetry) {
            resetInc = telemetry.supportsIncline();
            minI = telemetry.minIncline;
            maxI = telemetry.maxIncline;
        }
        Map<String, String> stopVals = MachineProtocol.buildStopValues(resetInc, minI, maxI);
        synchronized (pendingLock) {
            pendingValues.clear();
            pendingValues.putAll(stopVals);
        }
        flushPending();
    }

    private void flushPending() {
        Map<String, String> batch = null;
        synchronized (pendingLock) {
            if (!pendingValues.isEmpty()) {
                batch = new LinkedHashMap<String, String>(pendingValues);
                pendingValues.clear();
            }
        }
        if (batch == null) return;
        Draft76WebSocket s = socket;
        if (s == null || !s.isConnected()) {
            logger.log("WARN", "Dropped TX (not connected): " + batch.toString());
            return;
        }
        try {
            String json = MachineProtocol.encodeSetCommand(SystemClock.elapsedRealtime(), batch);
            if (s.send(json)) {
                txCount++;
            }
        } catch (Exception e) {
            logger.log("ERR", "Encode TX failed: " + e.getMessage());
        }
    }

    public synchronized void shutdown() {
        if (!running) return;
        logger.log("SYS", "Shutting down MachineClient (commanding stop + lowest resistance)");
        try {
            sendStopImmediate();
        } catch (Exception ignored) {
        }
        running = false;
        scheduler.shutdownNow();
        closeSocketOnly();
        setState(STATE_DISCONNECTED, "Stopped");
    }

    private void setState(int newState, String detail) {
        state = newState;
        lastStatusDetail = detail;
        logger.log("CONN", detail);
        if (callback != null) {
            callback.onConnectionStateChanged(newState, detail);
            callback.onLogUpdated();
        }
    }

    // Draft76WebSocket.Listener
    public void onOpen() {
        lastRxTimeMs = SystemClock.elapsedRealtime();
        setState(STATE_CONNECTED, "Connected to ws://" + DEFAULT_HOST + ":" + DEFAULT_PORT + DEFAULT_PATH);
    }

    public void onMessage(String text) {
        lastRxTimeMs = SystemClock.elapsedRealtime();
        rxCount++;
        MachineProtocol.ParseResult res = MachineProtocol.parseTelemetry(text, telemetry);
        if (res.error != null) {
            logger.log("PARSE_ERR", res.error + " raw=" + text);
        }
        if (res.updated && callback != null) {
            callback.onTelemetryUpdated(telemetry.copy());
        }
        if (res.keyEvent != null && callback != null) {
            logger.log("KEY", "code=" + res.keyEvent.code + " held=" + res.keyEvent.held);
            callback.onConsoleKey(res.keyEvent);
        }
        if (callback != null) {
            callback.onLogUpdated();
        }
    }

    public void onClose(String reason) {
        setState(STATE_DISCONNECTED, "Disconnected: " + reason);
    }

    public void onError(String message) {
        logger.log("ERR", message);
        if (state != STATE_CONNECTED) {
            setState(STATE_DISCONNECTED, "Error: " + message);
        } else if (callback != null) {
            callback.onLogUpdated();
        }
    }

    public void onRawLog(String direction, String summary) {
        // Avoid flooding disk with identical empty {} heartbeats; still log first & every 20th
        if ("RX".equals(direction) && ("{}".equals(summary.trim()) || "{ }".equals(summary.trim()))) {
            if (rxCount % 20 == 0) {
                logger.log("RX", "{} (heartbeat #" + rxCount + ")");
            }
            return;
        }
        logger.log(direction, summary);
    }
}
