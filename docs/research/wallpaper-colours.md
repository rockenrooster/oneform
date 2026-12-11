# R11: wallpaper colours, wallpaper offsets, blur

Date: 2026-12-11. Depth: quick: reference pages, the AOSP window-blurs page, emulator checks.

- `WallpaperColors.HINT_SUPPORTS_DARK_TEXT` (API 27, set reliably from API 31) is the documented signal for dark
  launcher text; `WallpaperManager.addOnColorsChangedListener(listener, handler)` reports changes (main thread when no
  handler). OneForm's `WallpaperHints` (phase 07) already did this.
  https://developer.android.com/reference/android/app/WallpaperManager.OnColorsChangedListener
  https://developer.android.google.cn/reference/android/app/WallpaperColors
- Emulator (acceptance 7): a white wallpaper switched labels to dark text and re-tinted themed icons in the same
  process (no restart); the dynamic palette changes through the colour listener and the model's themed-icon style.
- Wallpaper offsets: `setWallpaperOffsetSteps(1/(pages-1), 1)` and `setWallpaperOffsets(token, x, 0.5)` behind the
  "Wallpaper scrolling" setting (phase 07).
- Blur (https://source.android.com/docs/core/display/window-blurs): `Window.setBackgroundBlurRadius` blurs behind a
  window **only when the window is translucent**, and the system may turn blur off at any time (battery saver),
  so two background versions are needed. `FLAG_BLUR_BEHIND` + `blurBehindRadius` changes need a window relayout.
  Emulator: `ro.surface_flinger.supports_background_blur=1` and `isCrossWindowBlurEnabled()` true, but
  `setBackgroundBlurRadius` on the home window produced no blur (SurfaceFlinger showed no blur on its layer) because
  the home window is not translucent.

Decision: no blur in v1. A translucent HOME window changes how the system treats the activity (transitions,
visibility), and an animated blur-behind costs a relayout per frame; PLAN 10 T5 says to hide the row in that case,
so the option and its code were removed (DESIGN 2.5 and 12 updated).
