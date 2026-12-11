# R6: shortcuts and pin requests

Date: 2026-12-11. Depth: quick (API reference as used, checked on the API 35 emulator).

- Queries need `LauncherApps.hasShortcutHostPermission()`, true only for the default home app. Menu shortcuts:
  `ShortcutQuery().setPackage().setActivity().setQueryFlags(FLAG_MATCH_DYNAMIC | FLAG_MATCH_MANIFEST)`, enabled ones,
  manifest first then dynamic, each by `rank`, at most 4 (Launcher3 also shows 4).
- `pinShortcuts(package, ids, user)` **replaces** the set of shortcuts this launcher pins for the package: OneForm
  always passes every shortcut id of that package still on the home screen (add and remove).
- Launch: `startShortcut(package, id, sourceBounds, options, user)`. Icons: `getShortcutIconDrawable(info, density)`.
- `requestPinShortcut` from an app: the system starts the default launcher's activity for
  `LauncherApps.ACTION_CONFIRM_PIN_SHORTCUT`; `getPinItemRequest(intent)` gives the `PinItemRequest`; `accept()` pins
  it and fires the app's callback. OneForm accepts at once and auto-places (no confirmation UI in v1).
- Changes arrive through `LauncherApps.Callback.onShortcutsChanged(package, shortcuts, user)`.

Emulator evidence (phase 04): Chrome's manifest shortcut "New tab" appears in the menu, can be dragged to the home
screen (`dumpsys shortcut` then lists `new-tab-shortcut` as pinned) and launches; the debug app's
`requestPinShortcut` lands on the page after the home page and its callback arrives.
