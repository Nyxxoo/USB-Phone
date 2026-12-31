Build notes:
- Preserved AGP 8.7.3, Kotlin 2.0.21, compileSdk 35, minSdk 29, targetSdk 35.
- Preserved the existing workflow; no Android SDK setup step was changed.
- No XML layouts, Compose, AppCompat, Material, Hilt, Room, or external repositories.
- The recording implementation is a first-pass on-device implementation and requires real-device verification. It must not be described as validated until built and tested on Android.
