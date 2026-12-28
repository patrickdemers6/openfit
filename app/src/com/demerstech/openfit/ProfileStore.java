package com.demerstech.openfit;

import android.os.Environment;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

public class ProfileStore {
    public static class Profile {
        public String id;
        public String name;
        public String color;
        public int birthYear;       // 0 = unset
        public double weightLb;     // 0 = unset
        public int maxHrOverride;   // 0 = auto (220 - age, or 190 if birthYear unset)
        public String units;
        public boolean liveMinimal; // false = Dashboard (A), true = Minimal (B)
        public int goalTimeSec;     // default 1200 (20:00); 0 = hidden
        public double goalDistanceMi; // 0 = hidden
        public int goalCalories;    // 0 = hidden

        public String initial() {
            if (name == null || name.length() == 0) return "?";
            return name.substring(0, 1).toUpperCase();
        }
    }

    private static final String[] SEED_COLORS = new String[] {
        "#F9A8D4", "#7CC4FF", "#D6FF4B", "#C4B5FD", "#FDBA74", "#4FD1A5"
    };

    /** Default profiles come from local.properties at build time (see LocalConfig). */
    private static String[][] defaultSeed() {
        String[] ids = LocalConfig.PROFILE_IDS;
        String[] names = LocalConfig.PROFILE_NAMES;
        int n = Math.min(ids.length, names.length);
        String[][] seed = new String[n][3];
        for (int i = 0; i < n; i++) {
            seed[i][0] = ids[i];
            seed[i][1] = names[i];
            seed[i][2] = SEED_COLORS[i % SEED_COLORS.length];
        }
        return seed;
    }

    static String defaultProfileId() {
        return LocalConfig.DEFAULT_PROFILE_ID;
    }

    static String defaultProfileName() {
        String[] ids = LocalConfig.PROFILE_IDS;
        String[] names = LocalConfig.PROFILE_NAMES;
        for (int i = 0; i < ids.length && i < names.length; i++) {
            if (ids[i].equals(LocalConfig.DEFAULT_PROFILE_ID)) return names[i];
        }
        return names.length > 0 ? names[0] : "User";
    }

    private static boolean isOwner(String id) {
        return LocalConfig.OWNER_PROFILE_ID.length() > 0 && LocalConfig.OWNER_PROFILE_ID.equals(id);
    }

    public final List<Profile> profiles = new ArrayList<Profile>();
    public String lastUsedId = LocalConfig.DEFAULT_PROFILE_ID;

