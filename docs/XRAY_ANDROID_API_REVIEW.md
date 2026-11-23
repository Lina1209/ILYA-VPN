# Xray Android API review (pinned source)

Reviewed: 2026-11-23

Pinned upstream:
- Repository: https://github.com/2dust/AndroidLibXrayLite
- Commit: `b5a377087e74eaa34e86718710b04c50f4b767f5`
- Source files reviewed: `libv2ray_main.go`, `libv2ray_android.go`, `libv2ray_utils.go`, `README.md`, and `go.mod`.

This is a source-level review of the pinned Go API. It is not a verification of generated Java/Kotlin signatures in the published AAR.

## Confirmed exported API

From `libv2ray_main.go`:

- `InitCoreEnv(envPath string, key string)`
- `NewCoreController(s CoreCallbackHandler) *CoreController`
- `(*CoreController).StartLoop(configContent string, tunFd int32) error`
- `(*CoreController).StopLoop() error`
- `CheckVersionX() string`
- `(*CoreController).QueryAllOutboundTrafficStats() string`
- `(*CoreController).MeasureDelay(url string) (int64, error)`
- `MeasureOutboundDelay(configContent string, url string) (int64, error)`
- `FetchTlsCertSha256(requestJSON string) string`
- `FetchQuicCertSha256(requestJSON string) string`

The callback interface in source is:

- `Startup() int`
- `Shutdown() int`
- `OnEmitStatus(status int, message string) int`

The optional process-routing API in `libv2ray_android.go` is:

- `ProcessFinder.FindProcessByConnection(network, srcIP string, srcPort int, destIP string, destPort int) int`
- `(*CoreController).RegisterProcessFinder(finder ProcessFinder)`

Generated Java method names, package, callback adapter shape, nullability, and Go error mapping must still be read from the exact release AAR / sources JAR. Do not write Kotlin imports against guessed signatures.

## TUN descriptor behavior confirmed in source

- `StartLoop` sets the process environment variable `xray.tun.fd` to the supplied integer descriptor before starting the core.
- The source comment explicitly defines descriptor `0` as “do not use TUN”.
- It then parses the JSON configuration, creates the Xray core instance, and starts it.
- `Startup()` and `OnEmitStatus(0, "Started successfully, running")` are called after `coreInstance.Start()` returns successfully.
- `StopLoop()` shuts down the core and calls the shutdown/status callbacks when the controller is running.

This confirms the intended direct TUN-FD handoff in this binding. It does not prove that the app's complete Android routing, DNS, IPv6, or socket-loop-prevention design is correct.

## Android lifecycle requirements for our adapter

1. Request the user's Android VPN consent through `VpnService.prepare()`.
2. Establish the TUN interface with `VpnService.Builder.establish()`.
3. Keep the returned `ParcelFileDescriptor` alive for the entire Xray run.
4. Pass its actual file descriptor to the verified generated binding; do not pass the descriptor wrapper or a made-up value.
5. Ensure Xray's own outbound sockets use the underlying network and cannot be routed back into the same TUN. This needs an explicit, tested socket/network strategy; do not assume that passing the TUN FD solves it.
6. Stop Xray before closing the TUN descriptor. Handle partial startup failure and service destruction safely.
7. Treat callbacks and core startup as engine lifecycle signals, not proof that a remote server is reachable. Add a separate bounded connectivity check.
8. Never log the VLESS UUID, full share URI, Reality private key, subscription URL, or other credentials.

## Process routing

The optional process finder is intended to support UID-based routing. It is not required for the first all-apps tunnel. If per-app routing is later added, implement and test it separately; Android's connection-owner lookup has timing/permission constraints and can fail before a connection is fully established.

## Security and implementation cautions

- `InitCoreEnv` changes process-wide environment and filesystem behavior. Initialize once in a controlled location, not on every connect attempt.
- The second `InitCoreEnv` argument sets an XUDP base key. Do not invent or hardcode a key; determine whether the selected configuration requires one.
- `QueryAllOutboundTrafficStats` resets counters as it reads them; don't call it as a passive, high-frequency observer without accounting for that behavior.
- `MeasureDelay` uses the running core instance. Guard against calls before startup and after shutdown.
- Source-level API review is not a binary integrity review. Independently verify the release AAR checksum, inspect its ABIs and generated API, and review its LGPL-3.0 obligations before packaging.

## Current decision

The source API shape is now documented. The Kotlin adapter is still intentionally not implemented because the generated Java API and actual AAR contents have not yet been independently inspected. No successful build, VPN connection, traffic forwarding, or leak test is claimed.
