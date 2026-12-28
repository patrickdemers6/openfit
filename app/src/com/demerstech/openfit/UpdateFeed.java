package com.demerstech.openfit;

import org.json.JSONObject;

/** Parsed update manifest. Pure logic so it can be unit tested off-device. */
public final class UpdateFeed {
    /** Easy-to-change plain HTTP feed. Must stay http:// for Android 2.2. */
    /** Set at build time from local.properties (update.feed.url). Empty disables checks. */
    public static final String FEED_URL = LocalConfig.FEED_URL;
    public static final long CHECK_INTERVAL_MS = 6L * 60L * 60L * 1000L;

    public final int versionCode;
    public final String versionName;
    public final String url;
    public final String sha256;
    public final String notes;

    public UpdateFeed(int versionCode, String versionName, String url, String sha256, String notes) {
        this.versionCode = versionCode;
        this.versionName = versionName == null ? "" : versionName;
        this.url = url == null ? "" : url;
        this.sha256 = sha256 == null ? "" : sha256.trim().toLowerCase();
        this.notes = notes == null ? "" : notes;
    }

    public static UpdateFeed parse(String json) throws Exception {
        if (json == null) throw new Exception("empty manifest");
        JSONObject o = new JSONObject(json.trim());
        int code = o.getInt("versionCode");
        String name = o.optString("versionName", "");
        String url = o.getString("url");
        String sha = o.getString("sha256");
        String notes = o.optString("notes", "");
        if (url.length() == 0) throw new Exception("missing url");
        if (!isSha256(sha)) throw new Exception("bad sha256");
        if (!url.startsWith("http://")) throw new Exception("url must be plain http");
        return new UpdateFeed(code, name, url, sha, notes);
    }

    public static boolean isNewer(int manifestCode, int installedCode) {
        return manifestCode > installedCode;
    }

    public static boolean isSha256(String sha) {
        if (sha == null) return false;
        String s = sha.trim();
        if (s.length() != 64) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean hex = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
            if (!hex) return false;
        }
        return true;
    }

    public static boolean shaMatches(String expected, String actual) {
        if (!isSha256(expected) || !isSha256(actual)) return false;
        return expected.trim().equalsIgnoreCase(actual.trim());
    }
}
