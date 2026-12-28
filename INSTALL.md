# Installing openFit on a FreeMotion 845 console

openFit installs alongside the original iFit app. iFit must stay installed and enabled. openFit registers as a Home app, so the console's Home key opens the openFit Home selector, which has an **openFit** tile and an **iFit** tile.

Package id: `com.demerstech.openfit`. Console: FreeMotion 845 (SFEL51213.0), Android 2.2 Froyo, 800x480 landscape.

## Before you start

- Get `openFit.apk`. Build it as described in [AGENTS.md](AGENTS.md), or use a published release APK.
- Know how you will reach the console: a USB stick, or `adb` over your LAN.

## 1. Reach Android Settings

The console normally boots into iFit, which has no Settings entry.

- **If openFit is already installed and is the Home app:** press the console's Home key to open the Home selector, then tap **Android Settings** at the bottom left.
- **If openFit is not installed yet:** open Settings with `adb` (section 3):

```bash
adb shell am start -a android.settings.SETTINGS
```

Network `adb` on port 5555 must already be enabled on the console.

## 2. Allow apps from outside the Market

Android 2.2 calls this **Unknown sources**.

1. Open **Settings**.
2. Open **Applications**.
3. Check **Unknown sources** and confirm.

This is needed for installing from a USB stick and for the in-app updater. `adb install` does not need it.

## 3. Install

### Option A: USB stick

The console mounts a USB drive at `/mnt/usb`.

1. Format the USB stick as FAT32 and copy `openFit.apk` to it.
2. Plug it into the console's USB port.
3. Open a file manager or the browser and browse to the USB drive.
4. Tap `openFit.apk`, then **Install**, then **Open**.

If you cannot open the APK on the console, use `adb`.

### Option B: adb over the LAN

```bash
adb connect <console-ip>:5555
adb devices
adb install -r openFit.apk
adb shell dumpsys package com.demerstech.openfit | grep versionName
```

`-r` reinstalls and keeps app data when the new `versionCode` is the same or higher.

## 4. Make openFit the Home app

1. Press the console's Home key.
2. Android shows a chooser of Home apps. Pick **openFit**.
3. Check **Use by default** (wording varies) so the chooser does not appear every time.

After that, the Home key opens the openFit Home selector:

- **openFit** opens openFit's Home screen.
- **iFit** launches the original iFit app. Pressing Home again returns to the selector.

If the chooser keeps appearing, repeat the steps and make sure the default box is checked.

## 5. First check

- The badge at the top left should read **CONNECTED** once openFit reaches the console's local control service on `127.0.0.1:80`.
- Start a workout, change resistance and incline, then stop it.
- Diagnostics: long-press the **openFit** logo in the top bar, or tap **Diagnostics** on the Home selector. Logs are written under `/mnt/sdcard/openfit/` as `openfit-YYYYMMDD-HHMMSS.log`.

## 6. Over-the-air updates

openFit checks a plain HTTP manifest. Android 2.2 cannot use modern HTTPS, so the feed must be `http://`.

The feed URL is compiled in from `update.feed.url` in `local.properties` at build time. If it is empty, update checks are disabled. openFit checks at startup and every 6 hours. When the manifest has a higher `versionCode`, a banner such as **Update available (v0.5.2)** appears on the Home selector and on Home. Tapping it downloads the APK. You can also use **Check for updates** in Diagnostics.

### Manifest format

`manifest.json`:

```json
{
  "versionCode": 12,
  "versionName": "0.5.3",
  "url": "http://updates.example.com/openfit/openFit-0.5.3.apk",
  "sha256": "<sha256 of the APK>",
  "notes": "What changed"
}
```

| Field | Meaning |
| --- | --- |
| `versionCode` | Integer. The update is offered only if this is greater than the installed `versionCode`. |
| `versionName` | Shown in the banner. |
| `url` | Plain `http://` URL of the APK. |
| `sha256` | Lowercase hex SHA-256 of that APK. |
| `notes` | Optional text. |

### What the console checks before installing

After download, openFit rejects the APK unless all of these hold:

- The SHA-256 of the downloaded file equals `sha256` in the manifest. Otherwise the banner says **Update failed: checksum mismatch**.
- The file is an APK whose package is `com.demerstech.openfit`.
- The APK's `versionCode` is greater than the installed one, and matches the manifest's `versionCode`.

If the checks pass, openFit opens the system package installer. You confirm the install on the console. A failed download shows **Update failed: download error**.

### Publishing

Set these in `local.properties`:

```
publish.ssh.host=<ssh host that can reach the web server>
publish.base.url=http://<your-update-host>/openfit
publish.container=<docker container serving the files>
publish.remote.dir=/data/openfit
```

Then:

```bash
bash app/build.sh
bash scripts/publish_update.sh release/openFit.apk "What changed"
```

The script reads `versionCode` and `versionName` from the APK, computes the SHA-256, writes `manifest.json`, and copies the APK and manifest to the server over SSH. `update.feed.url` must be `publish.base.url` + `/manifest.json`. Bump `versionCode` before every release, or consoles will not see the update.

To host the files yourself, upload `openFit-<version>.apk` and a `manifest.json` in the format above to any plain HTTP server.

## 7. Uninstall and roll back

Profiles and history are stored on shared storage:

| Data | Path on the console |
| --- | --- |
| Profiles | `/mnt/sdcard/openfit/profiles.json` |
| Workout history | `/mnt/sdcard/openfit/history/` (one JSON file per session) |
| In-progress session checkpoint | `/mnt/sdcard/openfit/active-session.json` |
| Diagnostic logs | `/mnt/sdcard/openfit/openfit-*.log` |
| Downloaded updates | `/mnt/sdcard/openFit/updates/` |

`/mnt/sdcard` is the console's internal storage, and `/sdcard` points to the same place.

### Back up first

```bash
adb pull /mnt/sdcard/openfit ./openfit-backup
```

### Roll back to an older APK

Android 2.2 will not install an APK whose `versionCode` is lower than the installed one. Uninstall first. Back up `/mnt/sdcard/openfit` beforehand so profiles and history can be restored:

```bash
adb uninstall com.demerstech.openfit
adb install openFit-<older-version>.apk
adb push ./openfit-backup/openfit /mnt/sdcard/
```

After reinstalling, set openFit as the default Home app again (section 4). The older APK must be signed with the same key as the installed one.

### Stop using openFit as Home

1. Open **Settings**, then **Applications**, then **Manage applications**.
2. Open **openFit** and tap **Clear defaults** if it is shown.
3. Press Home and choose the Home app you want.

## What never to touch

- Do not uninstall, disable, or clear the data of iFit (`com.ifit.android`). openFit's iFit tile launches it, and it is the fallback console app.
- Do not edit or delete iFit's files, including `/mnt/sdcard/iFit/`.
- Do not modify system files or partitions, boot scripts, or `/system`.
- Do not delete `/mnt/sdcard/openfit/` unless you intend to erase profiles and history, and have a backup.
