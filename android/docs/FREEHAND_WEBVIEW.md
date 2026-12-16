# Original FreeHand WebView bridge

The Android client uses the upstream desktop integration protocol rather than rebuilding the interface.

## Startup contract

1. Start the real Debian ARM64 userspace through the packaged PRoot runtime.
2. Run `freehand web --background` in the Debian rootfs using the upstream CLI.
3. Read its single JSON response. The `url` field is the authoritative address; the response also carries `version`, `reused`, and `stale`.
4. Validate that the address is HTTP on `127.0.0.1`, has a valid port, and contains only a non-empty `token` query parameter.
5. Authenticate a loopback `GET /api/ping` with `Authorization: Bearer <token>` before showing the page.
6. Load that URL in Android WebView. The WebView allows only the same loopback origin; ordinary external HTTP(S) links are handed to Android.

The upstream daemon stores its server state in `~/.freehand/web.json` with mode 0600 and listens on `127.0.0.1`. It ends after its idle timeout. The address/token must never be written to application logs, analytics, crash reports, or clipboard.

## WebView restrictions

- JavaScript and DOM storage are enabled because the upstream web application requires them.
- File/content access, file-URL universal access, mixed content, pop-up windows, and WebView debugging are disabled.
- Safe Browsing is enabled.
- Only the exact `http://127.0.0.1:<port>` origin can load in the WebView.
- Android cleartext networking is denied globally and permitted only for `127.0.0.1` by the network security configuration.

## Important runtime qualification

The upstream `--background` command starts a detached daemon. PRoot process-lifetime behavior on Android must be tested on physical ARM64 hardware before this bridge can be called production-ready. If the daemon does not survive the short-lived PRoot launcher process, use the upstream foreground `freehand web --json` mode under a managed long-lived PRoot process; do not patch the upstream FreeHand source.

PRoot is rootless userspace compatibility, not a kernel security boundary. The FreeHand agent can run commands with the permissions of the Android app process.
