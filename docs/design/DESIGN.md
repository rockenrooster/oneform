# OneForm: design specification

The implementer builds against this file and `mockup.html` (frames F01 to F12, indexed in section 13). Values are in
dp and sp unless noted. Constants live in `ui/Tokens.kt` under the names used here. If a value has to change during
implementation, change it here in the same commit.

## 1. Principles

1. **The wallpaper is the interface.** Home has no chrome of its own. Panels appear only while they are used.
2. **Finished before the first frame.** No skeletons, no fade-in on return, no spinner anywhere in home, drawer or search.
3. **Edit in place.** Whatever changes how home looks is changed on the real home screen with a live result and an Undo.
4. **Readable and compact.** Text labels beside icons in every menu; no icon-only actions except the universally
   understood (close, back, overflow). No wasted rows.
5. **Every touch answers at once.** Pressed, focused and hover states are immediate and high-contrast (section 2.7).
6. **Nothing needs a drag.** Every drag has a tap or TalkBack equivalent (section 10).

## 2. Visual language

### 2.1 Type

System font (`sans-serif`, `sans-serif-medium`) so OneForm matches the device (OnePlus Sans on OxygenOS).

| Token | Size / line | Weight | Used for |
|---|---|---|---|
| `label-icon` | 12 / 16 | 500 | Icon labels (user range 10 to 15) |
| `label-small` | 11 / 16 | 500 | Section headers, fast-scroller letters, action captions, chips |
| `body` | 14 / 20 | 400 | Menu rows, summaries, snackbars |
| `body-strong` | 14 / 20 | 500 | Buttons, emphasised matches in search |
| `title` | 16 / 24 | 500 | Setting titles, folder title, search input (400) |
| `headline` | 22 / 28 | 400 | Settings page titles |
| `display` | 32 / 38 | 400 | Onboarding welcome only |

Numbers in settings values use tabular figures. Icon labels are one line with an ellipsis; an option allows two lines.

### 2.2 Spacing and radii

Spacing steps: 2, 4, 8, 12, 16, 24, 32, 48. Radii: `r-sm` 8 (label pill, chips), `r-md` 12 (snackbar, row highlight,
cards), `r-lg` 20 (popup, widget placeholder, page outline), `r-xl` 28 (folder panel, sheets, drawer top), `r-full`
(pills, handles). Icon shape: System, Circle, Squircle (default where the system mask is unavailable), Rounded square.

### 2.3 Grid metrics (reference phone 412 x 915, gesture navigation, default 5 x 6)

| Element | Metric |
|---|---|
| Workspace side padding | 8 each side: cell width (412 - 16) / 5 = 79.2; one unit (half cell) = 39.6 |
| Workspace top | status-bar inset + 8 |
| Bottom stack, bottom to top | navigation inset (24 gestures, 48 buttons) + 8; search pill 48 (optional); 8; dock row 76; page indicator zone 24 |
| Workspace height | 915 - 44 - 188 = 683: cell height 113.8; one unit = 56.9 |
| Icon | 54 at 100% (user range 60% to 130%, 5% steps) |
| Cell content | icon, 6 gap, label 16: 76 tall, centred in the cell. Label width = cell - 8 |
| Dock | `columns` icons, no labels by default, no background by default (option: pill at surface 24%) |
| Page indicator | 6 dots, 6 gap; current page is a 16 x 6 pill. Not interactive |
| Badge | dot 12 on the icon's top-right edge; count pill min 18 high, `label-small` bold |
| Folder icon | plate the size and shape of an icon, surface at 72%; 2 x 2 mini icons of 20, gap 4 |
| Widget | inset 8 inside its unit rectangle on every side (16 gutter between neighbours); 0 to (area - 32) per edge with fine-tune (section 7) |
| Drawer | search field 48 high, 16 side margin, top = status inset + 8; 5 columns; row height 92; right rail 20 |
| Popup menu | width 248; shortcut rows 48; action bar 64; 8 from screen edges; 8 from the icon |
| Folder panel | width min(360, screen - 32); 4 columns (3 to 5 from Settings), cells 80 x 92; title row 56; up to 4 rows, then pages |
| Edit tray | 96 + navigation inset; grid panel about 290 + inset (four 48 dp control rows and the action row; 208 cannot hold them at 48 dp targets, changed in phase 03) |
| Snackbar | 16 side margin, min height 48, bottom = navigation inset + 16 |
| Touch target | never under 48 x 48, whatever the visual size |

Other screens scale by the same rules: cell = (width - padding) / columns. On widths of 600 and more the default grid is
6 x 5 and the drawer has 7 columns.

