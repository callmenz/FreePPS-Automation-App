# FreePPS App

**English** | [简体中文](../../README.md)

This Android app manages the [FreePPS automation module](https://github.com/callmenz/FreePPS-Automation). The app stores tasks and places locally as JSON. The module runs the schedule, watches Wi-Fi events and writes the charging state. Once the configuration has synced, the app can leave the foreground.

## Interface preview

The **V11 redesign** is available in light and dark themes. The mockups cover Home, Tasks, Places, automatic task logs, Settings and task editing. Wi-Fi networks, places, tasks and logs in the mockups are sample data.

| Light theme | Dark theme |
| :---: | :---: |
| <a href="../images/ui-v11/FreePPS-UI-v11-redesign.png"><img src="../images/ui-v11/FreePPS-UI-v11-redesign.png" alt="FreePPS V11 interface design: light theme" width="420"></a> | <a href="../images/ui-v11/FreePPS-UI-v11-redesign-dark.png"><img src="../images/ui-v11/FreePPS-UI-v11-redesign-dark.png" alt="FreePPS V11 interface design: dark theme" width="420"></a> |

Select a mockup to open the full-size image. Vector sources: [light theme SVG](../images/ui-v11/FreePPS-UI-v11-redesign.svg) · [dark theme SVG](../images/ui-v11/FreePPS-UI-v11-redesign-dark.svg).

## Set up automation

1. Install the companion module on a supported rooted device. Check root access on **Home**. Notification access is optional.
2. On **Places**, save the current Wi-Fi network. A place can match by SSID alone and collect access points, or require a known BSSID. Strict matching requires at least one BSSID.
3. On **Tasks**, choose a schedule, Wi-Fi place entry or disconnection, the weekdays and an action. **Lock** enables public PPS. **Pause** requests a return to the stock policy. A scheduled task can also require a place. Roaming between access points in the same place does not trigger a new entry.
4. Use **Settings** to switch the theme or enable travel mode. Travel mode pauses automatic tasks. The home switch and Quick Settings tile still work.

## Configuration and recovery

The app first tries to import tasks, places and settings from `/data/adb/freepps/`. If root is unavailable or the initial import fails, automatic export is suspended. After restoring access, reopen the app, return to the foreground or refresh Home. You can edit locally while offline. Check the module logs before assuming a change has taken effect.

The app combines rapid edits and serializes exports. It reads `control.sh snapshot` and submits all three payloads with `apply-all <version>`. A stale revision is rejected. The app can read the legacy files when the module lacks `snapshot`. That path has no revision check. The app preserves the module's `manual_protect` setting and merges observed BSSIDs only for the same place ID and SSID. An unconfirmed export is checked again on the next sync opportunity.

The limits are 500 tasks, 500 places and 400,000 Base64 characters per payload. An enabled Wi-Fi task needs a valid place. See `module/FORMAT.md` in the matching module checkout for the file format.

## Notifications and diagnostics

- The status notification defaults to off. Check the Android 13+ permission, app notifications and the status notification channel. The tile still works when the notification is off.
- **Settings → Diagnostics → Automatic task logs** shows listener status, task history and Wi-Fi events. The log screen always covers the last 7 days (today plus the previous six); pick a date to see only that day. Per-day module files are read first, and legacy `task_history.log(.1)` and `wifi_events.log(.1)` lines are merged in. Export the selected day from the top bar, or use Manage to export or delete whole days. Long-press to copy a raw line. Redact Wi-Fi names and addresses before sharing.
- A failed refresh keeps the last successful data and shows a warning. A successful empty read clears the list. If the listener is stopped, the Wi-Fi information is the last recorded value.

## Build and debug

Use JDK 17, Gradle 9.9.3 and Android SDK 37.2. The app targets SDK 35 and requires SDK 26 or newer. This checkout only includes the wrapper properties. Use a local Gradle installation in the app repository.

```sh
gradle :app:assembleDebug
gradle :app:testDebugUnitTest
```

The debug APK is `app/build/outputs/apk/debug/app-debug.apk` (`me.freepps.tile.dev`). Release builds use `me.freepps.tile` and require a complete local `keystore.properties` at the repository root. Keep signing material out of version control.

The v2 CLI lives in `app/src/debug` only. It requires `android.permission.DUMP` on the sender. Check the API with a read-only request on an authorized debug device.

```sh
adb shell am broadcast -n me.freepps.tile.dev/me.freepps.tile.DebugCommandReceiver \
  -a me.freepps.tile.DEBUG_COMMAND --es cmd version
adb shell run-as me.freepps.tile.dev cat files/debug_cli/result.txt
```

Send one request at a time and wait for a fresh `OK|v2|version` record with `debugApi=2` and a final `END|OK|0`. Use `help` to list commands. `config` shows local preferences and `task-list` reads module tasks.

Both `task-recheck` and `task-run` require matching module support. The former may run due TIME tasks. The latter can change real PPS state even for a disabled task. It tests the action directly without rewriting configuration. Module disable, travel mode and manual protection still apply.

Changing the charging policy can affect proprietary fast charging. Check device and charger compatibility before use.

## Upstream

- Original app: [Seyud/FreePPS_app](https://github.com/Seyud/FreePPS_app) (Apache-2.0)
- Original module: [Seyud/FreePPS](https://github.com/Seyud/FreePPS) (GPL-3.0)
- This repo: [callmenz/FreePPS-Automation-App](https://github.com/callmenz/FreePPS-Automation-App)
- Companion module: [callmenz/FreePPS-Automation](https://github.com/callmenz/FreePPS-Automation)

This repository keeps the Apache-2.0 license; see [LICENSE](../../LICENSE).
