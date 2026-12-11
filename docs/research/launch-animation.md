# R15: launch animation options for a non-system launcher

Date: 2026-12-11. Depth: standard: the `ActivityOptions` reference plus screen recordings on the API 35 emulator
(the decisive evidence; web results had nothing about current third-party launcher behaviour).
https://developer.android.com/reference/android/app/ActivityOptions

- Options a launcher without the platform signature can pass: `makeClipRevealAnimation(view, x, y, w, h)`,
  `makeScaleUpAnimation(view, x, y, w, h)`, `makeThumbnailScaleUpAnimation(view, bitmap, x, y)`, and (API 33)
  `setSplashScreenStyle`. Remote animations (Launcher3 QuickStep's icon-to-window morph) need system permissions.
- Emulator, a cold launch of Camera from the dock, 20 fps recordings:
  - clip reveal: the window opened with Android's default, horizontally centred and low on the screen, not from
    the icon (Camera sits at the right of the dock);
  - scale up: the window starts as a small rectangle on the Camera icon and grows to full screen (frames 25 to 27).
  The splash shows the app icon in both cases (the system picks the icon style for launches from the home app).
- Return to home: the system's close animation; with gesture navigation the swipe-home animation belongs to the
  system's recents provider (the device's stock launcher), so it cannot target OneForm's icon (DESIGN 4 "Return to
  home: none of ours" stands; on OxygenOS this is the OnePlus launcher, docs/research/oneplus.md).

Decision: `makeScaleUpAnimation` from the icon's bounds for apps and shortcuts (DESIGN 4 updated). Owner check on the
12R: OxygenOS may use its own transition either way.
