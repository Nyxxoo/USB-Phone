# VOLTY-Drive 0.2.0

Kotlin Android app prototype with four programmatic View screens, SAF folder selection, Shizuku status/permission checks, and foreground playback-capture recording to AAC in M4A.

## Important limits
- **No USB Mass Storage emulation.** Shizuku is not root. Android's USB gadget configuration is privileged and controlled by system components; SELinux normally blocks shell access. Use MTP (choose File Transfer in the USB notification) or a real OTG flash drive.
- Playback capture is subject to Android policy. Only apps that allow playback capture can be captured; calls, DRM-protected content, and apps that opt out can be silent.
- Android's built-in `MediaCodec` provides AAC, not MP3. Files are `.m4a`.
- The Shizuku screen currently checks binder/permission and reports UID. It does not run shell commands or bind a UserService.
- USB folder access uses the Storage Access Framework. The selected tree URI permission is persisted.

## Build
The repository's workflow generates Gradle wrapper 8.9 and builds `assembleDebug`. No Gradle wrapper is committed.
For local builds, run `gradle wrapper --gradle-version 8.9` first, then `./gradlew assembleDebug`.
