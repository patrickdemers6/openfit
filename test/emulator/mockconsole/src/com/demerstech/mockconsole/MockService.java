package com.demerstech.mockconsole;
import android.app.Service;
import android.content.Intent;
import android.os.IBinder;
import android.util.Log;
public class MockService extends Service {
    static boolean started = false;
    public IBinder onBind(Intent i) { return null; }
    public int onStartCommand(Intent i, int f, int id) {
        synchronized (MockService.class) {
            if (!started) {
                started = true;
                Thread t = new Thread(new Runnable() { public void run() {
                    try { MockConsoleServer2.main(new String[0]); } catch (Throwable e) { Log.e("MockConsole", "died", e); }
                }});
                t.start();
            }
        }
        return START_STICKY;
    }
}
