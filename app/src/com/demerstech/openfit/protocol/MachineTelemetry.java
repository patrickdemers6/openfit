package com.demerstech.openfit.protocol;

import java.util.ArrayList;
import java.util.List;

public class MachineTelemetry {
    // Machine identity & capabilities
    public String machineType = "Elliptical";
    public String model = "";
    public String partNumber = "";
    public String equipmentKey = "";
    public String version = "";
    public String brainboardVersion = "";
    public String defaultUnits = "English";
    public int maxResistance = 24;
    public double minIncline = 0.0;
    public double maxIncline = 20.0;
    public double maxMph = 12.0;
    public double maxKph = 20.0;
    public double maxStrideLength = 0.0;
    public boolean hasReceivedCapabilities = false;
    public boolean hasInclineReported = false;
    public final List<String> features = new ArrayList<String>();

    // Live workout metrics
    public int rpm = 0;
    public double mph = 0.0;
    public double kph = 0.0;
    public double miles = 0.0;
    public double kilometers = 0.0;
    public boolean hasBoardMiles = false;
    public int resistance = 1;
    public double incline = 0.0;
    public double actualIncline = 0.0;
    public boolean hasActualIncline = false;
    public double watts = 0.0;
    public boolean hasWatts = false;
    public int torque = 0;
    public double verticalMeters = 0.0;
    public int handPulse = 0;
    public boolean handsPresent = false;
    public int fanSpeed = 0;
    public String safetyKey = "In";
    public double totalMiles = 0.0;
    public String totalTime = "";

    public int getBestHeartRate() {
        if (handPulse > 0) return handPulse;
        return 0;
    }

    public String getHeartRateSource() {
        if (handPulse > 0) return "Grip";
        return handsPresent ? "Detecting" : "";
    }

    public boolean supportsIncline() {
        return maxIncline > minIncline || hasInclineReported;
    }

    public synchronized MachineTelemetry copy() {
        MachineTelemetry c = new MachineTelemetry();
        c.machineType = this.machineType;
        c.model = this.model;
        c.partNumber = this.partNumber;
        c.equipmentKey = this.equipmentKey;
        c.version = this.version;
        c.brainboardVersion = this.brainboardVersion;
        c.defaultUnits = this.defaultUnits;
        c.maxResistance = this.maxResistance;
        c.minIncline = this.minIncline;
        c.maxIncline = this.maxIncline;
        c.maxMph = this.maxMph;
        c.maxKph = this.maxKph;
        c.maxStrideLength = this.maxStrideLength;
        c.hasReceivedCapabilities = this.hasReceivedCapabilities;
        c.hasInclineReported = this.hasInclineReported;
        c.features.addAll(this.features);
        c.rpm = this.rpm;
        c.mph = this.mph;
        c.kph = this.kph;
        c.miles = this.miles;
        c.kilometers = this.kilometers;
        c.hasBoardMiles = this.hasBoardMiles;
        c.resistance = this.resistance;
        c.incline = this.incline;
        c.actualIncline = this.actualIncline;
        c.hasActualIncline = this.hasActualIncline;
        c.watts = this.watts;
        c.hasWatts = this.hasWatts;
        c.torque = this.torque;
        c.verticalMeters = this.verticalMeters;
        c.handPulse = this.handPulse;
        c.handsPresent = this.handsPresent;
        c.fanSpeed = this.fanSpeed;
        c.safetyKey = this.safetyKey;
        c.totalMiles = this.totalMiles;
        c.totalTime = this.totalTime;
        return c;
    }
}
