#!/usr/bin/env bash
# Provision the unmodified Microsoft FreeHand CLI inside Debian Bookworm ARM64.
# All downloaded runtime binaries and upstream source revisions are pinned and verified.
set -euo pipefail

readonly EXPECTED_ARCH="arm64"
readonly EXPECTED_MACHINE="aarch64"
readonly UV_VERSION="0.13.16"
readonly UV_ARCHIVE="uv-aarch64-unknown-linux-gnu.tar.gz"
readonly UV_URL="https://github.com/astral-sh/uv/releases/download/0.13.16/${UV_ARCHIVE}"
readonly UV_SHA256="749fd234af76f25cbcce0d2d2e9be86e3c0d66fbfe41d8154f29f29b9face1fe"
readonly FREEHAND_COMMIT="09a136c062cfeeb550eeffc3d58883e01315a882"
readonly FREEHAND_SPEC="git+https://github.com/microsoft/FreeHand@${FREEHAND_COMMIT}"

fail() {
    printf 'FreeHand provisioning error: %s\n' "$*" >&2
    exit 1
}

[[ "$(id -u)" == "0" ]] || fail "Run this script as guest root inside PRoot."
[[ "$(uname -m)" == "$EXPECTED_MACHINE" ]] || fail "Expected $EXPECTED_MACHINE, got $(uname -m)."
[[ "$(dpkg --print-architecture)" == "$EXPECTED_ARCH" ]] || fail "Expected Debian $EXPECTED_ARCH."
grep -q '^12\.' /etc/debian_version || fail "Debian Bookworm (12.x) is required."

export DEBIAN_FRONTEND=noninteractive
apt-get update
apt-get install -y --no-install-recommends ca-certificates curl git bash coreutils tar gzip xz-utils
apt-get clean
rm -rf /var/lib/apt/lists/*

work_dir="$(mktemp -d)"
trap 'rm -rf "$work_dir"' EXIT
archive="$work_dir/$UV_ARCHIVE"

curl --fail --location --retry 3 --proto '=https' --tlsv1.2 \
    "$UV_URL" --output "$archive"
printf '%s  %s\n' "$UV_SHA256" "$archive" | sha256sum --check --status \
    || fail "uv archive SHA-256 verification failed."

tar -xzf "$archive" -C "$work_dir"
uv_binary="$work_dir/uv-aarch64-unknown-linux-gnu/uv"
[[ -x "$uv_binary" ]] || fail "Pinned uv executable is missing from the release archive."
install -m 0755 "$uv_binary" /usr/local/bin/uv
uv_version_output="$(uv --version)"
case "$uv_version_output" in
    "uv $UV_VERSION"*) ;;
    *) fail "Unexpected uv version: $uv_version_output" ;;
esac

export PATH="/root/.local/bin:/root/.cargo/bin:/usr/local/bin:$PATH"
export UV_NO_PROGRESS=1

readonly FREEHAND_DIR="/opt/freehand-src"
if [[ -e "$FREEHAND_DIR" && ! -d "$FREEHAND_DIR/.git" ]]; then
    fail "$FREEHAND_DIR exists but is not an upstream Git checkout."
fi
if [[ ! -d "$FREEHAND_DIR/.git" ]]; then
    git clone --filter=blob:none --no-checkout \
        https://github.com/microsoft/FreeHand.git "$FREEHAND_DIR"
fi
git -C "$FREEHAND_DIR" fetch --depth=1 origin "$FREEHAND_COMMIT"
git -C "$FREEHAND_DIR" checkout --force --detach "$FREEHAND_COMMIT"
[[ "$(git -C "$FREEHAND_DIR" rev-parse HEAD)" == "$FREEHAND_COMMIT" ]] \
    || fail "FreeHand checkout does not match the pinned commit."

(
    cd "$FREEHAND_DIR"
    uv sync --locked --no-dev --managed-python --python 3.12
)

freehand_bin="$FREEHAND_DIR/.venv/bin/freehand"
[[ -x "$freehand_bin" ]] || fail "FreeHand CLI was not installed at $freehand_bin."
cat > /usr/local/bin/freehand <<'EOF'
#!/usr/bin/env bash
exec /opt/freehand-src/.venv/bin/freehand "$@"
EOF
chmod 0755 /usr/local/bin/freehand
freehand --help >/dev/null

install -d -m 0755 /var/lib/freehand-droid
{
    printf 'distribution=Debian Bookworm\n'
    printf 'architecture=%s\n' "$EXPECTED_ARCH"
    printf 'uv_version=%s\n' "$UV_VERSION"
    printf 'freehand_repository=https://github.com/microsoft/FreeHand\n'
    printf 'freehand_commit=%s\n' "$FREEHAND_COMMIT"
    printf 'dependency_lock=uv.lock (uv sync --locked)\n'
    printf 'installed_at_utc=%s\n' "$(date -u +%Y-%m-%dT%H:%M:%SZ)"
    printf 'freehand_bin=%s\n' "$freehand_bin"
} > /var/lib/freehand-droid/freehand-install-manifest.txt
chmod 0644 /var/lib/freehand-droid/freehand-install-manifest.txt

printf 'FreeHand installed successfully.\n'
printf 'Pinned upstream commit: %s\n' "$FREEHAND_COMMIT"
printf 'CLI path: %s\n' "$freehand_bin"
printf 'Next step: run freehand login inside the Debian terminal.\n'
