# Launcher import: Nova Launcher, Lawnchair, Smart Launcher, installed launchers

Date: 2026-12-11. Asked by the owner for the release candidate ("restore from a Nova backup or a Smart Launcher backup,
or try to copy over the home screen from the user's previous launcher"). Depth: standard. No helper agents; sources
read as raw text through `gh api` (gists and repository files), since this session had no browser.

## Questions

1. What is inside a Nova Launcher backup (`.novabackup`), and how are the grid, the dock, folders and widgets stored?
2. The same for Lawnchair (`.lawnchairbackup`) and Smart Launcher 6 (`.slbk`).
3. Can OneForm read the current layout of the launcher installed before it, without a backup file?

## Answers

### Nova Launcher

A ZIP with `nova.db` (SQLite) and `nova.xml` (SharedPreferences), plus files OneForm ignores (wallpaper and icons).

- `nova.db` has Launcher3's `favorites` table: `_id, title, intent, container, screen, cellX, cellY, spanX, spanY,
  itemType, appWidgetId, appWidgetProvider, icon, profileId, rank, options, restored`.
- `container`: -100 desktop, -101 dock (Nova keeps the dock slot in `cellX`; `screen` is 0), the folder's `_id` for
  folder contents, -200 and below for Nova's drawer groups (not home items: skipped, and their contents too).
- `itemType`: 0 app, 1 old-style shortcut, 2 folder, 4 widget, 6 deep shortcut (`package=` and `S.shortcut_id=` in
  the intent).
- `profileId`: -1 for the personal profile, otherwise a user serial.
- Intents are Launcher3 intent URIs with Nova's extra `extendedLaunchFlags=0x..;`, which has to be dropped. Components
  can be in the short form `pkg/.Cls`.
- Grid in `nova.xml`: `desktop_grid` is "ROWSxCOLS", sometimes followed by " subgrid"; fallbacks `desktop_grid_cols`
  and `desktop_grid_rows` (described as unreliable by the source); the dock is `dock_grid_cols`.
- Source: Nova to Lawnchair converter, gist paracycle/2ec039c2e8f887b63a870c8b639ca27c
  (https://gist.github.com/paracycle/2ec039c2e8f887b63a870c8b639ca27c), which converts real backups. Not confirmed by
  the source: how Nova stores positions with subgrid positioning on. OneForm assumes half cells when the grid says
  "subgrid" and desktop icons span two (`Launcher3Import.layout`, `halfCells`).

### Lawnchair

A ZIP with `launcher.db` (the same `favorites` table, dock slot in `screen` and mirrored in `cellX`),
`com.android.launcher3.prefs.xml` (`pref_workspaceColumns`, `pref_workspaceRows`, `pref_hotseatColumns`) and
`info.pb`, a protobuf `BackupInfo` whose field 7 `GridState` holds `grid_size` "cols,rows" (field 1) and
`hotseat_count` (field 2). Source: the same gist (it writes Lawnchair backups, including `info.pb`).

### Smart Launcher 6

A ZIP with `databases/ginlemon.flower.db`, `shared_prefs/ginlemon.flowerfree.xml` and other files (wallpaper,
screenshot, icons, metadata).

- `HomeItem`: `id, idLaunchable or idWidget, screen, configId, cellX, cellY (REAL), spanX, spanY, zIndex`. Each
  `configId` is a separate layout: the home grid of a profile, the dock, or another profile's grid.
- `Launchable`: `id, iconGroupId, idParentFolderLaunchable (folder membership), position (order in the folder)`.
- `Action` (primary key `idLaunchable, actionId`, `actionId` 1): `type` 7 is an app (`intentUri` with the component),
  9 a folder (label in `label`), 0 to 5 system shortcuts (camera, dialer and the like); `userId`, `label`,
  `deepShortcutId`.
- `Widget`: schema not documented; OneForm takes the provider from a column named like provider or component, or
  any text that looks like a component (`pkg/Cls`, also `ComponentInfo{...}`).
- Grid: `launcher_profile_#0` in the prefs file, JSON with `gridUserSettings` (columns, rows) and `dockSettings`
  (columns, rows). The source identifies the dock as the layout whose items fit the dock grid on one screen.
- Positions can be fractions of a cell: OneForm's half cells keep them (subgrid positioning is switched on).
- Source: SuspenseAndSurprise/SmartLauncher_Reorganiser, `agent.md` ("verified against a real backup",
  slDataVersion 64), https://github.com/SuspenseAndSurprise/SmartLauncher_Reorganiser.

### The installed launcher

Launcher3-based launchers expose the layout through a content provider (`<pkg>.settings`, path `favorites`),
guarded by `READ_SETTINGS`, which AOSP declares `signatureOrSystem` (Launcher3 `AndroidManifest-common.xml`,
https://cs.android.com/android/platform/superproject/main/+/main:packages/apps/Launcher3/AndroidManifest-common.xml).
OEM launchers (Pixel Launcher, OnePlus System Launcher) are built that way, so another app cannot read them. Nova and
Smart Launcher do not offer a readable layout provider either. Checked on the emulator: the Pixel Launcher has no
provider OneForm may read, and OneForm lists it as "Keeps its home screen private".

What OneForm does: for every installed home app it looks for an exported provider whose authority ends in
`.settings` or names favorites, readable without a permission or with one OneForm holds, and queries `favorites`. If
that works the layout goes through the same Launcher3 reader; otherwise the row says the launcher keeps its home
screen private and points to its backup file.

## How OneForm uses it

`core/importer/ForeignImport.kt` (pure Kotlin, JVM-tested in `ForeignImportTest`) turns rows into a
`ForeignLayout` and then into OneForm backup items: pages in the source's order (empty ones dropped), positions in
half cells, icons one cell, widgets their size in whole cells, everything clamped to 3..12 x 3..12, an item that
cannot keep its place goes to the nearest free place on its page, anything still left over to new pages at the end;
the dock keeps slots that are free; folder contents keep their order. `backup/ForeignBackup.kt` reads the SQLite
files (a private copy, with any `-wal` file), resolves apps whose launcher activity was renamed since the backup to the
package's current one, and builds a `.oneform` backup that keeps the owner's own settings and app overrides. The
normal import then runs: automatic backup first, `ImportPlanner` (missing apps greyed, widgets "Tap to set up",
shortcuts that no longer exist left out), Undo.

## Verification

- JVM: `ForeignImportTest` (Nova grid, pages, folders and their order, dock slots, deep and old-style shortcuts,
  drawer groups ignored, two items in one cell, overflow to a new page, the grid from the items when unknown, a
  widget wider than 12 columns, `info.pb`, Smart Launcher configs, half cells, folders, widget provider, intents).
- Emulator, with synthetic backups built by a script from the schemas above (real SQLite files in real ZIPs): Nova
  (15 items, 2 pages, a renamed activity resolved, a missing app greyed, the widget waiting for setup), Lawnchair (4 x
  5, dock slot from `screen`), Smart Launcher (4 x 6, a half-cell position, the dock found by its config), through
  Settings > Backup with the system file picker, through onboarding's "Start with", and Undo.
- Not verified: real backups made by Nova Launcher, Lawnchair and Smart Launcher on a phone. The readers follow the
  sources above; a real file from the owner is the remaining check (PLAN 11, question 4).
