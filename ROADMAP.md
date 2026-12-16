# FreeHand Droid Roadmap

- [x] Milestone 1: isolated Android project foundation and honest runtime status.
- [ ] Milestone 2: ARM64 PRoot artifact pipeline and Debian rootfs installer.
- [ ] Milestone 3: Linux process supervisor and interactive PTY terminal.
- [ ] Milestone 4: install upstream FreeHand inside Debian at a recorded upstream commit.
- [ ] Milestone 5: launch the original FreeHand web interface over loopback.
- [ ] Milestone 6: secure provider credential handoff and scoped shared storage.
- [ ] Milestone 7: physical-device verification, CI hardening and release documentation.

## Acceptance criteria

- `uname -m` inside the environment reports `aarch64`.
- `/etc/debian_version` exists and identifies Debian.
- Bash, Python and APT are real executables from the Debian userspace.
- FreeHand is installed from upstream and its source tree remains unchanged.
- Original FreeHand CLI and web interface work with a configured supported provider.
- Terminal streams stdin/stdout/stderr and can cancel a running process.
- Runtime downloads are pinned and SHA-256 verified.
- Device tests are performed on ARM64 Android hardware; emulator-only success is insufficient.
