package com.demerstech.openfit.protocol;

/**
 * HR zone control. Pure Java so it can be unit tested off-device.
 * Zones use max HR = 220 - age unless an override is set (or 190 if birthYear is unset).
 * Z1 <60%, Z2 60-70%, Z3 70-80%, Z4 80-90%, Z5 >=90%.
 */
public class ZoneController {
    public int targetZone = 2;
    public int resistance = 1;
    public int lastAdjustElapsedSec = -1000;
    public static final int ADJUST_INTERVAL_SEC = 20;
    public static final int HARD_MAX_RESISTANCE = 24;
    public static final int GENERIC_MAX_HR = 190;

    public static int ageFromBirthYear(int birthYear, int currentYear) {
        int age = currentYear - birthYear;
        if (age < 5) age = 5;
        if (age > 110) age = 110;
        return age;
    }

    public static int maxHr(int birthYear, int currentYear, int override) {
        if (override > 0) return override;
        if (birthYear <= 0) return GENERIC_MAX_HR;
        return 220 - ageFromBirthYear(birthYear, currentYear);
    }

    public static int zoneForHr(int hr, int maxHr) {
        if (hr <= 0 || maxHr <= 0) return 0;
        double pct = hr / (double) maxHr;
        if (pct < 0.60) return 1;
        if (pct < 0.70) return 2;
        if (pct < 0.80) return 3;
        if (pct < 0.90) return 4;
        return 5;
    }

    public static int zoneLowBpm(int zone, int maxHr) {
        double f;
        if (zone <= 1) f = 0.50;
        else if (zone == 2) f = 0.60;
        else if (zone == 3) f = 0.70;
        else if (zone == 4) f = 0.80;
        else f = 0.90;
        return (int) Math.round(f * maxHr);
    }

    public static int zoneHighBpm(int zone, int maxHr) {
        double f;
        if (zone <= 1) f = 0.60;
        else if (zone == 2) f = 0.70;
        else if (zone == 3) f = 0.80;
        else if (zone == 4) f = 0.90;
        else f = 1.00;
        return (int) Math.round(f * maxHr);
    }

    /**
     * Returns the resistance to command, or -1 if no change should be sent.
     * elapsedSec is workout elapsed seconds.
     */
    public int maybeAdjust(int elapsedSec, int hr, int maxHr, int currentResistance, int machineMaxResistance) {
        resistance = currentResistance;
        if (hr <= 0 || maxHr <= 0) return -1;
        if (elapsedSec - lastAdjustElapsedSec < ADJUST_INTERVAL_SEC) return -1;
        int zone = zoneForHr(hr, maxHr);
        int cap = machineMaxResistance > 0 ? machineMaxResistance : HARD_MAX_RESISTANCE;
        if (cap > HARD_MAX_RESISTANCE) cap = HARD_MAX_RESISTANCE;
        int next = currentResistance;
        if (zone < targetZone) next = currentResistance + 1;
        else if (zone > targetZone) next = currentResistance - 1;
        else return -1;
        if (next < 1) next = 1;
        if (next > cap) next = cap;
        if (next == currentResistance) return -1;
        lastAdjustElapsedSec = elapsedSec;
        resistance = next;
        return next;
    }
}
