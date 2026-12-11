# R4: OnePlus / OxygenOS evidence

Date: 2026-12-11. Assigned depth: thorough. **Reached: partial.** This session had web search only (no real browser,
no helper agents), so the forum pages that refuse automated fetches (XDA, OnePlus community, Reddit) were not read.

New evidence:
- An AOSP framework commit (mirrored by /e/OS, `android_frameworks_base` d7aa077f) states that if the home app on the
  primary display is encryption aware, it is launched during direct boot **instead of FallbackHome**. This is the
  mechanism mitigation M1 relies on (PLAN 5.3), and matches the emulator result (phase 01: OneForm resumed under the
  lock screen; the control build showed FallbackHome).
  https://gitlab.e.foundation/e/os/android_frameworks_base/-/commit/d7aa077f2f224bc7a8b5999ce1b17c361653cb80
- Smart Launcher's OnePlus page: the default can be lost after a system update; the fix it gives is Settings ->
  Default apps -> Home app, pick the OnePlus launcher, then the third-party launcher again.
  https://docs.smartlauncher.net/device-specific-issues/one-plus
- Secondary reports repeat that some OxygenOS 16 owners see the system launcher back after a restart and that
  upgrades reset the home app (PhoneArena on the OnePlus 13; axolauncher guide).
  https://www.phonearena.com/news/oneplus13-oxygenos16-upgrade-third-party-launcher-issues_id176140

Not found: whether OxygenOS's System Launcher declares `directBootAware`; whether OxygenOS 17 fixes the swipe-home
pause (the 9to5google ColorOS 17 report stands alone).

Effect on the plan: PLAN 5 confidence levels unchanged (C1, C2 certain; L1 likely; S1, S2 speculation). The owner's
12R steps (PLAN 5.5) remain the way to confirm L1. Onboarding copy (DESIGN 9) unchanged, plus one line for the
update case: after a system update, check Settings > Apps > Default apps > Home app.
