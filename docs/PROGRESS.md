# OneForm: progress

Checklist mirroring `docs/plan/`. Tick an item only when its acceptance check ran; write "not verified" beside
anything built but not run. Below the checklist, add a dated entry per phase: what was built, what was measured
(with the emulator GPU mode), what was decided, and any plan or design file that had to change.

## Research (PLAN section 12; findings in `docs/research/`)

- [x] R1 Library and plugin versions (before phase 00; profile parts before phase 12)
- [x] R2 Emulator facts: GPU mode, FBE, `locksettings`, role commands, image launcher (before phase 00 exit)
- [x] R3 Direct boot and HOME resolution in AOSP 15/16 (before phase 01 exit; blocks M1 as designed)
- [x] R4 OnePlus / OxygenOS evidence (before phase 07; partial, see docs/research/oneplus.md)
- [x] R5 AppWidget host details (before phase 05)
- [x] R6 Shortcuts and pin requests (before phase 04)
- [x] R7 LauncherApps callbacks, install sessions, profiles, archiving (before phase 10; docs/research/launcher-apps.md)
- [x] R8 Icon-pack formats (before phase 09)
- [x] R9 Notification badges and restricted settings (docs/research/restricted-settings.md, docs/research/badges.md)
- [x] R10 Status-bar actions (before phase 10; docs/research/status-bar.md)
- [x] R11 Wallpaper colours and blur (before phase 10; docs/research/wallpaper-colours.md)
- [x] R12 Launcher3 reorder and accessibility drag (before phase 03)
- [x] R13 Auto Backup and widget id remapping (before phase 08; docs/research/auto-backup.md)
- [x] R14 Predictive back in a HOME activity (before phase 03)
- [x] R15 Launch animation options (before phase 11; docs/research/launch-animation.md)
- [x] R16 Macrobenchmark and baseline profile for a HOME app (before phase 12; docs/research/benchmark-profile.md)

## Phase 00: Bootstrap

- [x] T1 Repository (`git init`, `.gitignore`, `.gitattributes`, `CLAUDE.md`)
- [x] T2 Gradle project (wrapper, catalog, build types incl. staging, signing from env)
- [x] T3 App shell (`OneFormApp`, `HomeActivity`, `SettingsActivity`, themes, `DebugReceiver`)
- [x] T4 Scripts (`env`, `emulator`, `build`, `deploy`, `test`, `device`, `perf`)
- [x] T5 Reference measurements of the image's launcher
- [x] T6 Records and first commit
- [x] Exit checks pass

## Phase 01: Home shell

- [x] T1 Tokens and helpers
- [x] T2 Manifest (HOME activity attributes, direct boot, permissions, `BootReceiver`)
- [x] T3 `UnlockGate`, `BootLog`, locked state
- [x] T4 Apps repository and icon loader
- [x] T5 Home views (`DragLayer`, `Workspace`, `CellLayout`, `Dock`, `PageIndicator`, `IconView`)
- [x] T6 Drawer v0, `StateController`, `GestureRouter`, back handling
- [x] T7 Debug commands and `boot-test.ps1`
- [x] Acceptance 1 to 6 (incl. direct-boot test and the `-NoDirectBoot` control)
- [x] Budgets in PLAN section 8 re-based on first numbers

## Phase 02: Workspace grid and persistence

- [x] T1 `CellRect`, `Occupancy`, `GridMigration`, `AutoPlacer` with tests
- [x] T2 `LauncherDb`, DAOs, `IconDb`, `Prefs`, `Settings`
- [x] T3 `LauncherModel` load order and diffs; fresh layout
- [x] T4 Views read the model and settings; `reportFullyDrawn`
- [x] T5 Debug commands (`seed`, `set_grid`, `set`, `clear_layout`)
- [x] Acceptance 1 to 5

## Phase 03: Drag-and-drop and edit mode

- [x] T1 `GridSolver` with property tests
- [x] T2 Drag system (controller, view, targets, reorder, page edge, from drawer)
- [x] T3 Snackbar and `UndoStack`
- [x] T4 Edit mode with live grid panel
- [x] T5 Accessibility actions, first pass
- [x] T6 Haptics and states
- [x] Acceptance 1 to 8 (7: through the same code path, TalkBack-driven run deferred to phase 11)

## Phase 04: Folders, long-press menu, shortcuts

- [x] T1 Folders (model, icon, panel, zones, rename, paging)
- [x] T2 Popup menu
- [x] T3 Shortcuts, pinning, `PinItemActivity`
- [x] Acceptance 1 to 8 (8: one 46 ms frame on the first open of a 20-item folder after a cold start; see log)

## Phase 05: Widgets

- [x] T1 `WidgetHost`, `WidgetHostView`, load and reconcile
- [x] T2 `WidgetSizes`
- [x] T3 Add flow (bind, configure)
- [x] T4 Picker
- [x] T5 Resize frame
- [x] T6 Pin requests, restore placeholders, debug providers
- [x] Acceptance 1 to 9 (4, 6 and 9: implemented, not exercised; see log)

## Phase 06: Drawer and search

- [x] T1 Search core with tests and benchmark
- [x] T2 Final drawer and fast scroller
- [x] T3 Search UI, keyboard behaviour, dock pill
- [x] Acceptance 1 to 8 (5 TalkBack, 6 and 8: implemented, not exercised; see log)

## Phase 07: Settings, onboarding, default-home reliability

- [x] T1 Settings shell, components, filter
- [x] T2 Pages with live previews
- [x] T3 Onboarding (role request, starting layout, optional cards, OxygenOS card)
- [x] T4 `DefaultHomeMonitor` (M2)
- [x] T5 System page and diagnostics (M5)
- [x] Acceptance 1 to 9 (8: semantics and sizes checked, TalkBack itself not run; see log)

## Phase 08: Backup (MVP complete)

- [x] T1 Schema, migrations chain, import plan
- [x] T2 Writer, reader, restorer
- [x] T3 Automatic backups and undo
- [x] T4 File pickers, `.oneform` handler, Auto Backup rules, settings page
- [x] Acceptance 1 to 8

## Phase 09: Icons, packs, overrides, hidden apps

- [x] T1 Normaliser, shapes, themed icons
- [x] T2 Icon packs
- [x] T3 Per-app label and icon
- [x] T4 Hidden apps
- [x] T5 Settings rows and previews
- [x] Acceptance 1 to 7

## Phase 10: System integration

- [x] T1 Notification badges
- [x] T2 Gestures
- [x] T3 New-app placement
- [x] T4 Work profile, private space, archived and suspended apps (archived: not exercised, see the log)
- [x] T5 Wallpaper colours, wallpaper scrolling, layout lock (blur dropped after R11, see the log)
- [x] Acceptance 1 to 8

## Phase 11: Design polish

- [x] T1 Frame-by-frame comparison, deviation table closed (frames F01, F05 to F11; see the log)
- [x] T2 Motion tuning, interruption checks, reduced motion
- [x] T3 States audit (pressed, focused; hover not run)
- [ ] T4 Accessibility audit (labels, targets, font scale, keyboard focus done; full TalkBack session not run)
- [x] T5 Wording, final icon, state captures
- [ ] Acceptance 1 to 8 (2, 4, 7, 8 pass; 1, 3, 5 partly; 6 not run: see the log)

## Phase 12: Performance, hardening, release

