# Phase 06: Drawer and search

Goal: the final drawer (field, frequent row, grid, fast scroller) and instant search with ranking, shortcuts and
hand-off rows.

Design: DESIGN 8 (all), 2.3 (drawer metrics), 4 (drawer, bubble; search has no animation), 5 (gestures); mockup
F06, F07.

## Tasks

### T1. Search core (`core/search/`, JVM only)
- `TextNormalizer`: lower case, strip diacritics (NFD), split word starts (spaces, punctuation, camel case), initials.
- `Matcher`: classes exact, prefix, word prefix, initials, substring, subsequence; returns class, score and the
  matched character positions (for the emphasis in the UI).
- `Ranker`: class weight + usage boost (launch count with recency decay from `usage`) ; ties by label.
- No allocation in the scoring loop; reuse result arrays.

### T2. Drawer (`drawer/DrawerView`, `AppsAdapter`, `FastScroller`)
- Sheet with scrim per DESIGN 2.5; search field with overflow button; optional Frequent row (top five by usage);
  `RecyclerView` grid, 5 columns (setting), stable ids, `setHasFixedSize`, shared `RecycledViewPool`, prefetch of two
  rows; icons through `IconCache` with colour placeholders (PLAN 6.4).
- `FastScroller`: rail with the letters present, 48 touch width, bubble, tick per letter, slider semantics.
- Sort modes: A to Z, most used, recently installed (`firstInstallTime`). Overflow menu: Hidden apps (disabled until
  phase 09), Sort, Drawer settings (phase 07).
- Long-press: popup (phase 04) and drag to home (phase 03).
- `usage` updated on every launch from anywhere.

### T3. Search (`drawer/SearchBar`, `SearchController`)
- Each text change runs `Ranker` synchronously and swaps the adapter's data in the same frame (no item animator).
- Sections: Apps (grid, max two rows, best match on the tonal tile with the Enter hint), Shortcuts (rows, max four,
  indexed lazily on first search through `ShortcutRepository`), hand-off rows (`Intent.ACTION_WEB_SEARCH`;
  `market://search?q=`; each shown only if something resolves it).
- Keyboard: `imeOptions` Go launches the best match; scrolling hides the keyboard; Back order per DESIGN 8;
  "Open keyboard with the drawer" setting; hardware-keyboard typing on home opens search with the typed text.
- Dock search pill (optional, default on) opens the drawer in search mode.
- No-match state per DESIGN 8.

## Acceptance
1. Typing "ma" shows results in the same frame; Enter launches the first; matched letters are emphasised.
2. "gm" finds an app whose words start with G and M; "cmra" finds Camera below better matches; accents are ignored
   ("cafe" finds "Café").
3. An app launched five times ranks above an equal match that was never launched.
4. Back: keyboard, then text, then drawer. Clearing the text returns to the grid with the keyboard still up.
5. Fast scroller: dragging the rail jumps by letter with the bubble and a tick per letter; TalkBack reads it as a slider.
6. Drawer fling: at least 95% of bound cells show their icon rather than the placeholder (debug counter).
7. Open and close by drag follows the finger; no frame over 32 ms on open, close or fling (staging).
8. Sort modes reorder at once; the Frequent row can be switched off.

## How to test
- JVM: `TextNormalizerTest`, `MatcherTest` (table of query, label, expected class and positions), `RankerTest`,
  `SearchBenchTest` (500 synthetic apps, 1000 queries: mean under 1 ms; fails the build above 3 ms).
- Emulator, debug: `adb shell input text`, `dump` reports the result list and the best match; instrumented
  `SearchFlowTest` (type, Enter, verify the foreground package).
- Staging: `scripts\perf.ps1 -Frames drawer`, `-Frames drawer_fling`, `-Mem` after ten open/close cycles (no growth
  beyond 2 MB), trace section `of.search` under one frame.