As built for large screens (RC): a first run on a screen whose narrowest side is 600 dp or more (tablets, unfolded
foldables) starts at 6 x 5 with six dock slots, one grid for both orientations; phones keep 5 x 6. Home rotates there
and stays in its natural orientation on phones; the lock follows the current screen, so a foldable opened to tablet
size rotates and folded it locks again. Automatic drawer columns follow the width (section 8). Side and top/bottom
margins (section 12) change the padding rows above. Folder panel width: min(80 x columns + 40, screen - 32).

### 2.4 Colour

Dynamic colour on API 31+ (the system palette follows the wallpaper), light and dark following the system setting.

| Token | Light | Dark |
|---|---|---|
| `accent` | `system_accent1_600` | `system_accent1_200` |
| `on-accent` | `system_accent1_0` | `system_accent1_800` |
| `accent-container` | `system_accent1_100` | `system_accent1_700` |
| `on-accent-container` | `system_accent1_900` | `system_accent1_100` |
| `surface` | `system_neutral1_10` | `system_neutral1_900` |
| `surface-container` | `system_neutral1_50` | `system_neutral1_800` |
| `surface-container-high` | `system_neutral1_100` | `system_neutral1_700` |
| `on-surface` | `system_neutral1_900` | `system_neutral1_50` |
| `on-surface-variant` | `system_neutral2_700` | `system_neutral2_200` |
| `outline` | `system_neutral2_500` | `system_neutral2_400` |
| `outline-variant` | `system_neutral2_200` | `system_neutral2_700` |
| `danger` / `on-danger` | `#B3261E` / `#FFFFFF` | `#FFB4AB` / `#690005` |

Fallback palette (API 29 and 30, or dynamic colour switched off), "Harbor":

| Token | Light | Dark |
|---|---|---|
| `accent` / `on-accent` | `#0B6B60` / `#FFFFFF` | `#86D6C8` / `#003730` |
| `accent-container` / on | `#BDEBE2` / `#00201C` | `#00504A` / `#A2F2E4` |
| `surface` | `#F7FAF9` | `#101413` |
| `surface-container` / high | `#ECF1EF` / `#E0E7E4` | `#1B211F` / `#262B2A` |
| `on-surface` / variant | `#171D1B` / `#404946` | `#E0E3E1` / `#BFC9C5` |
| `outline` / variant | `#707975` / `#BFC9C5` | `#89938F` / `#404946` |

Semantic colour (danger) is never used as an accent. Badges use `accent` with `on-accent` text.

### 2.5 Elevation and scrim

Three levels only. Level 0: on the wallpaper, no shadow. Level 1: panels on a scrim (drawer, folder, sheets, trays);
separated by tone, no shadow. Level 2: floating (popup, dragged item, snackbar); shadow y 4, blur 16, black 24%; the
dragged item uses y 8, blur 20, black 30%. In dark theme level 2 also gets a 1 px `outline-variant` border.

| Scrim | Value |
|---|---|
| Drawer background | `surface` at 92% (light) / 88% (dark). (Blur dropped in phase 10, R11: Android blurs only translucent windows, and a home window must not be one; blur-behind costs a window relayout per frame) |
| Folder | black 32% behind; panel opaque `surface-container` |
| Popup, sheets | opaque `surface-container-high`; no scrim for the popup, black 32% for sheets |
| Edit mode | no scrim; trays `surface-container` at 96% |

### 2.6 Labels over any wallpaper

- Colour: Auto (default) picks white, or near-black when `WallpaperColors` reports `HINT_SUPPORTS_DARK_TEXT`
  (API 31+; below that, white). The user can force Light or Dark.
- Backing: **Shadow** (default): two layers, blur 4 at black 35% and y 1, blur 2 at black 45% (for dark text: blur 4
  at white 50%). **Pill**: black 38% (white 55% under dark text), `r-sm`, padding 2 x 6; chosen automatically when
  the system "high contrast text" setting is on. **None**.
- The wallpaper itself cannot be sampled without storage permission on current Android, so there is no per-icon
  contrast detection; the pill is the guaranteed-legible option and the settings preview shows it over the real
  wallpaper.

### 2.7 Interaction states (every interactive element)

