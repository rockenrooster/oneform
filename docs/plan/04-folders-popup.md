# Phase 04: Folders, long-press menu, shortcuts

Goal: folders work end to end; long-press opens the menu with app shortcuts and actions; shortcuts can be pinned by
drag and through the system's pin request.

Design: DESIGN 3 (popup, placeholders), 4 (folder, popup motion), 6 (folders, hide and uninstall); mockup F05, F08.
Research due: **R6** (shortcuts and `PinItemRequest`) before T3.

## Tasks

### T1. Folders (`home/FolderIconView`, `home/FolderView`, model)
- `FolderItem` with children (`container = folder id`, `rank`); model operations: create from two items, add,
  remove, reorder, rename, dissolve when one item is left.
- `FolderIconView`: plate and 2 x 2 preview, badge = sum of children's badges (phase 10).
- `FolderView`: opaque panel per DESIGN 2.3 and 2.5; opens from the icon's bounds; title edited in place (panel moves above
  the keyboard using IME insets); drag to reorder inside; hold outside 300 ms to close and continue the drag; pages
  beyond 16 items.
- `ReorderController`: folder zone (0.35 of a cell width from an icon's centre, 200 ms dwell, plate animation);
  drop creates or adds. Name suggestion from `ApplicationInfo.category` when both apps share one.
- `StateController` gains `FOLDER`; Back closes it; scrim tap closes it.

### T2. Popup menu (`popup/`)
`PopupMenu` anchored to the item (above or below, 8 from the edges). Content by item type (DESIGN 3):
shortcut rows (from T3), then the action bar: App info (`LauncherApps.startAppDetailsActivity`), Edit (label only
in this phase: a small inline dialog writing `overrides.label`), Remove (home) or nothing yet in the drawer (Hide
arrives in phase 09), Uninstall (`Intent.ACTION_DELETE`; hidden for system apps), Widgets (hidden until phase 05).
Long-press now shows the popup and arms the drag: moving past 8 dismisses it and starts dragging.

### T3. Shortcuts (`model/ShortcutRepository`, `ShortcutItem`)
- Query dynamic, manifest and pinned shortcuts for one app (`LauncherApps.getShortcuts`), only when
  `hasShortcutHostPermission()`; up to 4 in the popup, icons via `getShortcutIconDrawable`.
- Tap starts the shortcut; dragging a row by its handle starts a drag whose drop inserts a `ShortcutItem` and calls
  `pinShortcuts`. Removing the item unpins it. The shortcut's icon is cached in `items.icon`.
- `settings/PinItemActivity` (exported, filter `android.content.pm.action.CONFIRM_PIN_SHORTCUT`): reads
  `LauncherApps.getPinItemRequest`, places the shortcut with `AutoPlacer`, calls `accept()`, shows a toast
  "Added to home". (The widget variant is added in phase 05.)
- React to `onShortcutsChanged`: update labels and icons, remove items whose shortcut disappeared or was disabled.

## Acceptance
1. Dropping an icon on another's centre creates a folder there; edge-of-cell drops still reorder.
2. Open, rename (keyboard visible, panel fully above it), reorder, drag an item out to the workspace, drag one in.
3. Removing items until one remains turns the folder back into that icon in the folder's cell; Undo after a
   remove restores the folder.
4. A folder with 20 items pages horizontally.
5. Long-press on an app with shortcuts lists them; tap launches; drag pins; the pinned shortcut survives a restart
   and launches.
6. An app calling `ShortcutManager.requestPinShortcut` gets its shortcut on home and its callback.
7. Uninstall opens the system dialog; after confirming, every icon of that app disappears, including inside folders.
8. Folder open and close and popup show no frame over 32 ms (staging); states per DESIGN 2.7 on every row and button.

## How to test
- JVM: `FolderModelTest` (create, add, reorder, dissolve, ranks stay dense); name suggestion.
- Emulator, debug: scripted drags to create and fill a folder; `dump` shows containers and ranks; rename through
  `input text`.
- Shortcuts: Chrome and Settings on the image publish shortcuts; `src/debug` also gets a `DebugShortcutActivity`
  that publishes two dynamic shortcuts and calls `requestPinShortcut` on a debug command (`pin_request`).
- Instrumented: `FolderFlowTest`, `PinShortcutTest`.
- Staging: `scripts\perf.ps1 -Frames folder`.
