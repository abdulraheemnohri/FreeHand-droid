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
cross-compiles both for Android ARM64, and builds the PRoot executable with an external companion
loader. The external-loader build avoids embedding a generated loader through objcopy and is
required for the Android W^X packaging strategy.

The Android APK packages these two files under jniLibs/arm64-v8a:

- libproot.so — the PRoot executable (ELF executable, packaged in the native-library directory).
- libproot-loader.so — the companion ELF loader used through PROOT_LOADER.

They are extracted by Android into ApplicationInfo.nativeLibraryDir. The app launches PRoot from
that read-only native-library directory instead of attempting to execute downloaded files from
its writable files directory.

The build also creates a standalone runtime ZIP with SHA-256 manifests, license notices and build
provenance. The Android APK and the runtime ZIP are uploaded as one Actions artifact.

## Run the workflow

Open the repository's Actions tab, select "Build Android PRoot ARM64", then choose Run workflow.
The workflow also validates changes to the Android app and this build configuration on the
feature branch.

The output artifact includes the debug APK and proot-arm64.zip. This is a development artifact,
not a production release. It still requires execution testing on a physical ARM64 Android device.

## Loader handoff

At launch the Android process supervisor sets PROOT_LOADER to the extracted libproot-loader.so
path and removes LD_PRELOAD. The environment variable takes precedence over the build-time fallback
path embedded in PRoot.

## License notices

The runtime package includes the PRoot and talloc license texts. Preserve them with any redistribution.