| Element | Pressed | Focused (keyboard, D-pad) | Hover (mouse, stylus) |
|---|---|---|---|
| Icon on wallpaper | scale 0.92 in 80 ms, icon darkened 18% (overlay clipped to the icon shape) | cell fill white 16% (`r-lg`) + 2 ring in the label colour (white, near-black under dark text; phase 11: an `accent` ring vanished on dark wallpapers) | cell fill white 12% (black 10% under dark text) |
| Row in a menu, list or sheet | fill `on-surface` 12%, immediate | 2 inner ring `accent` | fill `on-surface` 8% |
| Filled button | overlay `on-accent` 16% | 2 ring `on-surface`, 2 gap | overlay `on-accent` 8% |
| Text or tonal button, chip | fill `accent` 16% | 2 ring `accent` | fill `accent` 8% |
| Stepper and icon buttons | fill `on-surface` 12%, circle 40 | 2 ring `accent` | fill `on-surface` 8% |
| Fast-scroller letter | `accent` pill, `on-accent` letter | same | letter `on-surface` |
| Resize handle | handle grows 20 to 26, `accent` | 2 ring `on-surface` | grows to 23 |

Pressed appears with no delay and fades out in 150 ms. Disabled: 38% opacity, no state layer.

## 3. Components

- **IconView**: icon, optional label, optional badge. One class for workspace, dock, folder and drawer.
- **Dock search pill** (optional, default on): 48 high, `r-full`, `surface` at 80%, magnifier and "Search apps";
  opens the drawer with the keyboard.
- **Popup menu**: up to 4 app shortcuts (icon, label, drag handle), a hairline, then an action bar of labelled icon
  buttons: App info, Edit, Remove (home) or Hide (drawer), Uninstall when possible, Widgets when the app has any.
  For a widget: Resize, Reconfigure when supported, Remove. For empty space there is no popup (edit mode opens).
- **Snackbar**: inverse colours (`on-surface` background, `surface` text), action in `accent-container` tone.
  5 s, or the accessibility timeout if longer.
- **Placeholders**: widget placeholder = `surface-container` at 88%, `r-lg`, app icon 32, one line of `body`.
- **Sheets**: widget picker and choosers are bottom sheets with a 32 x 4 handle; they stop 24 below the status bar.

## 4. Motion

Easings: `ease-out` cubic-bezier(0.05, 0.7, 0.1, 1) for entrances; `ease-in` cubic-bezier(0.3, 0, 0.8, 0.15) for
exits; `ease-std` cubic-bezier(0.2, 0, 0, 1) for moves. Springs: `settle` stiffness 380, damping ratio 0.9;
`drop` stiffness 600, damping ratio 0.7. Fades under 100 ms are linear.

| Transition | Motion | Duration and easing |
|---|---|---|
| App launch | Icon stays pressed; the window scales up from the icon's bounds (`ActivityOptions.makeScaleUpAnimation`; R15: on API 35 the shell honours it, while clip-reveal played a centred default) | system |
| Return to home | **None of ours.** The system owns it; home is fully drawn before its first frame. No fade, no scale | 0 |
| Drawer open by drag | Follows the finger 1:1; progress = distance / (60% of height). Workspace scales 1 to 0.94 and fades out by progress 0.6; drawer rises from +30% of height and fades in by 0.3; scrim follows progress | release: `settle`; commits when progress > 0.4 or fling > 800 dp/s |
| Drawer open or close by tap, Home or Back | Same choreography | open 300 `ease-out`; close 220 `ease-in`; predictive back scrubs it |
| Folder open | Panel grows from the folder icon's bounds (position, scale, radius 16 to 28); content fades in from 80 ms; scrim 0 to 32% | 240 `ease-out` |
| Folder close | Reverse into the icon | 180 `ease-in` |
| Page swipe | Follows the finger; snap with `settle`; ends stretch (API 31+) or 30% resistance | 200 to 350 |
| Drag pickup | Haptic; icon scales 1 to 1.12, shadow in, label out; popup appears | 120 `ease-out`; label 80 |
| Reorder preview | After a 120 ms dwell, displaced items move to the solver's positions; they return if the finger leaves | 180 `ease-std`; return 150 |
| Folder ring | After a 200 ms dwell in an icon's centre zone, a plate scales in behind the target | 150 `ease-out` |
| Drop | Item flies to its cell and scales 1.12 to 1 | 160 `ease-out`, then `drop` |
| Invalid drop or cancel | Item returns to its origin | 220 `ease-std` |
| Page-edge scroll | Edge glow at once; page turns after 500 ms within 24 of the edge, repeats every 700 ms | page 350 `ease-std` |
| Edit mode in / out | Pages scale to 0.88 about the top centre with neighbours peeking; outline and grid dots fade in; tray slides up | 260 `ease-out` / 200 `ease-in` |
| Grid change in edit mode | Items move to their new cells | 220 `ease-std` |
| Widget resize | Frame follows the finger; edges snap to units; content re-lays out at each snap, not continuously | snap 100 `ease-std` |
| Popup | Scales from 0.9 at the icon with fade | in 140 `ease-out`; out 100 linear |
| Search results | **No animation.** Results replace each other within the frame | 0 |
| Fast-scroll bubble | Fade and scale 0.8 to 1 | in 100; out 150 after 300 ms idle |
| Snackbar | Slide up 16 with fade | in 180 `ease-out`; out 120 |
| Settings navigation | Platform shared-axis (Compose default) | 250 |

