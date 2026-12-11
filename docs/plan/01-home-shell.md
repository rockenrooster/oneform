# Phase 01: Home shell

Goal: a launcher you can already live with on the emulator: wallpaper, a dock, pages filled with apps, a drawer that
opens with a swipe, apps that launch. It must be safe to start before the first unlock. Layout is generated, not yet
stored or editable.

Design: DESIGN 2 (tokens, grid metrics, states), 4 (drawer and page motion), 5 (gestures); mockup F01, F02, F06.
Research due: **R3** before the exit checks.

## Tasks

### T1. Tokens and helpers (`ui/`)
`Tokens.kt` (every dp, sp, duration and easing from DESIGN 2 to 4 as constants; colour lookup with the dynamic and
Harbor palettes), `Insets.kt` (status, navigation, cut-out, system-gesture insets applied by hand; edge-to-edge),
`StateLayerDrawable` (pressed, focused, hover per DESIGN 2.7), `Haptics.kt`, `Compat.kt` (all `SDK_INT` branches).

### T2. Manifest
`HomeActivity`: `launchMode="singleTask"`, `clearTaskOnLaunch="true"`, `stateNotNeeded="true"`, `taskAffinity=""`,
`resumeWhilePausing="true"`, `windowSoftInputMode="adjustNothing"`, `enableOnBackInvokedCallback="true"`,
`configChanges` covering orientation, screen size and layout, density, keyboard, navigation, uiMode, locale;
`directBootAware="${directBootAware}"` on the application and the activity; filter `MAIN` + `HOME` + `DEFAULT`.
Permissions: `QUERY_ALL_PACKAGES`, `RECEIVE_BOOT_COMPLETED`, `EXPAND_STATUS_BAR`, `REQUEST_DELETE_PACKAGES`.
`boot/BootReceiver` (`directBootAware`, `LOCKED_BOOT_COMPLETED`, `BOOT_COMPLETED`).

### T3. Unlock safety (`UnlockGate`, `boot/BootLog`)
- `UnlockGate`: `isUnlocked`, `whenUnlocked { }`; opened by `UserManager.isUserUnlocked` or a runtime
  `ACTION_USER_UNLOCKED` receiver. `AppGraph` members that need credential storage, `LauncherApps` or widgets are
  reachable only through it. Debug builds enable `StrictMode` and throw if `Prefs`, a database or `LauncherApps` is
  touched while locked.
- `BootLog`: append-only text file in device-protected storage (`createDeviceProtectedStorageContext`), capped at
  200 lines: time, event (`process_start`, `locked_boot`, `user_unlocked`, `boot_completed`, `home_resume`),
  `unlocked`, `roleHeld`, resolved HOME component (query with both direct-boot flags).
- Locked state of `HomeActivity`: an empty `DragLayer` over the wallpaper; nothing else is created.

### T4. Apps (`model/AppsRepository`, `icons/IconLoader`)
`LauncherApps.getActivityList(null, user)` for the main profile on the `model` thread; `LauncherApps.Callback` for
added, removed, changed, available, unavailable; `AppEntry` list sorted with a `Collator`. `IconLoader`: system icon
at the current icon size into a bitmap, in-memory map only (the cache database comes in phase 02).

### T5. Home views (`home/`)
`DragLayer` (root; hosts everything, owns touch routing), `Workspace` (own paged `ViewGroup`: finger tracking,
velocity, snap with the `settle` spring, edge stretch, wallpaper offsets), `CellLayout` (measures and lays out
children on the unit lattice from `(x, y, w, h)` layout params), `Dock`, `PageIndicator`, `IconView` (icon, label with
the DESIGN 2.6 shadow, pressed state, content description). Views are built in code.
Temporary layout: dock = the default dialer, SMS, browser and camera apps (resolved by intent), pages = all other
apps in label order, 5 x 6.
Launch: `LauncherApps.startMainActivity` with source bounds and a clip-reveal `ActivityOptions` from the icon.

### T6. Drawer v0 and states (`drawer/`, `home/StateController`, `gestures/GestureRouter`)
`DrawerView`: scrim sheet and a `RecyclerView` grid of all apps (final drawer: phase 06). `GestureRouter`: axis
decision, system-gesture-inset exclusion, swipe up tracks the drawer (DESIGN 4, "Drawer open by drag").
`StateController` with `HOME` and `DRAWER`, the back callback (`OnBackInvokedCallback` on 33+, progress on 34+,
`onBackPressed` below), `onNewIntent` HOME handling (close drawer, go to the default page). Returning home does no
work (PLAN M3): assert no allocation-heavy calls in `onStart`/`onResume`.

### T7. Debug and scripts
`DebugReceiver`: `dump` adds page count, app count, state, `pid`, `startedLocked`; `open_drawer`, `close`.
`scripts\boot-test.ps1 [-NoDirectBoot]`: set PIN (`locksettings set-pin 1234`), reboot the emulator, **before unlock**
record `dumpsys user` state, the resumed activity, our pid and any `FATAL EXCEPTION` for our package; unlock
(`input keyevent 82`, `input text 1234`, `input keyevent 66`); record the same again plus `dump`; clear the PIN. Exact
commands from R2.

## Acceptance
1. On the emulator with OneForm as the home app: Home shows dock and pages; swiping pages works; swipe up opens the
   drawer following the finger; Back and Home close it; tapping any icon launches the app with a reveal from the icon.
2. Installing, removing and disabling an app updates home and drawer within a second, without restart.
3. Direct boot: with a PIN set, after a reboot and **before unlock** the resumed activity is
   `dev.oneform.launcher.debug/dev.oneform.launcher.home.HomeActivity`, there is no crash, and the StrictMode guard
   did not fire; after unlock the home screen appears with the **same pid**. `BootLog` shows `process_start
   unlocked=false`, then `user_unlocked`.
4. Control: the `-NoDirectBoot` build shows `com.android.settings/.FallbackHome` before unlock and OneForm after.
5. Rotation, dark mode and font-scale changes do not recreate or break the activity.
6. Every icon shows pressed, focused (keyboard arrows on the emulator) and hover (mouse) states per DESIGN 2.7.

## How to test
- JVM: none yet beyond a `TokensTest` sanity check.
- Emulator, debug build: `scripts\deploy.ps1 -SetHome`; drive with `adb shell input swipe/tap/keyevent`; verify with
  `scripts\device.ps1 -Cmd dump`; app changes with `adb shell pm disable-user --user 0 <pkg>` and `pm enable` on a
  stock app.
- `scripts\boot-test.ps1` and `scripts\boot-test.ps1 -NoDirectBoot` (acceptance 3 and 4).
- Emulator, staging build: `scripts\perf.ps1 -Start cold`, `-Start hot`, `-Mem`, `-Frames pages`, `-Frames drawer`;
  record against the phase 00 reference and re-base the provisional budgets in PLAN section 8.