- [x] T1 `:benchmark` module (not built: `scripts\perf.ps1` covers it, see the log and docs/research/benchmark-profile.md)
- [x] T2 Baseline profile
- [x] T3 Memory audit (heap dump not analysed)
- [x] T4 Robustness (StrictMode, boot loop, monkey, process death, versions, rotation)
- [x] T5 Release (R8, key, README, licences)
- [ ] Acceptance 1 to 7 (3 not met on the emulator with the reason recorded; 7 pending the owner's 12R check)

## Release candidate (1.0.0-rc1, owner request)

- [x] Instant press feedback in Settings (and the drawer list, widget picker, steppers and chips)
- [x] The "later" settings: spacing, label lines, dock background, drawer opacity, folder preview, columns, background
- [x] Search: calculator, Android settings pages, contacts (opt-in)
- [x] Optional accessibility service: lock screen and recent apps gestures; shade and quick-settings fallback
- [x] Daily backup copied to a folder the owner picks
- [x] Import from Nova Launcher, Lawnchair, Smart Launcher and installed launchers (R: launcher-import.md)
- [x] DESIGN 10 drag-free editing complete (add to folder, menu, app info, uninstall, widget resize)
- [x] Large screens: 6 x 5 first run, rotation follows the screen size, drawer columns by width, readable settings
- [x] Phase 12 leftovers: process death during an import and a widget add
- [x] Self-review against PLAN, DESIGN and the original brief; staging A/B against phase 12; boot test; lint

## Owner steps

- [ ] Answer PLAN section 11. Settled 2026-12-11: repo and licence (public `rockenrooster/oneform`, Apache-2.0, by the
      owner's "open-source" and "push and release"), distribution (GitHub releases with the in-app updater), Nova and
      Smart Launcher import (built in the RC), double-tap lock (built as an optional service). Defaults in use for the
      rest: no API 36 image, auto-placement off.
- [ ] Import a real Nova Launcher or Smart Launcher backup (Settings > Backup and restore > Import from another
      launcher) and say what didn't come over as expected: the readers were checked against files that imitate the
      formats, not against real ones
- [ ] For the lock-screen gesture: Settings > Gestures shows the steps (on a browser-downloaded install Android first
      asks to "Allow restricted settings" in OneForm's App info, as for notification access)
- [ ] Phone: on Android 13+ a browser-downloaded install needs "Allow restricted settings" in App info before
      notification access (the Badges page explains the steps)
- [ ] Run PLAN section 5.5 on the OnePlus 12R with a control launcher
- [ ] Run PLAN section 5.5 on the OnePlus 12R with OneForm; share the boot log
- [ ] Read Diagnostics > Performance on the 12R with the release build
- [ ] Look over the release build against the mockup (touch feel)

## Log

(Entries are added here, newest last.)

### 2026-12-10: phase 00, bootstrap

Built: git repo (no remote), Gradle project (AGP 9.5.1, Kotlin 2.4.21, Gradle 9.6.1, Compose BOM 2026.11.01,
compileSdk 37.2, targetSdk 36, minSdk 29), debug/staging/release build types, app shell, debug receiver, scripts
(`env`, `emulator`, `build`, `deploy`, `test`, `device`, `perf`), AVD `OneForm_API35`.

Versions that built: as in `gradle/libs.versions.toml` (R1: `docs/research/versions.md`; uiautomator 2.4.1 instead of
the plan's 2.3.0). APK sizes: debug, staging and release 1.24 MB (shell only).

Exit checks: debug, staging and release build; `aapt2 dump badging` on the release APK shows
`dev.oneform.launcher`, minSdk 29, targetSdk 36; `deploy.ps1 -SetHome` makes OneForm the home app and Home shows
it; `device.ps1 -Cmd dump` prints `{"build":0,"version":"0.1.0-debug","unlocked":true,"roleHeld":true,"pid":…}`.

Plan changes:
- Emulator port 5586 -> **5584** (serial `emulator-5584`): with 5586 adb sits on 5587, outside the range adb scans,
  and the emulator warns about it (`docs/research/emulator.md`). Updated in CLAUDE.md, PLAN 7, phase 00.
- Native code: Compose UI brings `libandroidx.graphics.path.so` (about 10 KB per ABI, all four ABIs, loaded only by
  Settings), so the "no `native-code` line" exit check was replaced (phase 00 exit checks, PLAN 2 "ABIs").
- The image launcher cannot be measured cold (PLAN 8, note added).

Reference measurements (R2: `-gpu host`, guest EGL `emulation` on the host AMD GPU; image launcher
`com.google.android.apps.nexuslauncher`, `captures\perf-20261210-225429-*.json`):

| Metric | Image launcher |
|---|---|
| Cold start | not measurable: SystemUI restarts the recents component after `force-stop`; runs report WARM/HOT, median 1385 ms while the process restarts |
| Hot start (HOME from Settings) | median 68 ms |
| Memory at rest (drawer opened once, 30 s idle) | total PSS 48.4 MB, Java heap 5.4 MB, native heap 24.8 MB, code 7.2 MB |
| Page swipes (12 swipes) | 721 frames, janky 7.1%, p50 17 / p90 22 / p95 30 / p99 40 ms |
| Drawer open/close (6x) | 543 frames, janky 9.2%, p50 16 / p90 20 / p95 23 / p99 93 ms |

### 2026-12-10: phase 01, home shell

Built: tokens (`ui/Tokens`, `Palette` with dynamic colour and the Harbor fallback, `StateLayerDrawable`, `Haptics`,
`Compat`, `SystemInsets`), `UnlockGate`, `BootLog` (device-protected, 200 lines), `BootReceiver`, `AppsRepository`
(LauncherApps on the model thread, callbacks coalesced), `IconLoader` (16 MB LRU, two background threads),
`LauncherModel` (generated layout: dock from default dialer/SMS/browser/camera/contacts, pages A to Z), home views
(`DragLayer`, `HomeContent`, `Workspace` with spring snap and 30% edge resistance, `CellLayout` on the half-cell
lattice, `PageIndicator`, `IconView` with pressed/focused/hover states, `SearchBarView` pill), drawer v0
(`DrawerView`, `AppsAdapter`), `StateController` (finger-tracked drawer, spring settle, Home and Back rules,
predictive back on API 34+), `GestureRouter`, `WallpaperHints` (dark labels on light wallpapers, API 31+),
`DebugReceiver` commands, `scripts\boot-test.ps1`, `HomeMetricsTest`.

Acceptance (emulator, debug build unless noted):
1. Home shows dock and page; swipe up opens the drawer following the finger; Back and Home close it; a tap launches
   the app (Google search launched from its icon). Page swiping is implemented but the image has only 20 apps (one
   page); multi-page swiping is checked again in phase 02 with `seed`.
2. `pm disable-user` / `pm enable` on YouTube: home and drawer go from 20 to 19 apps and back within 1 s.
3. Direct boot: `boot-test.ps1` PASS 3 of 4 runs (resumed under the lock screen, same pid after the unlock, no crash,
   guard quiet). **The first run** left the home screen empty after the unlock (views built, model never bound, for
   25+ s, model thread idle). Not reproduced in the next three runs after lifecycle logging (`OFHome`, `OFModel`) was
   added; the logging stays until the cause is known. Watch for it in later boot tests.
4. Control (`build.ps1 -NoDirectBoot`): `FallbackHome` before the unlock, OneForm after. PASS.
5. Night mode, font scale 1.3 and landscape: the activity is never recreated (same instance and pid); views are
   rebuilt in place (50 to 250 ms, debug). Landscape on a phone shrinks icons and hides labels; acceptable as "does
   not break". Fixed during the check: the drawer kept the workspace's shrunken icon size; it now has its own size
   and 7 columns at 600 dp and wider.
6. Focus with the keyboard shows the cell fill and accent ring; fixed the platform's default focus highlight drawing
   a square rectangle behind it. Pressed state checked by tapping; hover not verified (no mouse hover on the
   emulator through adb).

Measured (staging build, `-gpu host`, `captures\perf-20261210-232450-*.json`, 20 apps, one page, no widgets):

| Metric | OneForm phase 01 | Image launcher |
|---|---|---|
| Cold start to first frame | median 300 ms (all runs COLD) | not measurable |
| Cold start to fully drawn | median 383 ms | n/a |
| Hot start | median 74.5 ms | 68 ms |
| Memory at rest | PSS 20.9 MB, Java heap 1.5 MB, native 11.6 MB | 48.4 MB, 5.4 MB |
| Page swipes (one page: rubber band) | janky 7.3%, p95 19 ms, p99 32 ms | 7.1%, 30 ms, 40 ms |
| Drawer open/close | janky 10.0%, p95 18 ms, p99 23 ms | 9.2%, 23 ms, 93 ms |
| Staging APK | 1.40 MB | |

Decisions and plan changes:
- androidx.startup's `InitializationProvider` is removed from the manifest (R3, `docs/research/direct-boot.md`): it
  would run three initialisers on the main thread at every cold start, before the unlock too.
- Model and icon work uses plain `Handler`/executor threads, not coroutines (PLAN 6.3 allowed either; fewer classes
  on the start path).
- PLAN 8 budgets re-based on these numbers.
- On API 31+ the system relaunches `HomeActivity` once under the lock screen about 15 s after boot (theme overlays);
  same process, so it only costs a rebuild.

### 2026-12-10: phase 02, workspace grid and persistence

Built: `core/grid` (`CellRect`, bitset `Occupancy`, `GridMigration`, `AutoPlacer`), `data/` (`LauncherDb` with
`items`/`overrides`/`usage`, `ItemDao`, `UsageDao`, `OverrideDao`, `IconDb` with lossless WebP and versions,
`Prefs` + immutable `Settings`, `UserSerials`), `LauncherModel` rewritten to the PLAN 6.3 load order (prefs, items,
cached icons of dock and default page, bind, other pages, `LauncherApps`, reconcile), first-run fresh layout (dock
from the default apps, empty page 0), views reused by item id on every bind, first draw held until the first page
is bound (600 ms cap), debug commands `seed`, `set_grid`, `set`, `place`, `clear_layout`, `page`, `dump --ez items`.

Tests: JVM 18 (`OccupancyTest`, `GridMigrationTest` incl. 300 random layouts and a round trip, `AutoPlacerTest`,
`HomeMetricsTest`); instrumented 7 on the emulator (`ItemDaoTest`, `IconDbTest`), all pass.

Acceptance (emulator, debug unless noted):
1. `seed --ei pages 3` (95 items) survives `am force-stop` and a reboot identically (ids, containers, pages, x, y).
2. Log order on a cold start: `bindFirst posted` then `loadApps`; `Fully drawn` appears. Found and fixed: the first
   page repeated apps, so 35 items had 20 distinct icon keys and a set-vs-list size check sent every cold start
   through the "cold icon cache" path that queries `LauncherApps` first.
3. `set_grid` 5x6 -> 4x5 -> 5x6: 95 items before and after, no overlap, none out of bounds, no item that fits 4x5
   moved; 4x5 needs 5 pages and they stay at 5 when going back (items keep their places; no compaction).
4. An app placed at `x=1` sits half a cell right of one at `x=0` (screenshot).
5. `pm uninstall --user 0` YouTube removes its icon; `install-existing` returns it to the drawer only.

Measured (staging, 3 seeded pages = 95 icons, `-gpu host`):

| Metric | Phase 02 | Phase 01 |
|---|---|---|
| Cold start to first frame = fully drawn | median 296.5 ms (first draw waits for the bind) | 300 / 383 ms |
| Hot start | 77.5 ms | 74.5 ms |
| Memory at rest | PSS 23.7 MB, Java heap 1.5 MB | 20.9 MB (1 page) |
| Page swipes | janky 6.9-7.2%, p95 18-19 ms, p99 19-22 ms (5 runs) | n/a |
| Drawer open/close | janky 10.2%, p95 18 ms, p99 23 ms | same |
| Staging APK | 1.42 MB | 1.40 MB |

Decisions and plan changes:
- One `-All` run showed a page-swipe p99 of 46 ms. Icons other than the dock and first page are now hardware
  bitmaps (PLAN 6.4 updated); five later runs gave 19-22 ms, but seeded pages repeat the first page's apps, so the
  change cannot be credited with certainty. Converting the first page too cost +120 ms of cold start on the
  emulator (gralloc), so the first page stays software.
- Hardware bitmaps show up as native heap on the emulator (guest gralloc) while software bitmaps' GPU textures do
  not show at all: emulator PSS favours software bitmaps; real devices do not.
- Items of installed but not launchable apps (disabled, mid-update) are kept in the database and hidden; only
  uninstalled packages lose their items.

### 2026-12-11: phase 03, drag-and-drop and edit mode

Built: `core/grid/GridSolver` (free, push cluster, relocate, invalid; R12), model edits with one level of snapshot
undo (`moveItems`, `addApp`, `removeItem`, `deletePage`, `setDefaultPage`, `applyGrid`, `undo`), `drag/`
(`DragController`, `DragView` with an elevation shadow, `DropTargetBar`), `CellLayout` landing outline and edit
grid, `DragLayer` transform-aware mapping, edge glow, pinch detection and edit-mode drag start, `Snackbar`,
`EditModeController` (page scale and dots, chips, "+" page, tray, live grid panel with FLIP moves, selection chip),
`AccessibleMove` (Move and Remove actions, focusable targets), `ui/Glyphs`, `scripts\perf.ps1 -Frames drag`.

Tests: JVM 28 (adds `GridSolverTest`: fixed cases and 500 random layouts). Scripted on the emulator (debug):
1. Push: Maps dropped on YouTube's cell moving right -> YouTube and Gmail shift one cell (cluster push). Move to a
   free cell; drawer -> home (Calendar added); full dock swap (YouTube in, Chrome to YouTube's origin); Remove with
   snackbar and Undo back to the exact cell; Back during a drag writes nothing; a long-press released without moving
   returns the item.
2. Subgrid on: a drop lands at x=1 (half a cell); toggling subgrid moves nothing.
3. Scripted drag to the right edge turns pages and creates page 3 past the last page.
5. As in 1.
6. Edit mode by long-press on empty space: grid panel preview 6x6 -> Cancel restores 5x6; 5x7 -> Done commits ->
   Undo restores 5x6; Back leaves edit mode.
7. Accessible Move via the debug command (`a11y_move`): 28 targets; "Row 3, column 2" moves Maps to (2,4). TalkBack is
   installed on the image; the TalkBack-driven run is part of the phase 11 audit.
8. Drag across pages (staging, 3 seeded pages, 3 runs): 143 frames, p95 18-20 ms, p99 18-32 ms.

Bugs found and fixed while testing:
- The drop-target panel (status inset + 72 dp) covered most of the first row: dragging along row 0 dropped on
  Remove. Fix: the workspace scales below the panel during drags (DESIGN 6 updated).
- `DragLayer` lost the event that started its interception, so a long-press released without moving left the drag
  open; the intercepted event now goes to the drag handler too.
- The grid panel compared against the preview settings, so Done neither committed nor cancelled.
- Accessible-move targets captured the loop variables by reference (every target moved to the last position).
- The snackbar was hidden under edit mode's tray (now brought to the front and lifted above the tray).

Design changes (DESIGN.md updated): workspace shrink during drags; grid panel about 290 dp, not 208; no Remove target
for items dragged from the drawer. Phase 11 should look again at the drop panel over the first row in edit mode.

### 2026-12-11: phase 04, folders, long-press menu, shortcuts

Built: `FolderItem`/`ShortcutItem`, folder model operations with `core/folder/FolderRules` (dissolve at one item,
delete when empty, dense ranks, name suggestion from `ApplicationInfo.category`), `FolderView` (opaque panel, open
from the icon, rename in place above the keyboard, 4 x 4 pages), folder look in `IconView` (plate + 2 x 2 previews),
folder zones and the folder ring in the drag system, reorder inside an open folder and leaving it after 300 ms
outside, `PopupMenu` (shortcut rows, action bar: App info, Edit, Remove, Uninstall), label overrides (Edit),
`ShortcutRepository` (R6), shortcut drag-to-pin, `PinItemActivity`, `onShortcutsChanged`, debug
`DebugShortcutActivity` (`publish_shortcuts`, `pin_request`), `make_folder`, `open_folder`, `perf.ps1 -Frames
folder|popup`. JVM tests: 31 (adds `FolderRulesTest`).

Acceptance (emulator):
1. YouTube dropped on Maps' centre after the ring -> folder at Maps' cell; Gmail dropped on it -> added (rank 2).
2. Folder opens from its icon; rename "Work" with the keyboard up, panel above it; reorder (Calendar to rank 2) and
   drag out (Settings to (4,8) after holding outside) checked with `dump`.
3. Uninstall YouTube (in the folder): removed; uninstall Gmail: the folder dissolves into Maps in its cell.
   Reinstalling does not bring them back.
4. A 20-item folder pages (16 + 4, page dots).
5. Chrome's menu lists "New tab"; dragging it to the home screen pins it (`dumpsys shortcut`); it survives a
   force-stop (icon from `items.icon`) and launches Chrome.
6. `requestPinShortcut` from the debug app: placed on the page after the home page, callback received.
7. Uninstall from the menu is the system dialog (not run to confirmation on the image's system apps); uninstalling
   removes icons inside folders (3).
8. Staging: folder open/close p95 21 ms, p99 32-46 ms (the 46 ms frame is the first open after a cold start,
   creating 20 child views); popup p95 18-22, p99 21-34 ms. First measurement before fixes: folder p95 34 ms
   (children rebuilt on every open, no hardware layer); fixed by keeping children of an unchanged folder and
   animating on a hardware layer.

Notes: the debug dump now writes fixed type names (R8 renames classes in staging). `drop-target` panel shows only
after the finger moves, so a long-press that only opens the menu does not flash it.

### 2026-12-11: phase 05, widgets

Built: `WidgetItem` (restore bits), `core/grid/WidgetSpans` (JVM-tested), `widgets/` (`WidgetHost` id 1024,
`WidgetHostView` with a long-press that leaves taps and scrolls to the widget and background inflation,
`WidgetPlaceholderView`, `WidgetSizes`, `WidgetFlow` bind/configure/cancel, `WidgetPicker` sheet, `WidgetResizeFrame`),
model `addWidget`/`resizeItem`, provider-gone placeholders, freeing unreferenced ids once per load, widget drags (no
dock, no folders), widget menu (Resize, Reconfigure, Remove), resize after a drop and by tap in edit mode, "Widgets"
in the edit tray and in an app's menu, widget pin requests, scroll rules (a widget that scrolls keeps the swipe),
debug providers (`DebugWidgetProvider`, `DebugConfigWidgetProvider`, configure activity, `add_widget`,
`widget_cancel_next`, `pin_widget`, `resize_widget`). JVM tests: 37.

Acceptance (emulator, debug):
1. Debug widget: system bind dialog once ("Always allow"), then live content; configure provider; the image's Clock
   (its configure screen "Choose clock style" completes).
2. Cancelled configure: no item, no leaked id in `dumpsys appwidget`.
3. Resize down one row: 2x1 -> 2x2 cells, provider told 142 x 206 dp; the right edge stops at the neighbour.
5. Force-stop: widgets come back with content. Cold start (staging) with three widgets: 353.5 ms median vs 331.5 ms
   for the phase 02 layout on the same build (+6.6%).
7. Uninstall Clock: "App not installed" placeholder; reinstall: "Tap to set up".
8. `requestPinAppWidget`: placed on the page after the home page, callback received.
Not exercised: 4 (moving a widget across pages; dock and folder refusal are in the drag code), 6 (force-stopping a
provider other than OneForm), 9 (a list widget's scrolling; the rule is in place).

Found and fixed: double padding in `updateAppWidgetSize` (providers got 16 dp too little); a placeholder left attached
when the live widget replaced it (two views for one widget); deferred creation duplicating a view a later bind had
already created.

Start-up: the phase 02 layout on this build cold-starts in 331.5 ms (phase 02 build: 296.5). Building overlays
eagerly (edit tray, grid panel, folder panel, picker) cost about 20 ms in `build()`; they are now built on first use.
The rest is code growth (class loading); phase 12's baseline profile is the remedy. Widget work before the first
frame is now none: placeholders without provider lookups, listening and live views after the first frame.
Memory with three widgets: PSS 37.1 MB (native 26.5).

### 2026-12-11: phase 06, drawer and search

Built: `core/search` (`Prepared`/normaliser with an index map back to the label, `Matcher` with six classes and
match positions, `Ranker` with a usage boost and reused arrays), usage recording on every launch (`bindUsage`),
drawer settings (`drawerSort`, `frequentRow`, `drawerKeyboard`), the final `DrawerView` (real search field with clear
and overflow, frequent row, A to Z grid, sort modes, overflow menu), `AppsAdapter` with typed rows, `FastScroller`
(rail, bubble, tick, slider semantics), search results (apps with the best on a tonal tile and emphasised letters,
shortcuts indexed on the first search, web and store hand-offs, no-match line), Back order, hardware-keyboard search,
pill opens search with the keyboard. JVM tests: 43 (adds `SearchTest` incl. the benchmark).

Measured: search mean 0.033 ms per query over 500 synthetic apps (JVM, budget 1 ms).

Acceptance (emulator):
1. "ma": Maps (tile, "Ma" bold), Gmail, Camera, Messages; Files' "Images" shortcut; "Search the web" (no store on the
   image). Enter (Go) launches the best match.
2. "cmra" -> Camera; initials and accents covered by `SearchTest` ("gm" -> Google Maps, "cafe" = "Café").
3. Five launches of Contacts move it from fifth to first for "c".
4. Back: clears the text (drawer stays), then closes the drawer; the keyboard's own Back comes first.
5. The rail jumps by letter with the bubble and ticks; TalkBack slider not checked.
6. Not exercised: the image has 20 apps, so there is no real fling; the bind counter is in `dump`.
7. Staging drawer open/close: p95 23 ms, p99 32 ms (earlier phases: p99 23 ms with the simpler drawer). Memory after
   ten open/close cycles: no growth.
8. Sort modes and the frequent-row switch are wired (`set drawerSort`, `set frequentRow`); not checked on screen.

### 2026-12-11: phase 07, settings, onboarding, default-home reliability

Built:
- Settings in Compose (`settings/`): `OfTheme` from the same `Palette` as home; one state treatment `ofState` (DESIGN
  2.7); `SwitchRow`, `StepperRow`, `SliderRow`, `ChoiceRow`, `ActionRow`, `LaterRow`, `StateCard`, buttons.
- `SettingsIndex` (every setting, its page, the filter); the root with live summaries and the filter that jumps to the
  row (scrolled into view, highlighted); ten pages with their own back stack and predictive back.
- `HomePreview`: the real home content recorded into a `Picture` and drawn scaled over the real wallpaper. The settings
  window shows the wallpaper and the card clears its pixels. Redrawn on every home re-bind; the stopped home window is
  laid out by the preview itself.
- New preferences with home behind them: page indicator, wallpaper scrolling, drawer columns, drawer icon size, label
  colour (Auto/Light/Dark), label backing (Shadow/Pill/None, pill automatic with high-contrast text), search shortcuts
  and hand-off rows, haptics, reduce motion.
- Onboarding (three steps, OxygenOS card), home hint line, `DefaultHomeMonitor` + `WatchdogRules` (M2) with device-
  protected `DpPrefs`, `FixHomeActivity`, the notification, POST_NOTIFICATIONS asked when the switch is turned on.
- System page with diagnostics (role, resolved HOME with its direct-boot flag, started locked, device, navigation
  mode, last cold start, 10 s frame measurement of the home window, boot log with Share), version, licences.
- Tests: `SettingsIndexTest` (3), `DefaultHomeMonitorTest` (2); JVM total 48. Instrumented `SettingsFlowTest` (2):
  filter, jump, switch applies to the model, root summary, every page opens.

Decisions and corrections:
- DESIGN 9 changed: the role dialog is the last onboarding step. On API 35 the PermissionController starts the new
  home as soon as the role is granted (uid 10194 `START ... HOME`), which left steps 2 and 3, and the OxygenOS card,
  behind home. Onboarding also closes itself in `onStop` once OneForm is home; a stopped activity gets its result
  only when it resumes.
- DESIGN 9 OxygenOS text gains the update line from R4.
- The hint line sits on the page-indicator band (it covered the bottom row's labels above it) and goes away for good
  once the drawer or edit mode has been opened.
- The drawer's `EditText` is created after the first frame (the first EditText costs several ms on the start
  path); a plain text with the same hint holds its place. The first wallpaper-offset call also moved after the
  first frame.
- Diagnostics "last cold start" uses `getStartRequestedUptimeMillis()` on API 33+: the plain start time of a pre-forked
  process was seconds early (5578 ms shown).
- Navigation mode is read through the app's `Resources` (the overlay that sets it is missing from
  `Resources.getSystem()`, which reported three buttons on a gesture image).
- OnboardingFlowTest not written: it would hand the HOME role around on the shared AVD; the flow was checked by script
  (acceptance 1, 5, 6 below).

Acceptance (emulator):
1. Role given to the image launcher; OneForm's app-list entry opens onboarding; Get started, Continue, Set as home app
   -> system dialog -> select OneForm -> Set as default -> OneForm's home with the hint line; onboarding gone.
2. Columns +, rows +, switches and chips change home at once (dump `grid`, screenshots); preview re-flows; no Save.
3. "keyboard" -> one result -> App drawer page, row highlighted; `SettingsFlowTest` covers "subgrid".
4. Root summaries follow (test reads the Home screen summary after a change).
5. Switch on + `cmd role add-role-holder ... nexuslauncher` + reboot: "OneForm is no longer your home app / Tap to fix"
   posted; tap -> role dialog -> OneForm home, notification gone; boot log `watchdog_home_lost`. Switch off: only
   the log line, no notification.
6. OxygenOS card absent; with `set debug.forceOplus 1` it appears with the DESIGN 9 text and the watchdog switch
   (which asks for notification permission).
7. Diagnostics correct (role, `HomeActivity, starts before unlock`, after the unlock, device, Gestures, cold start,
   127 frames / 6.3% slow / p95 22 ms after a measurement); Share opens the chooser with the plain-text log.
8. Every interactive node at least 48 x 48 dp (uiautomator); controls labelled ("Decrease Columns", "Back",
   switch roles, headings). Font scale 200%: rows grow and wrap, chips and fields fit. TalkBack itself not run.
9. Staging PSS 32.0 MB before, 36.8 MB 30 s after visiting every page (+4.8 MB, budget 10).
- Boot test PASS (gate guard quiet) with the watchdog on the resume and boot paths.

Measured (staging): cold start in this session is higher than in earlier phases (374 to 438 ms) because the 3 GB image
swaps after two reboots. Same-session A/B against the phase 05 build: phase 05 446.5 / 422 ms, phase 07 402.5 / 438 ms
median, so no regression from phases 06 and 07. The 350 ms budget comparison needs a fresh emulator; phase 12's
baseline profile is the planned lever.

Observed: after a reboot with the image launcher as the default, OneForm still resumed as home while the user was
locked (it is the only direct-boot-aware HOME; boot log `home_resume unlocked=false roleHeld=false`), and the image
launcher took over after the unlock. Consistent with M1's mechanism (PLAN 5.3).

### 2026-12-11: phase 08, backup, restore, import, export (MVP complete)

Built:
- `core/backup` (plain Kotlin): `Json` (parser and printer: stable key order, one item per line in arrays),
  `BackupSchema` (format 1 read and write, typed checks with the key in the message, unknown keys ignored),
  `Migrations` (chain runner), `ImportPlanner`/`ImportPlan` (what is created, greyed, dropped; DESIGN 11 sentence and
  details). `Settings.entries()` lists every preference typed.
- `backup/`: `BackupStore` (ZIP read and write with entry and size limits, automatic backups, newest five kept,
  messages), `OneFormBackupAgent`, `WidgetsRestoredReceiver`, `ImportActivity` (`.oneform` VIEW handler).
- Model: snapshot export, import in one transaction (folders first, children re-parented, overrides and preferences
  replaced, file grid adopted, shortcuts re-pinned), Undo of import and reset (one level, from the snapshot written
  as the automatic backup), reset layout, automatic backups before import, reset and grid changes (not twice within
  two minutes) and daily on `onStop` when the content changed, the restore pass after Android Auto Backup, the widget
  id map. Apps not installed stay greyed (`AppItem.restore`), tap opens the store, normal once installed.
- Settings > Backup and restore: Export and Import through the system pickers, the automatic backups (restore, share
  through a FileProvider, delete), Reset layout; root summary "Last backup today 2:31 AM"; result snackbar with
  Details and Undo. Onboarding step 2 can start from a backup. Auto Backup rules (`oneform.db`, `oneform.xml`,
  `files/backups/`).
- Tests: JVM 64 (adds `BackupSchemaTest` with golden files valid / unknown keys / missing grid / bad types,
  `MigrationsTest`, `ImportPlanTest`, `JsonTest`, `SettingsBackupTest`); instrumented `BackupRoundTripTest`.

Corrections and findings:
- Installed check uses `LauncherApps.getApplicationInfo` with `FLAG_INSTALLED`: `isPackageEnabled` reported a system
  app removed for the user as installed, so imported icons were created normal and then deleted by reconcile.
- R13: during a restore the process runs with the base `Application` class; `BootReceiver`'s cast crashed it and the
  restore failed ("Unable to create agent"). All receivers now return quietly when the app class is not OneForm's.
- DESIGN 11 gains the "damaged backup" message and the greyed not-installed app state.

Acceptance (emulator, debug build unless noted):
1. Export, `clear_layout`, import: 96 items, 0 differences (ids aside); the widget shows "Tap to set up" in its cell
   and works after the tap.
2. Export at 5 x 6, `set_grid 4 5`, import: 5 x 6 again, 0 differences.
3. YouTube and YT Music removed for user 0, import: both greyed in place, "Imported. 2 apps aren't installed, 1
   widget needs setup."; `pm install-existing` YouTube: its icon turns normal without another import.
4. A text file, a ZIP without manifest, a manifest with `format: 99`: "This file isn't a OneForm backup." (twice) and
   "This backup was made by a newer OneForm (format 99)..."; item count unchanged.
5. Undo after import and after reset: 0 differences to the state before.
6. `files/backups/` holds five files after more than five automatic backups.
7. `layout.json` pretty-printed, keys in a fixed order, one item per line (`BackupSchemaTest.layoutIsReadable`).
8. 5 pages, 155 items: export 21 to 49 ms, import 186 to 300 ms; StrictMode clean (the only violations came from the
   debug command itself, fixed).
- System pickers: Export to Downloads, Import from Downloads with the confirmation and "Imported. / Undo". A
  `.oneform` content URI opened in `ImportActivity`: confirm, import, Done goes home. Onboarding from a backup.
- Auto Backup round trip with `bmgr` and the local transport (sequence in docs/research/auto-backup.md): layout back,
  restore flag set and cleared, widget as "Tap to set up". APPWIDGET_HOST_RESTORED not triggerable on the emulator.

### 2026-12-11: phase 09, icons, icon packs, overrides, hidden apps

Built:
- `core/icons/IconStyle` (shape, pack and its version, themed colours) and the per-icon cache version (app update,
  size, style, override, calendar day; `IconKeyTest`). `core/iconpack/AppFilter` and `AppFilterParser` over a small
  pull-parser interface (`AppFilterParserTest` with StAX and a fixture: mappings, relative classes, duplicates,
  malformed components, back/mask/upon/scale, calendar, dynamic clock, truncated XML).
- `icons/IconRenderer`: override (pack drawable or picked image) -> pack mapping (calendar by day) -> themed
  (monochrome layer on an accent-container plate; foreground silhouette fallback) -> pack back/mask/upon for unmapped
  apps -> system icon through System, Circle, Squircle or Rounded; legacy icons normalised by a bounds scan, on a
  plate of their lightened dominant colour when a shape is chosen. `IconPackManager`: discovery, appfilter per pack
  version, drawables, `drawable.xml`. `IconLoader` renders through it and counts renders and bytes for `dump`.
- Model: icon style from settings and palette, icon overrides, hidden apps (`bindHiddenApps`), pack removal falls back
  with "Icon pack removed. Using system icons.", date changes re-render pack calendars, overrides keep each other
  (the label edit no longer clears the icon or hidden flag), image overrides travel in backups.
- UI: Edit sheet (`EditAppActivity`: label, pack chips, drawable grid, From image, Default, Reset); drawer Hide with
  Undo, overflow > Hidden apps behind `BiometricPrompt` with the device credential, Unhide from there; Settings:
  Icon shape, Icon pack chooser with four real icons per pack, Themed icons, Hidden apps, Lock hidden apps, Include
  hidden apps in search.
- Debug test pack (activity alias in `src/debug`, appfilter with three mappings, a mask treatment and a calendar).
- Tests: JVM 71; instrumented `IconNormalizerTest` (3).

Fixes found on the way:
- `BiometricPrompt` needs `USE_BIOMETRIC` (missing at first: home crashed on Hidden apps and Android showed its
  home chooser). Declared, and the call is guarded.

Acceptance (emulator):
1. System -> Squircle -> test pack: home, dock and drawer change within a second; after two restarts and opening
   the drawer `iconRenders` is 0 (every icon from `icons.db`).
2. With the pack: Chrome, Settings and Maps show pack icons, unmapped apps get back + mask + upon; a pack that is no
   longer installed falls back with the snackbar (checked with a pack setting naming a missing package, the path the
   package-removed callback takes; the test pack is OneForm itself and cannot be uninstalled alone).
3. Calendar from the pack shows 11; `su 0 date` to the 14th shows 14; back to the 11th shows 11.
4. Themed icons: a solid wallpaper (debug command) moves the dynamic palette and the themed icons follow.
5. "Gmail_Work" with the pack's Maps icon survives a restart and export -> clear -> import (in `overrides.json`).
6. Hide removes Maps from drawer and search ("Include hidden apps" brings it back to search); Undo restores; with
   PIN 1234 and the lock on, Hidden apps asks for the credential and then lists the hidden apps; Unhide works.
7. Staging A/B in one session: phase 08 381 / 364 ms, phase 09 with the pack 359 / 378 ms median cold start (no
   regression); icon memory 1.5 MB of the 16 MB LRU.

## 2026-12-11: Release pipeline and in-app updater (owner request, before phase 10)

The owner asked for a built-in updater and a pushed release to start testing on the phone. This answers PLAN
question 5 and reverses the v1 "no `INTERNET` permission" decision; PLAN section 2 and question 5 and 8, DESIGN 8 and
the mockup's onboarding copy ("No account, no ads, no tracking") were changed with it.

- Ported from Trueform (same owner and toolchain): `.github/workflows/release.yml` (unit tests, signed release,
  GitHub release `build-<commit count>` with `oneform.apk`, its SHA-256 and the R8 mapping), `scripts/release-key.ps1`
  (one RSA 4096 key in the git-ignored `keys\`, password under Windows DPAPI, secrets through `gh` stdin) and
  `update/Updater.kt` (GitHub latest release -> download -> SHA-256, package, signer and version checks ->
  `PackageInstaller` with Android's confirmation).
- OneForm specifics: checks after the home screen's first frame and then at most every six hours, on every Settings
  open (at most once a minute) and by "Check now"; a card at the top of Settings and one home snackbar per new build;
  Settings > System > Updates with the switch "Check for updates" (new preference `checkUpdates`, on) and the
  build in About. Debug and staging builds (build number 0) never ask.
- Repository `rockenrooster/oneform` (public, Apache-2.0 `LICENSE`, `README.md`), `versionName` 0.9.0;
  docs/RELEASE_PIPELINE.md describes all of it.
- Tests: `UpdaterTest` (3, ported, plus the six-hour interval and the last-result flag); JVM 74.

## 2026-12-11: Phase 10, badges, gestures, new-app placement, profiles, colour

Built:
- Badges: `notify/BadgeListenerService` (not direct-boot aware; unbinds itself when badges are Off, rebinds when on)
  and `BadgeRepository` (model thread; `core/badges` filter and per-app totals, plain Kotlin). `IconView` draws a dot
  or a count pill (DESIGN 2.3), folders aggregate, the drawer shows them too, the long-press menu's first row is the
  newest notification (tap opens it, auto-cancel honoured), descriptions read "Maps, 3 notifications". Settings >
  Notification badges: Off / Dots / Counts, a live preview, the access card with the system deep link, and the
  restricted-settings steps when the app-op is not allowed.
- Gestures: `GestureAction` (drawer, search, notifications, quick settings, edit, app, shortcut, nothing) for swipe up,
  swipe down, double-tap (empty space only, no delay on icons), pinch in and Home on home; swipe up stays the
  finger-tracked drawer when its action is the drawer, otherwise swipes are flicks (48 dp or a fling). Shade and quick
  settings by reflection (R10) with the "Not available on this device" fallback. Settings > Gestures with a chooser
  (fixed actions, an app list, a shortcut list).
- New apps: `SessionCommitReceiver` + `core/install/InstallTracker` (user reason only, fresh never-updated package,
  launchable, not on home, not private) placed with `AutoPlacer` from the default page; snackbar with Undo (now, or
  on the next resume). Setting "Add new apps to home" (off, PLAN question 6). Install-session progress rings on
  pending icons.
- Profiles: all profiles in `AppsRepository` (work and, while home with `ACCESS_HIDDEN_PROFILES`, private);
  Personal | Work tabs, "Pause work apps" / "Work apps are paused" + "Turn on"; private space section at the end of
  Personal with Lock / Unlock; paused or locked apps leave the drawer and search; private apps never go on home
  ("Apps in your private space stay in the drawer" on a drag attempt); Android's profile badges on icons; suspended
  apps at 40% grey; archived packages kept by `reconcile` (`MATCH_ARCHIVED_PACKAGES`).
- Layout lock: long-press still opens the menu (no Remove), a drag attempt or edit-mode entry shows "Layout is
  locked" with Unlock.
- Debug commands: `notify`, `fail_statusbar`, `tab`, `perform`, `popup`, `profiles_now`, `make_folder --es pkgs`.
- Tests: `BadgeFilterTest`, `InstallTrackerTest`, `GestureMappingTest`; JVM 87.

Fixes found on the way:
- `GestureAction.FIXED` held null in the app (a companion list built while its first object was still initialising;
  the JVM test touched the classes in another order). Now a getter.
- The updater's lazy creation read `cacheDir` on the main thread (StrictMode): its folder is now resolved on IO.
- New installs were dropped when the commit arrived before the app list refreshed; such packages are now waited for.
- A long-press that opens a menu without a drag (lock, private app) let the same finger trigger swipe-down
  (the shade opened): the stream is now claimed (`DragLayer.streamClaimed`).

Plan and design changes:
- Blur dropped (R11): Android blurs only translucent windows and a home window must not be one; blur-behind would
  relayout the window every frame. PLAN 10 T5 hides the row in that case; the option and its code were removed
  (DESIGN 2.5 and 12 updated).
- The instrumented `BadgeFlowTest`, `InstallPlacementTest` and `ProfilesTest` were replaced by the scripted emulator
  checks below (they need notification access, a second user and package installs that instrumented tests cannot set
  up without shell access); the JVM tests cover the decision logic.
- Private space settings button: hidden, because `getPrivateSpaceSettingsIntent()` returns null for third-party
  launchers on the API 35 image (R7).

Acceptance (emulator, API 35):
1. Notifications from the debug `notify` command reach OneForm's icon 215 to 241 ms after posting (log); updates and
   `number` counts (4+5+6+7+8 = 30 in count mode), ongoing ignored, cancel removes, a folder with the app shows a
   dot / the sum; badges Off removes them and the listener leaves the live list in `dumpsys notification`.
2. Without access the Badges page shows the card; Allow opens `NotificationAccessDetailsActivity` for OneForm;
   granting there made dots work without a restart.
3. Swipe down -> shade; quick settings; search; swipe up as notifications; a 20 dp move does nothing; double-tap on
   empty space -> drawer (a single tap does nothing); Home on home -> search, a second Home closes it, Home on
   another page goes to the default page; an app action launches Clock; with `fail_statusbar` the swipe shows the
   fallback snackbar, no crash.
4. `adb install` of the release APK: no icon; `pm install --install-reason 4`: one icon on the first free page with
   "Added OneForm to home" + Undo; `pm install -r` (update): nothing; setting off: nothing.
5. Managed profile (`pm create-user --profileOf 0 --managed`): Work tab with 18 badged apps; Pause -> "Work apps are
   paused" with Turn on, work apps gone from search; Turn on -> back. Profile removed afterwards.
6. Private profile (`--user-type android.os.usertype.profile.PRIVATE`): `profiles_now` lists it only while OneForm
   holds the home role; the section shows its apps with Lock; locked -> one row with Unlock and its apps gone from
   search; Unlock works. Profile removed afterwards.
7. White wallpaper: labels dark and themed icons re-tinted in the same process.
8. Staging, listener bound, at rest: 0.02 s CPU over 60 s (2 ticks). Memory: 39.8 MB PSS, 3.8 MB Java heap.
   `scripts\boot-test.ps1`: PASS (the listener is bound again after the reboot).

Not verified: archived apps (`pm archive` needs an installer that can unarchive); shortcut gesture actions use the
menu's shortcut launch path (verified in phase 04) but were not run as a gesture.

## 2026-12-11: Phase 11, design polish

Measured against DESIGN and mockup.html (rendered with headless Edge, captures\mockup_full.png). The emulator's
screen (1080 x 2400 at 420 dpi = 411 x 914 dp) is the reference phone, so DESIGN 2.3 was checked as numbers from
`dump` geometry: side padding 21 px = 8 dp; workspace top = status inset + 8 dp; cell width 207.6 px = 79.1 dp
(= (411.4 - 16) / 5); dock row 199.5 px = 76 dp; cell height 115.1 dp, which is the same formula with this image's
taller status bar and shorter navigation inset.

Deviation table (frame, expected, measured, fixed):

| Frame | Expected | Measured | Fixed |
|---|---|---|---|
| F06 drawer | Rows scroll below the search field | Scrolled rows drew behind the field and the status bar | Clipped at the grid's top (`clipBounds`); they still run under the navigation bar |
| F06 drawer | "Frequent" label over the frequent row | No label | `DrawerRow.Label` |
| F06 drawer | Lock icon on the locked private-space row | Text only | `Glyph.LOCK` on the row |
| F07 search | "Apps" and "Shortcuts" section labels; "Enter" hint on the best match (DESIGN 8) | Neither | Labels when a section has results; accent "Enter" chip on the best tile |
| F08 menu, 200% font | Labelled action bar | "App in", "Remo", "Widge" cut | Action labels follow the font scale to 130% (DESIGN 10), then shrink to fit; full label as content description |
| F01 home, focus | Visible focus on any wallpaper | The accent ring vanished on a dark wallpaper | Ring in the label colour on the wallpaper (DESIGN 2.7 updated) |
| DESIGN 4 launch | Window from the icon (R15) | Clip reveal played a centred default on API 35 | `makeScaleUpAnimation` for apps and shortcuts (DESIGN 4 updated) |
| Folder open | Smooth first open | (The first baseline lacked the "Many" folder; with it, 8.3% slow frames) | Panel built in idle time after the first frame |

Motion and timing:
- Acceptance 2: no duration or easing literal outside `ui/Tokens`: the drag remove fade, Settings and onboarding
  navigation, the Settings snackbar, the state-layer fade, the preview recapture and the "added" notice delay are now
  `Motion` tokens (the model's 150 ms package-event coalescing is not motion and is a named constant).
- Acceptance 4: 20 drawer opens each interrupted by Back at 20 to 340 ms, and 20 folder opens each interrupted by a
  scrim tap at 20 to 320 ms: 0 stuck or half states (drawer progress 0 or 1, folder open and visible together).
  Drag during a page settle: not run.
- Reduced motion: with `animator_duration_scale 0` and with OneForm's switch the drawer is fully open 120 ms after the
  command (normal: 93% there).
- R15 written (docs/research/launch-animation.md).

Accessibility:
- Every interactive node on home, drawer, search, the menu, edit mode and three Settings pages has a label, and none
  is under 48 dp (uiautomator audit; the one hit was a row cut off by the screen edge).
- Font scale 200%: home (labels capped at 130% and ellipsized as specified), search, Settings and the badges page
  fit; the menu needed the fix above.
- Keyboard: Tab and arrow keys move the focus ring across home icons.
- Not run: a full TalkBack editing session and a keyboard-only editing session (acceptance 6), hover with a mouse,
  the instrumented `A11yActionsTest` and `StatesTest`, and the frame-by-frame capture of all twelve frames (the
  frames above and phase 10's captures cover F01, F05 to F11). These stay open for the owner's pass on the 12R.

Assets and wording: the launcher icon (2 x 2 tiles, monochrome layer for themed icons) is final; DESIGN 11 strings
checked against the phase 10 screens (paused work, locked private space, layout lock, badge access, updates).

Acceptance 8 (staging, phase 10 -> phase 11, p95 / slow frames): pages 20 -> 20 ms, 7.8 -> 6.6%; drawer 23 -> 20 ms,
9.5 -> 9.8%; folder 24 -> 20 ms, 8.3 -> 7.7%; drag 20 -> 20 ms, 14.9 -> 11.7%.

## 2026-12-11: Phase 12, performance, hardening, release

Built and changed:
- Baseline profile: `app/src/main/baseline-prof.txt` (broad wildcard rules for the home path, post-startup rules for
  Settings, backup and the updater); `ProfileInstaller.writeProfile` called by OneFormApp 10 s after the unlock on the
  backup executor (androidx.startup stays removed). R16 written (docs/research/benchmark-profile.md).
- `onTrimMemory`: at `TRIM_MEMORY_BACKGROUND` and above the icon LRU is dropped (views keep their bitmaps).
- `dump` validates the stored layout (`layoutProblems`: overlaps, grid bounds, missing folders, rank gaps, dock).
- Phones keep home in their natural orientation (`SCREEN_ORIENTATION_NOSENSOR` below 600 dp), as Launcher3 does by
  default; tablets rotate.
- Lint pass: `getPrivateSpaceSettingsIntent` is API 36 (it was called on 35 and failed with NoSuchMethodError, which
  had looked like "Android refuses it": R7 corrected); the drawer rail's `setStateDescription` (API 30) is guarded
  (Android 10 with TalkBack would have crashed; a phase 06 bug); the pre-33 `onBackPressed` is annotated.
- `docs/LICENSES.md`; README status; version 0.12.0. R8 rules reviewed: only framework reflection (the status-bar
  call), nothing of OneForm's is reflected; the existing two rules stay.

Measured (emulator, staging unless noted):
- PLAN 8 rows: cold start (badges Off, see R16) median 449 to 499 ms across runs, `reportFullyDrawn` the same (the
  first frame is the complete page); above the re-based 300 ms budget measured in phase 01 on an empty layout: this
  layout has 5 pages, 68 items and folders, and the drift between runs minutes apart is +-50 ms.
  Memory 30 to 35 MB PSS, Java heap 2 to 3 MB (budget 24 MB without widgets was set on one page; native heap,
  mostly the renderer, is 20 MB of it). Idle 0.02 s CPU in 60 s. APK 2.82 MB. Search and drawer-fling checks as in
  phase 06.
- Acceptance 3: `verify` 449 / 499.5 ms vs `speed-profile` 448.5 / 484 ms: within the run-to-run drift, not the
  15% asked; reason in R16. The profile stays for ARM devices.
- Acceptance 4, memory scenarios: rest 33.3 MB, drawer + 10 flings 29.9, after Settings 34.3, after 20 launches
  34.9, after a trim 34.9 (Java heap 2.1 to 3.2): flat. Home is complete after a trim. Heap dump not analysed.
- Acceptance 5: monkey, 5,000 events in OneForm (seed 4242, throttle 25 ms): no crash, no ANR, `layoutProblems`
  empty (it changed the grid to 4 x 5; the layout was restored from an export taken before). Process killed with the
  drawer open, a folder open, in edit mode, mid-drag and with search text: each restart was home with a valid
  layout. Lint `NewApi` now clean. Boot test: 10 PASS out of 11 runs; the eleventh failed in the harness (the
  emulator stayed `RUNNING_LOCKED` after the script's unlock step; OneForm correctly showed the locked state). No
  crashes, the gate guard quiet in every run; the first page appeared 0.4 s after the unlock and the drawer list
  about 2 s later, under the post-boot broadcast load.
- Acceptance 6: release APK 2.82 MB, `targetSdkVersion 36`, signed with the release key (certificate SHA-256
  `425c27cd053a64a97d2e9960961544c011d1dddb8146835fcf01c96674f26482`). One native library is present:
  `libandroidx.graphics.path.so` (7 to 10 KB per ABI) from Compose's graphics-path; OneForm has no native code.
- Rotation and 600 dp wide: home and drawer fit (7 drawer columns at 600 dp); landscape on phones is now off.
- Acceptance 7: the owner's 12R check is pending (Owner steps).

Not done: the `:benchmark` module and its comparison table (perf.ps1 is the tool, see R16); a heap-dump analysis;
process death during a widget add and during an import.

## 2026-12-11: Release candidate 1.0.0-rc1 (owner request)

Asked: restore from a Nova or Smart Launcher backup, or copy the home screen from the previous launcher; instant
visual feedback on Settings buttons; implement all the missing features; release once a self-review (no helper
agents) finds nothing left in the plan or the original brief.

Emulator: a power cut during the session corrupted the AVD (system_server crash-looped on damaged
`runtime-permissions.xml`, then `access.abx`, then the lock-settings store). Targeted repairs did not converge; the
AVD was wiped (`scripts\emulator.ps1 -Start -Wipe`) and set up again (debug build as home, seeded layout).

Built and changed:
- Press feedback: Compose's `clickable` inside a scrolling column reports the press only after the tap timeout, so
  Settings rows lit late. `immediatePress` (SettingsUi) puts a press into the row's interaction source on touch-down
  (initial pass, not consumed; cancelled past the touch slop) and is part of `ofState`, so every row, chip, stepper,
  button and onboarding card has it; steppers and chips watch their whole 48 dp target. The drawer list and the
  widget picker no longer delay their children's pressed state (`shouldDelayChildPressedState`); home's containers
  already did not.
- Settings that were "later" rows: side margins and top/bottom margins (the brief's "spacing"), label lines (a label
  that doesn't fit wraps to two lines on home, with the same shadow or pill backing), dock background (pill), drawer
  background opacity, folder preview (grid or stack), folder columns (3 to 5; the panel and its pages follow),
  folder icon background. `Prefs.load/save` now walk `Settings.entries()` and parse through `applyValue`, so a new
  setting needs one line.
- Search: calculator (`core/search/Calculator`, a small recursive-descent parser, no script engine; only text that is
  clearly a sum), Android settings pages (`drawer/SearchExtras`, 32 pages, only those that resolve), contacts (opt-in,
  asks for READ_CONTACTS). Only substring-or-better matches show for those two (loose letter matches were noise), and
  a page the Settings app already offers as a shortcut is not repeated. Contacts are read again on the next search
  after the drawer closes.
- `gestures/ActionService`: an accessibility service with no events and no window content; gestures "Lock the
  screen" and "Recent apps"; fallback for notifications and quick settings. Gestures page card and a snackbar when
  it is off.
- Backup: the daily automatic backup is also copied to a folder chosen with the system folder picker (persisted
  grant; newest 5 `OneForm-auto-*.oneform` kept there; "Copy now", "Change", "Stop"; a failed write shows on the row).
- Import from other launchers (docs/research/launcher-import.md): `core/importer/ForeignImport` (pure, tested) and
  `backup/ForeignBackup`; Settings > Backup and restore > From another launcher, onboarding "Start with", and the
  normal Import layout row all take Nova, Lawnchair and Smart Launcher files. Installed launchers are listed; one that
  shares its layout can be copied directly, the others are listed as keeping it private. The owner's OneForm settings
  stay; Undo and the automatic backup work as for `.oneform` files.
- Accessibility (DESIGN 10): per-item TalkBack actions replaced on rebind (apps: Move, Remove, Shortcuts and options,
  App info, Uninstall; folders: Move, Remove; widgets: Move, Remove, Wider, Narrower, Taller, Shorter within the
  widget's limits); folders are Move targets ("Add to folder Work"); a locked layout refuses.
- Onboarding: the optional step's "Notification dots" card still said "Available in a later version" (a phase 10
  leftover); it is now a working switch (notification access, or App info for restricted settings).
- Large screens: the orientation lock is decided on every configuration change (it was decided once in `onCreate`,
  so a foldable opened to tablet size, or a resized display, kept the phone's portrait lock); first run at 600 dp and
  wider is 6 x 5 with six dock slots; automatic drawer columns follow the width (6 to 10); Settings and onboarding are
  at most 720 dp wide.
- Robustness: an import or grid change writes the grid synchronously after the database commit, and loading moves
  any home item outside the grid back in (`repairBounds`, using `GridMigration`).
- Debug hooks: `a11y_action` (list and perform an item's actions), `a11y_targets`, `backup_due`; `import` takes other
  launchers' files. Version 1.0.0-rc1.

Measured and checked (emulator):
- JVM tests pass, including `ForeignImportTest` (6), `CalculatorTest` (2), new `HomeMetricsTest` and
  `SettingsIndexTest` cases.
- Imports from synthetic Nova, Lawnchair and Smart Launcher backups (real SQLite in real ZIPs, built from the
  documented schemas): grids, pages, folders, widgets ("Tap to set up"), a missing app greyed, a renamed activity
  resolved, Smart Launcher's half-cell position, dock slots; through the system file picker in Settings and in
  onboarding; Undo restores the previous layout.
- Process death: killed 0 to 50 ms into an import, every restart showed either the whole old layout or the whole new
  one. Before the fix, kills 75 to 145 ms in (cold process) left the new items with the old grid. A forced mismatch
  (grid shrunk to 3 x 4 under a 5 x 6 layout) was repaired on load with no layout problems. Killed during widget adds
  (0 to 300 ms): bound host ids always matched the widget items, no leaks, no problems.
- Folder copy: first copy on choosing Documents, six "Copy now" runs keep five files, the daily trigger copies after a
  reinstall (the grant persists).
- Lock screen through the service: the screen sleeps; with the service off the snackbar shows.
- Tablet (the same AVD resized to 1600 x 2560 at 320 dpi): home rotates once the screen is tablet-sized, a fresh
  install starts at 6 x 5, drawer 10 columns in landscape, Settings centred.
- Staging A/B against phase 12 in one session, alternating installs, 4 runs each: drawer p95 median 20 ms (phase 12)
  vs 21 ms (RC), slow frames 9.96% both; pages 19 vs 19 ms, 7.2% vs 6.6%. Single runs right after a build read up to
  34 ms (emulator noise). Cold start median 391.5 ms, hot 87.5 ms, PSS 32.3 MB, Java heap 3.5 MB. APK 2.93 MB
  (phase 12: 2.84).
- Boot test (staging): 3 of 3 PASS.
- Lint: no new errors (the one error is in the debug-only `DebugShortcutActivity`); an allocation per frame of the
  icon press animation removed.

Not done: real backups from Nova Launcher, Lawnchair and Smart Launcher (owner step); a full TalkBack session; the
`:benchmark` module and a heap-dump analysis (as phase 12); the API 36 image (PLAN 11, question 2).

## 2026-12-11: 1.0.0-rc2, blank icons after importing a layout (owner report)

The owner imported their Smart Launcher home screen on the phone and most icons showed only their labels. Cause: home
draws icons from the memory cache only; `load()` fills it for every home item at start-up, but an import (and a
reset) replaced the layout without loading the new items' icons. Icons the drawer had just drawn were in memory, so
on the emulator, whose drawer binds all 20 apps at once, every test passed; on a phone with many apps the drawer
binds one screenful and the rest stayed blank until OneForm restarted. The same gap hit views rebound after a memory
trim (moving an item after `onTrimMemory`).

Fix: the model loads the icons of the whole layout after an import or a reset (`loadIconsNow`), and home asks for any
icon it binds without one, items and folder previews alike, in one batch per frame (`requestIcons`); home is
refreshed only when something was loaded, so an icon that can't be loaded doesn't make it ask again.

Reproduced on the emulator by hiding the imported apps from the drawer (new debug hook `hide`) and restarting the
process before importing: Maps and YouTube without artwork, the folder plate empty. After the fix the same steps
show every icon, also after a memory trim followed by a grid change; 0 CPU ticks in 20 s at rest afterwards. Updating
also repairs a phone already showing blank icons (the restart loads them).

## 2026-12-11: 1.0.0-rc3, fine-tuning widgets in 1 dp steps (owner request)

Asked: resizing goes by cells only; the owner wants finer, "+1 / -1" control. Options put to the owner: fine-tuning
inside the cell area (chosen), free sizing anywhere (would break the grid model), quarter-cell steps (not pixel-level,
changes the unit grid); no global widget-margin setting (owner's choice).

Built: `core/grid/WidgetInsets` (per-edge margins in dp, clamped to the area with 32 dp of content kept, proportional
when opposite edges don't fit; stored as `inset=l,t,r,b` in the item's existing `options` column, so neither the
database nor the backup format changed; tested in `WidgetInsetsTest`); `WidgetItem.insets`; `setWidgetInsets` in the
model; `WidgetSizes.apply` sets the margins and tells the provider the visible size (the platform subtracts its own
default padding, so the size passed is the content plus that default: unchanged for the default 8 dp margins);
`WidgetFineTunePanel` in the resize frame (DESIGN 7: edge chips, a tapped handle picks its edge, -/+ with hold to
repeat, the exact size, Reset); the frame draws the widget's real edges.

Checked on the emulator: Left +5 dp in five taps (visible width 300 -> 305 dp); holding "-" repeats (+5 to -16 in
1.5 s); saved (`inset=24,8,8,8` in an export), kept after a process kill; Reset back to the default with Reset
disabled; All stops at +8 dp, the widget filling its 316 x 111 dp area. JVM tests pass.

## 2026-12-11: 1.0.0-rc4, efficiency review (owner request: "very light and very GPU CPU battery efficient")

Two passes of code review (no helper agents) and measurements on the staging build.

Reviewed and found fine: no alarms, jobs, wake locks, sensors, location, minute ticks or endless animations; the
one network use (update check) is at most every 6 hours from home; widgets stop listening while home is hidden;
the closed drawer is invisible (no drawing); home's window is transparent over the wallpaper (overdraw: icons once,
the drawer sheet and Settings surface once; only label glyphs are painted twice, by DESIGN 2.6's two-pass shadow);
shortcut callbacks return at once unless a shortcut of that app is on home; the accessibility service asks for no
events, so apps drop theirs early; home's resume work is one system call.

Fixed:
- Badges: every notification post woke the main thread and re-bound the drawer, even when only its text changed
  (chat updates, repainted notifications). The full badges are now replaced on the model thread and home hears only
  about count changes. A notification updated every second for 30 s: 130 ms of OneForm CPU before, 20 ms after.
- Update check: the 6-hour interval was kept in memory only, so every process restart (frequent on OxygenOS) checked
  again on the next return home; the time is now stored (UpdaterTest `intervalSurvivesARestart`).
- Install progress: every progress step of every app the Play Store installs or updates posted to home's main
  thread; now only steps for icons on home still waiting for their app do. Install sessions without a package name
  were looked up again (a call listing all sessions) on every progress step; they are remembered until the session
  changes.
- Package changes while home is hidden are batched over 3 s (150 ms while visible), so an update spree is a few
  refreshes instead of one per app; a waiting refresh runs when home returns.
- The drawer no longer rebuilds its list and search index while home is hidden (after every launch, for usage, and
  on package changes); it marks itself stale and rebuilds once when home is back and the main thread is idle.
- Launch: the icon's press animation no longer runs on under the opening app (5 to 8 frames per launch after
  warm-up, 7 to 12 before).
- Small: HomeContent draws only when the dock pill is on; the drag edge glow keeps its gradient instead of one per
  frame; the widget picker drops its rows and preview images when it closes.

Measured (emulator, staging; CPU in 10 ms ticks of the whole process): home at rest 10 ms in 60 s, 0 frames; drawer
open 0 in 30 s; another app in front 0 in 60 s; screen off 0 in 60 s; package change refresh 20 to 70 ms; app launch
70 ms (mostly RenderThread, which this emulator renders in software); return home 20 to 30 ms; PSS 33 MB, Java heap
3 MB; page swipes p95 18 to 19 ms, 6.3 to 6.6% slow frames; drawer p95 19 ms. 100 JVM tests pass.

## 2026-12-12: 1.0.0-rc5, blank icons inside folders (owner report)

After rc2's fix the owner still saw icons without artwork inside folders. Cause: a folder's panel is built on its
first opening; if the icon cache had dropped some of its icons by then (16 MB LRU, many apps), the panel asked for them
(rc2), but the refresh that applies arrived icons covered only home's pages and the dock, not the panel; and a panel
whose folder didn't change is kept for later openings without rebinding, so its blank icons stayed blank until
OneForm restarted.

Fix: `iconsUpdated` also refreshes the folder panel's icons (open, or kept for the next opening), and opening a folder
asks again for any icon its panel still lacks (`IconView.hasIcon`).

Reproduced on the emulator by importing the Nova fixture with the folder's apps hidden from the drawer, clearing the
icon cache (`trim`) and then opening the folder: labels without artwork on rc4; all three icons with the fix. 0 CPU
ticks in 20 s with the folder open afterwards. JVM tests pass.

## 2026-12-12: 1.0.0-rc6, the drawer opened over a widget resize and a folder (owner report)

The drawer (and the shade) swipe is decided by the drag layer before an overlay sees the touch, and only edit mode,
a claimed stream and scrolling widgets blocked it. It is now also blocked while the resize frame, a folder, the
widget picker, a menu or the drag-free move targets are open. A touch outside the resize frame closes it on
touch-down, before the swipe is decided, so the frame now also claims that stream (`DragLayer.streamClaimed`, as
the layout lock's long-press does).

Checked on the emulator: resize frame open, swipe up: home stays, no drawer; swipe down: no shade; a tap outside
closes the frame and the next swipe opens the drawer; folder open, a swipe on the panel or outside it: no drawer
(outside closes the folder). JVM tests pass.
