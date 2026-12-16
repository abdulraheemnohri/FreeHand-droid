#!/usr/bin/env bash
set -Eeuo pipefail

FREEHAND_VERSION="${FREEHAND_VERSION:-0.1.5}"
INSTALL_ROOT="/opt/freehand"
VENV="$INSTALL_ROOT/venv"

if ! command -v apt-get >/dev/null 2>&1; then
  echo "Debian APT is required; refusing to install into a non-Debian environment." >&2
  exit 20
fi

if ! command -v python3 >/dev/null 2>&1; then
  export DEBIAN_FRONTEND=noninteractive
  apt-get update
  apt-get install -y --no-install-recommends \
    ca-certificates git python3 python3-venv python3-pip
fi

python3 - <<'PY'
import sys
if sys.version_info < (3, 10):
    raise SystemExit("FreeHand requires Python 3.10 or newer.")
PY

mkdir -p "$INSTALL_ROOT"
python3 -m venv "$VENV"
"$VENV/bin/python" -m pip install --upgrade pip
"$VENV/bin/python" -m pip install "freehand-ai[copilot,vertex]==$FREEHAND_VERSION"

"$VENV/bin/python" - "$FREEHAND_VERSION" <<'PY'
import sys
import freehand

expected = sys.argv[1]
actual = freehand.__version__
if actual != expected:
    raise SystemExit(f"Installed FreeHand version mismatch: expected {expected}, got {actual}")
print(f"Installed original FreeHand {actual}")
PY

ln -sfn "$VENV/bin/freehand" /usr/local/bin/freehand
printf '%s\n' "$FREEHAND_VERSION" > "$INSTALL_ROOT/UPSTREAM_VERSION"
echo "FreeHand is installed. Run: freehand login"
