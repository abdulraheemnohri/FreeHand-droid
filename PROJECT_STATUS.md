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
- Repaired the Android SDK setup action: setup-android v4 installs Android 35 packages instead of the retired tools package.
- Added HTTPS redirect allowlisting, bounded downloads, SHA-256 verification and atomic artifact publication.
- Added ZIP path traversal and decompression-size protections.
- Added a PRoot argv builder that requires a real PRoot executable and Debian rootfs.
- Added unit tests for archive safety and PRoot command construction.
- Added a reproducible PRoot ARM64 build workflow using pinned Termux PRoot source, pinned talloc source checksum, and Android NDK.
- Added runtime and PRoot build provenance documentation.
- No files under src/freehand/ were changed.

## In progress / not yet verified

- Android CI build/test run 49727172222 is still running; do not claim APK success until its conclusion and artifact are checked.
- PRoot build workflow exists but has not yet been dispatched or qualified.
- Debian ARM64 rootfs build and immutable artifact publication.
- Linux process supervisor, PTY terminal, stdin/stdout/stderr streaming and cancellation.
- Upstream FreeHand installation and process launch inside Debian.
- Original FreeHand web UI bridge.
- Secure provider credential handoff and scoped shared storage.
- Physical-device validation.

## CI history

- Run 49726904495 failed during Android SDK setup because setup-android v3 attempted to install the retired SDK tools package.
- Commit cd01f26 updated setup-android to v4 and installed Android 35 packages.
- Run 49727172222 is the validation run for the repaired Android workflow.
- Run 49726879270 completed successfully for the earlier Android foundation commit ce57b1b.
- No APK has been verified or distributed yet.

## Next action

Run and qualify the pinned PRoot ARM64 build workflow. Then build an official Debian ARM64 rootfs artifact, connect both verified artifacts to the Android installer, and test on physical ARM64 Android hardware. Do not claim Linux is functional until the device passes runtime smoke tests.
