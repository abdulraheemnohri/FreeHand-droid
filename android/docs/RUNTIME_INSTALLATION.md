# Linux Runtime Installation

## Status

The Android app contains integrity and extraction primitives. A deployable PRoot binary and Debian
rootfs artifact are not yet configured. Installation must remain unavailable until both artifacts
have immutable versions, HTTPS locations, and independently verified SHA-256 digests.

## Artifact rules

Every runtime artifact must declare an immutable version or source commit, an HTTPS URL, a
SHA-256 digest, an explicit redirect-host allowlist, and a maximum download size.

VerifiedArtifactDownloader follows only a bounded HTTPS redirect chain, checks each redirect host,
enforces the maximum size while streaming, verifies SHA-256, and atomically publishes the download.
A partial or mismatched download is deleted.

SafeZipExtractor rejects absolute paths, drive-qualified paths, traversal segments, excessive entry
counts, and excessive expanded size. Extraction must target a new staging directory.

## PRoot command contract

ProotCommandBuilder builds an argv list; it never invokes a shell to concatenate user input.
It requires an executable PRoot file and a Debian rootfs containing /etc/debian_version.
The environment is explicit and the optional shared project folder is bound at /workspace.

The Android process runner and interactive PTY are separate follow-up work. Do not show a terminal
as running until a real PRoot process has started and passed its Linux identity checks.

## Provenance

PRoot must be built from a pinned Termux PRoot source revision with the Android NDK. The build must
retain upstream license notices and publish the executable, companion loader files, source commit,
toolchain version and SHA-256 manifest together.

Debian rootfs must be produced from official Debian ARM64 packages or an official Debian ARM64 OCI
image, with immutable provenance and a digest. Do not use an unverified random rootfs download.
