# R8: icon-pack format

Date: 2026-12-11. Depth: standard (web search; no browser or helper agent in this session, so Lawnchair's and
Kvaesitso's source files were not read directly).

Confirmed by the Lawnchair developer docs (https://docs.lawnchair.app/developers/concepts/icon-packs):
- `appfilter.xml` maps `ComponentInfo{package/class}` to a drawable with `<item component=... drawable=...>`.
- Calendar: `<calendar component=... prefix="calendar_">`; the pack ships 31 drawables `calendar_1` .. `calendar_31`
  (no zero padding, all 31 present).
- Dynamic clock: an `<item>` plus `<dynamic-clock drawable=... hourLayerIndex minuteLayerIndex defaultHour
  defaultMinute>`; the hands are `RotateDrawable` layers driven by level. OneForm draws the clock's static drawable
  (rotating layers every minute would mean a home-screen redraw per minute; not worth it).
- Fallback treatment for unmapped apps: `<iconback img1..>`, `<iconmask img1..>`, `<iconupon img1..>`,
  `<scale factor>`; several images allowed (OneForm picks one per app, stable by component hash). Mask: opaque parts
  cut the icon away (drawn with DST_OUT), as ADW and Nova do.
- Packs also ship `res/xml/drawable.xml` (`<item drawable=...>`) listing their icons; used for "Choose icon".

Not confirmed from a primary source (taken from what Lawnchair and Kvaesitso query, from memory): the discovery
actions `org.adw.launcher.THEMES`, `org.adw.launcher.icons.ACTION_PICK_ICON`, `com.novalauncher.THEME`,
`com.teslacoilsw.launcher.THEME`, `com.anddoes.launcher.THEME`, `com.gau.go.launcherex.theme`,
`com.fede.launcher.THEME_ICONPACK`, `com.dlto.atom.launcher.THEME`, `net.oneplus.launcher.icons.ACTION_PICK_ICON`.
OneForm queries all of them; a pack answering any is found. A real pack from the owner would confirm in one pass.

Where the file lives: `res/xml/appfilter.xml` (most packs), else `assets/appfilter.xml`. Lookup: exact component,
then any entry of the same package (helps packs that map an older activity name).

Test pack: the debug build answers `org.adw.launcher.THEMES` and `com.novalauncher.THEME` through an activity alias
and ships `res/xml/appfilter.xml` (three mappings, back/mask/upon/scale, a calendar with 31 generated drawables).