    public static File file() {
        File ext = Environment.getExternalStorageDirectory();
        File dir = new File(ext != null ? ext : new File("/sdcard"), "openfit");
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, "profiles.json");
    }

    private static Profile makeDefault(String id, String name, String color) {
        Profile p = new Profile();
        p.id = id;
        p.name = name;
        p.color = color;
        if (isOwner(id)) {
            p.birthYear = LocalConfig.OWNER_BIRTH_YEAR;
            p.weightLb = LocalConfig.OWNER_WEIGHT_LB;
        } else {
            p.birthYear = 0;
            p.weightLb = 0;
        }
        p.maxHrOverride = 0;
        p.units = "imperial";
        p.liveMinimal = false;
        p.goalTimeSec = 1200;
        p.goalDistanceMi = 0.0;
        p.goalCalories = 0;
        return p;
    }

    private static Profile findIn(List<Profile> list, String id, String name) {
        for (int i = 0; i < list.size(); i++) {
            Profile p = list.get(i);
            if (id.equalsIgnoreCase(p.id) || (p.name != null && name.equalsIgnoreCase(p.name))) {
                return p;
            }
        }
        return null;
    }

    public void load() {
        profiles.clear();
        File f = file();
        boolean migrated = false;
        List<Profile> loaded = new ArrayList<Profile>();
        if (f.exists()) {
            try {
                BufferedReader br = new BufferedReader(new FileReader(f));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
                br.close();
                JSONObject root = new JSONObject(sb.toString());
                lastUsedId = root.optString("lastUsedId", LocalConfig.DEFAULT_PROFILE_ID);
                JSONArray arr = root.optJSONArray("profiles");
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject o = arr.getJSONObject(i);
                        Profile p = new Profile();
                        p.id = o.optString("id", "p" + i);
                        p.name = o.optString("name", "Profile");
                        p.color = o.optString("color", "#D6FF4B");
                        p.birthYear = o.optInt("birthYear", isOwner(p.id) ? LocalConfig.OWNER_BIRTH_YEAR : 0);
                        p.weightLb = o.optDouble("weightLb", isOwner(p.id) ? LocalConfig.OWNER_WEIGHT_LB : 0);
                        p.maxHrOverride = o.optInt("maxHrOverride", 0);
                        p.units = o.optString("units", "imperial");
                        p.liveMinimal = o.optBoolean("liveMinimal", false);
                        p.goalTimeSec = o.has("goalTimeSec") ? o.optInt("goalTimeSec", 1200) : 1200;
                        p.goalDistanceMi = o.optDouble("goalDistanceMi", 0.0);
                        p.goalCalories = o.optInt("goalCalories", 0);
                        loaded.add(p);
                    }
                }
            } catch (Exception ignored) {
            }
        } else {
            migrated = true;
        }

        // Ensure all 6 defaults exist in canonical order without duplicating an existing profile or losing custom data
        List<Profile> ordered = new ArrayList<Profile>();
        for (int i = 0; i < defaultSeed().length; i++) {
            String sid = defaultSeed()[i][0];
            String sname = defaultSeed()[i][1];
            String scolor = defaultSeed()[i][2];
            Profile existing = findIn(loaded, sid, sname);
            if (existing != null) {
                ordered.add(existing);
                loaded.remove(existing);
            } else {
                ordered.add(makeDefault(sid, sname, scolor));
                migrated = true;
            }
        }
        // Append any user-created custom profiles
        for (int i = 0; i < loaded.size(); i++) {
            ordered.add(loaded.get(i));
        }
        profiles.addAll(ordered);

        if (find(lastUsedId) == null) {
            lastUsedId = LocalConfig.DEFAULT_PROFILE_ID;
            migrated = true;
        }
        if (migrated) {
            save();
        }
    }

    public void save() {
        try {
            JSONObject root = new JSONObject();
            root.put("lastUsedId", lastUsedId);
            JSONArray arr = new JSONArray();
            for (int i = 0; i < profiles.size(); i++) {
                Profile p = profiles.get(i);
                JSONObject o = new JSONObject();
                o.put("id", p.id);
                o.put("name", p.name);
                o.put("color", p.color);
                o.put("birthYear", p.birthYear);
                o.put("weightLb", p.weightLb);
                o.put("maxHrOverride", p.maxHrOverride);
                o.put("units", p.units);
                o.put("liveMinimal", p.liveMinimal);
                o.put("goalTimeSec", p.goalTimeSec);
                o.put("goalDistanceMi", p.goalDistanceMi);
                o.put("goalCalories", p.goalCalories);
                arr.put(o);
            }
            root.put("profiles", arr);
            FileWriter w = new FileWriter(file());
            w.write(root.toString());
            w.close();
        } catch (Exception ignored) {
        }
    }

    public Profile find(String id) {
        if (id == null) return null;
        for (int i = 0; i < profiles.size(); i++) {
            if (id.equals(profiles.get(i).id)) return profiles.get(i);
        }
        return null;
    }

    public Profile current() {
        Profile p = find(lastUsedId);
        return p != null ? p : profiles.get(0);
    }

    public void select(String id) {
        if (find(id) != null) {
            lastUsedId = id;
            save();
        }
    }

    public Profile add(String name, int birthYear, double weightLb, int maxHr, String units, String color) {
        Profile p = new Profile();
        p.id = "p" + System.currentTimeMillis();
        p.name = name;
        p.birthYear = birthYear;
        p.weightLb = weightLb;
        p.maxHrOverride = maxHr;
        p.units = units;
        p.color = color;
        p.liveMinimal = false;
        p.goalTimeSec = 1200;
        p.goalDistanceMi = 0.0;
        p.goalCalories = 0;
        profiles.add(p);
        save();
        return p;
    }

    public void delete(String id) {
        if (profiles.size() <= 1) return;
        for (int i = 0; i < profiles.size(); i++) {
            if (profiles.get(i).id.equals(id)) {
                profiles.remove(i);
                break;
            }
        }
        if (find(lastUsedId) == null) lastUsedId = profiles.get(0).id;
        save();
    }
}
