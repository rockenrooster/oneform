# Phase 08: Backup, restore, import, export

Goal: the whole setup can be written to and read from one `.oneform` file; automatic backups protect every
destructive action. With this phase the **MVP daily driver is complete**.

Design: DESIGN 11 (import messages), 12 (Backup and restore page), 6 (undo list).
Research due: **R13** (Auto Backup, widget id remapping after a device restore) before T4.

## Format (version 1)

A ZIP with:

| Entry | Content |
|---|---|
| `manifest.json` | `format` (int, 1), `app` (version name and code), `created` (ISO time), `device` (model, SDK, density, screen dp), `grid` (cols, rows, dock) |
| `layout.json` | `pages` count, `defaultPage`, `items`: every row of `items` with unit coordinates, `type`, `container`, `page`, `rank`, `user` (as "main", "work", "private"), `component`, `package`, `shortcutId`, `title`, `iconFile`, widget `provider` and spans, `options` |
| `settings.json` | every `Prefs` key with a typed value |
| `overrides.json` | hidden apps, custom labels, icon choices |
| `icons/` | PNGs referenced by `iconFile` and by file overrides |

No widget ids, no user serial numbers, no absolute pixel values. Unknown keys are preserved on re-export where
possible and ignored on import.

## Tasks

### T1. Schema and migrations (`core/backup/`, JVM only)
`JsonTree` (a minimal immutable JSON value over `org.json` at the edges, so the logic is JVM-testable),
`BackupSchema` (read and validate version 1), `Migrations` (list of `(from) -> tree` functions; empty for now but
the chain runner and its test exist), `ImportPlan` (what will be created, skipped and why).

### T2. Writer and reader (`backup/BackupWriter`, `BackupReader`, `LayoutRestorer`)
- Export on `Dispatchers.IO` from a consistent snapshot taken on the `model` thread.
- Import: parse, migrate, build `ImportPlan` against the installed apps; then one transaction replaces `items`,
  `overrides` and `Prefs`. Apps not installed: kept with `restore` bit 2 (greyed icon, tap opens the store entry via
  `market://details?id=`). Widgets: `widget_id = -1`, `restore` bits 0 and 1 (placeholders from phase 05).
  Shortcuts: re-pinned when the shortcut still exists, else dropped and reported.
- A different grid in the file is adopted; a different screen size needs nothing (units are relative).
- Result summary per DESIGN 11 ("Imported. 2 apps aren't installed, 1 widget needs setup." with Details).

### T3. Automatic backups (`backup/AutoBackup`)
- Before import, reset layout and an applied grid change: write `auto-<time>-<reason>.oneform` into
  `files/backups/`; keep the newest five.
- Daily when the layout changed (checked on `HomeActivity.onStop`, no scheduler, no wake-ups).
- Undo snackbar after import and reset restores from the automatic backup just written.

### T4. System integration
- Storage Access Framework: `ACTION_CREATE_DOCUMENT` (`application/octet-stream`, suggested name
  `OneForm-<date>.oneform`) and `ACTION_OPEN_DOCUMENT`; an `ACTION_VIEW` filter for `.oneform` files opens the
  import confirmation.
- Android Auto Backup: `dataExtractionRules` including `oneform.db`, preferences and `files/backups/`, excluding
  `icons.db`. After a device restore, widget ids are remapped or reset as R13 finds; shortcuts and missing apps go
  through the same `restore` bits.
- Settings page "Backup and restore": Export, Import, list of automatic backups (restore, share, delete), Reset
  layout. Onboarding screen 2 enables "A OneForm backup".

## Acceptance
1. Export, `clear_layout`, import: `dump` before and after are equal except widget ids; widgets show "Tap to set
   up" in their old cells and work after the tap.
2. Export on a 5 x 6 grid, switch to 4 x 5, import: the grid returns to 5 x 6 with every item in place.
3. Import with two referenced apps uninstalled: greyed icons in place, summary names them; installing one of them
   turns its icon normal without another import.
4. Importing a text file renamed to `.oneform`, a ZIP without a manifest, and a manifest with `format: 99` each
   show the right message and change nothing.
5. Undo after import and after reset restores the previous layout exactly.
6. `files/backups/` never holds more than five automatic files.
7. The exported `layout.json` is readable: pretty-printed, stable key order, one item per line group.
8. Export and import of a 5-page, 100-item layout each take under 500 ms on the emulator and never block the main
   thread (StrictMode clean).

## How to test
- JVM: `BackupSchemaTest` with golden files under `app/src/test/resources/backups/` (valid v1, missing keys,
  unknown keys, bad types), `MigrationsTest` (chain runner with a fake v0), `ImportPlanTest`, round-trip test
  (model -> tree -> model).
- Emulator, instrumented: `BackupRoundTripTest` (seed, export to cache, clear, import, compare).
- Emulator, scripted: debug commands `export --es path …` and `import --es path …`; `adb pull` the file and
  inspect the JSON; the SAF pickers once by hand through UiAutomator.
- Auto Backup: `adb shell bmgr backupnow dev.oneform.launcher.debug`, uninstall, install, `bmgr restore` (R13 gives
  the exact sequence on API 35); the layout returns with widget placeholders.
