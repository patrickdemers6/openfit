package com.demerstech.openfit;

import android.app.ActivityManager;
import android.app.Service;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.IBinder;
import android.os.SystemClock;
import android.util.Log;
import com.demerstech.openfit.protocol.Draft76WebSocket;
import com.demerstech.openfit.protocol.MachineProtocol;
import com.demerstech.openfit.protocol.MachineTelemetry;
import java.util.List;

public class OpenFitGuardService extends Service implements Draft76WebSocket.Listener {
    private static final String TAG = "openFitGuard";
    public static final String EXTRA_SHOW_SELECTOR = "show_selector";
    private static final String IFIT_PKG = "com.ifit.android";
    private static final String OPENFIT_PKG = "com.demerstech.openfit";

    private static volatile boolean allowIfitForeground = false;
    private static volatile boolean allowInstallerForeground = false;
    private static volatile long lastHomeKeyMs = 0;
    /** Grace window after the user picks iFit. HOME relaunches during this window are iFit restarting itself, not the user. */
    private static final long IFIT_GRACE_MS = 90_000L;
    private static volatile long ifitChosenAtMs = 0;
    private static volatile long lastIfitRelaunchMs = 0;

    private Handler handler;
    private Draft76WebSocket ws;
    private final MachineTelemetry scratchTelem = new MachineTelemetry();
    private volatile boolean running = false;
    private volatile boolean wsConnected = false;

    public static void allowInstallerForeground() {
        allowInstallerForeground = true;
        Log.d(TAG, "Allowing package installer in foreground");
    }

    public static void clearInstallerAllowance() {
        allowInstallerForeground = false;
    }

    public static void allowIfitUntilReturn() {
        allowIfitForeground = true;
        ifitChosenAtMs = SystemClock.elapsedRealtime();
        Log.d(TAG, "User chose iFit -> pausing overlay watchdog until openFit returns");
    }

    public static boolean isIfitAllowed() {
        return allowIfitForeground;
    }

    /** True during the 90 s after the user picked iFit, while the allowance is still held. */
    public static boolean inIfitGrace() {
        return allowIfitForeground && (SystemClock.elapsedRealtime() - ifitChosenAtMs) < IFIT_GRACE_MS;
    }

    public static boolean shouldRelaunchIfit() {
        if (!inIfitGrace()) return false;
        long now = SystemClock.elapsedRealtime();
        if (now - lastIfitRelaunchMs < 1500) return false;
        lastIfitRelaunchMs = now;
        return true;
    }

    public static void clearIfitAllowance() {
        if (allowIfitForeground) {
            allowIfitForeground = false;
            Log.d(TAG, "openFit foreground -> re-arming overlay watchdog");
        }
    }

    public static void triggerSelector(final Context ctx, long delayMs, final String reason) {
        long now = SystemClock.elapsedRealtime();
        if (now - lastHomeKeyMs < 800) return;
        lastHomeKeyMs = now;
        allowIfitForeground = false;
        Log.d(TAG, "Triggering selector in " + delayMs + "ms (" + reason + ")");
        Handler h = new Handler(ctx.getMainLooper());
        h.postDelayed(new Runnable() {
            public void run() {
                try {
                    Intent i = new Intent(ctx, MainActivity.class);
                    i.putExtra(EXTRA_SHOW_SELECTOR, true);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                            | Intent.FLAG_ACTIVITY_SINGLE_TOP
                            | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
                    ctx.startActivity(i);
                } catch (Exception e) {
                    Log.w(TAG, "Failed to launch selector: " + e.getMessage());
                }
            }
        }, delayMs);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        handler = new Handler(getMainLooper());
        running = true;
        Log.d(TAG, "OpenFitGuardService created");
        connectWs();
        handler.postDelayed(watchdogTick, 1000);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!running) {
            running = true;
            connectWs();
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        if (handler != null) handler.removeCallbacks(watchdogTick);
        if (ws != null) {
            try { ws.close(); } catch (Exception ignored) {}
            ws = null;
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void connectWs() {
        if (!running) return;
        if (ws != null) {
            try { ws.close(); } catch (Exception ignored) {}
        }
        ws = new Draft76WebSocket("127.0.0.1", 80, "/control", this);
        ws.connectAsync();
    }

    private final Runnable watchdogTick = new Runnable() {
        public void run() {
            if (!running) return;
            try {
                if (!wsConnected) {
                    connectWs();
                }
                checkForegroundTask();
            } catch (Exception e) {
                Log.w(TAG, "Watchdog tick error: " + e.getMessage());
            }
            handler.postDelayed(this, 1000);
        }
    };

    @SuppressWarnings("deprecation")
    private void checkForegroundTask() {
        ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
        if (am == null) return;
        List<ActivityManager.RunningTaskInfo> tasks = am.getRunningTasks(1);
        if (tasks == null || tasks.isEmpty()) return;
        ComponentName top = tasks.get(0).topActivity;
        if (top == null) return;
        String pkg = top.getPackageName();
        if (OPENFIT_PKG.equals(pkg)) {
            // Do not clear the allowance here. iFit's splash restarts itself and Android
            // brings the HOME app (openFit) forward in the gap. During the grace window,
            // put iFit Start back in front instead of leaving the selector up.
            if (shouldRelaunchIfit()) {
                Log.d(TAG, "iFit grace: openFit is foreground after iFit restart -> relaunching iFit Start");
                relaunchIfitStart();
            }
        } else if ("com.android.packageinstaller".equals(pkg)) {
            // System installer must stay in front, same idea as the iFit allowance.
            if (!allowInstallerForeground) {
                Log.d(TAG, "Package installer foreground without update request");
            }
        } else if (IFIT_PKG.equals(pkg)) {
            if (!allowIfitForeground) {
                Log.d(TAG, "Unrequested iFit foreground (" + top.getClassName() + ") -> returning to openFit");
                Intent i = new Intent(this, MainActivity.class);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP
                        | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
                startActivity(i);
            }
        }
    }

    private void relaunchIfitStart() {
        try {
            Intent launch = getPackageManager().getLaunchIntentForPackage(IFIT_PKG);
            if (launch == null) {
                launch = new Intent(Intent.ACTION_MAIN);
                launch.setComponent(new ComponentName(IFIT_PKG, "com.ifit.android.activity.Start"));
            }
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(launch);
        } catch (Exception e) {
            Log.w(TAG, "iFit relaunch failed: " + e.getMessage());
        }
    }

    public void onOpen() {
        wsConnected = true;
        Log.d(TAG, "Guard WS connected to ws://127.0.0.1:80/control");
    }

    public void onMessage(String text) {
        if (text == null || text.indexOf("key") < 0) return;
        MachineProtocol.ParseResult pr = MachineProtocol.parseTelemetry(text, scratchTelem);
        if (pr != null && pr.keyEvent != null) {
            Log.d(TAG, "Guard WS key code=" + pr.keyEvent.code + " held=" + pr.keyEvent.held);
            // Board reports the first Home event with held of a few ms (2..9), never 0.
            // Treat any non-release (held >= 0) as the press; repeats are debounced.
            if (pr.keyEvent.code == MachineProtocol.KEY_NAV_HOME && pr.keyEvent.held >= 0) {
                triggerSelector(this, 500, "board_key_102");
            }
        }
    }

    public void onClose(String reason) {
        wsConnected = false;
    }

    public void onError(String message, Throwable t) {
        wsConnected = false;
    }

    public void onRawTrace(String direction, String summary) {
    }

    @Override public void onRawLog(String direction, String text) {}

    @Override public void onError(String message) {}
}
