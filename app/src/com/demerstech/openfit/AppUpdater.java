package com.demerstech.openfit;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Environment;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.io.FileOutputStream;
import java.security.MessageDigest;

/**
 * Saves a pushed APK to /sdcard/openfit/update.apk, verifies SHA-256 and a higher
 * versionCode, then opens the system package installer. Does not install silently.
 */
public class AppUpdater {
    public static File updateFile() {
        File ext = Environment.getExternalStorageDirectory();
        File dir = new File(ext != null ? ext : new File("/sdcard"), "openfit");
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, "update.apk");
    }

    public static String sha256Hex(byte[] data) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] dig = md.digest(data);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < dig.length; i++) {
            int v = dig[i] & 0xFF;
            if (v < 16) sb.append('0');
            sb.append(Integer.toHexString(v));
        }
        return sb.toString();
    }

    public static String sha256File(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        FileInputStream in = new FileInputStream(f);
        try {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        } finally {
            in.close();
        }
        byte[] dig = md.digest();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < dig.length; i++) {
            int v = dig[i] & 0xFF;
            if (v < 16) sb.append('0');
            sb.append(Integer.toHexString(v));
        }
        return sb.toString();
    }

    public static String saveAndVerify(Context ctx, byte[] data, String expectedSha, int announcedVersion) {
        try {
            File out = updateFile();
            FileOutputStream fos = new FileOutputStream(out);
            try {
                fos.write(data);
                fos.flush();
            } finally {
                fos.close();
            }
            String actual = sha256File(out);
            if (expectedSha == null || !actual.equalsIgnoreCase(expectedSha.trim())) {
                return "REJECTED_SHA256";
            }
            PackageManager pm = ctx.getPackageManager();
            PackageInfo archive = pm.getPackageArchiveInfo(out.getAbsolutePath(), 0);
            if (archive == null) return "REJECTED_NOT_APK";
            if (!ctx.getPackageName().equals(archive.packageName)) return "REJECTED_PACKAGE";
            PackageInfo installed = pm.getPackageInfo(ctx.getPackageName(), 0);
            if (archive.versionCode <= installed.versionCode) {
                return "REJECTED_VERSION " + archive.versionCode + "<=" + installed.versionCode;
            }
            if (announcedVersion > 0 && announcedVersion != archive.versionCode) {
                return "REJECTED_VERSION_MISMATCH";
            }
            return "OK " + archive.versionCode;
        } catch (Exception e) {
            return "REJECTED_ERROR " + e.getMessage();
        }
    }

    public static void launchInstaller(Context ctx) {
        launchInstaller(ctx, updateFile());
    }

    public static File updatesDir() {
        File ext = Environment.getExternalStorageDirectory();
        File root = ext != null ? ext : new File("/mnt/sdcard");
        File dir = new File(new File(root, "openFit"), "updates");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    public static File apkForVersion(int versionCode) {
        return new File(updatesDir(), "openFit-" + versionCode + ".apk");
    }

    public static String fetchText(String url) throws Exception {
        HttpURLConnection conn = openHttp(url);
        try {
            InputStream in = conn.getInputStream();
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[2048];
            int n;
            int total = 0;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > 64 * 1024) throw new Exception("manifest too large");
                bos.write(buf, 0, n);
            }
            in.close();
            return new String(bos.toByteArray(), "UTF-8");
        } finally {
            conn.disconnect();
        }
    }

    public static void downloadTo(String url, File dest) throws Exception {
        HttpURLConnection conn = openHttp(url);
        File tmp = new File(dest.getAbsolutePath() + ".part");
        try {
            InputStream in = conn.getInputStream();
            FileOutputStream out = new FileOutputStream(tmp);
            try {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                out.flush();
            } finally {
                out.close();
                in.close();
            }
            if (dest.exists()) dest.delete();
            if (!tmp.renameTo(dest)) throw new Exception("could not save update");
        } finally {
            conn.disconnect();
            if (tmp.exists()) tmp.delete();
        }
    }

    private static HttpURLConnection openHttp(String url) throws Exception {
        if (url == null || !url.startsWith("http://")) throw new Exception("plain HTTP required");
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setInstanceFollowRedirects(false);
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(30000);
        conn.setRequestProperty("User-Agent", "openFit");
        int code = conn.getResponseCode();
        if (code >= 300 && code < 400) {
            String loc = conn.getHeaderField("Location");
            conn.disconnect();
            throw new Exception("redirected to " + loc);
        }
        if (code != 200) {
            conn.disconnect();
            throw new Exception("HTTP " + code);
        }
        return conn;
    }

    public static String verifyDownloaded(Context ctx, File apk, String expectedSha, int announcedVersion) {
        try {
            if (apk == null || !apk.exists()) return "REJECTED_MISSING";
            String actual = sha256File(apk);
            if (!UpdateFeed.shaMatches(expectedSha, actual)) return "REJECTED_SHA256";
            PackageManager pm = ctx.getPackageManager();
            PackageInfo archive = pm.getPackageArchiveInfo(apk.getAbsolutePath(), 0);
            if (archive == null) return "REJECTED_NOT_APK";
            if (!ctx.getPackageName().equals(archive.packageName)) return "REJECTED_PACKAGE";
            PackageInfo installed = pm.getPackageInfo(ctx.getPackageName(), 0);
            if (archive.versionCode <= installed.versionCode) {
                return "REJECTED_VERSION " + archive.versionCode + "<=" + installed.versionCode;
            }
            if (announcedVersion > 0 && announcedVersion != archive.versionCode) {
                return "REJECTED_VERSION_MISMATCH";
            }
            return "OK " + archive.versionCode;
        } catch (Exception e) {
            return "REJECTED_ERROR " + e.getMessage();
        }
    }

    public static void launchInstaller(Context ctx, File apk) {
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(Uri.fromFile(apk), "application/vnd.android.package-archive");
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ctx.startActivity(intent);
    }

}
