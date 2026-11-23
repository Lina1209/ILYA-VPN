# Xray Android integration findings

Checked against the upstream source on 2026-11-23.

Upstream projects:
- Android binding: https://github.com/2dust/AndroidLibXrayLite
- Xray TUN documentation: https://github.com/XTLS/Xray-core/blob/main/proxy/tun/README.md

## Confirmed Android binding API

The upstream `libv2ray_main.go` currently exposes:

- `InitCoreEnv(envPath, key)`
- `NewCoreController(callbackHandler)`
- `CoreController.StartLoop(configContent, tunFd)`
- `CoreController.StopLoop()`
- `CheckVersionX()`

The current `StartLoop` signature accepts the TUN file descriptor as an `int32` and sets the `xray.tun.fd` environment variable before starting Xray. The callback interface currently includes `Startup()`, `Shutdown()`, and `OnEmitStatus(int, string)`.

This is important: the upstream Android binding already has a direct TUN-FD handoff. We should not automatically add a separate tun2socks library unless a verified feature requirement proves it is needed.

## TUN integration model

Android's `VpnService.Builder.establish()` returns a ParcelFileDescriptor. Its file descriptor can be passed to the Xray binding's `StartLoop(configContent, tunFd)`, after the VPN interface is established and the descriptor is valid.

Xray's TUN documentation describes Android support through the same `xray.tun.fd` / `XRAY_TUN_FD` mechanism. It also warns that routing Xray's own outbound sockets back into the TUN can create a network loop. The Android routing/interface-binding behavior therefore needs explicit implementation and device testing.

## Active-core connectivity probe

The pinned Android binding exposes `CoreController.MeasureDelay(url)`. It sends an HTTP request through the running Xray core's own `core.Dial` path and accepts HTTP 200/204 responses. The Android adapter now uses this method after `StartLoop` to distinguish a started tunnel from a successful end-to-end request through the configured outbound. The check targets `https://cp.cloudflare.com/generate_204` and has a 12-second timeout with up to two attempts in the upstream implementation. A failed probe does not disconnect the tunnel; it reports that internet reachability was not verified. This is an application-level reachability check, not a packet-capture leak test and not proof that every app's traffic is routed correctly.

## What remains unverified

- Runtime behavior of the generated Java/Kotlin API on supported physical Android devices.
- Callback timing and shutdown behavior under real connection loss and Android lifecycle events.
- Whether the chosen Xray configuration and release have every required TUN option enabled.
- Correct Android physical-network binding / loop prevention for the target Android versions.
- DNS and IPv6 behavior, app exclusion/allowlisting, reconnect, and clean shutdown.
- Actual end-to-end packet flow on physical devices and multiple network types.

## Safe next implementation sequence

1. Pin a specific upstream release/commit; do not depend on a moving `main` branch.
2. Build the AAR from source in a reproducible Android CI environment and retain notices/licenses.
3. Inspect the generated AAR API before writing Kotlin imports or adapter code.
4. Add a narrowly scoped adapter around `CoreController` and its callback interface.
5. Add a VPN service lifecycle that establishes the TUN descriptor, starts the engine, and closes both resources on every failure/disconnect path.
6. Test packet forwarding, DNS, IPv4/IPv6, network switching, and leak/loop behavior on physical Android devices.
7. Only then enable a user-visible connected state.

## Current project status

The project pins AndroidLibXrayLite v26.11.9 and verifies the downloaded AAR against its published SHA-256 in CI. The generated API was inspected and the Kotlin adapter compiles in the successful CI baseline. This is still not proof of a working live tunnel: no real VPN session, native runtime behavior, or packet-level leak test has been confirmed on a physical Android device.
