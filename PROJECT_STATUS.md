# Project Status — FreeHand Droid

- Repository: abdulraheemnohri/FreeHand-droid
- Working branch: feature/android-linux-runtime
- Product target: Android controller + Debian ARM64 userspace + rootless PRoot + unmodified upstream FreeHand.
- Android package: com.nexora.freehand
- Minimum Android version: 8.0 (API 26)
- Build toolchain: JDK 17, Android Gradle Plugin 8.7.3, Kotlin 2.0.21, Gradle 8.9.

## Verified repository facts

- The repository is a fork of microsoft/FreeHand.
- The fork's main branch was identical to upstream main at project start.
- Root-level AGENTS.md says not to push unless asked; the user authorized work on this feature branch.
- FreeHand source under src/freehand/ must remain unchanged for this Android work.
- Upstream README documents Linux/macOS support, Python 3.10+, the freehand CLI and freehand web.
- Upstream README explicitly states FreeHand has no sandbox or approval prompt.

## Completed

- Created feature branch feature/android-linux-runtime.
- Added isolated Android Gradle/Compose project foundation.
- Added initial navigation shell and a runtime detector that does not simulate Linux.
- Added Android CI workflow with JDK 17, Android SDK 35, and Gradle 8.9.
- Added HTTPS redirect allowlisting, bounded downloads, SHA-256 verification and atomic artifact publication.
- Added ZIP path traversal and decompression-size protections.
- Added a PRoot argv builder that requires a real PRoot executable and Debian rootfs.
- Added unit tests for archive safety and PRoot command construction.
- Added runtime installation provenance documentation.
- No files under src/freehand/ were changed.

## In progress / not yet implemented

- PRoot Android ARM64 build artifact and companion loader.
- Debian ARM64 rootfs build and immutable artifact publication.
- Linux process supervisor, PTY terminal, stdin/stdout/stderr streaming and cancellation.
- Upstream FreeHand installation and process launch inside Debian.
- Original FreeHand web UI bridge.
- Secure provider credential handoff and scoped shared storage.
- Physical-device validation.

## CI

- Run 49726904495 failed during Android SDK setup because setup-android v3 attempted to install the retired SDK tools package.
- Replaced it with setup-android v4 and explicit Android 35 packages in commit cd01f26.
- Run 49727172222 is the validation run for that fix; its result must be checked before claiming a successful APK build.
- No APK has been verified yet.

## Next action

Build a pinned Termux PRoot ARM64 artifact with the Android NDK, then qualify the Debian rootfs artifact and connect both to the installer. Do not claim Linux is functional until a physical ARM64 Android device passes the runtime smoke tests.
