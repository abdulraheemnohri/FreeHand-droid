# Project Status — FreeHand Droid

- Repository: abdulraheemnohri/FreeHand-droid
- Working branch: feature/android-linux-runtime
- Product target: Android controller + Debian ARM64 userspace + rootless PRoot + unmodified upstream FreeHand.
- Android package: com.nexora.freehand
- Minimum Android version: 8.0 (API 26)
- Build toolchain: JDK 17, Android Gradle Plugin 8.7.3, Kotlin 2.0.21, Gradle 8.9.

## Verified repository and upstream facts

- This repository is a fork of microsoft/FreeHand; main has not been changed by this Android feature work.
- FreeHand source under `src/freehand/` remains unchanged.
- Upstream `freehand web --background` prints a JSON line containing the authenticated URL and session metadata.
- The upstream daemon stores private state in `~/.freehand/web.json`, listens on loopback, authenticates with a bearer token, and supports authenticated `GET /api/ping` and `POST /api/shutdown`.
- Android launches that original command and displays the original web UI in WebView.
- Upstream installation uses uv and a managed Python runtime. The PRoot environment PATH includes `/root/.local/bin` and `/root/.cargo/bin`.
- FreeHand does not provide a built-in command sandbox or approval prompt.

## Completed implementation

- Android Compose application shell and navigation.
- Runtime detection with honest unavailable states.
- HTTPS artifact downloader with redirect host allowlisting, size bounds, SHA-256 verification and atomic publication.
- ZIP extraction protections.
- PRoot argv builder, loader environment and unit tests.
- Pinned Termux PRoot ARM64 NDK build workflow.
- PRoot native executable and companion loader packaged into Android jniLibs.
- Original FreeHand server launcher protocol and loopback URL validation.
- Authenticated `/api/ping` before WebView navigation.
- Authenticated `/api/shutdown` stop flow with upstream busy-state check.
- Restricted WebView loading the original FreeHand frontend.
- Debian Bookworm ARM64 rootfs source pinned to an official image digest.
- CI workflow exports the official image filesystem, checks Debian metadata, Bash, APT and dpkg, gzip-compresses it, records provenance and SHA-256, and uploads the artifact.
- `SafeTarGzExtractor` added with archive checksum verification, entry/expanded-size limits, traversal checks, link validation, special-file rejection, staged extraction, Debian root validation and atomic activation.
- Rootfs extractor security tests added; the latest CI run is rechecking TAR type handling after an explicit type-flag fix.
- `DebianRootfsInstallCoordinator` added: storage preflight, verified download progress, checksum-gated staged extraction, install-state callbacks and cleanup on failure/cancellation.
- `SafeTarGzExtractor` now supports cooperative cancellation during archive hashing, entry extraction, link creation and mode restoration, plus throttled progress callbacks.
- Added a cancellation cleanup test to verify staging is removed and no partial rootfs is published.
- Debian installer Compose screen is connected to Settings, exposes install/cancel/status, and persists the last visible state in app preferences.
- The UI intentionally disables installation until a permanent checksum-pinned artifact descriptor is configured; no temporary Actions URL is embedded.
- No files under `src/freehand/` were changed.

## Verified CI artifacts

### Debian rootfs

- Workflow run: 49731486083 — successful.
- Commit: `3d8b2d519ca66fc7246e4ec1a4c0cdada26aa5ef`.
- Artifact: `debian-bookworm-arm64-rootfs`.
- Artifact ID: 16968540957.
- Artifact ZIP size: 27,917,794 bytes.
- Artifact ZIP digest: `sha256:f175b63f429f4ba78dea3560c504f6b9c64bfd6ff9abd359c2a444c4859d2f86`.
- Rootfs: Debian 12.15 / Bookworm / ARM64.
- Rootfs archive SHA-256: `976c00f959d302356815cc509ea8253e6d6fb397be982834fd927ba3453d3d59`.
- Source image: `debian@sha256:2c7d65beae867ab7d97e2dac88cd42dc17224fe1bc8e763c350bc2ce34962a1f`.

### PRoot-enabled Android build

- Workflow run: 49730193349 — successful on commit `c982e5a91ad457cbf653cd8737f623f8974c0c51`.
- Artifact: `proot-android-arm64`, artifact ID 16968445576.
- The build compiled PRoot and its loader, passed ELF checks, packaged the binaries, built the debug APK and passed the then-current unit tests.
- This artifact predates subsequent PATH, server stop and rootfs extractor changes. Do not distribute it as the latest app build.

### Latest Android CI

- TAR type-flag fix commit: `80a2ea05287c97af4c8d3dbf2c719c51e4ffeeec`.
- Android validation run: 49732460312 — successful, including unit tests and debug APK upload.
- Installer UI/extraction changes: Android run 49733344250 and PRoot-enabled build run 49733344278; both were in progress at last check. Earlier run 49733228956 and PRoot run 49733228943 also remained in progress.
- Earlier queued runs cover intermediate commits; do not treat their artifacts as current.

## Not yet implemented or qualified

- Add durable install recovery across process death. The UI currently persists the last visible status only; it does not yet restore/reconcile an interrupted installation transaction.
- Configure a permanent, checksum-pinned Debian rootfs download source. The installer UI remains disabled until this is supplied.
- Validate the extractor against the actual Debian rootfs archive, including its real symlink and hardlink layout.
- Provision Debian packages and install the unmodified upstream FreeHand CLI inside Debian.
- Foreground service/process lifecycle recovery across Android process death.
- Physical-device qualification of PRoot tracing, loopback networking and the full FreeHand flow.
- Interactive PTY terminal, stdin/stdout/stderr streaming, resize and cancellation.
- File manager and scoped shared-folder permission UI.
- Pixel/ARM64 device smoke tests.

## Next actions

1. Verify CI for the installer screen and extraction-progress/cancellation commits; fix any compile/test failures.
2. Inspect the Debian rootfs artifact and exercise extraction against the real archive, including symlink/hardlink patterns.
3. Establish a permanent checksum-pinned rootfs download source, then enable the installer UI.
4. Add durable transaction recovery and complete Android runtime installation.
4. Provision Debian with the required packages and install upstream FreeHand.
5. Test the complete flow on physical ARM64 Android hardware.
6. Keep the original source tree unchanged; do not merge or release without explicit approval.
