# Debian ARM64 root filesystem

## Source and pinning

The initial mobile rootfs is based on the official Docker Library image `debian:bookworm-slim`,
pinned to the ARM64 platform manifest digest:

```
debian@sha256:2c7d65beae867ab7d97e2dac88cd42dc17224fe1bc8e763c350bc2ce34962a1f
```

The corresponding ARM64 image identity is expected to be:

```
sha256:c59f6dfd26567827bcebbcfcf10ee0c255d63f93153b1f27256309d2c4db8de5
```

This is a minimal Debian Bookworm userspace, not a VM, kernel, or simulated shell. The CI workflow
pulls the pinned ARM64 image, exports its filesystem without running its ARM64 entrypoint, verifies
that Debian metadata, Bash, APT and dpkg are present, then publishes a gzip-compressed tar archive
and SHA-256 manifest. The artifact is an initial rootfs base; the FreeHand Python runtime and
additional tools are installed as a separate, explicit provisioning phase.

## Build and retrieve

Run **Actions → Build Debian ARM64 rootfs → Run workflow** on
`feature/android-linux-runtime`. Successful runs upload `debian-bookworm-arm64-rootfs` for
30 days. The archive and manifest must be treated as a matched pair. The Android installer must
verify SHA-256 before extracting any bytes.

## Extraction security requirements

The rootfs contains symlinks, hardlinks, executable files and directory metadata. Do not use
the ZIP-only extractor for this archive. The Android tar extractor must:

- reject absolute paths, NULs, empty path components where ambiguous, and every `..` traversal;
- normalize each member beneath the app-private rootfs directory and verify containment;
- validate symlink and hardlink targets independently, preventing links that escape the rootfs;
- reject device nodes, sockets and FIFOs;
- enforce maximum compressed bytes, expanded bytes, entry count, path length and nesting depth;
- create regular files before deferred links, preserve executable permission bits, and never follow
  a previously extracted symlink while writing a later member;
- extract into a new staging directory, verify Debian metadata and required binaries, then atomically
  activate it; failed installs must leave the previous rootfs untouched.

The initial implementation must be tested against malicious tar fixtures, including path traversal,
symlink pivots, hardlink escapes, duplicate entries, truncated archives, oversized sparse files,
and decompression bombs.

## Runtime provisioning

The base image is intentionally minimal. The next provisioning step will install only the packages
needed for the Android profile (at minimum Python 3, certificates, curl, git and the supported
FreeHand prerequisites) using Debian APT inside the rootless environment. Do not claim FreeHand is
installed until its upstream installer has completed and the CLI has been smoke-tested under PRoot.

## Provenance

The pinned image digest and expected image ID are recorded in the workflow and manifest. The official
image metadata is published by Docker Library. Debian rootfs extraction and packaging are performed
in GitHub Actions; no modified FreeHand source is introduced.
