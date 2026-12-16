# FreeHand Droid (Android)

Android companion application for running the **unmodified upstream Microsoft FreeHand project**
inside a real Debian ARM64 Linux userspace.

## Source-preservation rule

The Android application lives in this directory. It must not patch, rewrite, vendor-edit, or
otherwise modify the Python agent implementation under `../src/freehand`. FreeHand is installed
inside the Debian root filesystem from its upstream installer and runs as a Linux process managed
by Android. The Android app displays the original `freehand web` UI in a restricted WebView; it
does not recreate the web frontend.

## Target architecture

- Android 8.0+ (API 26+), Kotlin, Jetpack Compose, Material 3.
- Debian Bookworm ARM64 userspace, rootless PRoot execution.
- No desktop environment in the initial mobile profile.
- Original FreeHand CLI and its original `freehand web` interface.
- Runtime binaries and root filesystem are independently versioned and SHA-256 verified.
- No API keys or credentials in source, logs, Git, or runtime manifests.

## Current implementation status

Implemented in the feature branch:

- Native Android app shell and controller screens.
- PRoot ARM64 executable and companion loader build/package workflow.
- Original FreeHand background server protocol, authenticated loopback health check and stop.
- Restricted WebView displaying the original upstream FreeHand web page.
- Verified artifact download primitives and ZIP extraction protections.
- Pinned Debian Bookworm ARM64 rootfs build workflow.
- Initial tar.gz rootfs extractor with checksum verification, staging directory, path/link checks,
  special-file rejection, size/entry limits, Debian root validation and atomic activation.
- Unit tests for rootfs extraction security.
- Debian rootfs installation coordinator with storage preflight, verified-download progress, install-state callbacks and failure/cancellation cleanup.
- Compose installer screen with install/cancel/status controls and persisted last-visible status.
- Cooperative cancellation checks and throttled progress reporting during archive extraction.

CI has produced a Debian Bookworm 12.15 ARM64 rootfs artifact. The Compose installer screen is connected, but installation is intentionally disabled until a permanent checksum-pinned rootfs source is configured. Last-visible status is persisted, but durable transaction recovery after process death is not complete. The extractor now reports throttled progress and checks cancellation during extraction. Latest UI/extractor changes are awaiting CI validation. The actual Debian archive and complete Debian + PRoot + FreeHand flow have not yet been validated on a physical Android device.

## Build on Windows 10

1. Install Android Studio and JDK 17.
2. Open this `android/` folder as a project.
3. Install Android SDK Platform 35 and Android SDK Build-Tools.
4. Run the Gradle `assembleDebug` task.
5. For the PRoot-enabled APK, use the GitHub Actions artifact from the PRoot ARM64 workflow.

## Runtime build artifacts

- Debian rootfs workflow: `Build Debian ARM64 rootfs`.
- Rootfs artifact: `debian-bookworm-arm64-rootfs`.
- Distribution: Debian Bookworm 12.15, ARM64.
- Archive SHA-256: `976c00f959d302356815cc509ea8253e6d6fb397be982834fd927ba3453d3d59`.
- Rootfs source image digest:
  `debian@sha256:2c7d65beae867ab7d97e2dac88cd42dc17224fe1bc8e763c350bc2ce34962a1f`.

## Security

PRoot is not a kernel isolation boundary. FreeHand commands run with the permissions available
to the process; FreeHand does not provide a built-in command sandbox or approval prompt. Do not
use this setup as a security boundary for untrusted code. Rootfs extraction must always verify
the archive hash before extraction and publish only a completely validated staging directory.
