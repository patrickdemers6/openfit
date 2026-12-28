package com.demerstech.openfit.protocol;

public class WorkoutProgram {
    public static class Segment {
        public final String label;
        public final int durationSec;
        public final double resistanceFraction; // 0.0 .. 1.0 of maxResistance
        public final double inclineFraction;    // 0.0 .. 1.0 of incline span

        public Segment(String label, int durationSec, double resistanceFraction, double inclineFraction) {
            this.label = label;
            this.durationSec = durationSec;
            this.resistanceFraction = resistanceFraction;
            this.inclineFraction = inclineFraction;
        }

        public int targetResistance(int maxResistance) {
            int maxR = maxResistance > 0 ? maxResistance : 24;
            int r = (int) Math.round(1 + resistanceFraction * (maxR - 1));
            if (r < 1) r = 1;
            if (r > maxR) r = maxR;
            return r;
        }

        public double targetIncline(double minIncline, double maxIncline) {
            if (maxIncline <= minIncline) return minIncline;
            double raw = minIncline + inclineFraction * (maxIncline - minIncline);
            return Math.round(raw * 2.0) / 2.0; // 0.5% increments
        }
    }

    public final String id;
    public final String name;
    public final String description;
    public final Segment[] segments;

    public WorkoutProgram(String id, String name, String description, Segment[] segments) {
        this.id = id;
        this.name = name;
        this.description = description;
        this.segments = segments;
    }

    public int totalDurationSec() {
        int sum = 0;
        for (int i = 0; i < segments.length; i++) {
            sum += segments[i].durationSec;
        }
        return sum;
    }

    public int segmentIndexAt(int elapsedSec) {
        if (segments.length == 0) return -1;
        int acc = 0;
        for (int i = 0; i < segments.length; i++) {
            acc += segments[i].durationSec;
            if (elapsedSec < acc) return i;
        }
        return -1; // finished
    }

    public int segmentRemainingSec(int elapsedSec) {
        int acc = 0;
        for (int i = 0; i < segments.length; i++) {
            acc += segments[i].durationSec;
            if (elapsedSec < acc) return acc - elapsedSec;
        }
        return 0;
    }

    public static WorkoutProgram manual() {
        return new WorkoutProgram("manual", "Manual", "Free workout — adjust resistance & incline anytime.", new Segment[0]);
    }

    public static WorkoutProgram intervals() {
        Segment[] segs = new Segment[16];
        segs[0] = new Segment("Warm-Up", 180, 0.10, 0.00);
        for (int i = 0; i < 7; i++) {
            segs[1 + i * 2] = new Segment("Push " + (i + 1) + "/7", 60, 0.50, 0.30);
            segs[2 + i * 2] = new Segment("Recover " + (i + 1) + "/7", 60, 0.18, 0.05);
        }
        segs[15] = new Segment("Cool-Down", 180, 0.05, 0.00);
        return new WorkoutProgram("intervals", "20-Min Intervals",
                "3m warm-up, 7x (1m push / 1m recovery), 3m cool-down.", segs);
    }

    public static WorkoutProgram rollingHills() {
        Segment[] segs = new Segment[] {
            new Segment("Warm-Up", 120, 0.10, 0.00),
            new Segment("Climb 1", 120, 0.25, 0.15),
            new Segment("Climb 2", 120, 0.40, 0.30),
            new Segment("Ridge 1", 120, 0.55, 0.45),
            new Segment("Summit", 120, 0.65, 0.55),
            new Segment("Descent 1", 120, 0.35, 0.20),
            new Segment("Climb 3", 120, 0.50, 0.40),
            new Segment("Peak 2", 120, 0.60, 0.50),
            new Segment("Descent 2", 120, 0.25, 0.15),
            new Segment("Cool-Down", 120, 0.05, 0.00)
        };
        return new WorkoutProgram("hills", "20-Min Rolling Hills",
                "10 x 2-minute hill segments ramping resistance & incline.", segs);
    }
}
