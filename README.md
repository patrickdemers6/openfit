# openFit

openFit is a replacement console app for the FreeMotion 845 elliptical. It talks to the machine's local control service and shows live workout graphs, user profiles, and workout history. It runs beside the original iFit app as the console Home screen, with a chooser for openFit or iFit.

![Home selector](docs/screenshots/home-selector.png)

## Features

- Home selector with **openFit** and **iFit** tiles. The console Home key returns here.
- User profiles: pick a profile, add one, and long-press a profile to edit or rename it.
- Workouts: Quick Start, 20-minute Intervals, 20-minute Hills, and an HR Zone program. Start, pause, resume, and stop, with resistance and incline controls.
- Live dashboard and a minimal view, with a rolling watts, heart-rate, and cadence chart.
- Workout summary with heart-rate zones and average heart rate, session list, and weekly and monthly trends with personal bests, per profile.
- Over-the-air updates from a plain HTTP manifest, checked by SHA-256 before the system installer opens.
- Diagnostics, opened by long-pressing the openFit logo or from the selector.

| Live workout | History and trends | Profile picker |
| --- | --- | --- |
| ![Live workout](docs/screenshots/live-workout.png) | ![History trends](docs/screenshots/history-trends.png) | ![Profile picker](docs/screenshots/profile-picker.png) |

## Quick start

- To install on a console, read [INSTALL.md](INSTALL.md).
- To build, test, and release, read [AGENTS.md](AGENTS.md).

## Supported hardware

- FreeMotion 845 elliptical (model SFEL51213.0)
- Console: Android 2.2 Froyo (API 8), landscape 800x480

The Android package id is `com.demerstech.openfit`. Changing it breaks over-the-air updates on installed consoles.

## Build

You need a JDK, the Android SDK platform for API 8, and build-tools with `d8`, `aapt`, `zipalign`, and `apksigner`. Setup commands are in [AGENTS.md](AGENTS.md).

```bash
cp local.properties.example local.properties
# edit local.properties
bash app/build.sh
```

The signed APK is written to `release/openFit.apk`.

If `local.properties` is absent, the build uses `local.properties.example`: no update feed, and default profiles named User 1 through User 6.

Set `ANDROID_SDK_DIR` if the SDK is not at `tools/android-sdk`.

## Configuration

`local.properties` is gitignored. Put deployment-specific values there:

| Key | Meaning |
| --- | --- |
| `update.feed.url` | Plain HTTP URL of the update manifest. Empty disables update checks. Android 2.2 cannot use modern HTTPS. |
| `profile.ids` / `profile.names` | Default profiles created on first launch. |
| `profile.default.id` | Profile selected when none was used before. |
| `profile.owner.id`, `profile.owner.birthYear`, `profile.owner.weightLb` | Optional defaults for one profile. |
| `keystore.path`, `keystore.alias`, `keystore.storepass`, `keystore.keypass` | Release signing. Never commit the keystore or these passwords. |
| `remote.endpoint.file`, `remote.secret.file` | Optional remote-debug relay endpoint and shared secret. |
| `publish.ssh.host`, `publish.base.url`, `publish.container`, `publish.remote.dir` | Used by `scripts/publish_update.sh`. |

## Protocol

See [PROTOCOL.md](PROTOCOL.md) for the local machine-control protocol.

## Disclaimer

openFit is an independent project. It is not affiliated with or endorsed by iFIT Health & Fitness Inc. or FreeMotion Fitness. All trademarks belong to their respective owners.

**Use at your own risk.** Installing openFit modifies the software on your fitness equipment and may void your warranty. The authors and contributors are not responsible for damage to equipment, data loss, or injury. Follow the manufacturer's safety instructions.

openFit is provided "as is", without warranty of any kind. See sections 15 and 16 of the GPL-3.0 `LICENSE`.

## License

openFit is licensed under the GNU General Public License v3.0. See `LICENSE`.

The bundled Be Vietnam Pro fonts are licensed under the SIL Open Font License 1.1. See `app/assets/fonts/OFL.txt`.

## Contributing

Contributions are welcome under GPL-3.0. Read [AGENTS.md](AGENTS.md) first, and run the emulator flow tests in [test/emulator/README.md](test/emulator/README.md) before proposing a release.
