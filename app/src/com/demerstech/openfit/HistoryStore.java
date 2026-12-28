package com.demerstech.openfit;

import android.os.Environment;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

public class HistoryStore {
    public static class Sample {
        public int t;
        public int rpm;
        public int hr;
        public double watts;
        public int resistance;
        public double mph;
    }

    public static class Session {
        public String id;
        public String profileId;
        public String profileName;
        public long startTimeMs;
        public String startIso;
        public int durationSec;
        public double distanceMi;
        public double calories;
        public int avgHr;
        public int maxHr;
        public double avgWatts;
        public double avgRpm;
        public String program;
        public final List<Sample> samples = new ArrayList<Sample>();
    }

    public static File dir() {
        File ext = Environment.getExternalStorageDirectory();
        File d = new File(new File(ext != null ? ext : new File("/sdcard"), "openfit"), "history");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static void save(Session s) throws Exception {
        saveTo(s, new File(dir(), s.id + ".json"));
    }

    public static Session readFile(File f) {
        return read(f);
    }

    public static void saveTo(Session s, File dest) throws Exception {
        JSONObject o = new JSONObject();
        o.put("id", s.id);
        o.put("profileId", s.profileId);
        o.put("profileName", s.profileName);
        o.put("startTime", s.startTimeMs);
        o.put("startIso", s.startIso);
        o.put("durationSec", s.durationSec);
        o.put("distanceMi", s.distanceMi);
        o.put("calories", s.calories);
        o.put("avgHr", s.avgHr);
        o.put("maxHr", s.maxHr);
        o.put("avgWatts", s.avgWatts);
        o.put("avgRpm", s.avgRpm);
        o.put("program", s.program);
        JSONArray arr = new JSONArray();
        for (int i = 0; i < s.samples.size(); i++) {
            Sample sm = s.samples.get(i);
            JSONObject so = new JSONObject();
            so.put("t", sm.t);
            so.put("rpm", sm.rpm);
            so.put("hr", sm.hr);
            so.put("watts", sm.watts);
            so.put("resistance", sm.resistance);
            so.put("mph", sm.mph);
            arr.put(so);
        }
        o.put("samples", arr);
        FileWriter w = new FileWriter(dest);
        w.write(o.toString());
        w.close();
    }

    public static List<Session> loadForProfile(String profileId) {
        List<Session> out = new ArrayList<Session>();
        File[] files = dir().listFiles();
        if (files == null) return out;
        for (int i = 0; i < files.length; i++) {
            if (!files[i].getName().endsWith(".json")) continue;
            Session s = read(files[i]);
            if (s != null && (profileId == null || profileId.equals(s.profileId))) out.add(s);
        }
        Collections.sort(out, new Comparator<Session>() {
            public int compare(Session a, Session b) {
                if (a.startTimeMs == b.startTimeMs) return 0;
                return a.startTimeMs < b.startTimeMs ? 1 : -1;
            }
        });
        return out;
    }

    private static Session read(File f) {
        try {
            BufferedReader br = new BufferedReader(new FileReader(f));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            br.close();
            JSONObject o = new JSONObject(sb.toString());
            Session s = new Session();
            s.id = o.optString("id", f.getName());
            s.profileId = o.optString("profileId", "");
            s.profileName = o.optString("profileName", "");
            s.startTimeMs = o.optLong("startTime", 0);
            s.startIso = o.optString("startIso", "");
            s.durationSec = o.optInt("durationSec", 0);
            s.distanceMi = o.optDouble("distanceMi", 0);
            s.calories = o.optDouble("calories", 0);
            s.avgHr = o.optInt("avgHr", 0);
            s.maxHr = o.optInt("maxHr", 0);
            s.avgWatts = o.optDouble("avgWatts", 0);
            s.avgRpm = o.optDouble("avgRpm", 0);
            s.program = o.optString("program", "");
            JSONArray arr = o.optJSONArray("samples");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject so = arr.getJSONObject(i);
                    Sample sm = new Sample();
                    sm.t = so.optInt("t", 0);
                    sm.rpm = so.optInt("rpm", 0);
                    sm.hr = so.optInt("hr", 0);
                    sm.watts = so.optDouble("watts", 0);
                    sm.resistance = so.optInt("resistance", 0);
                    sm.mph = so.optDouble("mph", 0);
                    s.samples.add(sm);
                }
            }
            return s;
        } catch (Exception e) {
            return null;
        }
    }

    public static String isoNow(long ms) {
        return ChicagoTime.format(ms, "yyyy-MM-dd HH:mm");
    }
}
