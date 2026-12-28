package com.demerstech.openfit;

import android.os.Environment;
import android.util.Log;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;

public class DiagLogger {
    public interface LogSink {
        void onLogLine(String formattedLine);
    }

    private static final String TAG = "openFit";
    private static final int MAX_BUFFER_LINES = 180;

    private final LinkedList<String> lines = new LinkedList<String>();
    private final SimpleDateFormat tsFmt = chicagoFmt("HH:mm:ss.SSS");
    private File logFile;
    private BufferedWriter writer;
    private String logPathDisplay = "(not opened)";
    private volatile LogSink logSink;

    public DiagLogger() {
        openLogFile();
    }

    public static String versionName = "unknown";

    private String appVersion() {
        return versionName;
    }

    public void setLogSink(LogSink sink) {
        this.logSink = sink;
    }

    private static SimpleDateFormat chicagoFmt(String pattern) {
        SimpleDateFormat fmt = new SimpleDateFormat(pattern, Locale.US);
        fmt.setTimeZone(ChicagoTime.ZONE);
        return fmt;
    }

    private synchronized void openLogFile() {
        try {
            File extDir = Environment.getExternalStorageDirectory();
            File dir = new File(extDir != null ? extDir : new File("/sdcard"), "openfit");
            if (!dir.exists()) {
                dir.mkdirs();
            }
            SimpleDateFormat fileFmt = chicagoFmt("yyyyMMdd-HHmmss");
            logFile = new File(dir, "openfit-" + fileFmt.format(new Date()) + ".log");
            writer = new BufferedWriter(new FileWriter(logFile, true));
            logPathDisplay = logFile.getAbsolutePath();
            log("SYS", "openFit v" + appVersion() + " log started: " + logPathDisplay);
        } catch (Exception e) {
            logPathDisplay = "SD write error: " + e.getMessage();
            Log.e(TAG, "Cannot open log file", e);
        }
    }

    public synchronized String getLogPath() {
        return logPathDisplay;
    }

    public void log(String tag, String msg) {
        String line;
        synchronized (this) {
            line = tsFmt.format(new Date()) + " [" + tag + "] " + msg;
            Log.d(TAG, line);
            lines.addLast(line);
            while (lines.size() > MAX_BUFFER_LINES) {
                lines.removeFirst();
            }
            if (writer != null) {
                try {
                    writer.write(line);
                    writer.newLine();
                    writer.flush();
                } catch (Exception e) {
                    Log.w(TAG, "Log write failed: " + e.getMessage());
                }
            }
        }
        LogSink sink = this.logSink;
        if (sink != null && !"REMOTE".equals(tag)) {
            sink.onLogLine(line);
        }
    }

    public synchronized List<String> readFullLogLines() {
        List<String> result = new ArrayList<String>();
        flush();
        if (logFile == null || !logFile.exists()) {
            result.addAll(lines);
            return result;
        }
        BufferedReader br = null;
        try {
            br = new BufferedReader(new FileReader(logFile));
            String l;
            while ((l = br.readLine()) != null) {
                result.add(l);
            }
        } catch (Exception e) {
            result.addAll(lines);
        } finally {
            if (br != null) {
                try { br.close(); } catch (Exception ignored) {}
            }
        }
        return result;
    }

    public synchronized String getRecentText() {
        StringBuilder sb = new StringBuilder();
        for (String s : lines) {
            sb.append(s).append('\n');
        }
        return sb.toString();
    }

    public synchronized void clearBuffer() {
        lines.clear();
    }

    public synchronized void flush() {
        if (writer != null) {
            try {
                writer.flush();
            } catch (Exception ignored) {
            }
        }
    }

    public synchronized void close() {
        if (writer != null) {
            try {
                writer.flush();
                writer.close();
            } catch (Exception ignored) {
            }
            writer = null;
        }
    }
}
