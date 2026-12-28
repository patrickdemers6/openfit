# AGENTS.md

Instructions for AI coding agents and contributors working on openFit.

openFit is an Android app for the FreeMotion 845 elliptical console (Android 2.2 Froyo, API 8, 800x480 landscape). It talks to the console's local control daemon over a Hixie-76 WebSocket at `ws://127.0.0.1:80/control`. See [PROTOCOL.md](PROTOCOL.md) and [INSTALL.md](INSTALL.md).

## Repo layout

| Path | Contents |
| --- | --- |
| `app/src/com/demerstech/openfit/` | App source. `MainActivity.java` is the UI. `protocol/` is the machine protocol. `ui/` holds custom views. |
| `app/res/`, `app/assets/fonts/` | Resources and the Be Vietnam Pro fonts (SIL OFL 1.1, `app/assets/fonts/OFL.txt`). |
| `app/AndroidManifest.xml` | Package id, versionCode, versionName, API 8. |
| `app/build.sh` | Build script. Writes `release/openFit.apk`. |
| `app/test/` | Plain Java unit tests, run on the desktop JVM. |
| `local.properties.example` | Template for the gitignored `local.properties`. |
| `scripts/publish_update.sh` | Publishes an APK and manifest to the update feed. |
| `test/emulator/` | Emulator harness: mock console daemon, helper scripts, AVD setup. |
| `docs/screenshots/` | README screenshots. |
| `mockups/` | HTML UI mockups. |
| `INSTALL.md`, `README.md`, `PROTOCOL.md`, `LICENSE` | Docs and GPL-3.0 license. |

## Prerequisites

The build needs a JDK, `aapt`, `zipalign`, `apksigner`, `d8` from build-tools 35.0.0, Python 3, and the API 8 `android.jar`. `sdkmanager` no longer lists the API 8 platform, so download the archive directly (Linux x86_64):

```bash
sudo apt-get update
sudo apt-get install -y openjdk-21-jdk-headless python3 unzip curl

export ANDROID_SDK_DIR="$PWD/tools/android-sdk"
mkdir -p "$ANDROID_SDK_DIR/platforms" "$ANDROID_SDK_DIR/build-tools"

# API 8 platform (Android 2.2 r3). The archive contains android-2.2_r03-linux/android.jar.
curl -LO https://dl.google.com/android/repository/android-2.2_r03-linux.zip
unzip -q android-2.2_r03-linux.zip
mv android-2.2_r03-linux "$ANDROID_SDK_DIR/platforms/android-8"

# build-tools 35.0.0 (aapt, d8, zipalign, apksigner)
curl -LO https://dl.google.com/android/repository/build-tools_r35_linux.zip
unzip -q build-tools_r35_linux.zip -d "$ANDROID_SDK_DIR/build-tools"
mv "$ANDROID_SDK_DIR/build-tools/android-15" "$ANDROID_SDK_DIR/build-tools/35.0.0" 2>/dev/null || true

export PATH="$ANDROID_SDK_DIR/build-tools/35.0.0:$PATH"
```

The build-tools zip unpacks to a directory named `android-15`. If your copy unpacks under another name, rename that directory to `build-tools/35.0.0`. Check with `ls "$ANDROID_SDK_DIR/build-tools/35.0.0/d8"`.

`app/build.sh` stops with a message naming the missing tool or file if `javac`, `keytool`, `aapt`, `zipalign`, `apksigner`, `python3`, `d8`, or `platforms/android-8/android.jar` is missing.

JDK 17 or 21 both work. The code is compiled with `-source 8 -target 8`.

## Configuration

```bash
cp local.properties.example local.properties
```

Edit `local.properties` for the update feed URL, default profile names, signing key, and publish target. If the file is absent, the build uses the example: no update feed, profiles User 1 through User 6.

## Build

```bash
bash app/build.sh
```

Output: `release/openFit.apk`.

Verify:

```bash
aapt dump badging release/openFit.apk | head -3
apksigner verify --verbose --min-sdk-version 8 release/openFit.apk
sha256sum release/openFit.apk
```

Expect `package: name='com.demerstech.openfit'`, the current `versionCode` and `versionName`, `sdkVersion:'8'`, and `Verified using v1 scheme (JAR signing): true`. Android 2.2 only understands v1 JAR signatures.

Unit tests (desktop JVM). Compile against the generated `LocalConfig` from a build. `ProtocolTest` and `UpdateFeedTest` need a real `org.json` implementation at runtime, because the one in `android.jar` is a stub. This repo keeps one at `tools/lib/json.jar`, which is gitignored with the SDK:

```bash
AJ="$ANDROID_SDK_DIR/platforms/android-8/android.jar"
mkdir -p /tmp/openfit-tests
javac -source 8 -target 8 -bootclasspath "$AJ" -classpath "$AJ" -d /tmp/openfit-tests \
  $(find app/src -name '*.java') /tmp/openfit-compile/gen/com/demerstech/openfit/*.java app/test/*.java
for t in ChicagoTimeTest ProtocolTest UpdateFeedTest ZoneTest; do
  java -cp /tmp/openfit-tests:tools/lib/json.jar "$t"
done
```

Run `app/build.sh` first so `/tmp/openfit-compile/gen` exists.

## Versioning

Before every release, increase both in `app/AndroidManifest.xml`:

- `android:versionCode`: integer, must be strictly greater than the previous release. The updater ignores an APK whose versionCode is not higher than the installed one.
- `android:versionName`: human-readable version, for example `0.5.3`.

## Emulator testing

See [test/emulator/README.md](test/emulator/README.md). Summary:

1. Start an API 10 (Android 2.3) x86 emulator at 800x480. API 10 is the closest image that runs on the current emulator.
2. Build and start the mock console service. It listens on `127.0.0.1:8080`, because an app cannot bind port 80.
3. Build a test APK whose console port is changed to 8080 in a temporary copy of the source.
4. Install it, drive the UI with the tap scripts, and take screenshots.

## Release checklist

1. `versionCode` and `versionName` bumped.
2. `bash app/build.sh` succeeds with the local configuration.
3. Badging and `apksigner verify` pass, package id unchanged.
4. Unit tests pass.
5. Emulator flow tests pass: Home selector and Home key, profile picker and profile edit, workout start/pause/resume/stop, resistance and incline, sessions and trends, update banner states, disconnect and reconnect, process death recovery.
6. Publish with `scripts/publish_update.sh` only when the owner asks for it.
7. Record the APK SHA-256.

## Hard rules

- Never commit `local.properties`, the keystore (`*.keystore`, `*.jks`), signing passwords, relay secrets, or SSH keys.
- Never commit iFit APKs, decompiled iFit code, console logs, or captures.
- Keep the package id `com.demerstech.openfit`. Changing it breaks updates on installed consoles.
- `versionCode` must increase with every release.
- Target API 8. Use only APIs available in Android 2.2 and Java 6 compatible language and library features. No AndroidX, no modern support libraries, no lambdas that need newer desugaring.
- The update feed must be plain `http://`. Android 2.2 cannot use modern TLS.
- Keep iFit installable alongside openFit. Do not add code that uninstalls or disables iFit.
- Heart rate comes from the console telemetry field `"Hand Pulse"` (`MachineTelemetry.handPulse`).
- Do not create a public repository, push, or publish unless the owner asks.
