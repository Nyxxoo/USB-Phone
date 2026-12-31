# VOLTY-Drive 0.3.0

Kotlin Android app that records the audio other apps play, straight into a folder on a USB flash drive.

## What it does
- **Home**: Shizuku status (running / permission / shell service), removable USB volumes, and the folder recordings go to.
- **Drive**: pick the USB drive's folder with the system picker (SAF, persistent permission), browse it folder by folder, and press "use this folder for recording".
- **Record**: asks for microphone and notification permission, takes MediaProjection consent, records AAC in an `.m4a`, shows an elapsed timer and a live level meter, and plays back previous recordings.
- **Diagnostics**: runs `id`, `getprop ro.build.version.release`, `dumpsys usb` and `ls -l /config/usb_gadget` through the Shizuku shell service and prints the real output.

## Shizuku
The app uses a Shizuku **user service** (`IShellService.aidl` + `ShellService`), not `Shizuku.newProcess`. Shizuku starts that service in its own process with the shell uid (2000), and the app calls `exec()` on it with a 10 s timeout. Binder-received, binder-dead and permission-result listeners keep the UI honest; if Shizuku is missing or the permission is denied, everything else in the app still works.

## What is not possible, and is not pretended
- **USB Mass Storage emulation.** Android dropped UMS; the USB gadget is configured in `/config/usb_gadget`, which belongs to root and the system USB stack. Shizuku is shell, not root, so `ls -l /config/usb_gadget` returns Permission denied. Use MTP (File Transfer in the USB notification) or a real OTG flash drive. The Diagnostics screen shows the actual command output rather than claiming anything.
- **Playback capture is conditional.** Only apps that allow Audio Playback Capture can be recorded (usage MEDIA/GAME/UNKNOWN and `allowAudioPlaybackCapture` not false). Calls, DRM audio and apps that opt out come out silent.
- **No MP3.** Android's MediaCodec has no MP3 encoder; files are AAC in `.m4a`.

## Recording output
Recordings go to the folder selected on the Drive screen. If none is selected, or the folder is not writable, they fall back to the app's private folder (`Android/data/com.volty.drive/files/recordings`).

## Build
The workflow in `.github/workflows/build-apk.yml` generates Gradle wrapper 8.9 and builds `assembleDebug`. No wrapper is committed. Locally: `gradle wrapper --gradle-version 8.9`, then `./gradlew assembleDebug`.

Untested on a physical device: the recording path needs a real phone with Shizuku running and an OTG drive to be verified end to end.
