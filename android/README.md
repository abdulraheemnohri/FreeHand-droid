# FreeHand Droid (Android)

Android companion application for running the **unmodified upstream FreeHand project**
inside a real Debian ARM64 Linux userspace.

## Non-negotiable source-preservation rule

The Android application lives in this directory. It must not patch, rewrite, vendor-edit,
or fork the Python agent implementation under `../src/freehand`. FreeHand is installed
inside the Debian root filesystem from a pinned upstream revision using its documented
installation procedure. Android communicates with it as an external Linux process.

## Target architecture

- Android 8.0+ (API 26+), Kotlin, Jetpack Compose, Material 3.
- Debian ARM64 userspace, rootless PRoot execution.
- No desktop environment in the initial mobile profile.
- Original FreeHand CLI and its own `freehand web` interface.
- Runtime binaries and root filesystem must be independently versioned and SHA-256 verified.
- No API keys or credentials in source, logs, Git, or runtime manifests.

## Current implementation status

This is the first Android foundation milestone. It adds the Gradle Android project,
Compose navigation shell, runtime state model, and an honest runtime detector. It does
**not** yet bundle PRoot, Debian, an installer, terminal process bridge, or FreeHand.
The app deliberately reports Linux as unavailable rather than simulating a shell.

## Build on Windows 10

1. Install Android Studio and JDK 17.
2. Open this `android/` folder as a project.
3. Install Android SDK Platform 35 and Android SDK Build-Tools.
4. Run the Gradle `assembleDebug` task.

A physical ARM64 Android device is required to validate the Linux runtime. Emulator UI
builds do not prove that PRoot or Debian works on-device.

## Planned milestones

1. Android shell and runtime status (this milestone).
2. Verified ARM64 PRoot build, Debian rootfs acquisition, extraction and integrity checks.
3. Linux process supervisor, PTY terminal, stdin/stdout/stderr, cancellation and lifecycle.
4. Install upstream FreeHand inside Debian without modifying its source.
5. Launch and embed the upstream `freehand web` interface on loopback.
6. Secure credential handoff, project folder access, background execution and device tests.
7. CI, signed release workflow, documentation and reproducible runtime manifests.

## Security

PRoot is not a kernel isolation boundary. FreeHand documents that its commands run with
the permissions available to the process and that it has no built-in sandbox or approval
prompt. Do not use this setup as a security boundary for untrusted code.
