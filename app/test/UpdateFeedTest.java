import com.demerstech.openfit.UpdateFeed;

public class UpdateFeedTest {
    static int fails = 0;

    static void ok(String name, boolean cond) {
        if (cond) System.out.println("PASS " + name);
        else { fails++; System.out.println("FAIL " + name); }
    }

    public static void main(String[] args) throws Exception {
        String json = "{\"versionCode\":9,\"versionName\":\"0.5.0\",\"url\":\"http://example.com/openfit/openFit-0.5.0.apk\",\"sha256\":\"0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef\",\"notes\":\"updater\"}";
        UpdateFeed f = UpdateFeed.parse(json);
        ok("parse versionCode", f.versionCode == 9);
        ok("parse versionName", "0.5.0".equals(f.versionName));
        ok("parse url", f.url.startsWith("http://"));
        ok("parse notes", "updater".equals(f.notes));

        ok("newer", UpdateFeed.isNewer(9, 8));
        ok("same not newer", !UpdateFeed.isNewer(8, 8));
        ok("older not newer", !UpdateFeed.isNewer(7, 8));

        String sha = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
        ok("sha match", UpdateFeed.shaMatches(sha, sha.toUpperCase()));
        ok("sha mismatch", !UpdateFeed.shaMatches(sha, "1123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"));
        ok("sha bad length", !UpdateFeed.shaMatches("abc", sha));

        boolean httpsRejected = false;
        try {
            UpdateFeed.parse("{\"versionCode\":9,\"versionName\":\"0.5.0\",\"url\":\"https://example.com/a.apk\",\"sha256\":\"" + sha + "\"}");
        } catch (Exception e) {
            httpsRejected = true;
        }
        ok("https url rejected", httpsRejected);

        if (fails == 0) System.out.println("ALL UPDATE FEED TESTS PASSED");
        else { System.out.println(fails + " FAILED"); System.exit(1); }
    }
}
