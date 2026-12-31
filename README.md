# VOLTY-Drive 0.1.0

Android starter project for the VOLTY-Drive experiment.

## Current state
- Basic Android app shell and dark VOLTY interface.
- Shizuku API/provider dependency and binder connectivity check.
- Microphone permission request placeholder.
- No APK is included: this is source code, not a compiled installer.

## Important engineering limits
1. Shizuku runs with ADB-level permissions; it is not root and cannot guarantee USB gadget configuration access.
2. Capturing audio played by other apps requires Android Audio Playback Capture via MediaProjection consent, and the source app must allow capture. RECORD_AUDIO alone does not capture all app audio.
3. USB Mass Storage emulation requires kernel/configfs USB gadget support and careful block-device backing. A normal app cannot simply expose an arbitrary folder as a USB flash drive.
4. A 10 ms audio buffer is a processing chunk, not a separate MP3 file. MP3 encoding should aggregate frames into a continuous stream/file.
5. Do not write to a USB backing image while the speaker/host is reading it unless the design provides safe synchronization; otherwise filesystem corruption is possible.

## Build

### GitHub Actions (no local setup)
Every push to `main` runs `.github/workflows/build-apk.yml`: JDK 17, Android SDK 35, Gradle 8.9.
The workflow generates the Gradle wrapper, runs `./gradlew assembleDebug` and uploads the APK as the
`app-debug-apk` artifact (Actions run page > Artifacts). An unsigned release APK is also attempted as
`app-release-unsigned-apk`.

### Android Studio
Open this folder in Android Studio (recent version), allow Gradle sync, then choose
**Build > Build Bundle(s) / APK(s) > Build APK(s)**.

### Command line
The repository does not commit the Gradle wrapper binary. Generate it once, then build:

```
gradle wrapper --gradle-version 8.9
./gradlew assembleDebug
```

The project uses Android Gradle Plugin 8.7.3, Kotlin 2.0.21, compile SDK 35, min SDK 29, and Shizuku 13.1.5.

This is an initial scaffold, not a verified working USB/audio implementation. Test first on a spare device and do not use it to modify system USB settings yet.
