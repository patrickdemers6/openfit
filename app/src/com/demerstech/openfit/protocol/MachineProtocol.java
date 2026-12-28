package com.demerstech.openfit.protocol;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Pure-Java encoder/decoder for the iFit 2.19.5 local WebSocket JSON protocol
 * (ws://127.0.0.1:80/control).
 */
public class MachineProtocol {
    // Physical console key codes from com.ifit.android.constant.MachineKeys
    public static final int KEY_STOP = 1;
    public static final int KEY_START = 2;
    public static final int KEY_NAV_BACK = 100;
    public static final int KEY_NAV_MENU = 101;
    public static final int KEY_NAV_HOME = 102;
    public static final int KEY_NAV_KEYPAD = 103;
    public static final int KEY_SPEED_UP = 3;
    public static final int KEY_SPEED_DOWN = 4;
    public static final int KEY_INCLINE_UP = 5;
    public static final int KEY_INCLINE_DOWN = 6;
    public static final int KEY_RESISTANCE_UP = 7;
    public static final int KEY_RESISTANCE_DOWN = 8;
    public static final int KEY_QUICK_INCLINE_MIN = 1200;
    public static final int KEY_QUICK_INCLINE_ZERO = 1230;
    public static final int KEY_QUICK_INCLINE_MAX = 1280;
    public static final int KEY_QUICK_RESISTANCE_MIN = 1300;
    public static final int KEY_QUICK_RESISTANCE_MAX = 1330;

    // Exact calorie polynomial constants from com.ifit.android.util.Values
    private static final double CAL_A = 30.999999999999993d;
    private static final double CAL_B = -0.14999999999996674d;
    private static final double CAL_C = 0.8146666666666369d;
    private static final double CAL_D = 0.013636363636392137d;
    private static final double CAL_E = -3.2255607554506835E-15d;
    private static final double CAL_F = 0.4021333333333301d;
    private static final double CAL_MAX_RES = 22.0d;
    private static final double CAL_MODEL_MAX_RES = 10.0d;

    public static class KeyEventData {
        public final int code;
        public final int held; // 0 = just pressed, -1 = just released, >0 = repeat

        public KeyEventData(int code, int held) {
            this.code = code;
            this.held = held;
        }
    }

    public static class ParseResult {
        public boolean isHeartbeat = false;
        public boolean updated = false;
        public KeyEventData keyEvent = null;
        public String error = null;
    }

    public static String sanitizeIncomingJson(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if (s.equals("{}") || s.equals("{ }")) {
            return "{}";
        }
        // Known console daemon quirk from MachineController.parseUpdate()
        s = s.replace(", }}", "}}").replace(",}}", "}}").replace(", }", "}").replace(",}", "}");
        return s;
    }

    public static String encodeSetCommand(long id, Map<String, String> values) throws JSONException {
        JSONObject root = new JSONObject();
        root.put("id", Long.toString(id));
        root.put("origin", "m1");
        root.put("target", "m2");
        root.put("type", "set");
        JSONObject vals = new JSONObject();
        for (Map.Entry<String, String> entry : values.entrySet()) {
            vals.put(entry.getKey(), entry.getValue());
        }
        root.put("values", vals);
        return root.toString();
    }

    public static String formatOneDecimal(double v) {
        double rounded = Math.round(v * 10.0) / 10.0;
        if (rounded == -0.0) rounded = 0.0;
        return String.format(Locale.US, "%.1f", rounded);
    }

    public static Map<String, String> buildResistanceValues(int level, int maxResistance) {
        int clamped = level;
        int maxR = maxResistance > 0 ? maxResistance : 24;
        if (clamped < 1) clamped = 1;
        if (clamped > maxR) clamped = maxR;
        Map<String, String> m = new LinkedHashMap<String, String>();
        m.put("Resistance", Integer.toString(clamped));
        return m;
    }

    public static Map<String, String> buildInclineValues(double incline, double minIncline, double maxIncline) {
        double clamped = incline;
        if (clamped < minIncline) clamped = minIncline;
        if (clamped > maxIncline) clamped = maxIncline;
        Map<String, String> m = new LinkedHashMap<String, String>();
        m.put("Incline", formatOneDecimal(clamped));
        return m;
    }

    public static Map<String, String> buildStopValues(boolean resetIncline, double minIncline, double maxIncline) {
        Map<String, String> m = new LinkedHashMap<String, String>();
        m.put("Resistance", "1");
        m.put("MPH", "0.0");
        m.put("Miles", "0.0");
        m.put("Kilometers", "0.0");
        m.put("Target Watts", "0");
        m.put("Workout Type", "None");
        if (resetIncline) {
            double safeInc = 0.0;
            if (safeInc < minIncline) safeInc = minIncline;
            if (safeInc > maxIncline) safeInc = maxIncline;
            m.put("Incline", formatOneDecimal(safeInc));
        }
        return m;
    }

    public static ParseResult parseTelemetry(String raw, MachineTelemetry state) {
        ParseResult res = new ParseResult();
        String cleaned = sanitizeIncomingJson(raw);
        if (cleaned.length() == 0 || cleaned.equals("{}")) {
            res.isHeartbeat = true;
            return res;
        }
        try {
            JSONObject root = new JSONObject(cleaned);
            JSONObject valuesObj = null;
            if (root.has("values") && root.optJSONObject("values") != null) {
                valuesObj = root.getJSONObject("values");
            } else {
                // MachineController.parseUpdate() skips the first wrapper object regardless of its name
                Iterator<?> keys = root.keys();
                while (keys.hasNext()) {
                    String k = (String) keys.next();
                    JSONObject nested = root.optJSONObject(k);
                    if (nested != null) {
                        valuesObj = nested;
                        break;
                    }
                }
                if (valuesObj == null) {
                    valuesObj = root;
                }
            }

            synchronized (state) {
                // Process Machine Type first so speed key disambiguation is accurate
                if (valuesObj.has("Machine Type")) {
                    state.machineType = valuesObj.optString("Machine Type", state.machineType);
                    state.hasReceivedCapabilities = true;
                    res.updated = true;
                }
                boolean isTreadmill = "Treadmill".equalsIgnoreCase(state.machineType);

                Iterator<?> it = valuesObj.keys();
                while (it.hasNext()) {
                    String key = (String) it.next();
                    if ("key".equals(key)) {
                        JSONObject kObj = valuesObj.optJSONObject("key");
                        if (kObj != null) {
                            int code = parseIntSafe(kObj.optString("code", "0"), 0);
                            int held = parseIntSafe(kObj.optString("held", "0"), 0);
                            res.keyEvent = new KeyEventData(code, held);
                            res.updated = true;
                        }
                        continue;
                    }
                    if ("Features".equals(key)) {
                        JSONArray arr = valuesObj.optJSONArray("Features");
                        if (arr != null) {
                            state.features.clear();
                            for (int i = 0; i < arr.length(); i++) {
                                state.features.add(arr.optString(i, ""));
                            }
                            state.hasReceivedCapabilities = true;
                            res.updated = true;
                        }
                        continue;
                    }

                    String val = valuesObj.optString(key, "");
                    if ("Model".equals(key)) {
                        state.model = val;
                        state.hasReceivedCapabilities = true;
                        res.updated = true;
                    } else if ("Part Number".equals(key)) {
                        state.partNumber = val;
                        state.hasReceivedCapabilities = true;
                        res.updated = true;
                    } else if ("Equipment Key".equals(key)) {
                        state.equipmentKey = val;
                        res.updated = true;
                    } else if ("Version".equals(key)) {
                        state.version = val;
                        res.updated = true;
                    } else if ("Brainboard Version".equals(key)) {
                        state.brainboardVersion = val;
                        res.updated = true;
                    } else if ("Default Units".equals(key)) {
                        state.defaultUnits = val;
                        res.updated = true;
                    } else if ("Maximum Resistance".equals(key)) {
                        int mr = parseIntSafe(val, state.maxResistance);
                        if (mr > 0) state.maxResistance = mr;
                        state.hasReceivedCapabilities = true;
                        res.updated = true;
                    } else if ("Maximum Incline".equals(key)) {
                        state.maxIncline = parseDoubleSafe(val, state.maxIncline);
                        state.hasInclineReported = true;
                        state.hasReceivedCapabilities = true;
                        res.updated = true;
                    } else if ("Minimum Incline".equals(key)) {
                        state.minIncline = parseDoubleSafe(val, state.minIncline);
                        state.hasInclineReported = true;
                        res.updated = true;
                    } else if ("Maximum MPH".equals(key)) {
                        state.maxMph = parseDoubleSafe(val, state.maxMph);
                        res.updated = true;
                    } else if ("Maximum KPH".equals(key)) {
                        state.maxKph = parseDoubleSafe(val, state.maxKph);
                        res.updated = true;
                    } else if ("Maximum Stride Length".equals(key)) {
                        state.maxStrideLength = parseDoubleSafe(val, state.maxStrideLength);
                        res.updated = true;
                    } else if ("RPM".equals(key)) {
                        state.rpm = parseIntSafe(val, state.rpm);
                        res.updated = true;
                    } else if ("Current MPH".equals(key) && !isTreadmill) {
                        state.mph = parseDoubleSafe(val, state.mph);
                        res.updated = true;
                    } else if ("Current KPH".equals(key) && !isTreadmill) {
                        state.kph = parseDoubleSafe(val, state.kph);
                        res.updated = true;
                    } else if ("MPH".equals(key) && (isTreadmill || !valuesObj.has("Current MPH"))) {
                        state.mph = parseDoubleSafe(val, state.mph);
                        res.updated = true;
                    } else if ("KPH".equals(key) && (isTreadmill || !valuesObj.has("Current KPH"))) {
                        state.kph = parseDoubleSafe(val, state.kph);
                        res.updated = true;
                    } else if ("Miles".equals(key)) {
                        state.miles = parseDoubleSafe(val, state.miles);
                        state.hasBoardMiles = true;
                        res.updated = true;
                    } else if ("Kilometers".equals(key)) {
                        state.kilometers = parseDoubleSafe(val, state.kilometers);
                        res.updated = true;
                    } else if ("Resistance".equals(key)) {
                        state.resistance = parseIntSafe(val, state.resistance);
                        res.updated = true;
                    } else if ("Incline".equals(key)) {
                        state.incline = parseDoubleSafe(val, state.incline);
                        state.hasInclineReported = true;
                        res.updated = true;
                    } else if ("Actual Incline".equals(key)) {
                        state.actualIncline = parseDoubleSafe(val, state.actualIncline);
                        state.hasActualIncline = true;
                        state.hasInclineReported = true;
                        res.updated = true;
                    } else if ("Current Watts".equals(key)) {
                        state.watts = parseDoubleSafe(val, state.watts);
                        state.hasWatts = true;
                        res.updated = true;
                    } else if ("Current Torque".equals(key)) {
                        state.torque = parseIntSafe(val, state.torque);
                        res.updated = true;
                    } else if ("Vertical Meters".equals(key)) {
                        state.verticalMeters = parseDoubleSafe(val, state.verticalMeters);
                        res.updated = true;
                    } else if ("Hand Pulse".equals(key)) {
                        state.handPulse = parseIntSafe(val, state.handPulse);
                        res.updated = true;
                    } else if ("Hands Present".equals(key)) {
                        state.handsPresent = Boolean.parseBoolean(val);
                        res.updated = true;
                    } else if ("Fan Speed".equals(key)) {
                        state.fanSpeed = parseIntSafe(val, state.fanSpeed);
                        res.updated = true;
                    } else if ("Safety Key".equals(key)) {
                        state.safetyKey = val;
                        res.updated = true;
                    } else if ("Total Miles".equals(key)) {
                        state.totalMiles = parseDoubleSafe(val, state.totalMiles);
                        res.updated = true;
                    } else if ("Total Time".equals(key)) {
                        state.totalTime = val;
                        res.updated = true;
                    }
                }
            }
        } catch (Exception e) {
            res.error = e.getMessage();
        }
        return res;
    }

    public static double calsPerSecElliptical(int rpm, double resistance) {
        if (rpm <= 0) return 0.0;
        double r = (resistance * CAL_MODEL_MAX_RES) / CAL_MAX_RES;
        double rpmD = (double) rpm;
        double num = CAL_A
                + (CAL_B * r)
                + (CAL_C * rpmD)
                + (CAL_D * r * r)
                + (CAL_E * rpmD * rpmD)
                + (CAL_F * r * rpmD);
        double res = (num / 60.0) / CAL_MODEL_MAX_RES;
        return res > 0.0 ? res : 0.0;
    }

    private static int parseIntSafe(String s, int def) {
        try {
            return (int) Math.round(Double.parseDouble(s.trim()));
        } catch (Exception e) {
            return def;
        }
    }

    private static double parseDoubleSafe(String s, double def) {
        try {
            return Double.parseDouble(s.trim());
        } catch (Exception e) {
            return def;
        }
    }
}
