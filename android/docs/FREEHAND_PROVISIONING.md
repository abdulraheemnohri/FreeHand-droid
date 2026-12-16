# FreeHand provisioning inside Debian

The Android app must run the original Microsoft FreeHand CLI, not a rewritten or vendored copy.
The provisioning script is packaged at:

`app/src/main/assets/bootstrap-freehand.sh`

## Pinned inputs

- Distribution: Debian Bookworm 12, ARM64.
- Architecture check: `uname -m == aarch64` and `dpkg --print-architecture == arm64`.
- uv: `0.13.16`, downloaded from the official Astral GitHub release.
- uv archive SHA-256: `749fd234af76f25cbcce0d2d2e9be86e3c0d66fbfe41d8154f29f29b9face1fe`.
- Microsoft FreeHand source revision: `09a136c062cfeeb550eeffc3d58883e01315a882`.
- Python runtime: uv-managed Python 3.12.

The script verifies the uv archive hash before installing it, installs the required Debian packages,
checks out the exact upstream Git commit into `/opt/freehand-src`, then runs
`uv sync --locked --no-dev --managed-python --python 3.12` to enforce the upstream `uv.lock`.
It exposes the resulting CLI through a small `/usr/local/bin/freehand` launcher, validates it with
`freehand --help`, and writes a non-secret installation manifest to
`/var/lib/freehand-droid/freehand-install-manifest.txt`.

## Execution requirements

- Execute as guest root inside the Debian PRoot environment.
- Network access is required for Debian packages, the pinned uv release, the managed Python runtime,
  the pinned FreeHand Git revision and Python package dependencies.
- No provider credentials or API keys are requested, generated, stored or logged by this script.
- User authentication remains a separate interactive `freehand login` action.
- The script does not modify the repository's `src/freehand/` tree. It installs the upstream revision
  into its pinned project virtual environment inside Debian.

## Android integration status

The script is packaged as an app asset and syntax-checked in CI. A safe asset installer copies it into
Debian `/tmp`, and `FreeHandProvisioningPlanBuilder` constructs a PRoot argv/environment plan that
rejects host paths outside the selected rootfs. `FreeHandProvisioningService` executes the plan as an
Android foreground data-sync service, streams bounded redacted logs into Settings, supports
cancellation, and restores successful status from the guest install manifest after app restart.
`AndroidNetworkConfigWriter` writes Debian DNS, hosts and hostname files from Android's active
network before provisioning and before launching the original FreeHand server.

CI run 49744078185 passed the Debian ARM64 QEMU smoke test using the pinned uv binary, upstream
source commit, `uv sync --locked` and `freehand --help`. It also launched the original upstream
`freehand web --daemon`, read its `web.json`, passed authenticated `/api/ping`, shut it down through
authenticated `/api/shutdown`, waited for process exit and verified state-file cleanup. The same run
passed the Android extractor against the actual Debian archive and verified ownership and special
permission metadata. This is native ARM64 QEMU validation, not PRoot or physical Android validation.
## Original web server lifecycle

Do not launch `freehand web --background` as the supervised PRoot command. Upstream intentionally
uses `subprocess.Popen(..., start_new_session=True)` for that desktop-oriented mode, then returns
from the CLI. A detached guest process cannot be treated as a child process owned by the Android
PRoot supervisor.

The Android launcher instead executes the original hidden upstream command `freehand web --daemon`.
This enters the same `daemon.serve()` implementation but keeps the server in the foreground under
PRoot. Upstream writes the authenticated URL, token, PID, version and build identity to
`/root/.freehand/web.json`; Android reads that file without logging the token and verifies
`GET /api/ping` using the bearer token. A healthy existing server can be adopted after a UI restart.

Stopping uses upstream `POST /api/shutdown`, which atomically refuses the request with HTTP 409 while
a task is busy. This keeps the original server's shutdown semantics and avoids killing an active turn.
The returned URL is validated as HTTP on `127.0.0.1`, with an explicit port, a single token query
parameter and the root page only. The WebView only loads that exact loopback origin.

CI currently verifies compilation and unit-level URL/security behavior. Full daemon startup, PRoot
tracing, WebView navigation and shutdown still require physical ARM64 Android device validation.
## Provider sign-in

The original FreeHand web application exposes its own provider settings and sign-in routes through
the upstream server API. Android keeps that UI intact. User-initiated OAuth popups are handed to the
Android browser; API-key entry remains inside the original authenticated WebView. The app does not
copy provider secrets into its own preferences or logs. The browser handoff and provider setup still
need physical-device qualification.
## Security notes

PRoot provides userspace compatibility, not a kernel security boundary. FreeHand has no built-in
command sandbox or approval prompt. Only run it with trusted project files and understand that its
commands can use the permissions and network access available to the Android app process.
