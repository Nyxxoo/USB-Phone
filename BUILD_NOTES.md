Build notes for 0.3.0:
- AGP 8.7.3, Kotlin 2.0.21, compileSdk 35, minSdk 29, targetSdk 35, jvmTarget 17: unchanged.
- AIDL is enabled (`buildFeatures { aidl = true }`) and `app/src/main/aidl/com/volty/drive/IShellService.aidl` is the only AIDL source.
- Dependencies: core-ktx, documentfile, kotlinx-coroutines-android (declared, not used yet), shizuku api + provider.
- No Compose, no XML layouts, no Hilt, no Room, no MANAGE_EXTERNAL_STORAGE.
- `.github/workflows/build-apk.yml` and `.gitignore` are untouched.
- The recording path is a first pass written against the documented APIs; it has not been run on a phone yet, so it must not be described as validated until it records and plays back on a device.
