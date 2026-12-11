# R1: library and plugin versions

Date: 2026-12-10. Depth: quick (one authoritative source: Google Maven `maven-metadata.xml`).

| Artifact | Latest stable | Chosen | Note |
|---|---|---|---|
| `androidx.recyclerview:recyclerview` | 1.4.0 | 1.4.0 | |
| `androidx.dynamicanimation:dynamicanimation` | 1.1.0 (1.2.0-alpha01 exists) | 1.1.0 | springs for page snap and drawer settle |
| `androidx.core:core` | 1.19.1 (1.20.0-rc01 exists) | 1.19.1 | Pulled in by recyclerview and Compose anyway; declared explicitly for `ContextCompat`-style helpers. Needs compileSdk 37.1+ |
| `androidx.profileinstaller:profileinstaller` | 1.4.1 | 1.4.1 (phase 12) | |
| `androidx.benchmark:benchmark-macro-junit4` | 1.5.0 (1.6.0-alpha03 exists) | 1.5.0 (phase 12) | |
| `androidx.baselineprofile` Gradle plugin | 1.5.0 | 1.5.0 (phase 12) | whether it works with AGP 9.5.1 is checked in phase 12 (R16) |
| `androidx.test.uiautomator:uiautomator` | 2.4.1 | 2.4.1 | the plan listed 2.3.0 (Cloudform); 2.4.1 is the current stable |
| `androidx.activity:activity-compose` | 1.13.0 | 1.13.0 | sibling value |
| `androidx.compose:compose-bom` | 2026.12.00 | 2026.11.01 | kept on the version Trueform builds with on this PC; upgrade deliberately |

Sources: `https://dl.google.com/android/maven2/<group path>/<artifact>/maven-metadata.xml` for each artifact.
