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
- Rootfs extractor security tests added.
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

- Android run 49731346452 was building commit `e55ae92c995a65b07b1ba7102384593a2ce98efe` at the last check.
- Rootfs extractor and Apache Commons Compress dependency were added later in commit `12150621a5da62732dda596ef94961947795205a`; a successful CI run for that exact commit is still required.

## Not yet implemented or qualified

- Wire the rootfs downloader/extractor into a user-facing installation state machine.
- Add robust recovery, free-space checks, cancellation and progress reporting.
- Provision Debian packages and install the unmodified upstream FreeHand CLI inside Debian.
- Foreground service/process lifecycle recovery across Android process death.
- Physical-device qualification of PRoot tracing, loopback networking and the full FreeHand flow.
- Interactive PTY terminal, stdin/stdout/stderr streaming, resize and cancellation.
- File manager and scoped shared-folder permission UI.
- Pixel/ARM64 device smoke tests.

## Next actions

1. Run Android CI against the rootfs extractor commit and fix compile/test failures.
2. Inspect the downloaded rootfs artifact and exercise extraction tests against the real archive.
3. Implement the Android rootfs installer UI/state machine with storage preflight, progress, cancellation and rollback.
4. Provision Debian with the required packages and install upstream FreeHand.
5. Test the complete flow on physical ARM64 Android hardware.
6. Keep the original source tree unchanged; do not merge or release without explicit approval.
