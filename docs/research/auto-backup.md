# R13: Android Auto Backup and widget ids after a device restore

Date: 2026-12-11. Depth: standard (web search, the AOSP behaviour as documented, and an emulator round trip).

Platform behaviour:
- Auto Backup (`android:allowBackup`, `dataExtractionRules` on API 31+, `fullBackupContent` below) backs up the
  files the rules include, at most daily, on Wi-Fi and charging. Restore happens when the app is installed on a new
  device (setup or the store), before the app first runs.
  https://developer.android.com/identity/data/autobackup
- Widgets: the system backs up each host's widget state itself. After a restore it gives the restored widgets new
  ids and sends `ACTION_APPWIDGET_HOST_RESTORED` to the host package with `EXTRA_APPWIDGET_OLD_IDS`,
  `EXTRA_APPWIDGET_IDS` and `EXTRA_HOST_ID`, after the whole restore pass, also for providers not yet installed.
  Launcher3 stores the map and remaps on its worker thread; arrays of different length are ignored.
  https://developer.android.com/reference/android/appwidget/AppWidgetManager#ACTION_APPWIDGET_HOST_RESTORED
  https://gitlab.e.foundation/e/os/BlissLauncher3/-/commit/0e78900d48c8cba0edc1b9095c5007b3b1b840e8
- During a restore the app process runs in restricted mode with the **base `Application` class**. Found on the
  emulator: a pending boot broadcast reached `BootReceiver`, its cast to `OneFormApp` crashed the process and the
  restore failed with "Unable to create agent". Every receiver now tolerates a plain `Application`.

OneForm's design (PLAN 08 T4):
- Rules: `oneform.db`, `oneform.xml` and `files/backups/` (cloud and device transfer). Not `icons.db` (rebuilt) and
  not the device-protected flags (`wasHomeRole` would raise the watchdog notification on the new device).
- `OneFormBackupAgent` (`fullBackupOnly`) only sets `restorePending` in `onRestoreFinished`. The next load then
  keeps the widget ids (no clean-up of unreferenced host ids), marks widgets whose id the host doesn't hold as
  "Tap to set up", keeps apps not yet installed greyed (they turn normal when installed), and pins shortcuts again.
- `WidgetsRestoredReceiver` (permission `BIND_APPWIDGET`, so only the system can send it) stores old:new pairs; the
  model applies them now or at its next load, clearing the setup bits of ids that are bound.

Emulator sequence (API 35), verified:
```
adb shell bmgr enable true
adb shell bmgr transport com.android.localtransport/.LocalTransport
adb shell bmgr backupnow dev.oneform.launcher.debug
adb uninstall dev.oneform.launcher.debug
adb install -r app-debug.apk            # restore-at-install does not run here (auto-restore off on the image)
adb shell am force-stop dev.oneform.launcher.debug
adb shell bmgr restore 1 dev.oneform.launcher.debug   # token from `bmgr list sets`
```
Result: 66 items back in place, `restorePending` set by the agent and cleared by the first load, the widget as
"Tap to set up" (a local restore of one package carries no system widget state, so no id map arrives). The
APPWIDGET_HOST_RESTORED path is implemented but could not be triggered on the emulator; it needs a real device-to-
device or cloud restore.
