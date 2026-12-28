# Emulator test harness

Runs openFit in an Android emulator against a mock of the console's control daemon, so flows can be tested without the elliptical.

## What is here

| File | Purpose |
| --- | --- |
| `mockconsole/` | Mock console daemon, packaged as an Android service (`com.demerstech.mockconsole`). It speaks the Hixie-76 WebSocket handshake and sends the same JSON telemetry shape as the console. |
| `build_mock.sh` | Builds `out/mock-console.apk`, signed with a throwaway debug key created in `out/`. |
| `build_test.sh` | Builds a test-only openFit whose console port is 8080, in a temporary copy of the source. |
| `create_avd.sh` | Creates the 800x480 AVD. |
| `tap.sh X Y [hold_ms]` | Tap. These old images have no `input tap`, so taps go through `monkey`. |
| `shot.sh NAME` | Screenshot to `shots/NAME.png` using `adb emu screenrecord screenshot`. `screencap` is not available. |
| `wake.sh` | Wake the screen and dismiss the keyguard. |
| `cmd.sh "rpm 60" ...` | Send commands to the mock through `/mnt/sdcard/mock.cmd`. |

`out/` and `shots/` are gitignored.

## Emulator

The app targets API 8 (Android 2.2). The harness uses the Android 2.3.3 (API 10) x86 system image, which is the closest old image that boots on a current emulator. Download it from:

```
https://dl.google.com/android/repository/sys-img/android/x86-10_r05.zip
```

Unpack it to `$ANDROID_SDK_DIR/system-images/android-10/default/x86/`. You also need `platform-tools` and the emulator.

```bash
bash test/emulator/create_avd.sh openfit_test
$ANDROID_SDK_DIR/emulator/emulator -avd openfit_test -no-snapshot -gpu swiftshader_indirect &
adb wait-for-device
```

Set the screen to landscape 800x480 if the AVD did not pick it up. `create_avd.sh` appends the size to the AVD config.

## Run

```bash
bash test/emulator/build_mock.sh
OPENFIT_CONFIG=local.properties.example bash test/emulator/build_test.sh

adb install -r test/emulator/out/mock-console.apk
adb shell am startservice -n com.demerstech.mockconsole/.MockService
adb install -r test/emulator/out/openFit-test8080.apk
adb shell am start -n com.demerstech.openfit/.MainActivity
```

The mock listens on `127.0.0.1:8080` because an unprivileged app cannot bind port 80. The test APK is signed with the debug key. If a release-signed openFit is already installed, uninstall it first.

`OPENFIT_CONFIG` selects the build configuration. Without it, `build_test.sh` uses `local.properties` if present, otherwise the example.

## Mock commands

```bash
bash test/emulator/cmd.sh "rpm 55" "mph 4.0"   # start pedaling
bash test/emulator/cmd.sh "rpm 0"             # stop pedaling
bash test/emulator/cmd.sh "res 5"             # set resistance
bash test/emulator/cmd.sh "pulse 124"         # grip-sensor heart rate (Hand Pulse)
bash test/emulator/cmd.sh "chest 150"         # set Chest Pulse
bash test/emulator/cmd.sh "drop"              # close client sockets (disconnect)
bash test/emulator/cmd.sh "pause"             # stop sending (daemon down)
bash test/emulator/cmd.sh "resume"
bash test/emulator/cmd.sh "key 102"           # console key event, 102 is the Home key
```

The mock log is `/mnt/sdcard/mock-console.log`.

## Suggested flow checks

- Home selector: openFit tile, iFit tile, Android Settings, Diagnostics.
- Home key from each screen returns to the selector.
- Profiles: select, long-press to edit or rename, add.
- Workout: start, pause, resume, stop. Resistance and incline buttons.
- History: sessions list, weekly and monthly trends, per profile.
- Updates: point `update.feed.url` at a local HTTP server and check the available, downloading, failed, and checksum-mismatch banners.
- Kill the app during a workout and relaunch to check session recovery.
