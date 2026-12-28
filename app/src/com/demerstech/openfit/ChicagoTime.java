package com.demerstech.openfit;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** Display times in America/Chicago, including DST. Stored timestamps stay epoch millis. */
public final class ChicagoTime {
    public static final TimeZone ZONE = TimeZone.getTimeZone("America/Chicago");

    private ChicagoTime() {}

    public static Calendar calendar() {
        return Calendar.getInstance(ZONE);
    }

    public static Calendar calendar(long ms) {
        Calendar c = calendar();
        c.setTimeInMillis(ms);
        return c;
    }

    public static String format(long ms, String pattern) {
        SimpleDateFormat fmt = new SimpleDateFormat(pattern, Locale.US);
        fmt.setTimeZone(ZONE);
        return fmt.format(new Date(ms));
    }

    public static boolean sameDay(long aMs, long bMs) {
        Calendar a = calendar(aMs);
        Calendar b = calendar(bMs);
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR)
                && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }

    /** Chicago calendar-day distance from the day of fromMs to the day of toMs. */
    public static int daysBetween(long fromMs, long toMs) {
        long a = startOfDay(fromMs);
        long b = startOfDay(toMs);
        return (int) Math.round((b - a) / 86400000.0);
    }

    public static long startOfDay(long ms) {
        Calendar c = calendar(ms);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    public static String dayGroupLabel(long startMs, long nowMs) {
        if (sameDay(startMs, nowMs)) return "Today";
        Calendar yesterday = calendar(nowMs);
        yesterday.add(Calendar.DAY_OF_YEAR, -1);
        if (sameDay(startMs, yesterday.getTimeInMillis())) return "Yesterday";
        return format(startMs, "EEE, MMM d");
    }

    public static int hourOfDay(long ms) {
        return calendar(ms).get(Calendar.HOUR_OF_DAY);
    }
}
