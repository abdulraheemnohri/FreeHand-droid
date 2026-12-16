# Architecture Decisions

## 2026-12-16 — Keep Android integration outside FreeHand source

The Android app is a sibling project under `android/`. FreeHand remains an upstream installation
inside the Linux root filesystem. This avoids modifying the model-facing prompt, agent loop, tool
definitions, providers or CLI behavior.

## 2026-12-16 — Debian ARM64 with rootless PRoot

The initial Android profile targets Debian ARM64 through PRoot because Android does not expose a
general-purpose Linux VM to ordinary apps. PRoot provides userspace compatibility, not kernel
virtualization or a security sandbox.

## 2026-12-16 — No simulated terminal

The app must never display a fake shell or report Linux as running without a verified rootfs and
native launcher. UI placeholders must state that the runtime is unavailable.


## 2026-12-16 — Keep the FreeHand server attached to its PRoot supervisor

The upstream `--background` option intentionally detaches a guest process and exits. PRoot must
remain the tracer for guest processes, so Android runs the original upstream `freehand web --daemon`
server mode in the foreground instead. The server's own `web.json` and authenticated
`/api/ping` / `/api/shutdown` endpoints remain authoritative. A dedicated Android foreground
service is still required for guaranteed server persistence while the app UI is backgrounded.
\n## 2026-12-16 — Keep the long-running server in a dedicated foreground service\n\nThe Activity must not own the PRoot tracer because Android can reclaim an Activity while the user\nswitches apps. A dedicated non-exported foreground service now owns the server process and exposes\na persistent notification with a stop action. The server is a user-started local agent/web service,\nso Android 14+ declares `specialUse` with an explicit manifest subtype rather than using `dataSync`\nfor a potentially long-lived process. This does not guarantee survival after force-stop, reboot,\nOEM process killing, or battery-policy intervention; device qualification remains required.\n