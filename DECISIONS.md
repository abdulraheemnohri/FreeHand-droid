# Architecture Decisions

## 2026-12-16 — Keep Android integration outside FreeHand source

The Android app is a sibling project under `android/`. FreeHand remains an upstream installation
inside the Linux root filesystem. This avoids modifying the model-facing prompt, agent loop, tool
definitions, providers or CLI behavior.

## 2026-12-16 — Debian ARM64 with rootless PRoot

The initial Android profile targets Debian ARM64 through PRoot because Android does not expose a
general-purpose Linux VM to ordinary apps. PRoot provides userspace compatibility, not kernel
virtualization or a security sandbox.

## 2026-12-16 — No simulated terminal

The app must never display a fake shell or report Linux as running without a verified rootfs and
native launcher. UI placeholders must state that the runtime is unavailable.
