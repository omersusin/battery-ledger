# Battery Ledger

Battery Ledger is an Android app that helps you understand why your phone's battery dropped. It reads the battery history Android already keeps on the device and turns it into a clear, at-a-glance answer: what used power, how much of the drop happened while the screen was on, awake with the screen off, or in deep sleep, which apps contributed, and how well the phone slept.

Unlike apps that show only a bare percentage, Battery Ledger combines the battery level trace with screen, awake and charging states on one timeline. You can tap or drag the graph to inspect any moment, see estimated per-app battery use with its component breakdown, review the last sleep stretch and wake reasons, check battery health, temperature and charging behaviour, and compare periods. Per-app numbers are clearly marked as estimates, and missing data is left out rather than guessed.

The app updates itself automatically while you use it: on power changes, battery level changes, while charging, and when you return to it. There are no manual refresh buttons. It has no `INTERNET` permission and keeps all data on your phone; export and share only leave the device when you choose them.

Battery data is read through one of three modes: direct Android permissions granted once over ADB (no root), Shizuku, or root (KernelSU or Magisk).

<p align="center">
  <img src="docs/screenshots/home.png" width="240" alt="Home screen" />
  <img src="docs/screenshots/sleep.png" width="240" alt="Sleep screen" />
  <img src="docs/screenshots/battery.png" width="240" alt="Battery screen" />
</p>

## Features

- Battery level graph with screen-on, awake and deep-sleep states on the same timeline.
- Apps tab with estimated per-app battery use, screen time and open count.
- Sleep tab with the last sleep stretch, wake causes, wakelocks and alarms.
- Battery tab with health, temperature, charging, period comparison, alerts and CSV/JSON export.
- Updates automatically on power changes, battery level changes and while charging. No manual refresh buttons.
- No `INTERNET` permission: data stays on your phone. Nothing is uploaded. Export and share only leave the phone when you choose them.

Per-app battery use is always an estimate. Missing data is left out instead of guessed.

## Setup

Battery Ledger needs one of three ways to read Android's battery stats. Pick the one that matches your phone.

### Direct (no root, one-time ADB setup)

Enable Developer options and USB debugging, connect the phone to a computer, open the app once, then run:

```sh
adb shell pm grant com.pildefteri.app android.permission.DUMP
adb shell pm grant com.pildefteri.app android.permission.BATTERY_STATS
adb shell pm grant com.pildefteri.app android.permission.PACKAGE_USAGE_STATS
adb shell pm grant com.pildefteri.app android.permission.INTERACT_ACROSS_USERS
adb shell appops set com.pildefteri.app GET_USAGE_STATS allow
```

After the first grant, the app reads data directly; no computer is needed again.

### Shizuku

1. Install and start [Shizuku](https://shizuku.rikka.app/).
2. Open Battery Ledger, choose Shizuku and allow the Shizuku permission request.

### Root

1. Allow Battery Ledger in your root manager (KernelSU or Magisk).
2. Open the app. It reads through root and grants itself the direct-mode permissions.

If Retry does not work, force-stop the app and open it again.

## Build

Requirements: JDK 17, Android SDK 37 (platform/build tools), and network access for the Gradle wrapper dependencies.

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

Release builds use your own keystore, kept outside the repository. Add these Gradle properties to `~/.gradle/gradle.properties` (or `.gradle/gradle.properties` on Termux):

```properties
RELEASE_STORE_FILE=/absolute/path/to/your-release.jks
RELEASE_STORE_PASSWORD=...
RELEASE_KEY_ALIAS=...
RELEASE_KEY_PASSWORD=...
```

Then run:

```sh
./gradlew :app:assembleRelease
```

On Termux, if Gradle needs the Termux `aapt2`, set `GRADLE_USER_HOME=$PWD/.gradle` and put `android.aapt2FromMavenOverride=/data/data/com.termux/files/usr/bin/aapt2` in that directory's `gradle.properties`. That file is ignored by git.

## License

[GNU General Public License v3.0](LICENSE)
