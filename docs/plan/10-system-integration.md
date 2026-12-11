# Phase 10: Badges, gestures, new-app placement, profiles, colour

Goal: the remaining system integrations of a daily driver.

Design: DESIGN 2.3 (badge), 2.4 and 2.6 (colour, labels), 5 (gestures), 8 (work tabs, private space), 11 (states),
12 (Gestures, Notification badges pages); mockup F01 (badges), F06 (private space row).
Research due: **R7** (LauncherApps, sessions, profiles, archiving), **R9** (badges), **R10** (status-bar actions),
**R11** (wallpaper colours, blur).

## Tasks

### T1. Notification badges (`notify/BadgeListenerService`, `model/BadgeRepository`)
- `NotificationListenerService` (not direct-boot aware); filter per R9 (badge allowed by ranking, no group
  summaries, no ongoing, no empty); counts per package and user, posted to the `model` thread.
- `IconView` draws a dot or a count (setting: Off, Dots, Counts) at draw time; folders show a dot if any child has
  one, or the sum in count mode. The popup shows the newest notification's title as its first row when the app has one.
- Badges page: access state card with the system deep link; restricted-settings guidance (DESIGN 11); Off unbinds
  the listener (`requestUnbind`).

### T2. Gestures (`gestures/GestureAction`)
Actions: open drawer, open search, notifications, quick settings, open an app or shortcut, edit mode, nothing.
Notifications and quick settings through the mechanism R10 recommends, inside try/catch with a fallback snackbar
("Not available on this device"). Gestures page: one row per gesture (swipe up, swipe down, double-tap, pinch in,
Home on home), each with a chooser sheet. Double-tap adds no delay to single taps on icons (it is detected only on
empty space).

### T3. New-app placement (`model/InstallTracker`)
- Manifest receiver for `PackageInstaller.ACTION_SESSION_COMMITTED` plus
  `LauncherApps.registerPackageInstallerSessionCallback`: remember packages whose session is a new, user-initiated
  install (R7 for the exact test).
- On `onPackageAdded` for a remembered package and with "Add new apps to home" on: add its main activity with
  `AutoPlacer` (never if already on home, never for other profiles' bulk provisioning). A snackbar on next home
  resume: "Added <name> to home" with Undo.
- While an install is in progress, show a greyed icon with a progress ring for sessions the user started from a
  home icon (restore case) per DESIGN 11.

### T4. Profiles
- Work profile: `LauncherApps.getProfiles`; drawer tabs Personal and Work; badged icons; pause and resume with
  `UserManager.requestQuietModeEnabled`; "Work apps are paused" state.
- Private space (API 35+): `ACCESS_HIDDEN_PROFILES`; `getLauncherUserInfo` to classify; collapsed section at the end
  of the drawer with lock and unlock; hidden from search while locked; `ACTION_PROFILE_AVAILABLE`/`UNAVAILABLE`;
  the settings shortcut from `getPrivateSpaceSettingsIntent`. Items from the private profile cannot be placed on home.
- Archived apps (API 35+): cloud overlay; tap launches (the system unarchives).
- Suspended and disabled apps: DESIGN 11 treatment.

### T5. Colour and wallpaper
- `WallpaperManager.getWallpaperColors` and listener: label colour Auto (dark text hint, API 31+), palette refresh
  for View-side tokens and themed icons without restart.
- "Blur" option for drawer and folder scrims only when `WindowManager.isCrossWindowBlurEnabled` and R11 finds the
  cost acceptable; otherwise the row is hidden.
- Wallpaper scrolling (`setWallpaperOffsets`, `setWallpaperOffsetSteps`) behind its setting.
- Layout lock (setting and DESIGN 11 state).

## Acceptance
1. Posting, updating and cancelling test notifications (debug command `notify --es pkg … --ei count N` through a
   debug helper, or `adb shell cmd notification post`) changes dots and counts within 500 ms; folders aggregate;
   turning badges Off removes them and unbinds the listener (`dumpsys notification` shows it unbound).
2. Without access the Badges page explains and deep-links; granting it on the emulator activates dots without restart.
3. Each gesture performs each action; swipe down for notifications works on the emulator; a failing reflective call
   shows the fallback and does not crash.
4. `adb install` of a test APK does **not** add an icon (not user-initiated); installing through a session with
   `INSTALL_REASON_USER` (debug helper using `PackageInstaller`) adds exactly one icon with the snackbar; an update
   adds nothing; with the setting off nothing is added.
5. Work profile created on the emulator (`adb shell pm create-user --profileOf 0 --managed work`, started): Work tab
   lists its apps with badges; pausing shows the paused state.
6. Private space created in the emulator's Settings (API 35): the section appears only while OneForm is the home
   app; locking hides its apps from the drawer and from search.
7. Changing the wallpaper to a light image switches labels to dark text (Auto) and re-tints themed icons, no restart.
8. Idle check: with the listener bound and nothing changing, CPU over 60 s is 0% (staging).

## How to test
- JVM: `BadgeFilterTest` (table of notification flags -> counted or not), `InstallTrackerTest` (session and package
  event sequences -> placement decision), `GestureMappingTest`.
- Emulator, instrumented: `BadgeFlowTest` (posts from the test APK), `InstallPlacementTest`, `ProfilesTest` (skipped
  with a clear message when no work profile exists).
- Emulator, scripted: the `adb` commands in the acceptance list; `scripts\boot-test.ps1` again (the listener and
  receivers must not break the locked start).
- Staging: `scripts\perf.ps1 -Mem` with badges on; idle CPU check.
