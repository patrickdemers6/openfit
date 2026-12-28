# FreeMotion 845 / iFit 2.19.5 Machine Control Protocol

Machine control protocol used by openFit on the FreeMotion 845 elliptical (model `SFEL51213.0`, Android 2.2 Froyo / API 8).

## 1. Transport Layer
- **Source:** `com.ifit.android.service.MachineController.connect()`, `com.ifit.android.constant.Global`, `com.strumsoft.phonegap.websocket.WebSocketFactory`, `com.strumsoft.phonegap.websocket.WebSocket`.
- **Architecture:** A local daemon pre-installed in the console's OS image owns the physical USB/serial link to the brainboard and exposes a local WebSocket server on loopback port 80.
- **Endpoint:** `ws://127.0.0.1:80/control` (`Global.HOST_IP = "127.0.0.1"`, `Global.HOST_PORT = "80"`).
- **WebSocket Protocol:** **Hixie-76 (Draft-76)** — **NOT** RFC 6455.
  - `WebSocketFactory.getInstance(listener, url)` hardcodes `WebSocket.Draft.DRAFT76`.
- **Client Handshake (`WebSocket._writeHandshake()`):**
  ```http
  GET /control HTTP/1.1\r\n
  Upgrade: WebSocket\r\n
  Connection: Upgrade\r\n
  Host: 127.0.0.1\r\n
  Origin: *\r\n
  Sec-WebSocket-Key1: <draft76_key1>\r\n
  Sec-WebSocket-Key2: <draft76_key2>\r\n
  \r\n
  <8 random bytes key3>
  ```
  - `_randomKey()` generates a Draft-76 key with `spaces = random(1..12)`, `number = random(1..(4294967295/spaces))`, product `number * spaces` as decimal digits, with random ASCII punctuation (non-digits) and `spaces` space characters inserted.
  - Server responds with HTTP 101 headers ending in `\r\n\r\n` followed by 16-byte MD5 challenge response (or 0 bytes if Draft-75). Note: `WebSocket._readHandshake(byte[])` computes the MD5 digest of `[be32(number1), be32(number2), key3[0..7]]` but does not abort on mismatch.
- **Frame Format (`WebSocket._send()` / `_readFrame()`):**
  - Start byte: `0x00`
  - Payload: UTF-8 encoded JSON string
  - End byte: `0xFF` (`(byte) -1`)
  - No masking, no length prefix, no CRC/checksum at the WebSocket layer (TCP loopback handles integrity).

---

## 2. Keepalive & Reconnect Behavior
- **Source:** `MachineController.timeoutWatcher`, `MachineController.onCreate()`, `MachineController.onReceive()`.
- Server pushes periodic JSON updates and empty heartbeat frames `{}` or `{ }`.
- Client updates `mostRecentReceivedDate = SystemClock.elapsedRealtime()` on every `onReceive()`.
- A scheduled task runs every **5 seconds**; if `elapsedRealtime() - mostRecentReceivedDate > 15000` (15 seconds), the client closes the socket and calls `connect()`.
- Outgoing value changes are coalesced via dirty flags and flushed every **50 ms** (`sendChangedValues`).

---

## 3. Outgoing Commands (Client -> Console Daemon)
- **Source:** `com.ifit.android.vo.MachineValueSetter`, `MachineController.sendChangedValues`.
- **Envelope format:**
  ```json
  {
    "id": "<SystemClock.elapsedRealtime()>",
    "origin": "m1",
    "target": "m2",
    "type": "set",
    "values": {
      "<Key>": "<StringValue>"
    }
  }
  ```
- **Important:** All values inside `"values"` are serialized as **JSON strings** (`Integer.toString(...)`, `Double.toString(...)`, `Values.roundToSignificantFiguresString(..., 1)`, `Boolean.toString(...)`).

