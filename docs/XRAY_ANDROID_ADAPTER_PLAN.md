# ILYA VPN — Xray adapter implementation plan

Status: design gate; implementation is blocked on inspection of the exact generated Java API in the pinned AAR.

Pinned dependency: AndroidLibXrayLite v26.11.9, commit `b5a377087e74eaa34e86718710b04c50f4b767f5`.

## Why the Kotlin adapter is not written yet

The upstream Go source confirms the exported API, but gomobile generates Java classes and callback interfaces during the bind step. The exact generated package, class names, method signatures, error representation, and callback mapping must be read from the release's `libv2ray-sources.jar` or by reproducibly building the pinned source. The binary assets could not be retrieved in this execution environment, so no Kotlin imports or callback implementations are guessed.

## Adapter responsibilities

The eventual adapter should implement the app's `VpnEngine` contract and own:

- one initialized Xray environment per process;
- one controller instance per active VPN session;
- the established Android TUN descriptor for the full engine lifetime;
- callback-to-state mapping;
- bounded startup and shutdown handling;
- safe cleanup after partial startup failure;
- redacted error reporting (never include share links, UUIDs, keys, or subscription URLs).

The adapter must not claim connected merely because the service was started or a start request was issued. It should report engine startup only after the verified native callback, and the UI should distinguish engine-started from server-reachable.

## Required integration order

1. Inspect generated Java API and native ABI list from the exact pinned AAR.
2. Verify the AAR SHA-256 independently against the release metadata.
3. Review included license notices and satisfy LGPL-3.0 distribution obligations.
4. Add the AAR as a local dependency only after checks pass; record provenance and checksum.
5. Implement the Kotlin callback adapter using exact generated signatures.
6. Establish the Android TUN interface and retain its file descriptor while the engine is running.
7. Implement a tested underlying-network/socket-protection strategy to prevent Xray outbound traffic from looping into the TUN.
8. Stop the engine before closing the TUN descriptor, including cancellation and service-destruction paths.
9. Test DNS, IPv4, IPv6 policy, reconnect, network changes, and no-server/unreachable-server behavior on physical devices.

## Acceptance gates

- [ ] Exact generated Java API inspected from pinned artifact or reproducible build output.
- [ ] AAR checksum independently verified.
- [ ] Native ABIs inspected and compatible with supported Android devices.
- [ ] LGPL-3.0 notices and source/offer obligations reviewed for the chosen distribution model.
- [ ] Kotlin adapter compiles against the exact library.
- [ ] Unit tests cover callback states, startup failure, repeated stop, and partial initialization.
- [ ] Device test confirms traffic is forwarded and Xray sockets do not loop into the TUN.
- [ ] DNS and IPv6 behavior are measured; no unsupported leak-protection claim is made.
- [ ] UI never displays “connected” on service start alone.

## Current status

The adapter is not implemented. The AAR is not added to the app. No APK build, real VPN session, traffic-forwarding test, or leak test is claimed.

## Verified upstream API facts (Go source, not generated Java)

The pinned upstream package documentation and source expose these Go symbols:

- `InitCoreEnv(envPath string, key string)`
- `NewCoreController(handler CoreCallbackHandler) *CoreController`
- `CoreController.StartLoop(configContent string, tunFd int32) error`
- `CoreController.StopLoop() error`
- `CoreController.MeasureDelay(url string) (int64, error)`
- `CoreController.QueryAllOutboundTrafficStats() string`
- `CheckVersionX() string`

The callback contract in Go is:

- `Startup() int`
- `Shutdown() int`
- `OnEmitStatus(status int, message string) int`

The upstream source sets the process environment key `xray.tun.fd` from the descriptor passed to `StartLoop`; descriptor `0` means no TUN. The source loads the supplied JSON config, creates and starts the Xray core, then calls `Startup` and emits a successful-start status. This confirms a TUN descriptor handoff exists at the Go layer, but it does not prove Android routing, socket-loop prevention, DNS, or IPv6 safety.

References:
- Upstream pinned release: https://github.com/2dust/AndroidLibXrayLite/releases/tag/v26.11.9
- Upstream API package index: https://pkg.go.dev/github.com/2dust/AndroidLibXrayLite
- Upstream implementation: https://github.com/2dust/AndroidLibXrayLite/blob/b5a377087e74eaa34e86718710b04c50f4b767f5/libv2ray_main.go

The generated Java/Kotlin names and callback signatures remain unverified. Do not infer them from Go names or third-party examples.

## Generated Java API inspected from the pinned AAR

The v26.11.9 release AAR was downloaded in GitHub Actions and its SHA-256 matched the release metadata. The generated `classes.jar` was inspected with `javap -public`.

Verified Java package and types:

- Package: `libv2ray`
- `libv2ray.Libv2ray.initCoreEnv(String, String)`
- `libv2ray.Libv2ray.newCoreController(CoreCallbackHandler)`
- `libv2ray.Libv2ray.checkVersionX()`
- `libv2ray.CoreController.startLoop(String, int) throws Exception`
- `libv2ray.CoreController.stopLoop() throws Exception`
- `libv2ray.CoreController.measureDelay(String) throws Exception`
- `libv2ray.CoreController.queryAllOutboundTrafficStats()`
- `libv2ray.CoreController.getIsRunning()`
- `libv2ray.CoreController.registerProcessFinder(ProcessFinder)`

Generated callback interface:

- `long startup()`
- `long shutdown()`
- `long onEmitStatus(long status, String message)`

Generated `ProcessFinder` interface:

- `long findProcessByConnection(String network, String srcIP, long srcPort, String destIP, long destPort)`

Important mapping detail: gomobile's Java callback methods return `long`, not Go's source-level `int`; the controller's `startLoop` descriptor parameter is Java `int`. Start/stop surface Java exceptions. Kotlin adapter code must use these exact signatures and handle exceptions.

Verified native ABIs in this AAR:

- `armeabi-v7a`
- `arm64-v8a`
- `x86`
- `x86_64`

Inspection workflow:
https://github.com/Lina1209/ILYA-VPN/actions/runs/45201169846

The inspection report was uploaded as artifact `xray-aar-api-inspection-v26.11.9`. This validates the release binary's checksum, Java API surface, and packaged ABI names. It does not yet validate device execution, TUN routing, socket-loop prevention, DNS, or traffic forwarding.

### Android initialization detail verified from generated binding and pinned Go source

The AAR also contains the gomobile runtime class `go.Seq`, whose public API includes `setContext(android.content.Context)`. The Android adapter must set the application context before invoking APIs that may access Android assets.

The pinned Go implementation confirms:

- `InitCoreEnv(envPath, key)` sets Xray asset and certificate paths only when `envPath` is non-empty.
- The second argument sets `xray.xudp.basekey` only when non-empty. Do not invent or hardcode a key.
- The custom file reader falls back to Android assets when a requested filesystem path does not exist.
- `StartLoop(configJson, tunFd)` stores the descriptor in process environment variable `xray.tun.fd`; descriptor `0` explicitly disables TUN use.

Before writing the adapter, choose and document the asset directory strategy and verify whether this app needs to package any Xray assets/certificates. Initialize the gomobile context and core environment once per process, not once per reconnect.
