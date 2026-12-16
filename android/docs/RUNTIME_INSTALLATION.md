# Linux Runtime Installation

## Status

The Android app installs a real Debian Bookworm ARM64 rootfs from a checksum-pinned archive,
validates it in a staging directory, and activates it only after Debian markers pass. The Settings
screen supports local archive selection, cancellation, progress and interrupted-install recovery.
A foreground service runs the pinned FreeHand bootstrap through PRoot after Debian is installed.

## Artifact rules

Every runtime artifact declares an immutable source digest, SHA-256 digest, maximum size and
permitted download hosts. The current Debian rootfs archive is:

- Source image: `debian@sha256:2c7d65beae867ab7d97e2dac88cd42dc17224fe1bc8e763c350bc2ce34962a1f`.
- Archive SHA-256: `78a53dda30c4412b8a6d6907cde95cf9008cb04325ce1b5ba346a31c8b2aa8bc`.
- Debian version: 12.15 / Bookworm / ARM64.

If no permanent download endpoint is configured, download the GitHub Actions rootfs artifact,
extract its ZIP, and select the `.tar.gz` archive in the app. The local importer is size-bounded,
cancellation-aware and verifies the pinned digest before publishing its cached archive.

`VerifiedArtifactDownloader` follows only a bounded HTTPS redirect chain, checks each redirect host,
enforces the maximum size while streaming, verifies SHA-256, and atomically publishes the download.
A partial or mismatched download is deleted.

`SafeTarGzExtractor` rejects absolute paths, traversal segments, symlink pivots, unsupported special
files, excessive entry counts and excessive expanded size. It stages extraction, preserves Unix mode
bits including sticky/setuid/setgid, validates Debian markers and atomically activates the rootfs.
The Android app cannot chown files to arbitrary guest IDs; PRoot root-id mode provides guest-root
identity for the app-owned rootfs.

## PRoot execution

The Android build packages the PRoot executable as `libproot.so` and its companion loader as
`libproot-loader.so` under `jniLibs/arm64-v8a`. Android extracts these into `nativeLibraryDir`; this
avoids executing newly downloaded code from the app's writable files directory on modern Android.

`ProotRuntimePaths` resolves both files from `nativeLibraryDir`. `ProotProcessSupervisor` starts a real
PRoot process, supplies `PROOT_LOADER`, removes inherited `LD_PRELOAD`, and can prepare the rootfs
before launch. `AndroidNetworkConfigWriter` writes DNS, hosts and hostname files from Android's active
network so Debian tools and FreeHand can resolve network services.

`FreeHandProvisioningService` is an Android foreground data-sync service. It copies the pinned
bootstrap asset into Debian, builds a validated PRoot argv/environment plan, streams bounded
redacted output, supports cancellation, and records successful installation in the guest manifest.

The PRoot command builder uses argv entries rather than shell concatenation. It requires a real
executable and a Debian rootfs containing `/etc/debian_version`. The optional shared project folder
is bound at `/workspace`.

The process supervisor does not provide a PTY. Interactive terminal behavior requires a native PTY
bridge; the terminal screen remains a future milestone.

## Provenance

PRoot is built from a pinned Termux PRoot source revision with the Android NDK. The build retains
upstream license notices and publishes the executable, companion loader files, source commit,
toolchain version and SHA-256 manifest together.

Debian rootfs is produced from an official Debian ARM64 OCI image with immutable provenance and
digest. The build normalizes archive ordering and timestamps while preserving ownership and special
permission metadata. CI validates the actual archive with the Android extractor and runs the pinned
FreeHand provisioning script in an ARM64 QEMU smoke test.

PRoot is not a kernel security boundary. FreeHand shell commands execute with the Android app
process permissions and any host paths explicitly bound into the Linux environment.
