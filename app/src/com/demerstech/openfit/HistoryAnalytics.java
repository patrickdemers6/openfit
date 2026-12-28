package com.demerstech.openfit;

import com.demerstech.openfit.protocol.ZoneController;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public final class HistoryAnalytics {
    public static class BarSeries {
        public String[] labels;
        public float[] values;
        public int highlightIndex;
        public int totalSec;
        public double totalMiles;
        public double totalCalories;
        public int workoutCount;
        public String periodLabel;
    }

    public static class PersonalBests {
        public HistoryStore.Session longest;
        public HistoryStore.Session farthest;
        public HistoryStore.Session mostCalories;
        public HistoryStore.Session highestWatts;
    }

    public static BarSeries thisWeek(List<HistoryStore.Session> sessions) {
        BarSeries out = new BarSeries();
        out.labels = new String[] { "Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun" };
        out.values = new float[7];

        Calendar now = ChicagoTime.calendar();
        int dow = now.get(Calendar.DAY_OF_WEEK); // Sun=1, Mon=2 .. Sat=7
        int todayIdx = (dow == Calendar.SUNDAY) ? 6 : (dow - Calendar.MONDAY);
        out.highlightIndex = todayIdx;

        Calendar mon = (Calendar) now.clone();
        mon.set(Calendar.HOUR_OF_DAY, 0);
        mon.set(Calendar.MINUTE, 0);
        mon.set(Calendar.SECOND, 0);
        mon.set(Calendar.MILLISECOND, 0);
        mon.add(Calendar.DAY_OF_YEAR, -todayIdx);
        long weekStartMs = mon.getTimeInMillis();
        Calendar weekEnd = (Calendar) mon.clone();
        weekEnd.add(Calendar.DAY_OF_YEAR, 7);
        long weekEndMs = weekEnd.getTimeInMillis();

        if (sessions != null) {
            for (int i = 0; i < sessions.size(); i++) {
                HistoryStore.Session s = sessions.get(i);
                if (s.startTimeMs >= weekStartMs && s.startTimeMs < weekEndMs) {
                    int idx = ChicagoTime.daysBetween(weekStartMs, s.startTimeMs);
                    if (idx >= 0 && idx < 7) {
                        out.values[idx] += s.durationSec / 60f;
                        out.totalSec += s.durationSec;
                        out.totalMiles += s.distanceMi;
                        out.totalCalories += s.calories;
                        out.workoutCount++;
                    }
                }
            }
        }
        out.periodLabel = "THIS WEEK";
        return out;
    }

    public static BarSeries lastWeeks(List<HistoryStore.Session> sessions, int count) {
        BarSeries out = new BarSeries();
        out.labels = new String[count];
        out.values = new float[count];
        out.highlightIndex = count - 1;

        Calendar now = ChicagoTime.calendar();
        int dow = now.get(Calendar.DAY_OF_WEEK);
        int todayIdx = (dow == Calendar.SUNDAY) ? 6 : (dow - Calendar.MONDAY);
        Calendar thisMon = (Calendar) now.clone();
        thisMon.set(Calendar.HOUR_OF_DAY, 0);
        thisMon.set(Calendar.MINUTE, 0);
        thisMon.set(Calendar.SECOND, 0);
        thisMon.set(Calendar.MILLISECOND, 0);
        thisMon.add(Calendar.DAY_OF_YEAR, -todayIdx);

        long[] starts = new long[count];
        SimpleDateFormat fmt = new SimpleDateFormat("MMM d", Locale.US);
        fmt.setTimeZone(ChicagoTime.ZONE);
        for (int i = 0; i < count; i++) {
            Calendar c = (Calendar) thisMon.clone();
            c.add(Calendar.WEEK_OF_YEAR, -(count - 1 - i));
            starts[i] = c.getTimeInMillis();
            out.labels[i] = fmt.format(c.getTime());
        }
        Calendar weekEnd = ChicagoTime.calendar(starts[count - 1]);
        weekEnd.add(Calendar.DAY_OF_YEAR, 7);
        long endMs = weekEnd.getTimeInMillis();

        if (sessions != null) {
            for (int i = 0; i < sessions.size(); i++) {
                HistoryStore.Session s = sessions.get(i);
                if (s.startTimeMs < starts[0] || s.startTimeMs >= endMs) continue;
                int idx = ChicagoTime.daysBetween(starts[0], s.startTimeMs) / 7;
                if (idx >= 0 && idx < count) {
                    out.values[idx] += s.durationSec / 60f;
                    if (idx == count - 1) {
                        out.totalSec += s.durationSec;
                        out.totalMiles += s.distanceMi;
                        out.totalCalories += s.calories;
                        out.workoutCount++;
                    }
                }
            }
        }
        out.periodLabel = "THIS WEEK";
        return out;
    }

    public static BarSeries lastMonths(List<HistoryStore.Session> sessions, int count) {
        BarSeries out = new BarSeries();
        out.labels = new String[count];
        out.values = new float[count];
        out.highlightIndex = count - 1;

        Calendar now = ChicagoTime.calendar();
        Calendar curMonth = (Calendar) now.clone();
        curMonth.set(Calendar.DAY_OF_MONTH, 1);
        curMonth.set(Calendar.HOUR_OF_DAY, 0);
        curMonth.set(Calendar.MINUTE, 0);
        curMonth.set(Calendar.SECOND, 0);
        curMonth.set(Calendar.MILLISECOND, 0);

        long[] starts = new long[count];
        long[] ends = new long[count];
        SimpleDateFormat fmt = new SimpleDateFormat("MMM", Locale.US);
        fmt.setTimeZone(ChicagoTime.ZONE);
        SimpleDateFormat fullMonth = new SimpleDateFormat("MMMM", Locale.US);
        fullMonth.setTimeZone(ChicagoTime.ZONE);
        for (int i = 0; i < count; i++) {
            Calendar c = (Calendar) curMonth.clone();
            c.add(Calendar.MONTH, -(count - 1 - i));
            starts[i] = c.getTimeInMillis();
            out.labels[i] = fmt.format(c.getTime());
            Calendar next = (Calendar) c.clone();
            next.add(Calendar.MONTH, 1);
            ends[i] = next.getTimeInMillis();
        }
        out.periodLabel = fullMonth.format(curMonth.getTime()).toUpperCase(Locale.US);

        if (sessions != null) {
            for (int i = 0; i < sessions.size(); i++) {
                HistoryStore.Session s = sessions.get(i);
                for (int m = 0; m < count; m++) {
                    if (s.startTimeMs >= starts[m] && s.startTimeMs < ends[m]) {
                        out.values[m] += s.durationSec / 60f;
                        if (m == count - 1) {
                            out.totalSec += s.durationSec;
                            out.totalMiles += s.distanceMi;
                            out.totalCalories += s.calories;
                            out.workoutCount++;
                        }
                        break;
                    }
                }
            }
        }
        return out;
    }

    public static PersonalBests computePRs(List<HistoryStore.Session> sessions, String excludeSessionId) {
        PersonalBests pb = new PersonalBests();
        if (sessions == null) return pb;
        for (int i = 0; i < sessions.size(); i++) {
            HistoryStore.Session s = sessions.get(i);
            if (excludeSessionId != null && excludeSessionId.equals(s.id)) continue;
            if (pb.longest == null || s.durationSec > pb.longest.durationSec) pb.longest = s;
            if (pb.farthest == null || s.distanceMi > pb.farthest.distanceMi) pb.farthest = s;
            if (pb.mostCalories == null || s.calories > pb.mostCalories.calories) pb.mostCalories = s;
            if (pb.highestWatts == null || s.avgWatts > pb.highestWatts.avgWatts) pb.highestWatts = s;
        }
        return pb;
    }

    public static int[] computeZoneSeconds(HistoryStore.Session s, int maxHr) {
        int[] z = new int[5];
        if (s == null || s.samples.isEmpty()) return z;
        for (int i = 0; i < s.samples.size(); i++) {
            int hr = s.samples.get(i).hr;
            int zone = ZoneController.zoneForHr(hr, maxHr);
            if (zone >= 1 && zone <= 5) {
                z[zone - 1]++;
            }
        }
        return z;
    }

    public static String formatHm(int sec) {
        int mins = sec / 60;
        int h = mins / 60;
        int m = mins % 60;
        if (h > 0) return h + "h " + m + "m";
        if (mins > 0) return mins + "m";
        return sec + "s";
    }

    public static String formatShortDate(long ms) {
        if (ms <= 0) return "";
        Calendar now = ChicagoTime.calendar();
        Calendar then = ChicagoTime.calendar();
        then.setTimeInMillis(ms);
        if (now.get(Calendar.YEAR) == then.get(Calendar.YEAR)
                && now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)) {
            return "Today";
        }
        return ChicagoTime.format(ms, "MMM d");
    }
}