### Supported Outgoing Keys (`MachineController.sendChangedValues`)
| JSON Key | Format / Example | Notes |
|---|---|---|
| `"Resistance"` | Integer string, e.g. `"1"` .. `"24"` | Clamped to `[1, maxResistance]` in `setResistance()` (note: `PlaybackService.endWorkout()` passes `0`, which `setResistance()` clamps to `1`). |
| `"Incline"` | 1-decimal string, e.g. `"0.0"`, `"3.5"`, `"15.0"` | Clamped to `[minIncline, maxIncline]`. Sent if the elliptical has a motorized ramp/incline. |
| `"MPH"` | 1-decimal string, e.g. `"0.0"` | Primarily for treadmills; `PlaybackService.endWorkout()` sends `"0.0"`. |
| `"KPH"` | 1-decimal string, e.g. `"0.0"` | Metric speed target. |
| `"Miles"` | Double string, e.g. `"0.0"` | Used to reset machine distance accumulator at workout start/end. |
| `"Kilometers"` | Double string, e.g. `"0.0"` | Used to reset metric distance accumulator at workout start/end. |
| `"Fan Speed"` | Integer string, e.g. `"0"` .. `"5"` | Console fan control (if supported). |
| `"Volume"` | Integer string, e.g. `"0"` .. `maxVolume` | Console audio volume. |
| `"Target Watts"` | Integer string, e.g. `"0"` | Target watts for ergometer mode. |
| `"Target RPM"` | Integer string | Target cadence. |
| `"User Weight"` | Double string (lbs) | Sent via `sendUserWeightToMachine()`. |
| `"Workout Type"` | String, e.g. `"None"` | Sent via `passWorkoutType()`. |
| `"Calibrate Incline"` | Integer string (`1` = run) | Incline calibration trigger. |
| `"Console Tilt"` / `"Console Lift"` | Double string | Motorized console adjustment if equipped. |
| `"Safety Key Disabled"` / `"Safety Zone Disabled"` | `"true"` / `"false"` | Safety config flags. |

---

## 4. Incoming Telemetry (Console Daemon -> Client)
- **Source:** `MachineController.parseUpdate(String)`.
- **Envelope format:** Nested JSON object (the parser skips the first 3 tokens: `{`, top-level field name such as `"values"`, and inner `{`), e.g.:
  ```json
  {"values": {"RPM": "62", "Resistance": "5", "Current MPH": "4.8", "Incline": "3.0", "Hand Pulse": "124", }}
  ```
- **Server Quirk:** The daemon sometimes emits trailing commas before closing braces (`, }}` or `,}}`). `parseUpdate()` explicitly strips them via `.replace(", }}", "}}").replace(",}}", "}}")` before parsing.
- **Heartbeat:** Empty frames `{}` or `{ }` are ignored (still refresh the 15 s watchdog timer).

### Decoded Telemetry & Capability Fields (`MachineController.parseUpdate`)
| JSON Key | Java Type | Notes |
|---|---|---|
| `"Machine Type"` | String | `"Elliptical"`, `"Treadmill"`, `"Bike"`, `"Free Strider"`, `"Steptical"`. |
| `"Model"` | String | Console/machine model name. |
| `"Part Number"` | String | Console part number (logged on first packet). |
| `"Equipment Key"` | String | Equipment identifier. |
| `"Version"` | String | Daemon/console software version. |
| `"Brainboard Version"` | String | Brainboard firmware version. |
| `"Features"` | JSON Array of Strings | Capability flags (e.g. `"FAN"`, `"HAND DETECT"`, `"HEADPHONES"`, `"CONSOLE TILT"`). |
| `"Maximum Resistance"` | int | Max resistance level (e.g. 20, 22, 24). |
| `"Maximum Incline"` | double | Max incline/ramp percent (e.g. 15.0 or 20.0). |
| `"Minimum Incline"` | double | Min incline/ramp percent (e.g. 0.0). |
| `"Maximum MPH"` / `"Maximum KPH"` | double | Max speed. |
| `"Maximum Stride Length"` | double | Max stride length (elliptical). |
| `"Maximum Volume"` | int | Max console volume. |
| `"Default Units"` | String | `"English"` or `"Metric"`. |
| `"RPM"` | int | Live stride rate / cadence (RPM). On ellipticals, `RPM > 0` auto-starts a workout (`hasStartedFromRpm`). |
| `"Current MPH"` | double | Live speed in MPH for **non-Treadmill** machines (Elliptical, Bike, Strider, Steptical). |
| `"Current KPH"` | double | Live speed in KPH for **non-Treadmill** machines. |
| `"MPH"` / `"KPH"` | double | Live speed for **Treadmill** machines. |
| `"Miles"` / `"Kilometers"` | double | Distance reported by brainboard. |
| `"Resistance"` | int | Current resistance level. |
| `"Incline"` | double | Target/commanded incline. |
| `"Actual Incline"` | double | Measured ramp incline (if reported separately). |
| `"Current Watts"` | double | Power output in watts (if supported by board). |
| `"Current Torque"` | int | Torque reading. |
| `"Vertical Meters"` | double | Vertical climb. |
| `"Hand Pulse"` | int | Heart rate (BPM) from the grip sensors. |
| `"Hands Present"` | boolean | Whether hands are detected on pulse grips. |
| `"Fan Speed"` | int | Current fan speed. |
| `"Safety Key"` | String | `"In"` or `"Out"`. |
| `"Total Miles"` / `"Total Time"` | double / String | Lifetime machine odometer. |
| `"key"` | JSON Object | Physical console button event: `{"code": <int>, "held": <int>}` where `held == 0` (just pressed), `-1` (just released), `>0` (held repeat). |

