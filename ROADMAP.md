# FreeHand Droid Roadmap

- [x] Milestone 1: isolated Android app foundation and honest runtime status.
- [x] Milestone 1a: repair Android SDK CI configuration and add integrity-safe artifact primitives.
- [x] Milestone 2a: add a pinned Android ARM64 PRoot build workflow.
- [ ] Milestone 2b: qualify the PRoot executable and companion loader on physical Android ARM64.
- [x] Milestone 3a: pin official Debian Bookworm ARM64 image source and export a rootfs artifact in CI.
- [x] Milestone 3b: verify Debian metadata, APT, dpkg, Bash, archive SHA-256 and provenance in CI.
- [x] Milestone 3c: add a staged checksum-verifying tar.gz extractor with path/link/special-file protections, special-mode preservation and unit tests.
- [x] Milestone 3d-foundation: add download/install coordinator with free-space preflight, verified-download progress, state callbacks and failure/cancellation cleanup.
- [x] Milestone 3d-ui: add Compose installer screen, install/cancel controls, verified local archive picker and persisted status.
- [x] Milestone 3d-extraction: add cooperative cancellation checks and throttled extraction progress callbacks.
- [x] Milestone 3d-download: throttle download progress and honor coroutine cancellation during transfer.
- [x] Milestone 3d-recovery: reconcile interrupted downloads/extraction after process restart; clean only owned temporary files; preserve invalid published roots for manual recovery.
- [x] Milestone 3d-qualification: real Debian 12.15 ARM64 archive extracted successfully in CI run 49738107773, including actual symlinks, hardlinks, numeric ownership and sticky/setuid/setgid metadata.
- [x] Milestone 3d-local-import: Android document picker, bounded local archive copy, SHA-256 verification and staged rootfs install.
- [x] Milestone 3d-source: permanent checksum-pinned GitHub repository asset source and automatic first-launch download/install; verify initial publication run and main-branch URL after merge.
- [x] Milestone 4a: add foreground FreeHand provisioning service, PRoot execution plan, bounded redacted logs, cancellation and manifest-based restart recognition.
- [x] Milestone 4b: configure Debian DNS/hosts/hostname from Android active network before provisioning and server launch.
- [ ] Milestone 4c: qualify long-running PRoot service and process cleanup on physical Android ARM64.
- [ ] Milestone 5: interactive PTY terminal and Linux file browser.
- [x] Milestone 6a: add a pinned Debian ARM64 provisioning script for uv + upstream FreeHand, managed Python and the upstream lockfile.
- [x] Milestone 6b: pass Debian ARM64 QEMU smoke test with `uv sync --locked` and `freehand --help` in CI run 49738107773.
- [ ] Milestone 6c: qualify the same provisioning script through Android PRoot on a physical ARM64 device.
- [x] Milestone 7a: supervise the original upstream `freehand web --daemon` foreground server under PRoot, read its authenticated `web.json`, validate loopback health, adopt healthy sessions and stop through the upstream busy-aware shutdown endpoint; embed the original UI in a restricted WebView.
- [ ] Milestone 7b: qualify foreground daemon process lifetime, authenticated state discovery, busy-aware shutdown and WebView navigation on a physical Android device.
- [x] Milestone 7c-implementation: add an Android foreground service that owns the PRoot server process, exposes a persistent notification and stop action, and restarts the upstream daemon after sticky service recreation.\n- [ ] Milestone 7c-qualification: verify backgrounding, process death/restart, notification stop, busy refusal and cleanup on physical ARM64 Android.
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
