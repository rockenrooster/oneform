# Phase 02: Workspace grid and persistence

Goal: the home screen comes from the database, in half-cell units, across pages; grid and icon preferences apply; the
first frame is drawn from cached data before `LauncherApps` answers.

Design: DESIGN 2.3 (grid metrics); mockup F01. No new UI beyond what phase 01 drew.

## Tasks

### T1. Pure grid code (`core/grid/`, JVM only)
- `CellRect(x, y, w, h)` in units; `Occupancy(cols, rows)` bitset with `isFree`, `mark`, `clear`, `firstFree(w, h)`,
  `nearestFree(w, h, near)`.
- `GridMigration.resize(items, from, to): Result(items, movedCount, addedPages)` (PLAN 6.6).
- `AutoPlacer.place(pages, w, h, startPage)`: first free area from the page after the default page, else a new page.

### T2. Storage (`data/`)
- `LauncherDb : SQLiteOpenHelper` (`oneform.db`, version 1, schema in PLAN 6.2; WAL on), `ItemDao` (load all, insert,
  update position, delete, batch in one transaction), `OverrideDao`, `UsageDao`.
- `IconDb` (`icons.db`): `get(keys)`, `put`, `deleteMissing`; bitmaps as lossless WebP; `version` check.
- `Prefs` (one `SharedPreferences` file) and the immutable `Settings` snapshot: `cols`, `rows`, `dockCount`,
  `iconScale`, `labelSizeSp`, `showLabels`, `subgrid`, `defaultPage`, and later keys. One listener list; a change
  replaces the snapshot.

### T3. Model (`model/LauncherModel`, `ItemInfo`)
Load order from PLAN 6.3. Bind callbacks to the UI: `bindFirst(page, dock)`, `bindRest(pages)`, `bindApps(list)`,
then diffs (`itemsAdded`, `itemsRemoved`, `itemsMoved`, `appChanged`). Reconcile after `LauncherApps` answers: items
whose app is gone are removed (or kept with `restore` bit 2 when a restore is pending). All writes go through
`LauncherModel` on the `model` thread.
First run (empty database): dock = default dialer, SMS, browser, camera; page 0 empty. This is the "fresh layout".

### T4. Views
`CellLayout` takes its lattice from `Settings` (2 x cols by 2 x rows units), sizes icons and labels from
`iconScale` and `labelSizeSp`, and reflows when `Settings` changes. `Workspace` creates pages from the model.
`HomeActivity` calls `reportFullyDrawn()` after `bindFirst`.

### T5. Debug commands
`seed --ei pages N` (fills N pages with apps, for tests and perf), `set_grid --ei cols C --ei rows R`
(runs `GridMigration`), `set --es key K --es value V`, `clear_layout`. `dump` adds the item list.

## Acceptance
1. Kill and restart the process: the layout is identical. Reboot the emulator: identical.
2. Cold start draws the dock and current page before `LauncherApps` is queried (trace sections `of.bindFirst` and
   `of.loadApps` in that order; `Fully drawn` appears in logcat).
3. `set_grid` from 5 x 6 to 4 x 5 and back loses no item; items that fit keep their cells; `dump` shows no overlap.
4. Half-cell positions render correctly: an item stored at `x=1` (odd) sits half a cell to the right.
5. Uninstalling an app removes its icons; reinstalling does not bring them back.

## How to test
- JVM (`scripts\test.ps1`): `OccupancyTest`; `GridMigrationTest` with property checks over random layouts (no
  overlap, everything inside the lattice, widget sizes unchanged, item count preserved, items that fit do not move);
  `AutoPlacerTest`.
- Emulator, debug (`scripts\test.ps1 -Device emu`): `ItemDaoTest`, `IconDbTest` (instrumented, real SQLite).
- Emulator, scripted: `seed`, `am force-stop`, start, `dump` equality; `set_grid` round trip; reboot.
- Staging: `scripts\perf.ps1 -Start cold` after `seed --ei pages 3` (time to first frame and to fully drawn),
  `-Mem`. Compare with phase 01.
