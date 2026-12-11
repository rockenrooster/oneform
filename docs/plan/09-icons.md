# Phase 09: Icons, icon packs, per-app overrides, hidden apps

Goal: the full icon pipeline: shapes, icon packs, themed icons, custom icon and label per app; hidden apps.

Design: DESIGN 2.2 (shapes), 2.4 (themed colours), 2.6 (labels), 6 (hide flow), 12 (Icons and labels page);
mockup F02 (themed), F06 (overflow menu).
Research due: **R8** (icon-pack format details) before T2.

## Tasks

### T1. Normalising (`icons/IconNormalizer`, `IconShape`, `ThemedIcons`)
- `IconShape`: System, Circle, Squircle, Rounded square as `Path`s; adaptive icons are drawn (background +
  foreground, 108/72 safe zone) through the chosen mask.
- Legacy icons: scale so their visible bounds match adaptive icons (bounds scan), optional plate in the icon's
  dominant colour.
- `ThemedIcons`: monochrome layer (API 33+) tinted `on-accent-container` on an `accent-container` plate; fallback
  for icons without one: the foreground converted to a single-tone glyph on the same plate. Re-rendered when the
  palette changes.
- Output stored in `icons.db` keyed by component, user and a hash of (shape, pack, themed, size); stale rows are
  rebuilt on the `icons` threads after the first frame.

### T2. Icon packs (`core/iconpack/`, `icons/IconPackManager`)
- Discovery: activities answering the pack intent actions (list from R8), declared in `<queries>`.
- `AppFilterParser` over a small pull-parser interface so it runs in JVM tests: `item` (component -> drawable),
  `iconback`, `iconmask`, `iconupon`, `scale`, `calendar`, `dynamic-clock`; tolerant of malformed entries.
- Lookup `component -> drawable id` built once per pack on the `icons` thread and cached; unthemed apps get the
  pack's back, mask and upon treatment when the pack defines one.
- Calendar icons follow the date (re-rendered on `ACTION_DATE_CHANGED`); dynamic clock is drawn live only if R8
  shows it is cheap, otherwise the static variant.
- Pack removed or updated: detect through `LauncherApps.Callback`, fall back with the DESIGN 11 snackbar.

### T3. Per-app overrides
Popup > Edit now opens a sheet: label field, "Choose icon" (current pack's drawables as a grid, then other packs,
then "From image" via the photo picker; stored as `overrides.icon`), "Reset". Overrides are part of the backup.

### T4. Hidden apps
`overrides.hidden`; popup action Hide in the drawer with Undo; drawer overflow > Hidden apps (grid; long-press >
Unhide); "Lock hidden apps" setting using `KeyguardManager`/`BiometricPrompt` with device credential; search
excludes hidden apps unless "Include hidden apps" is on. Hidden apps stay launchable from home if the user placed
them there.

### T5. Settings
Icons and labels page gains Shape, Icon pack (chooser with a preview row per pack), Themed icons; its preview
strip renders through the real pipeline. App drawer page gains Hidden apps and the lock switch.

## Acceptance
1. Changing shape, pack or themed mode updates home, dock, folders and drawer within a second, without restart,
   and survives a restart with no re-render on the next cold start (cache hit rate 100% in `dump`).
2. With a pack applied: mapped apps show pack icons; unmapped apps get the pack's mask treatment when defined;
   removing the pack falls back with the snackbar.
3. A calendar icon from a pack shows today's date after the date changes (`adb shell date` on the emulator).
4. Themed icons follow a wallpaper change (dynamic palette) without restart.
5. A custom label and icon survive restart, export and import.
6. Hiding removes the app from drawer and search at once; Undo restores; the hidden list unlocks with the emulator
   PIN when the lock is on.
7. Cold start is not slower than phase 08 by more than 5% with a pack applied (staging); icon memory stays within
   the LRU budget (`dump` reports bytes).

## How to test
- JVM: `AppFilterParserTest` with fixture XML (valid, malformed components, calendar, back/mask/upon, duplicates);
  `IconKeyTest` (cache key changes exactly when an input changes).
- Emulator, instrumented: `IconNormalizerTest` (golden-size checks: output bounds and mask coverage for an adaptive
  and a legacy drawable), `HiddenAppsTest`.
- Icon pack for tests: a `debug`-only activity alias in `src/debug` answers the pack intents and exposes
  `res/xml/appfilter.xml` with three mappings, a mask and a calendar entry, so the debug build is its own test pack
  (no second APK project). A real pack from the owner is welcome for a manual pass.
- Staging: `scripts\perf.ps1 -Start cold`, `-Mem`, `-Frames drawer_fling` with the test pack applied.
