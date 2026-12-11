# OneForm Launcher: master plan

Written 2026-12-10 for the implementing agent. Read this file first, then `docs/design/DESIGN.md`, then the phase
file you are on. **(verified)** means checked on 2026-12-10 against the source named beside it. **(search summary)**
means only a search-engine summary was seen because the page refused automated fetches; treat it as a lead.
Everything else is a design decision or an expectation to confirm on the emulator.

## 1. What the owner asked for

An exceptionally fast, lightweight, polished, open-source Android launcher: "Nova without the subscriptions,
complexity or bloat". Required: customizable grids, icon size, spacing and subgrid positioning; full widget support
with resize and reposition; layout import/export and backup/restore; folders; a customizable drawer with fast search;
optional auto-placement of new apps; icon packs, gestures, shortcuts, hidden apps, notification badges. Rust only where
it makes architectural sense. Special attention to the OnePlus 12R / OxygenOS problem where the stock launcher
interferes with the chosen default after a reboot. Priorities: responsiveness, low memory, smooth animation,
reliability, maintainability; no overengineering.

Later owner decisions (2026-12-10, through the coordinator):

| Topic | Decision |
|---|---|
| Testing | **Emulator only.** A dedicated AVD is OneForm's own: default-home changes, reboots and direct-boot tests are fine there. No physical phones. OnePlus 12R checks are steps the owner runs. |
| ABIs | Nothing may rely on ARM translation on the x86_64 emulator. |
| Numbers | Emulator frame and memory numbers are relative regression baselines, not real-device truth. |
| Design | The planner owns design: `docs/design/DESIGN.md` and `docs/design/mockup.html` are deliverables as important as the architecture. |
| Research | The implementer may be assigned research; see section 12. |

## 2. Decisions at a glance

| Area | Decision | Why |
|---|---|---|
| Identity | App id `dev.oneform.launcher` (debug and staging `dev.oneform.launcher.debug`), label `OneForm`, log tags `OF…`, env vars `OF_…`, backup extension `.oneform` | Sibling style (`dev.trueform.player`). The `.debug` suffix never replaces a daily copy. |
| Language | Kotlin only. **No Rust in v1** (section 6.9) | Every candidate job is tiny, JVM-fast and bound to Android APIs; a `.so` adds load time, size, two ABIs and a JNI seam for no measurable gain. |
| Home and drawer UI | **Custom Views** (`Activity`, own `ViewGroup`s, `RecyclerView` for the drawer). No Fragments, no AppCompat, no XML layouts on the start path | `AppWidgetHostView` is a View; drag-and-drop needs per-frame control of real views; no Compose runtime on the cold-start path. Launcher3 proves the model. |
| Settings and onboarding UI | **Jetpack Compose + Material 3** in a separate `SettingsActivity` | Forms and lists are where Compose is cheapest to build and nobody measures cold start. Its classes load only when Settings opens. |
| Modules | Single `:app`; `:benchmark` (Macrobenchmark + baseline profile) added in phase 12 | Sibling convention; fast builds. |
| Dependencies | `recyclerview`, `dynamicanimation`, `core`, Compose BOM (settings only), `activity-compose`, `coroutines-android`, `profileinstaller`. No Hilt, Room, DataStore, Coil, Navigation, AppCompat, Material Components | Small APK, nothing to initialise at start. |
| Storage | Platform SQLite through `SQLiteOpenHelper`: `oneform.db` (layout, overrides, usage) and `icons.db` (disposable cache). Settings in one `SharedPreferences` file | Incremental writes while dragging; no annotation processing; Trueform made the same choice. |
| Grid coordinates | **Half-cell units everywhere.** A 5 x 6 grid is a 10 x 12 unit lattice; an icon is 2 x 2 units. "Subgrid positioning" only changes what the drag snaps to | One coordinate system: toggling subgrid never migrates data; widgets can be 1.5 cells wide. |
| Backup | `.oneform` = ZIP of versioned JSON (`manifest`, `layout`, `settings`, `overrides`) plus `icons/`. Migrations are pure functions `vN -> vN+1` | Human-readable, diffable, testable with golden files, zero dependencies (`org.json`, `java.util.zip`). |
| SDK levels | `minSdk 29`, `targetSdk 36`, `compileSdk 37.2` | 29: `RoleManager` and `LauncherApps` session APIs unconditional, sibling value. 36: sibling value; 37 adds nothing a launcher needs and removes the large-screen opt-out. 37.2: Compose 1.13 needs 37.1+ (Trueform PROGRESS). |
| ABIs | No native code of our own, so no `abiFilters`: one APK runs natively on x86_64 and arm64. The only `.so` is Compose UI's `libandroidx.graphics.path.so` (about 10 KB per ABI, all four ABIs, loaded only by Settings) | Satisfies the "no ARM translation" rule for free. |
| Network | **`INTERNET` for the in-app updater only** (owner decision 2026-12-11; was "no `INTERNET`") | One request to this repository's GitHub releases, switchable off; no analytics or web suggestions. docs/RELEASE_PIPELINE.md |
| Direct boot | `HomeActivity` and `OneFormApp` are `directBootAware`; before first unlock they show the wallpaper only and touch no credential-encrypted storage | The built-in mitigation for the OnePlus problem (section 5) and correct on every FBE device. |
| Private APIs | Public SDK only, plus one reflective call (`StatusBarManager.expandNotificationsPanel`) behind a try/catch | A launcher that needs hidden APIs or root (Lawnchair + QuickSwitch) is not a reliable daily driver. |
| License | Apache-2.0 proposed; **owner decides** (section 11). Until then no `LICENSE` file | Launcher3, the only code consulted, is Apache-2.0. No GPL code is copied. |

## 3. Priorities and non-goals

When two priorities pull apart: (1) reliability as the default home app, (2) responsiveness, (3) memory, (4) polish,
(5) features.

Deliberately left out as bloat (do not build): feeds, news, weather or "smart" pages; themes store; icon editor;
app-drawer tabs and drawer folders; paged (horizontal) drawer; scroll effects (cube, carousel); per-page grids;
multiple docks; unread-count scraping beyond the notification listener; cloud accounts; analytics; ads; in-app
purchases; a QuickStep/recents replacement (impossible without platform signature).

## 4. Research findings

### 4.1 Existing launchers

