# OneForm: progress

Checklist mirroring `docs/plan/`. Tick an item only when its acceptance check ran; write "not verified" beside
anything built but not run. Below the checklist, add a dated entry per phase: what was built, what was measured
(with the emulator GPU mode), what was decided, and any plan or design file that had to change.

## Research (PLAN section 12; findings in `docs/research/`)

- [x] R1 Library and plugin versions (before phase 00; profile parts before phase 12)
- [x] R2 Emulator facts: GPU mode, FBE, `locksettings`, role commands, image launcher (before phase 00 exit)
- [ ] R3 Direct boot and HOME resolution in AOSP 15/16 (before phase 01 exit; blocks M1 as designed)
- [ ] R4 OnePlus / OxygenOS evidence (before phase 07)
- [ ] R5 AppWidget host details (before phase 05)
- [ ] R6 Shortcuts and pin requests (before phase 04)
- [ ] R7 LauncherApps callbacks, install sessions, profiles, archiving (before phase 10)
- [ ] R8 Icon-pack formats (before phase 09)
- [ ] R9 Notification badges and restricted settings (phase 07 for the settings part, phase 10 for the rest)
- [ ] R10 Status-bar actions (before phase 10)
- [ ] R11 Wallpaper colours and blur (before phase 10)
- [ ] R12 Launcher3 reorder and accessibility drag (before phase 03)
- [ ] R13 Auto Backup and widget id remapping (before phase 08)
- [ ] R14 Predictive back in a HOME activity (before phase 03)
- [ ] R15 Launch animation options (before phase 11)
- [ ] R16 Macrobenchmark and baseline profile for a HOME app (before phase 12)

## Phase 00: Bootstrap

- [x] T1 Repository (`git init`, `.gitignore`, `.gitattributes`, `CLAUDE.md`)
- [x] T2 Gradle project (wrapper, catalog, build types incl. staging, signing from env)
- [x] T3 App shell (`OneFormApp`, `HomeActivity`, `SettingsActivity`, themes, `DebugReceiver`)
- [x] T4 Scripts (`env`, `emulator`, `build`, `deploy`, `test`, `device`, `perf`)
- [x] T5 Reference measurements of the image's launcher
- [x] T6 Records and first commit
- [x] Exit checks pass

## Phase 01: Home shell

- [ ] T1 Tokens and helpers
- [ ] T2 Manifest (HOME activity attributes, direct boot, permissions, `BootReceiver`)
- [ ] T3 `UnlockGate`, `BootLog`, locked state
- [ ] T4 Apps repository and icon loader
- [ ] T5 Home views (`DragLayer`, `Workspace`, `CellLayout`, `Dock`, `PageIndicator`, `IconView`)
- [ ] T6 Drawer v0, `StateController`, `GestureRouter`, back handling
- [ ] T7 Debug commands and `boot-test.ps1`
- [ ] Acceptance 1 to 6 (incl. direct-boot test and the `-NoDirectBoot` control)
- [ ] Budgets in PLAN section 8 re-based on first numbers

## Phase 02: Workspace grid and persistence

- [ ] T1 `CellRect`, `Occupancy`, `GridMigration`, `AutoPlacer` with tests
- [ ] T2 `LauncherDb`, DAOs, `IconDb`, `Prefs`, `Settings`
- [ ] T3 `LauncherModel` load order and diffs; fresh layout
- [ ] T4 Views read the model and settings; `reportFullyDrawn`
- [ ] T5 Debug commands (`seed`, `set_grid`, `set`, `clear_layout`)
- [ ] Acceptance 1 to 5

## Phase 03: Drag-and-drop and edit mode

- [ ] T1 `GridSolver` with property tests
- [ ] T2 Drag system (controller, view, targets, reorder, page edge, from drawer)
- [ ] T3 Snackbar and `UndoStack`
- [ ] T4 Edit mode with live grid panel
- [ ] T5 Accessibility actions, first pass
- [ ] T6 Haptics and states
- [ ] Acceptance 1 to 8

## Phase 04: Folders, long-press menu, shortcuts

- [ ] T1 Folders (model, icon, panel, zones, rename, paging)
- [ ] T2 Popup menu
- [ ] T3 Shortcuts, pinning, `PinItemActivity`
- [ ] Acceptance 1 to 8

## Phase 05: Widgets

- [ ] T1 `WidgetHost`, `WidgetHostView`, load and reconcile
- [ ] T2 `WidgetSizes`
- [ ] T3 Add flow (bind, configure)
- [ ] T4 Picker
- [ ] T5 Resize frame
- [ ] T6 Pin requests, restore placeholders, debug providers
- [ ] Acceptance 1 to 9

## Phase 06: Drawer and search

- [ ] T1 Search core with tests and benchmark
- [ ] T2 Final drawer and fast scroller
- [ ] T3 Search UI, keyboard behaviour, dock pill
- [ ] Acceptance 1 to 8

## Phase 07: Settings, onboarding, default-home reliability

- [ ] T1 Settings shell, components, filter
- [ ] T2 Pages with live previews
- [ ] T3 Onboarding (role request, starting layout, optional cards, OxygenOS card)
- [ ] T4 `DefaultHomeMonitor` (M2)
- [ ] T5 System page and diagnostics (M5)
- [ ] Acceptance 1 to 9

## Phase 08: Backup (MVP complete)

- [ ] T1 Schema, migrations chain, import plan
- [ ] T2 Writer, reader, restorer
- [ ] T3 Automatic backups and undo
- [ ] T4 File pickers, `.oneform` handler, Auto Backup rules, settings page
- [ ] Acceptance 1 to 8

## Phase 09: Icons, packs, overrides, hidden apps

- [ ] T1 Normaliser, shapes, themed icons
- [ ] T2 Icon packs
- [ ] T3 Per-app label and icon
- [ ] T4 Hidden apps
- [ ] T5 Settings rows and previews
- [ ] Acceptance 1 to 7

## Phase 10: System integration

- [ ] T1 Notification badges
- [ ] T2 Gestures
- [ ] T3 New-app placement
- [ ] T4 Work profile, private space, archived and suspended apps
- [ ] T5 Wallpaper colours, blur option, wallpaper scrolling, layout lock
- [ ] Acceptance 1 to 8

## Phase 11: Design polish

- [ ] T1 Frame-by-frame comparison, deviation table closed
- [ ] T2 Motion tuning, interruption checks, reduced motion
- [ ] T3 States audit (pressed, focused, hover)
- [ ] T4 Accessibility audit (TalkBack, keyboard, font scale, contrast, targets)
- [ ] T5 Wording, final icon, state captures
- [ ] Acceptance 1 to 8

## Phase 12: Performance, hardening, release

- [ ] T1 `:benchmark` module
- [ ] T2 Baseline profile
- [ ] T3 Memory audit
- [ ] T4 Robustness (StrictMode, boot loop, monkey, process death, versions, rotation)
- [ ] T5 Release (R8, key, README, licences)
- [ ] Acceptance 1 to 7

## Owner steps

- [ ] Answer PLAN section 11 (license and repo, API 36 image, Nova migration, distribution, auto-placement default,
      double-tap lock, release key backup)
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
