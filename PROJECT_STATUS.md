# Project Status — FreeHand Droid

- Repository: abdulraheemnohri/FreeHand-droid
- Working branch: feature/android-linux-runtime
- Product target: Android controller + Debian ARM64 userspace + rootless PRoot + unmodified upstream FreeHand.
- Android package: com.nexora.freehand
- Minimum Android version: 8.0 (API 26)
- Build toolchain: JDK 17, Android Gradle Plugin 8.7.3, Kotlin 2.0.21, Gradle 8.9.

## Verified repository facts

- The repository is a fork of microsoft/FreeHand.
- The fork's main branch remains untouched by this Android feature branch.
- Root-level AGENTS.md says not to push unless asked; the user authorized work on this feature branch.
- FreeHand source under src/freehand/ must remain unchanged for this Android work.
- Upstream CLI implements `freehand web --background`: it prints one JSON line containing the authenticated URL, version, reused and stale flags.
- Upstream daemon stores private state in `~/.freehand/web.json` (0600), listens on 127.0.0.1, authenticates with a bearer token, and supports `GET /api/ping`.
- The upstream desktop app starts that same command and displays the returned URL; Android follows the same protocol.
- Upstream README documents Linux/macOS support, Python 3.10+, the freehand CLI and freehand web.
- FreeHand does not provide a built-in command sandbox or approval prompt.

## Completed

- Created feature branch feature/android-linux-runtime.
- Added isolated Android Gradle/Compose project foundation.
- Added initial navigation shell and a runtime detector that does not simulate Linux.
- Added Android CI workflow with JDK 17, Android SDK 35, and Gradle 8.9.
- Repaired Android SDK setup action to setup-android v4 and explicit Android 35 packages.
- Added HTTPS redirect allowlisting, bounded downloads, SHA-256 verification and atomic artifact publication.
- Added ZIP path traversal and decompression-size protections.
- Added PRoot argv builder and unit tests.
- Added pinned PRoot ARM64 build workflow and provenance documentation.
- Implemented upstream FreeHand server address validation and launcher protocol.
- Implemented a restricted Android WebView that displays the original upstream page.
- Connected the FreeHand navigation screen to the launcher and WebView.
- Added loopback-only cleartext network policy and server-address tests.
- Added Android integration documentation.
- No files under src/freehand/ were changed.

## In progress / not yet verified

- The WebView bridge is implemented but cannot run end-to-end until Debian, PRoot and the original FreeHand CLI are installed.
- PRoot build workflow run 49728193783 failed while linking PRoot: undefined symbols `_binary_loader_exe_start` and `_binary_loader_exe_end`. No native PRoot artifact was produced.
- Debian ARM64 rootfs build and immutable artifact publication.
- Linux process lifecycle qualification: upstream `--background` launches a detached daemon; verify it survives PRoot launcher exit on physical ARM64 Android. If not, use upstream `freehand web --json` foreground mode under a managed long-lived PRoot process.
- PTY terminal, stdin/stdout/stderr streaming and cancellation.
- Upstream FreeHand installation inside Debian.
- Physical-device validation.

## CI history

- Run 49728193783 (Build Android PRoot ARM64) failed in the PRoot link step. The exact linker errors were undefined `_binary_loader_exe_start` and `_binary_loader_exe_end`; packaging and APK steps were skipped.
- Run 49726904495 failed during Android SDK setup because setup-android v3 attempted to install the retired SDK tools package.
- Commit cd01f26 updated setup-android to v4 and installed Android 35 packages.
- No APK or PRoot runtime artifact has been verified or distributed.

## Next action

Fix and rerun the pinned PRoot ARM64 build, then build and publish a verified Debian ARM64 rootfs. Connect both artifacts to the Android installer and validate the detached-server lifecycle on physical ARM64 Android hardware. Do not claim Linux is functional until device smoke tests pass.