| Launcher | Does well | Does badly | Source |
|---|---|---|---|
| AOSP Launcher3 / QuickStep | The reference for workspace, `CellLayout` reorder, widget hosting, direct boot, accessibility drag. Owns recents and gesture animations | Huge, tied to hidden APIs and platform signature; not shippable as a normal app | AOSP `packages/apps/Launcher3` |
| Lawnchair | Pixel look, open source | A Launcher3 fork: inherits its size and rebase cost; Lawnchair 15 was still beta in Dec 2025; recents integration needs root (QuickSwitch). Issue #4469 ("default does not survive a reboot") was closed as "controlled by the device" | [alternativeto](https://alternativeto.net/news/2025/12/lawnchair-15-beta-2-adds-home-screen-infinite-scrolling-new-search-provider-and-more/) (search summary), [issue 4469](https://github.com/LawnchairLauncher/lawnchair/issues/4469) (verified) |
| Kvaesitso | Search-first, Compose, open source | Not a grid home screen; "rough edges" per a Sept 2026 hands-on | [androidauthority](https://www.androidauthority.com/kvaesitso-launcher-hands-on-3709677/) (search summary) |
| Neo Launcher | Launcher3 fork with rewritten settings | Same fork costs as Lawnchair | to confirm (R12) |
| Nova | The feature model: subgrid, grid sizes, gestures, backups, icon packs | Closed source; sold to Instabridge in Jan 2026; now shows ads; settings maze | [heise](https://heise.de/-11147990), [phonearena](https://www.phonearena.com/news/nova-launcher-is-alive-but-it-now-shows-ads_id177518) (search summary) |
| Niagara | Speed, one-handed list, restraint | Not a grid; subscription for Pro | product site |
| Smart Launcher | Auto-categorised drawer | Ads and subscription; heavy | product site |
| KISS / Olauncher | Tiny, instant, search or text only | No widgets grid, no layout | F-Droid listings |

Where OneForm does better:

1. No account, ads, analytics, subscription or network permission.
2. Editing is live and undoable: grid size, icon size and spacing change on the real home screen in edit mode, with
   undo for every destructive action. No nested settings maze (10 flat settings pages, each with a state summary).
3. Half-cell coordinates as the only system, so subgrid is a snapping preference and never reshuffles a layout.
4. Backups are versioned, readable JSON; one is written automatically before every import, reset or grid change;
   widgets come back as "tap to set up" placeholders in their old position instead of disappearing.
5. Reboot reliability is designed in: direct-boot-aware home, a default-home watchdog and an exportable boot log.
6. Own small codebase on public APIs only (target: under 25k lines of Kotlin), so platform updates are cheap.
7. Drag-free editing for TalkBack users from day one.

### 4.2 Platform facts the design depends on

| Fact | Consequence | Source |
|---|---|---|
| Before first unlock only `directBootAware` components resolve. AOSP's stand-in is Settings' `FallbackHome` (HOME priority -1000), which finishes itself after `ACTION_USER_UNLOCKED` once a real home resolves | Section 5; `HomeActivity` is direct-boot aware | [direct boot guide](https://developer.android.com/privacy-and-security/direct-boot) (verified); AOSP `packages/apps/Settings/.../FallbackHome.java` (verified via the aosp-mirror copy); on the Motorola (Android 11) a query with `MATCH_DIRECT_BOOT_AWARE` only returns just `com.android.settings/.FallbackHome` (verified with adb) |
| Recents and gesture navigation belong to the component named by the framework string `config_recentsComponentName`, i.e. the system launcher's QuickStep | A third-party launcher never owns recents or the swipe-home animation; the stock launcher must stay enabled | On the Motorola: `com.motorola.launcher3/com.android.quickstep.RecentsActivity` (verified with adb `cmd overlay lookup`) |
| Private space (API 35) is visible only to the `ROLE_HOME` holder that declares `ACCESS_HIDDEN_PROFILES`; it needs its own container, hide/show, lock/unlock (`requestQuietModeEnabled`) and must vanish from search while locked | Phase 10 | [Android 15 behavior changes](https://developer.android.com/about/versions/15/behavior-changes-all) (verified) |
| Android 15: force-stopping an app disables its widgets until it is launched again; archived apps are returned by `LauncherApps` | Show the system's disabled state, do not treat it as a broken widget; draw an archived overlay | same page and [Android 15 features](https://developer.android.com/about/versions/15/features) (verified) |
| Target 36 on Android 16: edge-to-edge cannot be opted out; predictive back is on, `onBackPressed` and `KEYCODE_BACK` are not delivered; orientation locks are ignored on sw600dp+ | `OnBackInvokedCallback` everywhere; insets handled by hand; layouts must survive rotation on tablets | [Android 16 target changes](https://developer.android.com/about/versions/16/behavior-changes-16) (verified) |
| Android 17 (all apps): per-app memory limits by device RAM; a process that exceeds them is killed (`REASON_MEMORY_LIMITER`). URI-backed widget images are decoded at full size **in the host process** | A launcher's memory budget is now enforced by the OS; section 8 budgets and the icon LRU matter | [Android 17 all-apps changes](https://developer.android.com/about/versions/17/behavior-changes-all), [target-37 changes](https://developer.android.com/about/versions/17/behavior-changes-17) (verified) |
| Android 17 (target 37): background-activity-launch hardening moves from `MODE_BACKGROUND_ACTIVITY_START_ALLOWED` to `…_ALLOW_IF_VISIBLE` | Widget configure and pin flows set the option explicitly; staying on target 36 defers the migration | same page (verified) |
| Android 16 QPR2+: the system themes icons that have no monochrome layer, only in launchers that support themed icons | Themed icons (phase 09) use the monochrome layer where present and our own tinted fallback otherwise | [adaptive icons guide](https://developer.android.com/develop/ui/views/launch/icon_design_adaptive) (search summary) |
| `ACTION_SESSION_COMMITTED` is sent to the default launcher when a **new install** session commits | The signal for auto-placement, distinct from updates | `PackageInstaller` reference; details in R7 |

Android 17's feature list has nothing else for launchers: Handoff is described as surfacing "through various entry
points, like the launcher and taskbar", with no API for a third-party launcher documented (verified,
[features page](https://developer.android.com/about/versions/17/features)).

## 5. The OnePlus 12R / OxygenOS investigation

The 12R was not attached; nothing here was measured on it. Section 5.5 is how the owner confirms it.

### 5.1 What users report

| Symptom | Where | Source |
|---|---|---|
| After a restart the stock launcher is back; sometimes Settings shows it as the default again ("70 to 80% of reboots") | OxygenOS 4.x (3T), 11.3, 9 Pro; again on OxygenOS 16 ("some owners report the system launcher coming back after a restart") | [OnePlus community 490566](https://community.oneplus.com/thread?id=490566), [1595409](https://community.oneplus.com/thread/1595409), [XDA 4269325](https://xdaforums.com/t/nova-launcher-loses-default-status-on-reboot.4269325/), [PhoneArena on the OnePlus 13](https://www.phonearena.com/news/oneplus13-oxygenos16-upgrade-third-party-launcher-issues_id176140) (all search summary); [axolauncher guide](https://www.axolauncher.com/blog/how-to-change-default-launcher-android) (verified) |
| With gesture navigation, swiping home shows the wallpaper and then a 1 to 2 second blank before icons; gone with 3-button navigation; affects every third-party launcher | OxygenOS 14, 15, 16; ColorOS 16 | [Niagara tracker](https://niagaralauncher.featurebase.app/p/persistent-redraw-delayblank-screen-when-swiping-home-coloros) (verified, includes OxygenOS 16.0.5 on a Nord 5); [XDA 4655464](https://xdaforums.com/t/third-party-system-launchers-return-to-home-screen-delay-gesture-navigation-only.4655464/), [OnePlus community](https://community.oneplus.com/thread/1535187675881930753) (search summary) |
| Disabling or freezing the stock launcher breaks the home button, recents and gestures | OxygenOS 16.0.2 and earlier | XDA 4655464 (search summary) |
| ColorOS 17 reportedly fixes the delay | Nov 2026 | [9to5google](https://9to5google.com/2026/11/17/oppo-may-finally-be-fixing-broken-3rd-party-launchers-with-coloros-17/) (verified; one Reddit user's report. The article also says OxygenOS is unaffected, which the reports above contradict) |

### 5.2 Causes, with confidence

**Certain (platform design, verified in AOSP or on the Motorola):**

- C1. The stock launcher always runs: it hosts recents and the gesture-navigation touch handling. A swipe home is
  animated by the stock launcher's fallback path, which then starts the default home app. Any pause in that hand-off
  is OEM code. A third-party launcher cannot replace it (platform signature) and must not disable it.
- C2. Until the first unlock after a boot, a HOME activity that is not `directBootAware` does not exist as far as
  intent resolution is concerned. Something else is started as home: `FallbackHome` in AOSP, or any OEM home
  activity that is direct-boot aware and outranks it. `FallbackHome` gets out of the way after unlock; an OEM launcher
  does not have to.

**Likely (fits the reports and C2; needs the 12R):**

- L1. On OxygenOS the "System Launcher" (believed to be package `com.android.launcher`) is what sits under the lock
  screen after boot, so it is what the user sees after the first unlock until Home is pressed. Supporting evidence:
  a launcher issue that measured the AOSP path notes that "with the stock launcher enabled, the OEM boot path starts
  it during this window" ([tvOS-Launcher #11](https://github.com/techgenius1/tvOS-Launcher/issues/11), verified), and
  a home app that lacks `directBootAware` is filtered out at boot
  ([Plume #167](https://github.com/aradhyas8/Plume_Launcher/issues/167), verified).

**Speculation (no direct evidence):**

- S1. The reports where the *setting itself* flips back come from OEM code that re-evaluates the home role or
  preferred activity while the user is still locked, sees the third-party launcher as missing, and falls back to the
  system launcher. AOSP's own role code avoids this by querying with both direct-boot flags
  ([PermissionController commit](https://gitlab.e.foundation/e/os/android_packages_apps_packageinstaller/-/commit/2f101954a4e7c5971d0167ec4a48b1b09a892919),
  search summary), so this would be an OEM deviation. It would also explain "most reboots, not all" if the check runs
  only when the package set changed since the last boot.
- S2. A deliberate OEM "launcher guard". No evidence on global OxygenOS.
- S3. Battery or process killing. Unlikely to reset a role (the role is not tied to a live process); it can make
  returning home slower. The Niagara report says RAM locking and battery exemptions did not help the swipe delay.

### 5.3 Mitigations built into OneForm

| # | Mitigation | Addresses | Reliability |
|---|---|---|---|
| M1 | `android:directBootAware="true"` on the application and `HomeActivity`. Before unlock: wallpaper only, no credential-encrypted storage, no `LauncherApps`/`AppWidgetHost` calls; on `ACTION_USER_UNLOCKED` load normally in the same process (`UnlockGate`, section 6.3) | C2, L1, and S1 if the OEM check is direct-boot related: OneForm is resolvable at every point of the boot | High for that whole class of causes; none against a deliberate reset |
| M2 | `DefaultHomeMonitor`: at `LOCKED_BOOT_COMPLETED`, `USER_UNLOCKED`, `BOOT_COMPLETED` and every `HomeActivity.onResume`, record whether OneForm holds `ROLE_HOME`. If it held the role before and lost it without the user choosing another launcher, post a notification "OneForm is no longer your home app" whose tap opens the system role dialog (`RoleManager.createRequestRoleIntent`). Opt-in; offered during onboarding on OnePlus, OPPO and realme devices | S1, S2, anything unknown | Detects reliably; the fix needs one user tap because Android has no silent way to take the role |
| M3 | Returning home does no work: views stay attached, `onNewIntent`/`onStart`/`onResume` allocate nothing, no entrance animation, first frame is the finished home screen | Our share of the swipe-home pause (C1) | Removes only our share; the OEM pause remains until OxygenOS fixes it |
| M4 | Onboarding card on those devices (DESIGN section 9): keep the system launcher enabled; 3-button navigation is the only known cure for the swipe pause; optional battery exemption, stated as optional | C1, S3 | Guidance only |
| M5 | Settings > System > Diagnostics: role holder, resolved HOME activity, whether the process started before unlock, and a boot log (kept in device-protected storage, last 200 events, exportable as text) | Diagnosis without a PC | n/a |

Rejected as fragile or harmful: disabling or freezing the system launcher (breaks recents and gestures); disabling
its services with root or ADB; root modules such as QuickSwitch or XEdgePro; an accessibility service that jumps back
to OneForm whenever the stock launcher appears (laggy, invasive, fights the system); re-running
`cmd package set-home-activity` from a script (needs a PC).

### 5.4 What can be proven on the emulator

The mechanism C2/M1, not the OEM behaviour: with a PIN set, reboot and check before unlock which activity is resumed.
A build with direct-boot awareness switched off (manifest placeholder, phase 01) must show `FallbackHome` under the
lock screen; the normal build must show `HomeActivity` with no crash and no storage access, and after unlock the home
screen must load without a process restart.

### 5.5 Steps for the owner on the 12R

Read-only except the reboots. Use a **USB cable** (wireless debugging switches off at reboot). Replace `<s>` with the
serial from `adb devices`. Do the whole procedure twice: once with a launcher that is not direct-boot aware as the
default (the control; any current third-party launcher), once with OneForm.

```
A. Before the reboot
adb -s <s> shell getprop ro.build.display.id
adb -s <s> shell settings get secure navigation_mode            # 0 buttons, 2 gestures
adb -s <s> shell cmd role get-role-holders android.app.role.HOME   # if "Unknown command": dumpsys role | grep -A2 role.HOME
adb -s <s> shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME
adb -s <s> shell cmd package query-activities --brief --query-flags 524288 -a android.intent.action.MAIN -c android.intent.category.HOME
adb -s <s> shell "dumpsys package com.android.launcher | grep -E 'privateFlags'"
adb -s <s> shell cmd overlay lookup android android:string/config_recentsComponentName

B. adb -s <s> reboot, wait for the lock screen, do NOT unlock
adb -s <s> shell "dumpsys user | grep -m1 State"                 # expect RUNNING_LOCKED
adb -s <s> shell "dumpsys activity activities | grep -E 'topResumedActivity|ResumedActivity'"
adb -s <s> shell cmd role get-role-holders android.app.role.HOME
adb -s <s> logcat -d -b all > boot-locked.txt

C. Unlock, touch nothing else
(same three commands as B, logcat to boot-unlocked.txt) and note which launcher is on screen

D. Press Home once: note which launcher appears; run the role command again

E. Repeat B to D five times; before two of the reboots install or update any app first
```

The `--query-flags 524288` query lists only direct-boot-aware HOME activities (syntax verified on Android 11).

| Observation | Meaning | Outcome for OneForm |
|---|---|---|
| Query lists a stock launcher activity besides `FallbackHome`; in B the stock launcher is resumed; role unchanged throughout; after D the control launcher is back | L1 confirmed: only the visible activity was wrong | M1 fixes it; with OneForm, B must show `dev.oneform.launcher/.home.HomeActivity` |
| Role holder already changed in B | S1: reset while locked | M1 very likely fixes it (compare the OneForm run); M2 is the backstop |
| Role holder changes only in C or later, or at random | OEM logic unrelated to direct boot | M2 only; send both logcat files and the boot log so the plan can be revised |
| Problem appears with the control launcher and never with OneForm | M1 is effective | Record in `docs/PROGRESS.md` |

Without a PC: after a reboot open OneForm > Settings > System > Diagnostics > Boot log > Share.

## 6. Architecture

### 6.1 Package layout (`app/src/main/java/dev/oneform/launcher/`)

```
OneFormApp, AppGraph, UnlockGate         application, manual wiring (lazy members), unlock state
core/      pure Kotlin, no android.* imports, JVM-tested
  grid/    CellRect, Occupancy, GridSolver, GridMigration, AutoPlacer
  search/  TextNormalizer, Matcher, Ranker
  backup/  JsonTree, BackupSchema, Migrations
  iconpack/ AppFilter (parsed model), AppFilterParser (over a pull-parser interface)
data/      LauncherDb, ItemDao, OverrideDao, UsageDao, IconDb, Prefs, Settings (immutable snapshot)
model/     LauncherModel, AppsRepository, InstallTracker, ShortcutRepository, BadgeRepository, ItemInfo types
icons/     IconLoader, IconNormalizer, IconShape, ThemedIcons, IconPackManager, IconCache
home/      HomeActivity, DragLayer, Workspace, CellLayout, Dock, IconView, FolderIconView, FolderView,
           PageIndicator, EditModeController, StateController (HOME, DRAWER, EDIT, FOLDER)
drag/      DragController, DragView, DropTarget, ReorderController
widgets/   WidgetHost, WidgetHostView, WidgetFlow (bind/configure), WidgetSizes, WidgetResizeFrame, WidgetPicker
drawer/    DrawerView, AppsAdapter, FastScroller, SearchBar, SearchController
popup/     PopupMenu, PopupItems
gestures/  GestureRouter, GestureAction
notify/    BadgeListenerService
backup/    BackupWriter, BackupReader, AutoBackup, LayoutRestorer
boot/      BootReceiver, BootLog, DefaultHomeMonitor, OemInfo
settings/  SettingsActivity and Compose screens, OnboardingActivity
ui/        Tokens (dimens, colours, motion constants from DESIGN.md), Haptics, Insets, StateLayerDrawable
(src/debug) DebugReceiver: broadcast commands that return state as JSON, for scripted checks
```

### 6.2 Data model

`oneform.db`, schema version 1. All coordinates are in half-cell units.

```sql
items(
  id INTEGER PRIMARY KEY,
  type INTEGER NOT NULL,          -- 0 app, 1 shortcut, 2 folder, 3 widget
  container INTEGER NOT NULL,     -- -100 workspace, -101 dock, >=0 the folder's item id
  page INTEGER NOT NULL DEFAULT 0,
  x INTEGER, y INTEGER, w INTEGER, h INTEGER,   -- units; in a folder only rank is used
  rank INTEGER NOT NULL DEFAULT 0,
  user INTEGER NOT NULL DEFAULT 0,    -- UserManager serial number
  component TEXT,                 -- app: flattened ComponentName; widget: provider
  package TEXT, shortcut_id TEXT,
  title TEXT,                     -- folder name, or cached label
  icon BLOB,                      -- cached shortcut icon only
  widget_id INTEGER,              -- -1 until bound
  restore INTEGER NOT NULL DEFAULT 0,  -- bit 0 needs bind, bit 1 needs configure, bit 2 target not installed
  options TEXT                    -- JSON: per-item extras (widget padding, folder style)
);
CREATE INDEX items_container ON items(container, page);

overrides(component TEXT, user INTEGER, label TEXT, icon TEXT, hidden INTEGER NOT NULL DEFAULT 0,
          PRIMARY KEY(component, user));     -- icon: "pack:<pkg>/<drawable>" or "file:<name in files/icons>"
usage(component TEXT, user INTEGER, launches INTEGER, last_used INTEGER, PRIMARY KEY(component, user));
```

Page count is `max(page) + 1`; empty trailing pages exist only inside edit mode. Grid size, dock size and every other
preference live in `Prefs`. `icons.db`: `icons(component, user, source_key, version, label, bitmap BLOB,
mono BLOB, color INTEGER, PRIMARY KEY(component, user))`; `version` is `lastUpdateTime` plus the icon-settings hash,
so the cache invalidates itself.

In memory: `ItemInfo` (sealed: `AppItem`, `ShortcutItem`, `FolderItem`, `WidgetItem`), `AppEntry` (one launchable
activity: component, user, label, normalised label, flags), `Settings` (immutable; replaced as a whole on change).

### 6.3 Threads and startup

| Thread | Owns |
|---|---|
| Main | Views, input, animation. Never disk, never a `LauncherApps` or `PackageManager` query |
| `model` (one `HandlerThread`) | The single writer: database, `LauncherModel` state, `LauncherApps` queries and callbacks. UI receives immutable snapshots and diffs posted to main |
| `icons` (2 threads, background priority) | Icon loading, normalising, decoding from `icons.db` |
| `Dispatchers.IO` | Backup, restore, export |

Coroutines are used with these as dispatchers; `HomeActivity` is a plain `Activity` with its own `MainScope`.

`UnlockGate` (process-wide): `isUnlocked` from `UserManager.isUserUnlocked` at start; otherwise a registered
`ACTION_USER_UNLOCKED` receiver opens it. Nothing in `AppGraph` that touches credential-encrypted storage,
`LauncherApps`, shortcuts or `AppWidgetHost` may be created before the gate opens.

Cold start, in order: `Application.onCreate` builds an empty `AppGraph` -> `HomeActivity.onCreate` builds the view
tree in code and starts the model load -> model thread reads `Prefs` and all `items` (one query) and decodes icons for
the dock and the current page from `icons.db` -> main binds those -> **first frame is a complete page**
(`reportFullyDrawn`) -> remaining pages -> `LauncherApps.getActivityList` for every profile, reconcile items, build the
drawer list, refresh stale icons -> widgets attach one per frame -> badges, shortcuts, install sessions.

### 6.4 Icon pipeline

Source order per app: user override -> icon pack (`appfilter` mapping, calendar and clock variants) -> system icon
(`LauncherActivityInfo.getIcon`). Then `IconNormalizer`: adaptive icons are drawn with the chosen `IconShape` mask;
legacy icons are scaled to the same visual size and optionally placed on a plate; themed mode uses the monochrome
layer (API 33+) tinted from the dynamic palette, with a generated plate-and-glyph fallback. Output: one bitmap at the
largest icon size in use, stored in `icons.db` as lossless WebP. Work-profile, badge-dot and archived overlays are
drawn at draw time, never baked.

`IconCache`: workspace and dock icons are held by their views; everything else lives in a byte-sized `LruCache`
(default 16 MB) with the average colour as an instant placeholder. The drawer prefetches two rows ahead in the scroll
direction. In memory, icons are hardware bitmaps (uploaded on an icon thread, never on the render thread), except the
dock and first page at cold start, which stay software: a hardware copy per icon before the first frame cost +120 ms
on the emulator (phase 02). `icons.db` is always written from the software original.

### 6.5 Search

`core/search`: each `AppEntry` gets a normalised label (lower case, diacritics removed), word starts and initials.
Match classes in rank order: exact, prefix, word prefix, initials ("gm" -> Google Maps), contiguous substring,
in-order subsequence with gap penalty. Score = class weight + usage boost (`usage` table, recency-decayed) -
penalties. Hidden apps are excluded unless the setting allows them; a locked private space is always excluded. The
query runs synchronously on main for every keystroke (target under 1 ms for 500 apps, no allocation in the scoring
loop). Shortcuts are indexed lazily after the first search. Enter launches the first result.

### 6.6 Grid resolution and drag-and-drop

Own drag system, not `View.startDragAndDrop`: `DragLayer` (root `FrameLayout`) hosts a `DragView` bitmap that follows
the finger; `DragController` routes to `DropTarget`s (workspace pages, dock, folder, remove and uninstall targets).

`GridSolver` (pure): `Occupancy` is a bitset of the unit lattice per page.
`solve(desiredRect, items, draggedId, pushDir)` returns the moves or `null`:
1. desired area free: no moves;
2. hovering an icon's centre with an icon or shortcut: folder create or add (no moves);
3. push: shift the blockers, cascading, along the drag direction, then the other three directions;
4. relocate: remove the blockers, place the dragged item, re-place each blocker (largest first) in the nearest free
   area to its origin;
5. otherwise invalid.
`ReorderController` shows the solution as a preview after a hover dwell, reverts it when the finger moves on, commits
on drop in one transaction. `GridMigration.resize` handles a grid-size change: items that still fit keep their
position, the rest go to the nearest free area in reading order, overflow goes to a new last page; it returns a report
used by the live preview and undo. `AutoPlacer` picks the slot for a newly installed app.

### 6.7 Widget host

`WidgetHost : AppWidgetHost` (host id 1024). `startListening` in `onStart`, `stopListening` in `onStop`, never before
unlock. Add: allocate id -> `bindAppWidgetIdIfAllowed` -> if false, `ACTION_APPWIDGET_BIND` -> configure when the
provider requires it (`startAppWidgetConfigureActivityForResult` with explicit background-activity-start options) ->
insert the item. Cancel at any step deletes the id. Sizes: spans from `targetCellWidth/Height` (API 31+) or min sizes;
`updateAppWidgetSize` with the real portrait and landscape dp sizes after every resize or grid change. At load, ids
the host owns that no item references are deleted. Restore and import create widget items with `restore` bits set,
drawn as placeholders that run the add flow on tap. Views are created after the first frame, one per frame.

### 6.8 Gestures

`GestureRouter` on `DragLayer` decides once per touch stream: horizontal -> page scroll; vertical up -> drawer
(finger-tracked); vertical down, double-tap, pinch -> the configured `GestureAction`; long-press -> popup and drag (on
an item) or edit mode (on empty space). It never claims touches that start inside the system gesture insets. Back is
an always-registered `OnBackInvokedCallback` (API 33+) with progress on API 34+; `onBackPressed` below 33. Full map
and conflicts: DESIGN section 5.

### 6.9 Why no Rust

| Candidate | Work size | Verdict |
|---|---|---|
| Search ranking | A few hundred short strings per keystroke | Microseconds in Kotlin; UTF-16 to UTF-8 marshalling across JNI would cost more than the search |
| Grid solver | At most a 24 x 24 bitset, a few dozen rectangles | Runs per drag event; trivial without allocation |
| Backup and migration | Kilobytes of JSON, a ZIP | `org.json` and `java.util.zip` are in the platform |
| Icon-pack parsing | `appfilter.xml` is usually compiled resource XML reached through another app's `Resources` | Only the Android API can read it |
| Icon rendering | `Canvas`, `Bitmap`, adaptive-icon masks | Android graphics |

Costs avoided: `System.loadLibrary` on the start path, about 0.3 to 1 MB per ABI, two ABIs to build, cargo-ndk and
UniFFI in the build, a second test stack. `core/` stays free of `android.*` imports, so if profiling ever shows a
CPU-bound pure-data hot spot (for example a universal index of tens of thousands of entries), it can move behind
Cloudform's `cf-ffi` pattern without touching the UI.

## 7. Toolchain

Sibling versions (Trueform builds with them on this PC): JDK 17, AGP 9.5.1 (built-in Kotlin: do not apply
`org.jetbrains.kotlin.android`), Gradle 9.6.1 wrapper, Kotlin Gradle plugin 2.4.21 pinned on the buildscript
classpath, Compose BOM 2026.11.01, `activity-compose` 1.13.0, coroutines 1.11.0, JUnit 4.13.2, androidx test runner
1.7.0 / core 1.7.0 / ext-junit 1.3.0. From Cloudform's catalog: `androidx.core` 1.19.1, `profileinstaller` 1.4.1,
`benchmark` 1.5.0, `uiautomator` 2.3.0. To confirm in R1: `recyclerview`, `dynamicanimation`, the baseline-profile
Gradle plugin for AGP 9.5.

Emulator: only `system-images;android-35;google_apis;x86_64` is installed. AVD `OneForm_API35` (Pixel 7 profile,
1080 x 2400 at 420 dpi, about 411 x 914 dp), serial `emulator-5584` (console 5584; its adb port 5585 is inside the range adb scans, 5555 to 5585). Android 16 behaviour (predictive back by default,
no edge-to-edge opt-out) cannot be exercised until an API 36 image is installed: an owner decision (section 11).

## 8. Performance and memory targets

All numbers are measured on the AVD with the **staging** build (R8, not debuggable) and are **relative regression
baselines, not real-device truth**. Phase 00 records the same measurements for the image's own launcher
(`com.google.android.apps.nexuslauncher`) in `docs/PROGRESS.md`; every later phase compares against that and against
the previous phase. The absolute figures below are provisional budgets to be re-based once phase 01 has numbers.
The image launcher cannot be measured cold: it is the recents component, so SystemUI rebinds it and restarts its
process right after `am force-stop`, and every "cold" run reports WARM or HOT (found in phase 00). Its hot-start,
memory and frame numbers are valid references; OneForm's cold start is compared with its own earlier phases.

| Metric | Budget | How it is measured (`scripts\perf.ps1`) |
|---|---|---|
| Cold start to first frame | 350 ms (re-based at phase 01: 300 ms; the reference cannot be measured cold) | `-Start cold`: 10 x (`am force-stop`, `am start -W -a MAIN -c HOME`), median `TotalTime` |
| Cold start to complete first page | 450 ms (phase 01: 383 ms) | `reportFullyDrawn` time from `logcat` (`Fully drawn`) in the same runs |
| Return home (process alive) | 80 ms (phase 01: 74.5 ms; reference 68 ms) | `-Start hot`: open Settings app, `am start -W` HOME, median |
| Memory at rest, 3 pages, 2 widgets, drawer opened once | total PSS at most 50% of the reference (reference 48.4 MB: **24 MB**) without widgets, 35 MB with 2 widgets; Java heap 16 MB (phase 01, 1 page, no widgets: 20.9 MB, Java heap 1.5 MB) | `-Mem`: `dumpsys meminfo <pkg>` after 30 s idle, 3 samples |
| Memory after opening and closing Settings | at most +10 MB after 30 s | same |
| Scroll and transition smoothness | janky-frame share and 95th percentile frame time not worse than the previous phase; no frame over 32 ms in drawer open/close, page swipe, folder open | `-Frames <scenario>`: `dumpsys gfxinfo <pkg> reset`, scripted `input swipe`, `dumpsys gfxinfo <pkg> framestats`, percentiles |
| Drawer fling | 95% of bound cells show their icon, not the placeholder | debug counter in `DebugReceiver dump` |
| Search | under 1 ms per query for 500 apps (JVM); keystroke to results under one frame | `SearchBenchTest`; trace section `of.search` |
| Idle | no periodic work: 0% CPU over 60 s at rest | `top -b -n 1 -p <pid>` twice, 60 s apart |
| APK | release at most 3 MB | `scripts\build.ps1 -Config release` prints the size |
| Startup and frames, automated | no regression above 10% | phase 12: Macrobenchmark `StartupTimingMetric` and `FrameTimingMetric`, baseline profile |

Real-device confirmation is one owner step in phase 12: install the release build on the 12R and read
`Settings > System > Diagnostics > Performance` (start time, frame stats from `FrameMetrics`).

## 9. Features by tier

**MVP daily driver (phases 00 to 08):** home pages and dock with half-cell grid; grid columns and rows, icon size,
label size, subgrid toggle; drag-and-drop with push-aside, remove, undo; edit mode; folders; long-press menu with app
shortcuts, app info, uninstall, pinned shortcuts; widgets with picker, bind, configure, resize, pin requests; drawer
with fast scroller and search; settings with live preview; onboarding and set-as-default; direct-boot-aware home,
watchdog, diagnostics; export, import, automatic backups.

**v1.0 (phases 09 to 12):** icon packs, icon shapes, themed icons, per-app icon and label; hidden apps; notification
dots and counts; configurable gestures; auto-placement of new installs; work profile; private space; archived apps;
dynamic colour and wallpaper-aware labels; layout lock; settings search; drag-free accessibility editing; baseline
profile; release signing.

**Later or optional (owner asks first):** import from Nova or Lawnchair backups; contacts and settings in search;
calculator in search; double-tap-to-lock (needs an accessibility service); backup to a user-chosen folder on a
schedule; tablet and foldable layouts beyond "does not break"; F-Droid or Play listing.

**Release candidate (owner request 2026-12-11: "implement all the missing features"):** all of the later tier above
except the store listing, which stays the owner's call. Import covers Nova Launcher, Lawnchair, other Launcher3
`favorites` databases and Smart Launcher 6, plus a direct copy from an installed launcher that shares its layout
(docs/research/launcher-import.md); lock screen and recent apps run through an optional accessibility service that
reads nothing; the daily automatic backup is copied to a folder the owner picks; large screens get a 6 x 5 first-run
grid, rotation that follows the current screen size, width-based drawer columns and readable-width settings. Also the
settings rows the design listed as "later" (dock background, drawer opacity, label lines, folder preview, columns and
background) plus the spacing the original brief asked for (side and top/bottom margins), and the rest of DESIGN 10's
drag-free editing. Details in docs/PROGRESS.md, "Release candidate".

## 10. Risks

| Risk | Mitigation |
|---|---|
| Swipe-home pause on OxygenOS is OEM code | M3, M4; state it plainly in onboarding; re-test on OxygenOS 17 |
| The role reset has a cause other than direct boot | M2 and M5 turn it into one tap and a log we can read |
| A direct-boot-aware process touches locked storage and crash-loops under the lock screen | `UnlockGate`; StrictMode in debug; the emulator reboot test is an exit check from phase 01 on |
| Emulator-only testing hides real-device jank and OEM quirks | Relative budgets; owner check in phase 12; Diagnostics > Performance |
| Android 16 paths untested on an API 35 image | Open question 2; code them to the documented behaviour; lint `NewApi` on |
| API 29 to 34 paths untested | Same; keep version branches few and in `ui/Compat.kt` |
| Widget providers behave differently (configure, sizes, restores) | Placeholders instead of failures; R5; test with the image's clock, calendar, Chrome and a test provider in `androidTest` |
| Drag solver edge cases | Pure code with property tests (no overlap, in bounds, sizes preserved) |
| Scope | Tiers; the "bloat" list; each phase ends usable |

## 11. Open questions for the owner

1. **License and repository**: answered 2026-12-11: Apache-2.0, public repository `rockenrooster/oneform`.
2. **API 36 system image**: may the implementer install `system-images;android-36;google_apis;x86_64` (and create
   `OneForm_API36`)? The 12R runs Android 16 and its target-36 behaviours cannot be tested on API 35. Optionally an
   API 30 image for the old-version pass in phase 12.
3. **12R verification** (section 5.5): when can it be run, and with which control launcher?
4. **Nova migration**: answered 2026-12-11: the owner asked for Nova and Smart Launcher import and a copy from the
   previous launcher; built in the release candidate. Still open: a real `.novabackup` and `.slbk` from the owner, to
   confirm the readers against files the fixtures only imitate (docs/research/launcher-import.md).
5. **Distribution**: answered 2026-12-11: GitHub releases with an in-app updater (docs/RELEASE_PIPELINE.md).
6. **Auto-placement default**: on for user-initiated installs (assumed), or off?
7. **Double-tap to lock** needs an accessibility service: answered by "implement all the missing features": built as
   an optional service, off until the owner switches it on in Android's accessibility settings.
8. **Release key**: generated once into `keys\` on 2026-12-11 for the first test release (`scripts\release-key.ps1`); covered by the owner's own backup scheme.

## 12. Research assigned to the implementer

Record each result in `docs/research/<topic>.md` (question, answer, sources with URLs, date) and fix any plan or
design file the answer changes in the same commit. Depth: **quick** = one authoritative source, minutes;
**standard** = two or three sources including official docs or AOSP source; **thorough** = several sources, AOSP code
and real-world reports, everything cited. "Blocks" means the named decision waits for it; "refines" means the plan
stands and only details change.

| # | Questions | Feeds | Depth | Start from | Before | Status |
|---|---|---|---|---|---|---|
| R1 | Latest stable `recyclerview`, `dynamicanimation`; baseline-profile plugin and Macrobenchmark versions that work with AGP 9.5.1; whether `androidx.core` is needed at all | `libs.versions.toml` | quick | Google Maven index; Trueform and Cloudform catalogs | Phase 00 (profile parts: phase 12) | Refines. Sibling versions listed in section 7 |
| R2 | On this PC: does `emulator -no-window -gpu host` work; does the API 35 image use FBE with a PIN (`ro.crypto.type`); exact `locksettings`, `cmd role add-role-holder`, `cmd package set-home-activity` syntax on API 35; is the image launcher's HOME activity direct-boot aware | `scripts\emulator.ps1`, `boot-test.ps1`, the perf baseline | quick | `emulator -help`, run the commands | Phase 00 exit | Refines. Verified only on Android 11: `query-activities --query-flags 524288` |
| R3 | In AOSP 15 and 16: which flags `RootWindowContainer.resolveHomeActivity` passes (`STOCK_PM_FLAGS`); what re-starts home after unlock when the pre-unlock home does not finish; `ActivityManagerService.installEncryptionUnawareProviders` (are `androidx.startup` / ProfileInstaller providers installed into a process that started locked); what `LauncherApps`, `ShortcutService` and `AppWidgetService` do for a locked user | `UnlockGate`, M1, the phase 01 exit check | standard | cs.android.com: `services/core/.../wm/RootWindowContainer.java`, `am/UserController.java`, `am/ActivityManagerService.java`, `appwidget/AppWidgetServiceImpl.java`; Launcher3 `LockedUserState` | Phase 01 exit | **Blocks** keeping M1 as designed if a locked-start side effect appears. Established: `FallbackHome` logic, direct-boot filtering, aware-only query result |
| R4 | OnePlus: read in a real browser the pages that refused fetches: XDA 4655464 (all pages; the post naming the interfering service on 16.0.2), XDA 4269325, the three OnePlus community threads, the PhoneArena article, the Reddit thread "How to use Third Party Launchers without lag (buttons only) - OxygenOS16". Search the Lawnchair, Kvaesitso, Niagara, Smart Launcher and Hyperion trackers for "OxygenOS" plus "reboot" or "default". Is `directBootAware` set in the OxygenOS System Launcher manifest (any published manifest dump)? Does OxygenOS 17 fix the swipe pause? | Section 5 confidence levels, onboarding copy (DESIGN 9), M2 defaults | thorough | The URLs in section 5.1 | Phase 07 | Refines; **blocks nothing in code**. Established: symptom list, C1, C2. Open: L1, S1 |
| R5 | Exact signatures and behaviour: `bindAppWidgetIdIfAllowed` with profile and options; `ACTION_APPWIDGET_BIND` extras; configure flow and the background-activity-start option for targets 34 to 36 (is `MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE` available on 36); `updateAppWidgetSize(Bundle, List<SizeF>)`; `targetCellWidth`, `maxResizeWidth`, `WIDGET_FEATURE_*`; `getWidgetPreview` and its permission; `setColorResources`; what `startListening` replays; `AppWidgetHostView.setExecutor`; widget click `PendingIntent`s from a host targeting 36 | `widgets/` | standard | developer.android.com reference for `AppWidgetHost`, `AppWidgetManager`, `AppWidgetProviderInfo`; Launcher3 `LauncherWidgetHolder`, `WidgetAddFlowHandler`, `LauncherAppWidgetHostView`, `WidgetSizes` | Phase 05 | Refines |
| R6 | `ShortcutQuery` flags; `hasShortcutHostPermission`; pin and unpin semantics; `PinItemRequest` for shortcuts and widgets (`accept(Bundle)`); how many shortcuts launchers show; `startShortcut` options | `popup/`, `ShortcutRepository`, pin activity | quick | `LauncherApps`, `ShortcutManager` reference; Launcher3 `ShortcutRequest`, `AddItemActivity` | Phase 04 | Refines |
| R7 | `LauncherApps.Callback` and `ACTION_SESSION_COMMITTED` semantics (default launcher only? `getInstallReason`); work profile quiet mode; private-space calls (`getLauncherUserInfo`, `getPrivateSpaceSettingsIntent`, `ACTION_PROFILE_AVAILABLE`); archived apps (flag, icon, launch); suspended packages | `AppsRepository`, `InstallTracker`, drawer sections | standard | `LauncherApps`, `PackageInstaller`, `UserManager` reference; the Android 15 page in 4.2; Launcher3 `SessionCommitReceiver`, `PrivateProfileManager` | Phase 10 | Refines. Established: the private-space requirements |
| R8 | Icon packs: `appfilter.xml` in `res/xml` and `assets`; `iconback`, `iconmask`, `iconupon`, `scale`; `calendar` and `dynamic-clock` entries; `drawable.xml` categories for a picker; discovery intent actions; malformed `ComponentInfo{}` entries; adaptive and monochrome packs | `core/iconpack`, `IconPackManager` | standard | Lawnchair `IconPack` sources, Kvaesitso icons module, CandyBar documentation, two real packs inspected with `aapt2 dump xmltree` | Phase 09 | Refines |
| R9 | Notification dots: Launcher3's filter rules (`canShowBadge`, group summaries, ongoing); listener settings deep link; `requestRebind`/`requestUnbind`; **"restricted settings"** on Android 13+ for sideloaded apps (does it grey out notification access; the exact unlock path; is `adb install` exempt) | `BadgeListenerService`, permission states in DESIGN 11 | standard | `NotificationListenerService` reference; Launcher3 `NotificationListener`; support.google.com restricted settings; Android 15 enhancements | Phase 10 (restricted-settings part: phase 07) | Refines |
| R10 | `StatusBarManager.expandNotificationsPanel` reflection on API 35 to 37 (hidden-API list status) and what other launchers use; quick-settings equivalent | `GestureAction` | quick | AOSP `hiddenapi-flags.csv`; Lawnchair and Kvaesitso gesture code | Phase 10 | Refines |
| R11 | `WallpaperColors` hints, `addOnColorsChangedListener`; dynamic colour resources by API; `WallpaperManager.setWallpaperOffsets`; `isCrossWindowBlurEnabled` and the cost of `setBackgroundBlurRadius` on a wallpaper window | `ui/Tokens`, drawer and folder scrims | quick | Reference pages; Launcher3 `WallpaperColorHints`, `DepthController` | Phase 10 | Refines |
| R12 | Read, do not copy: Launcher3 `CellLayout` reorder (`rearrangementExists`, push), folder creation zones, accessibility drag (`LauncherAccessibilityDelegate`); Neo Launcher's current state | `GridSolver`, `ReorderController`, DESIGN 6 and 10 | standard | AOSP Launcher3 `main` | Phase 03 | Refines |
| R13 | Auto Backup for a launcher: `dataExtractionRules`; `ACTION_APPWIDGET_HOST_RESTORED` and widget id remapping after a device restore; whether shortcuts re-pin | `backup/`, `restore` bits | standard | Auto Backup guide; `AppWidgetManager` reference; Launcher3 `RestoreDbTask`, `AppWidgetsRestoredReceiver` | Phase 08 | Refines |
| R14 | Predictive back in a HOME activity targeting 36: what happens with no callback registered; priority to use; Launcher3's approach | `StateController` back handling | quick | Predictive back guide; Launcher3 `Launcher.java` | Phase 03 | Refines |
| R15 | Launch animation options for a non-system launcher on Android 14 to 16: `makeClipRevealAnimation`, `makeScaleUpAnimation`, `setSplashScreenStyle`; what Niagara, Kvaesitso and Lawnchair-without-root use; can the return animation target the icon (expected: no) | DESIGN 4 (launch and return), `IconView.launch` | standard | `ActivityOptions` reference; those launchers' sources or behaviour notes | Phase 11 | Refines |
| R16 | Macrobenchmark and `BaselineProfileRule` for a HOME app on an emulator (`pressHome` flow, `suppressErrors=EMULATOR`, rooted `google_apis` image) | `:benchmark` | standard | Macrobenchmark and baseline profile guides; Cloudform's `baselineprofile` setup | Phase 12 | Refines |

## 13. Phases

| # | File | Result |
|---|---|---|
| 00 | `00-bootstrap.md` | Builds, scripts, AVD, reference measurements |
| 01 | `01-home-shell.md` | A launcher you can use: dock, pages of apps, drawer, launches; direct-boot safe |
| 02 | `02-workspace-grid.md` | Database, half-cell grid, pages, default layout, grid settings applied |
| 03 | `03-drag-edit.md` | Drag-and-drop, push-aside, remove, undo, edit mode |
| 04 | `04-folders-popup.md` | Folders, long-press menu, shortcuts, pin requests |
| 05 | `05-widgets.md` | Widget picker, bind, configure, resize |
| 06 | `06-drawer-search.md` | Final drawer, fast scroller, search |
| 07 | `07-settings-onboarding.md` | Settings, live previews, onboarding, default-home watchdog, diagnostics |
| 08 | `08-backup.md` | Export, import, automatic backups: **MVP complete** |
| 09 | `09-icons.md` | Icon cache, packs, shapes, themed icons, per-app overrides, hidden apps |
| 10 | `10-system-integration.md` | Badges, gestures, auto-placement, profiles, dynamic colour |
| 11 | `11-design-polish.md` | Motion tuning, pressed states, accessibility audit |
| 12 | `12-performance-release.md` | Macrobenchmark, baseline profile, memory audit, compatibility, release |

Rules for every phase: builds and tests run through `scripts\*.ps1` (4 cores, `--max-workers=4`, never
`gradlew --stop`); functional checks on the AVD with the debug build, anything about smoothness or memory with the
staging build; when the plan is wrong, fix the plan file in the same commit and note it in `docs/PROGRESS.md`; each UI
task names the DESIGN section and mockup frame it implements.
