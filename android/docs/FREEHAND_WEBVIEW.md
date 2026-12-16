# Original FreeHand WebView integration

The Android client runs and displays the **unmodified upstream FreeHand web application**. It does not
rebuild the web UI or modify the Python agent.

## Upstream process contract

Do not supervise `freehand web --background` from Android. Upstream intentionally starts a detached
session with `subprocess.Popen(..., start_new_session=True)`, prints a JSON result and exits. A
detached guest process cannot be managed reliably after its PRoot tracer exits.

Android instead runs the original hidden upstream command:

```sh
freehand web --daemon
```

This enters the same upstream `daemon.serve()` implementation but stays in the foreground under
PRoot. The PRoot process therefore remains the supervisor for the Linux server. With the guest
environment's `HOME=/root`, upstream publishes its authoritative state at
`/root/.freehand/web.json` (private mode 0600). The state includes the authenticated URL/token and
server metadata.

The Android launcher:

1. Rejects symlinks in the Debian rootfs path leading to `web.json` and bounds the state-file size.
2. Parses the upstream URL and accepts only HTTP on `127.0.0.1`, an explicit valid port, the root path,
   and the single non-empty `token` query parameter.
3. Sends authenticated `GET /api/ping` before displaying the page.
4. Adopts an already healthy server after a UI recreation instead of starting a duplicate.
5. Stops through upstream authenticated `POST /api/shutdown`. Upstream atomically refuses with HTTP
   409 while a task is busy; Android does not force-stop a busy server.
6. Waits for the supervised process to exit and verifies that the loopback server no longer responds.

The URL and bearer token are never added to provisioning logs, UI status text or persistent Android
preferences.

## WebView restrictions

- JavaScript and DOM storage are enabled because the original upstream UI requires them.
- File/content access, file-URL universal access, mixed content and WebView debugging are disabled.
- Safe Browsing is enabled.
- The main WebView only loads the exact authenticated loopback origin.
- Ordinary external HTTP(S) links are opened by Android.
- User-initiated `target=_blank` / `window.open` requests are intercepted using a temporary
  JavaScript-disabled WebView and handed to Android's browser. Non-user-initiated popups are rejected.
  This supports the original web UI's OAuth sign-in links without loading third-party pages inside
  the authenticated FreeHand WebView.
- Android cleartext networking is denied globally and permitted only for `127.0.0.1`.

## Lifecycle limitations and qualification

The server is currently supervised by PRoot in the Android app process. It can survive navigation
between app screens and can be rediscovered after UI recreation, but it is **not yet owned by a
dedicated Android foreground service**. Android may reclaim the app process while it is backgrounded,
which can stop the server. A user-visible foreground service with explicit stop controls and restart
recovery is a remaining milestone.

CI run 49744078185 validated the upstream foreground daemon under Debian ARM64 QEMU: state-file
publication, authenticated ping, busy-aware authenticated shutdown, process exit and state-file
cleanup. It does not validate PRoot tracing or Android WebView behavior. Physical ARM64 device tests
must still verify PRoot startup, WebView navigation, OAuth browser handoff, background lifecycle and
shutdown.

PRoot provides userspace compatibility, not a kernel security boundary. FreeHand commands run with
the permissions and network access available to the Android app process.
