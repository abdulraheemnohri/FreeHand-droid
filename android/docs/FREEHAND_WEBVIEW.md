# Original FreeHand WebView bridge

The Android client uses the upstream desktop integration protocol rather than rebuilding the interface.

## Startup contract

1. Start the real Debian ARM64 userspace through the packaged PRoot runtime.
2. Run the upstream `freehand web --background` command inside Debian.
3. Read its single JSON response. The `url` field is authoritative; the response also carries `version`, `reused`, and `stale`.
4. Validate that the address is HTTP on `127.0.0.1`, has a valid port, and contains only a non-empty `token` query parameter.
5. Authenticate a loopback `GET /api/ping` with `Authorization: Bearer <token>` before showing the page.
6. Keep the PRoot host process alive as the tracer for the detached Linux daemon. Confirm it remains alive after the health check.
7. Load the returned URL in Android WebView. The WebView allows only the exact loopback origin; ordinary external HTTP(S) links are handed to Android.
8. Stop through the upstream authenticated `POST /api/shutdown` endpoint. If the upstream server returns HTTP 409 because a task is busy, Android must not force-stop it.

The upstream daemon stores its server state in `~/.freehand/web.json` with mode 0600 and listens on `127.0.0.1`. It ends after its idle timeout. The address/token must never be written to application logs, analytics, crash reports, or clipboard.

## WebView restrictions

- JavaScript and DOM storage are enabled because the upstream web application requires them.
- File/content access, file-URL universal access, mixed content, pop-up windows, and WebView debugging are disabled.
- Safe Browsing is enabled.
- Only the exact `http://127.0.0.1:<port>` origin can load in the WebView.
- Android cleartext networking is denied globally and permitted only for `127.0.0.1` by the network security configuration.

## Runtime qualification

The bridge is source-complete but is not yet end-to-end qualified. It requires the Debian ARM64 rootfs, a working Android PRoot/loader build, and the original FreeHand CLI installed inside Debian. Physical-device testing must verify that the PRoot tracer remains alive for the detached daemon, that the daemon responds to the authenticated health check, and that authenticated shutdown exits cleanly.

PRoot is rootless userspace compatibility, not a kernel security boundary. The FreeHand agent can run commands with the permissions of the Android app process.
