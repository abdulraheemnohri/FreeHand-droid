# Linux Runtime Installation

## Status

The Android app contains integrity and extraction primitives, a PRoot command builder, packaged
runtime-path discovery, and a process supervisor that starts real commands when the native runtime
and Debian rootfs are present. A deployable Debian rootfs artifact is not yet configured.

## Artifact rules

Every runtime artifact must declare an immutable version or source commit, an HTTPS URL, a
SHA-256 digest, an explicit redirect-host allowlist, and a maximum download size.

VerifiedArtifactDownloader follows only a bounded HTTPS redirect chain, checks each redirect host,
enforces the maximum size while streaming, verifies SHA-256, and atomically publishes the download.
A partial or mismatched download is deleted.

SafeZipExtractor rejects absolute paths, drive-qualified paths, traversal segments, excessive entry
counts, and excessive expanded size. Extraction must target a new staging directory.

## PRoot execution

The Android build packages the PRoot executable as libproot.so and its companion loader as
libproot-loader.so under jniLibs/arm64-v8a. Android extracts these into nativeLibraryDir; this
avoids trying to execute newly downloaded code from the app's writable files directory on modern
Android versions.

ProotRuntimePaths resolves both files from nativeLibraryDir. ProotProcessSupervisor starts a real
PRoot process, supplies PROOT_LOADER, removes inherited LD_PRELOAD, and returns the Process streams.
The supervisor does not provide a PTY. Interactive terminal behavior requires a native PTY bridge.

The PRoot command builder uses argv entries rather than shell concatenation. It requires a real
executable and a Debian rootfs containing /etc/debian_version. The optional shared project folder
is bound at /workspace.

## Provenance

PRoot is built from a pinned Termux PRoot source revision with the Android NDK. The build retains
upstream license notices and publishes the executable, companion loader files, source commit,
toolchain version and SHA-256 manifest together.

Debian rootfs must be produced from official Debian ARM64 packages or an official Debian ARM64 OCI
image, with immutable provenance and a digest. Do not use an unverified random rootfs download.

PRoot is not a kernel security boundary. FreeHand's shell commands execute with the Android app
process permissions and any host paths explicitly bound into the Linux environment.
