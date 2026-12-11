# Phase 05: Widgets

Goal: full widget support: pick, bind, configure, place, move, resize in half-cell steps, pin requests, and
placeholders instead of failures.

Design: DESIGN 7 (add and resize), 11 (widget states), 3 (placeholders, sheets), 4 (resize motion); mockup F03.
Research due: **R5** before T1. Record the answers in `docs/research/appwidget-host.md`; they decide the option
bundles and API branches below.

## Tasks

### T1. Host (`widgets/WidgetHost`, `WidgetHostView`)
- `WidgetHost : AppWidgetHost` (id 1024): `startListening` in `HomeActivity.onStart`, `stopListening` in `onStop`,
  never before `UnlockGate` opens. `onProvidersChanged` refreshes the picker data.
- `WidgetHostView : AppWidgetHostView`: long-press detection that does not steal the widget's own taps and scrolls
  (DESIGN 5 conflict rules); error view = placeholder; padding 8 (DESIGN 2.3), per-item override in `options`.
- At load: views are created after the first frame, one per frame; ids owned by the host that no item references are
  deleted; items whose provider is gone become "App not installed" placeholders.

### T2. Sizes (`widgets/WidgetSizes`, JVM-testable part in `core/grid`)
- Default span: `targetCellWidth/Height` (API 31+) converted to units, else from `minWidth/minHeight` and the cell
  size; clamp to the grid.
- Resize limits from `resizeMode`, `minResize*`, `maxResize*` (31+), in units.
- After every placement, resize or grid change: `updateAppWidgetSize` with the real portrait and landscape dp sizes
  (`List<SizeF>` on 31+, the four-int form below).

### T3. Add flow (`widgets/WidgetFlow`)
allocate id -> `bindAppWidgetIdIfAllowed(id, profile, provider, options)` -> if false, launch
`AppWidgetManager.ACTION_APPWIDGET_BIND` for result -> if the provider has a configure activity and configuration is
not optional, `startAppWidgetConfigureActivityForResult` with the background-activity-start option from R5 -> insert
`WidgetItem` -> create the view. Any cancel or failure deletes the id and shows the message from DESIGN 11.
"Reconfigure" in the popup for providers that support it.

### T4. Picker (`widgets/WidgetPicker`)
Bottom sheet inside `DragLayer` (Views): apps with widgets (icon, name, count), expandable to previews: generated
preview (API 35, if permitted), else `previewLayout` (31+) inflated in a host view, else `previewImage`, else the
app icon; name and size chip in cells. Tap adds with `AutoPlacer` and the snackbar; long-press drags (sheet closes).
Entry points: edit tray, an app's popup (filtered to that app).

### T5. Resize (`widgets/WidgetResizeFrame`)
Frame, four handles, size chip per DESIGN 7; snaps to units (cells when subgrid is off); stops at provider limits
and neighbours; commit on release; available after a drop, from the popup and by tap in edit mode.

### T6. Pin requests and restore states
- `PinItemActivity` also handles `CONFIRM_PIN_APPWIDGET`: allocate and bind, `accept(Bundle)` with the id.
- Items with `restore` bits render as placeholders; tap runs T3 from the right step.
- `src/debug`: `DebugWidgetProvider` variants (plain; with configure activity; resizable with min and max; one that
  calls `requestPinAppWidget` on a debug command) so tests do not depend on the image's apps.

## Acceptance
1. Add the image's clock, calendar and a Chrome widget, plus each debug variant: bind prompt appears once per
   provider (or never if "always allow" was ticked), configure runs when required, the widget shows live content.
2. Cancel at the bind prompt or in configure leaves no item and no leaked id (`dumpsys appwidget` lists only ids
   that items reference).
3. Resize snaps in half cells with subgrid on, whole cells with it off; the widget receives new options
   (`dumpsys appwidget` shows the sizes); it never overlaps a neighbour; limits hold.
4. Move a widget across pages; push-aside treats it as one block; it cannot enter the dock or a folder.
5. Process kill and emulator reboot: widgets return with content; the first frame is not delayed by them (staging:
   time to fully drawn within 10% of phase 04).
6. Force-stop a provider app: its widget shows the system's disabled state; launching the app restores it.
7. Uninstall a provider: its widget becomes "App not installed"; the popup offers Remove.
8. A pin-widget request places the widget and returns success to the caller.
9. Scrolling inside a list widget works; a horizontal swipe on a non-scrolling widget changes page.

## How to test
- JVM: `WidgetSizesTest` (span maths for several grids and densities, clamping, limits).
- Emulator, instrumented: `WidgetFlowTest` using `DebugWidgetProvider` (add, cancel paths, resize, pin request);
  the bind dialog is confirmed with UiAutomator.
- Emulator, scripted: `adb shell dumpsys appwidget` before and after each flow; reboot persistence.
- Staging: `scripts\perf.ps1 -Start cold` with four widgets on page 0; `-Mem` (watch the graphics and native lines;
  note any provider that decodes large images in our process); `-Frames pages` across a widget page.