---

## 5. Physical Console Key Codes
- **Source:** `com.ifit.android.constant.MachineKeys`, `com.ifit.android.keys.MachineKey`.
- `1`: `STOP_KEY`
- `2`: `START`
- `3` / `4`: `SPEED_UP` / `SPEED_DOWN`
- `5` / `6`: `INCLINE_UP` / `INCLINE_DOWN`
- `7` / `8`: `RESISTANCE_UP` / `RESISTANCE_DOWN`
- `50..59`: `FAN_UP`, `FAN_DOWN`, `FAN_OFF`, `FAN_MANUAL`, `FAN_AUTO`, `FAN_1..5`
- `1200..1280`: Quick Incline (`1230` = 0%, `1231` = +1%, ..., `1250` = +20%, `1229` = -1%, etc.)
- `1300..1330`: Quick Resistance (`1300` = 0, `1301` = 1, ..., `1324` = 24)

---

## 6. Elliptical Calorie Formula & Workout Behavior
- **Source:** `com.ifit.android.util.Values.calsPerSecElliptical(int rpm, double resistance)`.
- When `rpm == 0`, returns `0.0`.
- Otherwise, scales resistance to a 0–10 model range: `r = (resistance * 10.0) / 22.0`:
  ```
  calsPerSec = (31.0 - 0.15 * r + 0.8146666667 * rpm + 0.0136363636 * r * r + 0.4021333333 * r * rpm) / 600.0
  ```
  (Exact constants from `Values.java`: `A = 30.999999999999993`, `B = -0.14999999999996674`, `C = 0.8146666666666369`, `D = 0.013636363636392137`, `E = -3.2255607554506835E-15`, `F = 0.4021333333333301`.)
- **Distance:** If the brainboard reports `"Miles"` / `"Kilometers"`, use it; otherwise integrate `Current MPH / 3600.0` per second while active.
- **Stop / Cleanup (`PlaybackService.endWorkout()`):**
  - Sends `Miles = "0.0"`, `Kilometers = "0.0"`, `Target Watts = "0"`, `Resistance = "1"` (lowest level), `MPH = "0.0"`, `Workout Type = "None"`.
  - On FreeMotion 845 (inferred), `Incline` can also be returned to `0.0` (or `minIncline`) on stop if ramp incline is supported.

---

## 7. Inferred / To-Verify on Hardware
- **FreeMotion 845 (`SFEL51213.0`) exact capability values:** `maxResistance` (typically 20–24), `minIncline` / `maxIncline` (FreeMotion 845 has a power incline ramp, typically 0%–15% or 0%–20%), and whether `"Current Watts"` and `"Miles"` are populated by the brainboard. All of these are dynamically discovered from the first telemetry packet and logged by openFit's Diagnostics screen.

### Misc / Navigation & Audio Brainboard Keys (values.key)
Physical console navigation keys (including the Home button) are delivered over the WebSocket as `values.key` JSON objects rather than Android `KeyEvent`s:
```json
{"values": {"key": {"code": "102", "held": "0"}}}
```
Parsed in `com.ifit.android.service.MachineController` (`JSON_KEY_CODE_KEY = "key"` -> `MachineKey.parse(...)`) and handled in `com.ifit.android.keys.MiscKeyManager.checkMiscKeys`:
- `100` (`NAV_BACK`): Back
- `101` (`NAV_MENU`): Menu
- `102` (`NAV_HOME`): Physical Home key (iFit navigates to `activity.Landing`)
- `103` (`NAV_KEYPAD`): Keypad
- `200` (`VOLUME_UP`), `201` (`VOLUME_DOWN`), `202` (`MUTE`), `203` (`EQ`), `204` (`SOURCE_SELECT`)
