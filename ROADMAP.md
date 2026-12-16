# FreeHand Droid Roadmap

- [x] Milestone 1: isolated Android app foundation and honest runtime status.
- [x] Milestone 1a: repair Android SDK CI configuration and add integrity-safe artifact primitives.
- [x] Milestone 2a: add a pinned Android ARM64 PRoot build workflow.
- [ ] Milestone 2b: qualify the PRoot executable and companion loader on physical Android ARM64.
- [x] Milestone 3a: pin official Debian Bookworm ARM64 image source and export a rootfs artifact in CI.
- [x] Milestone 3b: verify Debian metadata, APT, dpkg, Bash, archive SHA-256 and provenance in CI.
- [x] Milestone 3c: add a staged checksum-verifying tar.gz extractor with path/link/special-file protections and unit tests (latest CI qualification pending).
- [x] Milestone 3d-foundation: add download/install coordinator with free-space preflight, verified-download progress, state callbacks and failure/cancellation cleanup.
- [x] Milestone 3d-ui: add Compose installer screen, install/cancel controls and persisted last-visible status (installation intentionally disabled until a permanent artifact source is configured).
- [x] Milestone 3d-extraction: add cooperative cancellation checks and throttled extraction progress callbacks.
- [x] Milestone 3d-download: throttle download progress and honor coroutine cancellation during transfer.
- [x] Milestone 3d-recovery: reconcile interrupted downloads/extraction after process restart; clean only owned temporary files; preserve invalid published roots for manual recovery.
- [x] Milestone 3d-qualification: real Debian 12.15 ARM64 archive extracted successfully in CI run 49734531300, including the archive's actual symlinks and hardlinks.
- [x] Milestone 3d-local-import: Android document picker, bounded local archive copy, SHA-256 verification and staged rootfs install.
- [ ] Milestone 3d-source: optional permanent checksum-pinned network download source.
- [ ] Milestone 4: runtime service/process supervisor and lifecycle recovery.
- [ ] Milestone 5: interactive PTY terminal and Linux file browser.
- [x] Milestone 6a: add a pinned Debian ARM64 provisioning script for uv + upstream FreeHand and CI syntax validation.
- [ ] Milestone 6b: complete Debian ARM64 QEMU provisioning smoke test (first run exposed a strict uv version-string check; fixed and rerun queued) and connect the script to the Android PRoot supervisor.
- [ ] Milestone 7: launch the original FreeHand web interface on loopback and embed it in Android.
- [ ] Milestone 8: secure credential handoff, scoped shared storage, physical device tests and release documentation.

## Acceptance criteria

- uname -m inside the environment reports aarch64.
- /etc/debian_version exists and identifies Debian Bookworm.
- Bash, Python and APT are real executables from the Debian userspace.
- PRoot is built from a pinned source commit and its executable/loader hashes are verified.
- Debian rootfs provenance and checksum are recorded and verified by the Android installer.
- The installer safely handles tar paths, symlinks, hardlinks and file metadata; rejects special files and decompression bombs.
- Rootfs installation is staged and atomically activated only after verification.
- FreeHand is installed from upstream and its source tree remains unchanged.
- Original FreeHand CLI and web interface work with a configured supported provider.
- Terminal streams stdin/stdout/stderr and can cancel a running process.
- Device tests are performed on ARM64 Android hardware; emulator-only success is insufficient.
