# Project Status — FreeHand Droid

- Repository: abdulraheemnohri/FreeHand-droid
- Working branch: feature/android-linux-runtime
- Product target: Android controller + Debian ARM64 userspace + rootless PRoot + unmodified upstream FreeHand.
- Android package: com.nexora.freehand
- Minimum Android version: 8.0 (API 26)
- Build toolchain: JDK 17, Android Gradle Plugin 8.7.3, Kotlin 2.0.21, Gradle 8.9.

## Verified repository and upstream facts

- The repository is a fork of microsoft/FreeHand.
- The fork's main branch remains untouched by this Android feature branch.
- Root-level AGENTS.md says not to push unless asked; the user authorized work on this feature branch.
- FreeHand source under src/freehand/ remains unchanged.
- Upstream `freehand web --background` prints one JSON line containing the authenticated URL, version, reused and stale flags.
- The upstream daemon stores private state in `~/.freehand/web.json` (0600), listens on 127.0.0.1, authenticates with a bearer token, and supports authenticated `GET /api/ping` and `POST /api/shutdown`.
- The upstream desktop app starts the same command and displays the returned URL; Android follows that protocol and loads the original web page.
- Upstream install.sh uses uv to install FreeHand and its managed Python 3.12 environment. The Android PRoot environment PATH includes `/root/.local/bin` and `/root/.cargo/bin` so the uv-installed CLI can be found.
- FreeHand does not provide a built-in command sandbox or approval prompt.

## Completed implementation

- Created feature branch feature/android-linux-runtime.
- Added isolated Android Gradle/Compose project foundation and navigation shell.
- Added a runtime detector that does not simulate Linux.
- Added Android CI workflow with JDK 17, Android SDK 35, and Gradle 8.9.
- Repaired Android SDK setup action to setup-android v4 and explicit Android 35 packages.
- Added HTTPS redirect allowlisting, bounded downloads, SHA-256 verification and atomic artifact publication.
- Added ZIP path traversal and decompression-size protections.
- Added PRoot argv builder, loader environment, and unit tests.
- Added pinned PRoot ARM64 NDK build workflow and provenance documentation.
- Fixed PRoot unbundled-loader compile definition.
- Added pinned talloc LGPL license text to the Android project and runtime package.
- Fixed PRoot ELF verification to avoid pipefail/SIGPIPE.
- Implemented upstream FreeHand server address validation.
- Implemented the upstream `freehand web --background` launcher protocol.
- Retain and check the PRoot host process because it traces the detached Linux daemon.
- Authenticate `/api/ping` before opening the UI.
- Stop through the upstream authenticated shutdown endpoint; check the upstream busy flag first and respect HTTP 409.
- Added a restricted Android WebView that displays the original upstream web application.
- Connected the FreeHand navigation screen to the launcher and WebView; session state survives tab navigation.
- Added loopback-only cleartext network policy and server-address tests.
- Added Android integration documentation.
- No files under `src/freehand/` were changed.

## CI verification

- Android workflow run 49730083521 completed successfully on commit 2b1e7eefe4d65db113e609d4e42258d7c19f9e3f. Debug APK assembly, all unit tests, and artifact upload passed. Artifact: `freehand-droid-debug` (15,907,392 bytes; artifact ID 16967018893).
- PRoot workflow run 49730193349 completed native ARM64 compilation, packaging, ELF architecture checks, and staging the PRoot executable/loader into Android jniLibs successfully. Its combined APK build step was still running at the last status check; do not treat the PRoot-enabled APK as verified until the workflow and unit-test steps complete.
- Latest branch commit at the time of this update: `a6f356c383a1f77f0dc02c06aeb150975f3bcf69`. New Android and PRoot workflow runs were in progress for this commit.
- Earlier failures were resolved incrementally:
  - Initial PRoot linker failure: undefined embedded-loader symbols; corrected the compile definition.
  - Packaging failure: talloc license path was not present in the standalone source archive; now packages the license from a pinned Samba source commit.
  - ELF verification failure: `llvm-readelf | grep -q` caused a pipefail/SIGPIPE exit; validation now writes headers to files before grepping.
  - Android test failure: replaced an unrealistically short token fixture with an upstream-shaped token.
  - Android compile failure: removed invalid explicit imports for Compose scope `weight` members.

## Not yet implemented or qualified

- Debian ARM64 rootfs build, secure tar extraction, installation UI, and immutable rootfs artifact publication.
- Original FreeHand CLI installation inside Debian.
- Foreground service/process lifecycle management across Android process death.
- Physical-device validation that PRoot tracing, loopback networking, daemon idle shutdown, and authenticated stop all work on ARM64 Android.
- Interactive PTY terminal, stdin/stdout/stderr streaming, resize, and cancellation.
- File manager and shared-folder permission UI.
- Physical Pixel/ARM64 device smoke tests.

## Next action

Finish and inspect the PRoot-enabled APK workflow and unit tests. Then implement the pinned Debian ARM64 rootfs build and secure installer, install the unmodified upstream FreeHand CLI inside Debian, and qualify the full flow on physical ARM64 Android hardware. Do not claim the Linux environment is functional until device smoke tests pass.
