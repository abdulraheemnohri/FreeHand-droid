# Android ARM64 PRoot Build

The PRoot runtime is built from the Termux-maintained PRoot source, not from a downloaded
unverified executable.

## Pinned inputs

- Source repository: https://github.com/termux/proot
- Source commit: 313522956f1b189a231ae26e06b345c323eb8f44
- talloc: 2.4.4
- talloc archive SHA-512:
  3273ef4f2de463293a515df8269cd585c46a1cae1889455d7c3438399541769cb5c55944ad77257ae6498cecbcc0c65bc81843b70d1f98b5e7fd107f67eec867
- Android NDK: 29.0.14206865
- Android API level: 24
- Target ABI: arm64-v8a / aarch64

The build workflow checks out the exact PRoot source commit, verifies the talloc source archive,
cross-compiles both for Android ARM64, packages the PRoot executable and companion loader, and
produces SHA-256 manifests plus build provenance.

A narrow build-time compatibility include is applied to the temporary PRoot checkout when needed;
it does not modify the FreeHand source tree or any committed PRoot source.

## Run the workflow

Open the repository's Actions tab, select "Build Android PRoot ARM64", then choose Run workflow.
The output is a 30-day workflow artifact named proot-android-arm64.

The artifact is not yet a production release and is not automatically installed by the Android app.
Before integration, qualify the executable on an ARM64 Android device and pin the resulting package
digest in the app's runtime artifact catalog.

## License notices

The package includes the PRoot and talloc license texts. Preserve them with any redistribution.
