<div align="center">

# ⚡ FreePPS App

**Charging policy that follows your time and place.**

The companion Android app for the [FreePPS automation module](https://github.com/callmenz/FreePPS-Automation). Toggle PPS from Home, the Quick Settings tile or a status notification, or let schedules and Wi-Fi places switch it for you.

[简体中文](../../README.md) · [Companion module](https://github.com/callmenz/FreePPS-Automation)

[![CI](https://img.shields.io/github/actions/workflow/status/callmenz/FreePPS-Automation-App/ci.yml?branch=main&label=CI&logo=github&style=flat-square)](https://github.com/callmenz/FreePPS-Automation-App/actions/workflows/ci.yml)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white&style=flat-square)](https://developer.android.com/)
[![Kotlin](https://img.shields.io/badge/Language-Kotlin-7F52FF?logo=kotlin&logoColor=white&style=flat-square)](https://kotlinlang.org/)
[![Jetpack Compose](https://img.shields.io/badge/UI-Jetpack%20Compose-4284F4?logo=jetpackcompose&logoColor=white&style=flat-square)](https://developer.android.com/compose)
[![Miuix](https://img.shields.io/badge/Component-Miuix%200.8.8-2563EB?style=flat-square)](https://github.com/compose-miuix-ui/miuix)
[![Apache-2.0](https://img.shields.io/github/license/callmenz/FreePPS-Automation-App?color=blue&style=flat-square)](../../LICENSE)

</div>

---

> [!NOTE]
> **The app edits and syncs; the module executes.** Place detection, scheduling and charging-node writes all live in the FreePPS module. Once a sync succeeds, the app can leave the foreground. Without the module or root access, you can still edit your configuration offline.

## 🎨 Interface preview

<p align="center"><strong>V11 redesign</strong> · Light and dark themes · Home / Tasks / Places / Logs / Settings / Task editor</p>

| Light theme | Dark theme |
| :---: | :---: |
| <a href="../images/ui-v11/FreePPS-UI-v11-redesign.png"><img src="../images/ui-v11/FreePPS-UI-v11-redesign.png" alt="FreePPS V11 interface design: light theme" width="420"></a> | <a href="../images/ui-v11/FreePPS-UI-v11-redesign-dark.png"><img src="../images/ui-v11/FreePPS-UI-v11-redesign-dark.png" alt="FreePPS V11 interface design: dark theme" width="420"></a> |

<p align="center"><sub>Select a mockup to open the full-size image · Wi-Fi networks, places, tasks and logs shown here are sample data</sub><br>
Vector sources: <a href="../images/ui-v11/FreePPS-UI-v11-redesign.svg">light theme SVG</a> · <a href="../images/ui-v11/FreePPS-UI-v11-redesign-dark.svg">dark theme SVG</a></p>

## ✨ Highlights

| Capability | What it gives you |
| :-- | :-- |
| **⏱️ Multi-condition automation** | Schedule, Wi-Fi connection and Wi-Fi disconnection triggers. Scheduled tasks can also require a place, so a rule runs only at the right time and place. |
| **📍 Wi-Fi places, no location permission** | Identify a place by SSID / BSSID. Roaming between access points in the same place only updates the connection information. |
| **🎛️ Control from wherever you are** | Home, the Quick Settings tile and status notifications share one write path. Manual actions, automation, travel mode and manual protection work together. |
| **🔄 Reliable configuration sync** | Tasks, places and settings are stored locally as JSON and synced with version-checked `snapshot` / `apply-all` calls, keeping concurrent writes from overwriting each other. |
| **🗂️ Logs you can act on** | Browse task history, Wi-Fi events and module logs by day; filter, export, share or clear whole days when troubleshooting. |
| **🎨 A native, modern interface** | Built with Kotlin, Jetpack Compose and Miuix, with system, light and dark themes. |

## 📱 Pages and features

The bottom navigation is **Home / Tasks / Places / Settings**.

| Page | What it does |
| :-- | :-- |
| **Home** | PPS status card, notification and root permission checks, manual refresh and usage guidance. |
| **Tasks** | Task list with enable switches, swipe-to-delete and undo. |
| **Task editor** | Name, schedule / Wi-Fi connect / Wi-Fi disconnect trigger, weekdays, time and place pickers, and the lock / pause PPS action. |
| **Places** | Current Wi-Fi, SSID / BSSID details, saved places and add, edit or delete actions. |
| **Settings** | Theme (system / light / dark), travel mode, status notification, diagnostics, version and open-source links. Travel mode pauses scheduled and Wi-Fi tasks; manual controls and the tile still work. |
| **Notifications and tile** | Toggle, refresh or turn PPS off from the Quick Settings tile or status notification. The notification is off by default, and the tile keeps working without it. |

A Wi-Fi task runs its connect action when you enter the place. Roaming to another access point in the same place only updates connection information; the disconnect action is driven by a disconnection event.

## 🔄 Configuration sync and recovery

Tasks and places are stored locally as JSON. On first launch, the app tries to import tasks, places and settings from `/data/adb/freepps/`. If that first read fails, automatic export is suspended. After restoring root access or the module, reopen the app, return it to the foreground or refresh Home.

Rapid edits are combined and exported in order. The app prefers `control.sh snapshot` and submits all three payloads together with `apply-all <version>`, so the module rejects a stale revision if another write happened in between. When an older module lacks `snapshot`, the app can fall back to reading the three legacy files; that compatibility path has no revision check. If the previous export was not confirmed, the next sync checks again even when the local configuration has not changed.

Sync preserves the module's `manual_protect` setting and merges historical BSSIDs only when both the **place ID and SSID match**. Manual protection defaults to 60 seconds; the app has no separate duration setting.

## 🩺 Notifications and diagnostics

- **📡 Status notification not showing?** Check the status notification switch in Settings. Android 13 and newer also requires notification permission. Both the app notifications and status notification categories must be enabled; select a restricted item to open the matching system settings.
- **⏰ Task did not run?** Open **Settings → Diagnostics → Automatic task logs** and compare task history with Wi-Fi events. `already` means PPS was already in the target state. When the listener is not running, the Wi-Fi information shown is the last recorded value.
- **📜 Logs did not change?** Return to the foreground or refresh manually. The log screen always covers the last 7 days (today plus the previous six); pick a date to see only that day. A failed refresh keeps the last successful data and shows a warning; a successful empty read clears the list. Per-day module files are read first, and legacy `task_history.log(.1)` and `wifi_events.log(.1)` lines are merged in. Export the selected day from the top bar, or use Manage to export or delete whole days. Long-press to copy a raw line. **Redact Wi-Fi names and addresses before sharing.**

## ⚠️ Limitations

- Controlling PPS or running automatic tasks requires **root access and the companion module**. Changes stored only in the app take effect after a successful sync.
- Up to **500 tasks** and **500 places**; each configuration payload is limited to **400,000 Base64 characters**.
- Strict BSSID matching requires at least one BSSID. A Wi-Fi task needs a valid place before it can be enabled.

<a id="build-and-debug"></a>

## 🛠️ Build and debug

| Item | Version |
| :-- | :-- |
| JDK | 17 |
| Gradle | 9.9.3 |
| Android Gradle Plugin | 9.5.3 |
| Kotlin Compose plugin | 2.5.0 |
| Compose BOM | 2026.12.00 |
| Miuix | 0.8.8 |
| compileSdk / targetSdk / minSdk | 37.2 / 35 / 26 |

This checkout includes only `gradle-wrapper.properties`. From the repository root, use a local Gradle 9.9.3 installation to build the Debug APK and run the JVM unit tests.

```bash
gradle :app:assembleDebug
gradle :app:testDebugUnitTest
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Running tests offline also needs local caches of `junit:junit:4.13.2` and `org.json:json:20240303`.

### Packages and signing

- Release builds use `me.freepps.tile` and require a complete local `keystore.properties` at the repository root. Keep signing configuration and keys out of version control.
- Debug builds use `me.freepps.tile.dev` and can coexist with release. The two apps keep separate local settings and operate the same module.

### GitHub Releases

- Release tags must exactly match `<versionCode>-<versionName>`, for example `2026121705-1.7.6.121705`. The workflow checks the tag against `app/build.gradle.kts` and the final APK metadata.
- Pushing a matching version tag builds and publishes a Release. Manually running the `Release` workflow from `main` with the same tag creates a draft Release for the checked-out `main` commit.
- Configure these repository Actions secrets: `FREEPPS_RELEASE_KEYSTORE_BASE64`, `FREEPPS_RELEASE_STORE_PASSWORD`, `FREEPPS_RELEASE_KEY_ALIAS` and `FREEPPS_RELEASE_KEY_PASSWORD`. Keep the Base64 keystore on one line. The signing key is written to a temporary file for the build and removed afterward.
- Each Release includes the signed `FreePPS-App_v<versionName>.apk` and a matching `.sha256` sidecar. The signing key must remain the same as previous official builds or Android will reject in-place upgrades.

### Debug CLI v2

The receiver and debug tools are compiled only in `app/src/debug`. Callers must hold `android.permission.DUMP`. On an authorized debug device, confirm the API version with the read-only `version` command.

```sh
adb shell am broadcast -n me.freepps.tile.dev/me.freepps.tile.DebugCommandReceiver \
  -a me.freepps.tile.DEBUG_COMMAND --es cmd version
adb shell run-as me.freepps.tile.dev cat files/debug_cli/result.txt
```

Send one request at a time. The result is written inside the app and shows `RUNNING|v2|version` while it is in progress. Wait for the file to update; a successful result includes `OK|v2|version`, `debugApi=2` and the final `END|OK|0`. On failure, inspect `ERR|<code>|<message>`. Use `help` in place of `version` to list all commands.

`config` shows local preferences and `task-list` reads module tasks. The following two commands require matching module support, and **either can change the actual PPS state**.

- `task-recheck` asks the module to re-evaluate due scheduled tasks.
- `task-run` tests a task selected with `--es arg <task-id>` directly, bypassing enable state, weekday, time, place and trigger type. Module disable, travel mode and manual protection still apply, and the saved configuration is left unchanged.

## 🌱 Open source and credits

This project builds on the following work:

| Project | Role | License |
| :-- | :-- | :-- |
| [Seyud/FreePPS_app](https://github.com/Seyud/FreePPS_app) | Original app | Apache-2.0 |
| [Seyud/FreePPS](https://github.com/Seyud/FreePPS) | Original module | GPL-3.0 |
| [callmenz/FreePPS-Automation-App](https://github.com/callmenz/FreePPS-Automation-App) | This repository | Apache-2.0 |
| [callmenz/FreePPS-Automation](https://github.com/callmenz/FreePPS-Automation) | Companion module | GPL-3.0 |

Original author: Seyud. Module thanks: Coolapk @低线阻狂魔 and @花橋桥 for providing charging nodes.

This repository keeps the Apache License 2.0; see [LICENSE](../../LICENSE). The FreePPS module is a separate GPL-3.0 repository, and the two components collaborate through process and file interfaces without sharing code.

## ⚠️ Disclaimer

> Unlocking PPS, root access and writes to system charging nodes carry risk. They can change charging policy, disable stock fast charging or cause device problems. Understand the risks before proceeding; this project is not responsible for device damage, data loss or warranty issues.

---

<div align="center">
<sub>If FreePPS helps you, consider giving it a ⭐</sub>
</div>
