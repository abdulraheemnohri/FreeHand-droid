# Installing the Original FreeHand Agent

FreeHand Droid does not port, rewrite, vendor-edit or reimplement the FreeHand agent.

The Android app prepares Debian ARM64. The script in
android/app/src/main/assets/scripts/install-freehand.sh installs the official PyPI distribution
inside that Debian environment:

- Distribution: freehand-ai
- Upstream CLI/import package: freehand
- Version pinned by this installer: 0.1.5
- Optional upstream extras: copilot and vertex
- Minimum Python: 3.10

The installer creates an isolated Python virtual environment at /opt/freehand/venv and exposes
the upstream freehand command at /usr/local/bin/freehand. It installs ordinary Debian prerequisites
only when Python is missing. No FreeHand Python source files are patched or replaced.

After installation, configure an upstream-supported provider using the original CLI, for example:

    freehand login openai
    freehand

For Google Vertex or GitHub Copilot, the corresponding upstream optional dependency is included
by the extras. Authentication and provider capabilities remain those of the upstream FreeHand
release. The Android application must not invent provider endpoints or rewrite provider behavior.

The installer is not yet wired to the first-run Android UI. It is a separately versioned script
that the runtime installer will execute inside Debian once the Debian rootfs and PRoot process
supervisor are fully qualified.

FreeHand upstream documents that shell commands run with the permissions available to the user
and that it has no built-in sandbox or approval prompt. PRoot is not a kernel security boundary.