Reduced motion: when `ValueAnimator.areAnimatorsEnabled()` is false or "Reduce motion" is on, every transition
becomes a cross-fade of at most 100 ms or instant; scales, overshoot and springs are dropped; finger-tracked motion
still tracks but settles instantly; haptics are unchanged.

## 5. Gestures

| Gesture | Where | Default | Configurable |
|---|---|---|---|
| Tap | icon, folder, widget | launch, open, pass to widget | no |
| Long-press | item | popup; moving past 8 starts the drag | no |
| Long-press | empty space | edit mode | no |
| Swipe up | home, outside system gesture insets | drawer, finger-tracked | yes |
| Swipe down | home | notification shade | yes (search, nothing) |
| Double-tap | empty space | nothing | yes |
| Pinch in | home | edit mode | yes |
| Horizontal swipe | home | previous or next page | no |
| Home button or gesture | while on home | close whatever is open, then go to the default page; on the default page nothing | yes (open drawer) |
| Back | anywhere | closes in order: popup, keyboard, search text, folder, drawer, edit mode; at rest nothing | no |
| Type on a hardware keyboard | home | drawer search with the typed text | no |

Configurable actions: open drawer, open search, notifications, quick settings, lock the screen, recent apps, open an
app or shortcut, edit mode, nothing. Lock the screen and recent apps run through OneForm's optional accessibility
service ("OneForm gesture actions": no events, no window content, only these global actions); it is also the
fallback for notifications and quick settings where Android refuses the status-bar call. While a chosen action needs
the service and it is off, the Gestures page shows a card with "Accessibility settings", and the gesture itself shows
the snackbar "Turn on OneForm gesture actions in Accessibility settings" with "Open" (RC).

Conflicts and rules:
- The router decides once per touch stream after 8 of movement: horizontal if |dx| > 1.5 |dy|, else vertical.
- Touches that begin inside the system gesture insets (bottom home swipe, side back swipe) are never claimed, and
  OneForm sets no gesture-exclusion rectangles.
- A widget that scrolls vertically keeps vertical swipes that start on it; horizontal swipes on a widget page the
  workspace unless the widget view reports it can scroll horizontally.
- During a drag only the drag, a second finger (cancel) and Back (cancel) are handled.
- In the drawer, a downward drag closes it only when the list is at its top.

## 6. Drag-and-drop and edit mode (F03, F04)

Pickup: at the system long-press timeout the item lifts (section 4) and its popup opens. Releasing leaves the popup.
Moving past 8 dismisses the popup and starts the drag. In edit mode a drag starts on movement without a long-press.

While dragging:
- The dragged view keeps the original touch offset, scale 1.12, level-2 shadow, no label.
- A **landing outline** (white 40% stroke 2, fill white 12%, `r-lg`) marks where the item will land, snapped to cells,
  or to half cells when subgrid positioning is on.
- **Drop targets**: a panel slides down from the top edge (200 `ease-out`; status inset + 72 high, `surface-container`
  at 97%, bottom radius 24) holding two targets 60 high: Remove (always) and Uninstall (user apps), both with icon
  and label. Entering one fills it (`danger` for Uninstall), scales the item to 0.9 and ticks.
  While the panel is shown (outside edit mode), the workspace scales about its bottom centre until its top clears
  the panel by 8 (about 0.89 on the reference phone, 200 `ease-out`, back 200 `ease-in`), as Launcher3's spring-
  loaded state: otherwise the panel would cover most of the first row (added in phase 03). Items dragged from the
  drawer have no Remove target.
- Zones on an occupied icon: within 0.35 of a cell width from its centre is the folder zone; the rest is reorder.
- Dock: accepts apps, shortcuts and folders. If the dock is full, hovering 200 ms over a dock icon swaps it into the
  dragged item's origin; an item from the drawer is refused.
- Page edges: section 4. Dragging past the last page creates one.
- From the drawer or widget picker: the sheet closes under the dragged item and the workspace takes over.

Drop: free area: place. Folder zone: create or add, the item shrinks into the folder icon (200). Remove: item removed,
snackbar "Removed Maps" with Undo. Uninstall: system dialog; the item returns to its place meanwhile. No valid
position: the outline turns `danger` and the item returns on release with the reject haptic.

Cancel: Back, Escape, a second finger, or a cancelled touch stream. The item returns; nothing is written.

