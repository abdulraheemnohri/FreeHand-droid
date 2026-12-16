# Debian ARM64 root filesystem

## Source and pinning

The initial mobile rootfs is based on the official Docker Library image `debian:bookworm-slim`,
pinned to the ARM64 platform manifest digest:

```
debian@sha256:2c7d65beae867ab7d97e2dac88cd42dc17224fe1bc8e763c350bc2ce34962a1f
```

This is a minimal Debian Bookworm userspace, not a VM, kernel, or simulated shell. The CI workflow
pulls the pinned ARM64 image, exports its filesystem without running its ARM64 entrypoint, verifies
that Debian metadata, Bash, APT and dpkg are present, then publishes a gzip-compressed tar archive
and SHA-256 manifest. The artifact is an initial rootfs base; the FreeHand Python runtime and additional tools are installed as a separate, explicit provisioning phase using the pinned script documented in `FREEHAND_PROVISIONING.md`.

## Build, publish and automatic install

The **Build Debian ARM64 rootfs** workflow builds the archive from the pinned image, verifies the archive and metadata, runs the Debian ARM64 FreeHand provisioning smoke test, and runs the Android extractor tests against the actual archive. Only after those checks pass does the workflow commit these files to the working branch:

- `runtime-assets/debian-bookworm-arm64-rootfs.tar.gz`
- `runtime-assets/debian-bookworm-arm64-rootfs.SHA256SUMS`

The workflow has `contents: write` permission for this controlled publication step. Its push trigger does not include `runtime-assets/**`, so publishing the archive does not recursively trigger another build. The Android app downloads the published archive from the repository's `main` branch over HTTPS, permits only `raw.githubusercontent.com`, enforces a 512 MiB maximum, and verifies the pinned SHA-256 before extraction. The archive is not bundled into the APK.

On first app launch, if the Debian rootfs is absent, the app opens the installer and starts the download and staged installation automatically. A valid installed rootfs is reused on later launches. If the network is unavailable or checksum verification fails, the installer reports the error and retains the verified local archive import path as a recovery fallback. A partial or invalid existing rootfs is preserved for manual recovery rather than silently deleted.

The current rootfs archive SHA-256 is:

```
78a53dda30c4412b8a6d6907cde95cf9008cb04325ce1b5ba346a31c8b2aa8bc
```

The archive and manifest are a matched pair. The build normalizes archive entry order and timestamps while preserving numeric UID/GID, rwx permissions, sticky/setuid/setgid bits, symlinks and hardlinks, then uses `gzip -n`. This makes the rootfs archive hash reproducible across builds from the pinned image. The Android extractor preserves Unix mode bits and validates the real Debian archive in CI. Its files remain owned by the Android app UID because an unprivileged app cannot chown arbitrary host files; PRoot's root-id mode supplies the guest-root identity. Exact group-ownership behavior remains part of physical-device qualification.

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

The base image is intentionally minimal. The pinned provisioning script installs certificates, curl, git and other required packages using Debian APT, downloads a hash-pinned uv ARM64 binary, installs managed Python 3.12, and installs the unmodified Microsoft FreeHand source at a pinned Git commit. A Debian ARM64 QEMU smoke test completed successfully in CI run 49738107773, including the pinned uv archive verification, upstream source checkout, `uv sync --locked`, and `freehand --help`. The same script still needs to be executed through PRoot on a physical Android device.

## Provenance

The pinned image digest and expected image ID are recorded in the workflow and manifest. The official
image metadata is published by Docker Library. Debian rootfs extraction and packaging are performed
in GitHub Actions; no modified FreeHand source is introduced.
