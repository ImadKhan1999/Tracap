# Tracap

A professional HTTP(S) traffic capture and debugging tool for Android (comparable to HttpCanary / Reqable), built with Kotlin and Jetpack Compose.

> Tracap is a developer/debugging tool intended for inspecting traffic **you own or are authorized to analyze** (your own apps, your own devices). It is not a tool for intercepting other people's traffic.

## Features

- **VPN-based capture** — a local `VpnService` + proxy intercepts HTTP/HTTPS without needing root.
- **TLS MITM** — on-the-fly per-host certificates signed by a locally generated root CA (BouncyCastle), TLS 1.2 & 1.3.
- **Protocol decoding** — HTTP/1.x, HTTP/2, WebSocket, Server-Sent Events, gRPC.
- **Traffic manipulation** — breakpoints, rewrite rules, mock responses, JavaScript scripting (Rhino), allow/block lists.
- **Optional root features** — systemless (Magisk) system-CA install, iptables-based capture, and runtime cert-pinning bypass for apps you are debugging. All root operations are **reversible, logged, and fall back silently** to non-root mode on any failure.
- **Rich UI** — real-time traffic list, tabbed request/response detail, search & filter, highlight rules, diff, saved sessions, settings.
- **Storage** — Room database, HAR import/export.

## Modules

| Module | Responsibility |
|--------|----------------|
| `:core` | VPN engine, proxy, TLS, certificates, protocol parsers, rules, root features |
| `:data` | Room database, repositories, HAR import/export, shared models |
| `:app`  | Jetpack Compose UI, navigation, DI wiring |

## Build

```bash
./gradlew assembleDebug
```

Requires JDK 17, Android SDK (compileSdk 35), minSdk 24.

## Safety contract for root features

Root features activate **only** when root is detected and the user explicitly enables them. They are strictly read-only or use reversible overlays:

- Never writes to the `/system` partition directly (Magisk systemless overlay / tmpfs only).
- Never touches bootloader, recovery, kernel, SELinux policy, or system processes.
- Every modification is whitelisted, logged, and undoable with one tap.
- Any failure falls back silently to the non-root equivalent.

## License

For personal/educational/authorized debugging use.