Undo (snackbar) exists for: remove, hide, folder dissolve, widget remove, page delete, grid change, import, reset
layout. Not for uninstall.

Haptics (`View.performHapticFeedback`; one switch in Settings; system setting respected): pickup and entering edit
mode `LONG_PRESS`; snap to a target, reorder preview, folder ring, resize snap, fast-scroller letter `CLOCK_TICK`
(at most one per 30 ms); drop `CONFIRM` (API 30+, else `VIRTUAL_KEY`); invalid `REJECT` (API 30+).

Edit mode (long-press empty space or pinch in):
- Pages at 0.88 with neighbours peeking, each with an outline (`r-lg`, white 24%) and **grid dots**: cell corners 3
  at white 55%; half-cell points 2 at white 28%, shown only when subgrid positioning is on.
- A chip above each page: "Home page" on the default page (tap another page's chip to make it the default); a delete
  button on pages (with Undo). A final "+" page.
- Tray: Widgets, Wallpaper, Grid, Settings (icon over label, 72 wide each).
- **Grid panel** replaces the tray: Columns and Rows steppers (3 to 12), Icon size slider, Subgrid switch. The
  workspace behind updates live; a line reports "3 items will move" when the solver has to relocate. Done applies
  (an automatic backup is written first) and shows Undo; Cancel restores.
- Tap an item to select it: a widget shows its resize frame, any item shows a small chip row (Remove, Edit).
- Leave with Back, Home, Done, or a tap on the dimmed area outside the pages.

Folders (F05): create by dropping one icon on another; the name field starts empty with the hint "Folder", or a
suggestion when both apps share a system category (Games, Social...). Tap the title to rename in place; the panel
moves above the keyboard. Drag inside to reorder; hold an item outside the panel for 300 ms to close the folder and
keep dragging. A folder left with one item becomes that item. More than 16 items: horizontal pages with dots.

Hide and uninstall: "Hide" (drawer popup) hides at once with Undo; the first time the snackbar adds "Find hidden apps
in the drawer menu". Hidden apps open from the drawer's overflow menu, behind the device credential when "Lock hidden
apps" is on; there, long-press offers Unhide. "Uninstall" always goes through the system dialog. System apps show
"App info" only.

## 7. Widgets

Add: edit tray > Widgets, or an app's popup > Widgets. The picker sheet lists apps (icon, name, widget count); a row
expands to previews (live layout preview when the provider has one, else its image), each with its name and a size
chip ("4 x 2"). **Tap** adds it to the first free area on the current page (new page if none) with the snackbar
"Added. Drag to move it."; **long-press and drag** places it by hand. Bind and configure prompts follow (section 11).

Resize (F03): after a drop, from the widget's popup, or by tapping it in edit mode. A frame (`accent` 2 stroke, the
widget's radius) with four round handles (20 visible, 48 target) at the edge midpoints, and a size chip above it
("3 x 2", "3.5 x 2" with subgrid). Handles snap to cells or half cells, stop at the provider's minimum and maximum and
at neighbours (the blocking neighbour's outline flashes). Other items do not move during a resize. Tap outside or
Back to finish.

Fine-tune (owner request after rc2; the owner chose per-widget fine-tuning over free sizing or finer grid steps, and no
global margin setting): a panel under the frame (above it when there is no room), `surface-container-high`, radius
`R_LG`, at most 400 wide. Header "Fine-tune" with a text button "Reset" (disabled at the default). A row of chips
"All", "Left", "Top", "Right", "Bottom" picks what moves; tapping a frame handle without dragging picks that edge too
(its handle fills with `accent`). A row "-", the value ("+5 dp", "0 dp", "-3 dp", "Mixed" when All covers different
edges), "+", and the widget's visible size ("305 x 95 dp"). Each tap is 1 dp; holding repeats after 400 ms every
50 ms, with a haptic tick per step. "+" makes the widget bigger on that side, up to filling its cell area (the default
margin is 8 each side, so +8 is the most); "-" smaller, down to 32 of content each way. The widget keeps its grid
area, so neighbours, grid changes, imports and drag-free editing are unaffected; the frame follows the widget's real
edges, and the widget's app is told its exact visible size. Saved half a second after the last step and when the
frame closes; kept in backups.

## 8. Drawer and search (F06, F07)

Drawer: full-height sheet. Top: search field with a trailing overflow button. Below: an optional "Frequent" row (the
five most used apps, hairline under it), then all apps A to Z in a grid. No section headers in the grid; the right
rail shows the letters present. Touching the rail scrolls by letter, shows a 56 bubble with the letter 64 to the left
of the finger, ticks per letter. Work profile: "Personal | Work" tabs under the field. Private space: a collapsed
section at the end with a lock button (Android 15+).

Overflow menu: Hidden apps; Sort (A to Z, Most used, Recently installed); Drawer settings.

Search:
- Entry: tap the field or the dock pill; the swipe-down gesture if set; typing on a hardware keyboard; or
  automatically with the drawer when "Open keyboard with the drawer" is on.
- Results replace the grid in the same frame as the keystroke: **Apps** as a grid (at most two rows), the best match
  first on a tonal `accent-container` tile with an "Enter" hint; **Shortcuts** as rows (icon, shortcut name, app
  name), at most four; then two fixed rows: "Search the web for ..." and "Search Play Store for ...", which hand the
  text to other apps (OneForm's only network use is the update check).
- Matched characters are `on-surface` and medium weight; the rest of the label is `on-surface-variant`.
- Keyboard: action key "Go" launches the best match. Scrolling the results hides the keyboard. Back: hides the
  keyboard, then clears the text, then closes the drawer. Clearing the text returns to the grid and keeps the keyboard.
- Empty text: the normal grid. No match: one line "No apps match 'xyz'" and the two hand-off rows as the main actions.
  Hidden apps and a locked private space never appear, and nothing hints that they exist.
- Beyond apps (Settings > Search, RC): a sum ("12*7", "15% * 80", "2^10") puts a **calculator** row first ("= 84",
  "12*7 · tap to copy"; a tap copies the answer). After Shortcuts: **Contacts** (off by default; switching it on asks
  for the contacts permission) and **Settings** (Android's own pages: Wi-Fi, Bluetooth, Battery and about thirty
  more), at most three each, as rows with a glyph, the name and a subtitle. Only whole-word or substring matches show
  there (loose letter matches are noise), and a settings page the Settings app already offers as a shortcut above is
  not repeated.
- Drawer background: the sheet colour at the theme's opacity (92% light, 88% dark), or 50 to 100% from Settings.
  Columns: automatic is 5 on phones and about one per 110 dp on wide screens (6 to 10).

## 9. Onboarding (F11, F12)

Shown by `OnboardingActivity` when OneForm is opened and is not the home app, or on first run. Three screens at
most, each skippable, progress dots at the bottom.

1. **Welcome**: wordmark, "A fast, quiet home screen.", primary button "Get started", text button "Not now" (opens
   Settings). (Phase 07: the role dialog moved to the last step. Android's PermissionController starts the new home
   the moment the role is granted, so a dialog on the first screen left steps 2 and 3, and the OxygenOS card,
   behind home.)
2. **Start with**: "A fresh layout" (default; preview of the dock filled with the device's phone, messages, browser
   and camera apps), "A backup" (file picker; a OneForm, Nova Launcher, Lawnchair or Smart Launcher backup, RC) and,
   for each installed launcher that shares its layout, "<Launcher>'s home screen" (copies it as it is now). A chosen
   source shows "From Nova Launcher, 15 items". Button "Continue".
3. **Optional**: cards with switches. "Notification dots" (opens notification access; on a sideloaded install
   whose access Android restricts, App info with the one-line path; see section 11). Only on
   OnePlus, OPPO and realme devices (`Build.MANUFACTURER`), the **OxygenOS notes** card:

   > **On OxygenOS**
   > Recents and the swipe-home animation always come from the OnePlus launcher. Keep it installed and enabled.
   > With gesture navigation, going home can pause for a moment. That pause is in OxygenOS; button navigation
   > does not have it.
   > OneForm starts before you unlock, so it stays your home app after a restart. After a system update, check
   > Settings > Apps > Default apps > Home app. (Line added after R4, docs/research/oneplus.md.)
   > [switch] Tell me if my home app changes: a notification with a one-tap fix.
   > [text button] Battery settings (optional)

   The last button is "Set as home app" (the system role dialog; the system then goes home by itself), or "Done"
   when OneForm already is the home app. Home shows one dismissible hint line above the dock once: "Swipe up for
   apps. Hold empty space to edit."

The wording of the notes is revised after R4 and the owner's 12R check (PLAN section 5.5).

## 10. Accessibility

- **Drag-free editing** (TalkBack custom actions on every item): Move (then each valid destination is a focusable
  target announced as "Row 2, column 3" or "Add to folder Work"; double-tap places), Remove, Add to folder, Shortcuts,
  App info, Uninstall; on widgets also Resize with "Wider", "Narrower", "Taller", "Shorter". Results are announced
  ("Maps moved to row 2, column 3"). As built (RC): the actions fit the item (apps: Move, Remove, "Shortcuts and
  options", App info, Uninstall; shortcuts: Move, Remove, "Shortcuts and options"; folders: Move, Remove; widgets:
  Move, Remove and the four resize steps of one cell within the widget's limits, "Widget is now 4 by 2"). Add to
  folder is a Move destination: every folder on the page and in the dock is a target. "Shortcuts and options" opens
  the long-press menu, whose rows (app shortcuts, Edit, Widgets) are reachable in turn. The targets also draw an
  outline, so switch and keyboard users see them. A locked layout refuses moves, removals and resizes with its
  usual message.
- Content descriptions: "Maps, 3 notifications"; "Folder Work, 6 apps"; widgets by provider label; pages "Page 2 of
  3" with scroll actions; the fast scroller behaves as a slider ("Section G").
- Keyboard and D-pad: arrows move focus across cells, Enter launches, Menu or Shift+F10 opens the popup, Escape acts
  as Back, typing starts search.
- Font scale: settings, menus and search follow the system scale up to 200%. Icon labels scale up to 130% and then
  wrap to two lines instead of growing; row heights grow with the text.
- Contrast: text on panels at least 4.5:1 with both palettes; over wallpaper see section 2.6.
- Targets 48 x 48 minimum; the rail's touch zone is 48 wide although it draws 20.
- Timeouts (snackbar, bubble) use `AccessibilityManager.getRecommendedTimeoutMillis`.
- Reduced motion: section 4.

## 11. Empty, error and permission states

| Situation | What the user sees |
|---|---|
| Before the first unlock after a restart | The wallpaper only |
| OneForm is not the home app | Settings root shows a card "OneForm isn't your home app" with "Set as home app" |
| Notification dots without notification access | Badges page: "Dots need notification access" and "Allow" (opens the system page for OneForm) |
| Notification access greyed out by Android's restricted settings (sideloaded install) | Same card plus two steps: "Open App info > menu > Allow restricted settings, then return here" and an "App info" button (R9 confirms the path) |
| Widget bind permission asked | The system dialog. If refused: snackbar "Widget not added. Android needs your permission to add widgets." with "Try again" |
| Widget needs setup after restore or import | Placeholder "Tap to set up" in the widget's place |
| Widget's app not installed | Placeholder "App not installed" with the popup action Remove |
| Widget disabled by the system (app force-stopped) | The system's greyed widget; no extra message |
| App being installed or restored | Greyed icon with a progress ring; tap opens the store entry |
| App uninstalled | Its icons and widgets disappear without a message |
| Suspended or disabled app | Icon at 40% and desaturated; tap shows the system's explanation |
| Empty page | Only inside edit mode: dashed outline and "Empty page. Removed when you leave edit mode." |
| No free space when adding | Snackbar "No room on this page. Added to a new page." |
| Layout locked | Long-press shows the popup; a drag attempt shows "Layout is locked" with "Unlock" |
| Work profile paused | Work tab: "Work apps are paused" with "Turn on" |
| Private space locked | One row "Private space" with "Unlock" at the end of the drawer |
| Search without matches | Section 8 |
| Import: wrong file | "OneForm can't read this file. It reads backups from OneForm, Nova Launcher, Lawnchair and Smart Launcher." (RC; was "This file isn't a OneForm backup.") |
| Import from another launcher | Confirmation "Use this home screen?": "From Nova Launcher", "15 items on 2 pages, 5 x 6 grid, 5 in the dock.", what can't come over ("1 item can't come over (links and system actions that aren't apps)."), "Your OneForm settings stay as they are. Widgets need setting up again.", the automatic-backup line. The result is the normal import result with Details and Undo |
| Another launcher's backup with nothing on its home screen | "This backup has nothing on its home screen." |
| An installed launcher keeps its layout private (most do) | Backup page: its row, disabled, "Keeps its home screen private. Make a backup in its settings, if it has one, and import the file." |
| Daily copy folder can no longer be written | Backup page row: "Couldn't write to Documents last time. Tap to choose it again." |
| Lock screen or recent apps gesture without the accessibility service | Snackbar "Turn on OneForm gesture actions in Accessibility settings" with "Open"; Gestures page card (section 5) |
| Contacts in search without the permission | The switch asks; refused, it stays off ("Needs the contacts permission") |
| Import: newer format | "This backup was made by a newer OneForm (format 3). Update OneForm to import it." |
| Import: damaged file (valid manifest, broken content) | "This backup is damaged and can't be imported." (phase 08) |
| App in an imported or restored layout not installed | Greyed icon (no progress ring until phase 10); tap opens its store entry; normal once installed |
| Import: partial | "Imported. 2 apps aren't installed, 1 widget needs setup." with "Details" |
| Icon pack removed | System icons return; snackbar "Icon pack removed. Using system icons." |
| Default home lost (watchdog on) | Notification "OneForm is no longer your home app. Tap to fix." |

## 12. Settings structure (F09, F10)

One root list, ten pages, nothing nested deeper. Each root row shows an icon, a title and a **summary of the current
state**, so most questions are answered without opening a page. A filter field at the top searches every setting by
name and jumps to it.

| Page | Summary example | Contents | Live preview |
|---|---|---|---|
| Home screen | "5 x 6, subgrid on" | Columns, rows, subgrid positioning, page indicator, wallpaper scrolling, add new apps to home, lock layout; Spacing: side margins (none 0, small 4, normal 8, large 16 dp) and top and bottom margins (none, small 8, medium 16, large 32 dp) | The real first page, scaled, over the wallpaper |
| Dock | "5 icons, search pill" | Icon count, labels, background, search pill | Dock strip |
| App drawer | "5 columns, A to Z" | Columns, sort, frequent row, open keyboard with the drawer, background (opacity), hidden apps, lock hidden apps | none |
| Icons and labels | "100%, squircle, system icons" | Icon size (home, drawer), shape, icon pack, themed icons, label size, colour, backing, lines | Four real icons over the wallpaper |
| Folders | "2 x 2 preview, 4 columns" | Preview style (2 x 2 grid; stack: up to three icons fanned, the first in front), panel columns (3 to 5; 4 rows a page), icon background (plate, none) | A folder icon and panel (as built: the row of a folder on the current page or dock, else a sample folder of the first four apps in the current style; the panel's columns show when a folder opens) |
| Search | "Apps, shortcuts" | App shortcuts, hand-off rows, include hidden apps, Android settings, calculator, contacts (section 8) | none |
| Gestures | "Swipe up: drawer" | One row per gesture in section 5, each opening an action chooser sheet; the accessibility-service card when needed | none |
| Notification badges | "Dots" or "Off: needs access" | Off, dots, counts; access state card | Icon with badge |
| Backup and restore | "Last backup today 14:02" | Export, import; From another launcher: import a Nova Launcher, Lawnchair or Smart Launcher backup, and one row per installed launcher (copy, or disabled when it keeps its layout private); automatic backups: daily copy to a folder (Storage Access Framework; "Stop", "Change", "Copy now"; the newest 5 copies kept there), the list (keep 5); reset layout | none |
| System | "Home app: OneForm" | Home-app status and button, home-app watchdog, diagnostics (boot log, performance), haptics, reduce motion, version, licences | none |

Controls: steppers for counts (minus, value, plus; 48 targets); sliders with a value label for sizes (5% steps);
switches; segmented chips for up to four choices, a chooser sheet above that. Rows are at least 56 high, title in
`title`, summary in `body` and `on-surface-variant`, grouped under `label-small` headers. No cards inside cards; the
preview is the only card on a page and stays pinned at the top while the list scrolls. Changes apply immediately;
there is no Save button. Pressed states appear on touch-down, also inside the scrolling pages (RC: Compose waits the
tap timeout there; `immediatePress` in SettingsUi does not). On tablets and unfolded foldables, settings and
onboarding are at most 720 dp wide, centred.

Other "later" rows that became real in the RC: Dock background (none, pill: the surface colour at 24% behind the
dock row), drawer background opacity, label lines (one, up to two: a label that doesn't fit wraps instead of ending
in "…"; dock labels stay one line).

## 13. Mockup frames

| Frame | Shows | Sections |
|---|---|---|
| F01 | Home, light: widgets, badges, folder icon, dock, search pill | 2, 3 |
| F02 | Home, dark, themed icons | 2.4, 2.6 |
| F03 | Edit mode: page outline, grid and subgrid dots, widget resize frame, tray | 6, 7 |
| F04 | Drag in progress: lifted icon, landing outline, displaced neighbours, drop targets, edge glow | 4, 6 |
| F05 | Open folder | 4, 6 |
| F06 | Drawer: frequent row, grid, fast-scroll bubble; overflow menu inset | 8 |
| F07 | Search with results and keyboard | 8 |
| F08 | Long-press menu with shortcuts and action bar | 3 |
| F09 | Settings root | 12 |
| F10 | Settings > Home screen with live preview | 12 |
| F11 | Onboarding: set as home app | 9 |
| F12 | Onboarding: optional step with the OxygenOS notes | 9 |

The mockup's two palettes ("Coast" light, "Dusk" dark) are examples of wallpaper-derived colour, not fixed brand
colours; the fixed fallback is "Harbor" in section 2.4.
