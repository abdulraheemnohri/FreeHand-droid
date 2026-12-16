# FreeHand Droid Roadmap

- [x] Milestone 1: isolated Android app foundation and honest runtime status.
- [x] Milestone 1a: repair Android SDK CI configuration and add integrity-safe artifact primitives.
- [x] Milestone 2a: add a pinned Android ARM64 PRoot build workflow.
- [ ] Milestone 2b: run and qualify the PRoot executable and companion loader on Android ARM64.
- [x] Milestone 3a: define a pinned official Debian Bookworm ARM64 rootfs source and reproducible CI export workflow.
- [ ] Milestone 3b: build, inspect and publish the Debian ARM64 rootfs artifact successfully.
- [ ] Milestone 3c: implement hardened tar.gz extraction, staging, verification and atomic activation in Android.
- [ ] Milestone 4: Android runtime installer and process supervisor, including lifecycle recovery.
- [ ] Milestone 5: interactive PTY terminal and Linux file browser.
- [ ] Milestone 6: provision Debian packages and install upstream FreeHand without modifying its source.
- [ ] Milestone 7: launch the original FreeHand web interface on loopback and embed it in Android.
- [ ] Milestone 8: secure credential handoff, scoped shared storage, device testing and release documentation.

## Acceptance criteria

- uname -m inside the environment reports aarch64.
- /etc/debian_version exists and identifies Debian Bookworm.
- Bash, Python and APT are real executables from the Debian userspace.
- PRoot is built from a pinned source commit and its executable/loader hashes are verified.
- Debian rootfs provenance and checksum are recorded.
- The installer verifies archive integrity before extraction and safely handles links and file metadata.
- Rootfs installation is staged and atomically activated only after verification.
- FreeHand is installed from upstream and its source tree remains unchanged.
- Original FreeHand CLI and web interface work with a configured supported provider.
- Terminal streams stdin/stdout/stderr and can cancel a running process.
- Device tests are performed on ARM64 Android hardware; emulator-only success is insufficient.
