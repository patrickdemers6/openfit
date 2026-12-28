import com.demerstech.openfit.ChicagoTime;
import java.util.Calendar;
import java.util.TimeZone;

public class ChicagoTimeTest {
    static int fails = 0;

    static long utc(int y, int mo, int d, int h, int mi) {
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        c.clear();
        c.set(y, mo - 1, d, h, mi, 0);
        return c.getTimeInMillis();
    }

    static void eq(String name, String got, String want) {
        if (want.equals(got)) System.out.println("PASS " + name);
        else {
            fails++;
            System.out.println("FAIL " + name + " got=" + got + " want=" + want);
        }
    }

    public static void main(String[] args) {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));

        // 2026-12-28 05:00 UTC = 2026-12-27 23:00 CST
        long session = utc(2026, 12, 28, 5, 0);
        // 2026-12-28 07:00 UTC = 2026-12-28 01:00 CST
        long now = utc(2026, 12, 28, 7, 0);
        eq("utc midnight boundary is Yesterday in Chicago",
                ChicagoTime.dayGroupLabel(session, now), "Yesterday");

        // Same Chicago evening: 2026-12-28 02:00 UTC = Dec 27 20:00 CST
        // now 2026-12-28 04:00 UTC = Dec 27 22:00 CST -> Today
        eq("same Chicago day across UTC date",
                ChicagoTime.dayGroupLabel(utc(2026, 12, 28, 2, 0), utc(2026, 12, 28, 4, 0)), "Today");

        // Older than yesterday in Chicago: 2026-12-27 05:00 UTC = Dec 26 23:00 CST
        eq("older day uses Chicago date",
                ChicagoTime.dayGroupLabel(utc(2026, 12, 27, 5, 0), now), "Sat, Dec 26");

        eq("session clock is Central",
                ChicagoTime.format(session, "h:mm a"), "11:00 PM");
        eq("session date is Central",
                ChicagoTime.format(session, "yyyy-MM-dd HH:mm"), "2026-12-27 23:00");

        // DST: 2026-07-04 04:30 UTC = 2026-07-03 23:30 CDT
        eq("summer time uses CDT",
                ChicagoTime.format(utc(2026, 7, 4, 4, 30), "yyyy-MM-dd h:mm a"), "2026-07-03 11:30 PM");

        if (fails == 0) System.out.println("ALL CHICAGO TIME TESTS PASSED");
        else {
            System.out.println(fails + " CHICAGO TIME TESTS FAILED");
            System.exit(1);
        }
    }
}
