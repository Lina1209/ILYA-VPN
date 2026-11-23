# Android Xray adapter implementation notes

Checked against AndroidLibXrayLite v26.11.9 and its pinned Xray-core dependency.

## Implemented in source

- `XrayCoreEngine` wraps the generated `libv2ray` Java API.
- `go.Seq.setContext(applicationContext)` is called before core initialization.
- `Libv2ray.initCoreEnv("", "")` is called once per process. The empty paths allow the binding's Android asset reader to use the GeoIP/GeoSite files packaged in the AAR.
- The controller is started with `CoreController.startLoop(configJson, tunFd)`.
- Start/stop calls run on `Dispatchers.IO` and are serialized by a coroutine mutex.
- Callback methods use the actual generated Java `long` return types.
- The engine does not log callback messages or profile secrets.
- `XrayConfigBuilder` emits a VLESS outbound, an Android TUN inbound, and a fixed physical-interface binding.
- Unencrypted VLESS profiles are refused by the config builder.
- Reality public keys are checked as URL-safe Base64 decoding to exactly 32 bytes.
- Reality over WebSocket is rejected because the pinned core supports Reality with TCP/RAW, XHTTP, and gRPC, not WebSocket.

## Android TUN descriptor and loop prevention

The pinned `proxy/tun/tun_android.go` implementation:

1. Reads the descriptor from `xray.tun.fd`.
2. Sets the application-provided descriptor non-blocking.
3. Duplicates the descriptor with `F_DUPFD_CLOEXEC`; the duplicate is owned and closed by Xray while the original remains owned by the Android service.
4. Requires an explicit physical interface name for outbound socket binding. Automatic interface selection is not supported by this Android implementation.
5. Uses `SO_BINDTODEVICE` to bind Xray outbound sockets to the selected physical interface, and rejects binding to the TUN interface itself.

Therefore, the Android service must discover the active physical network interface before establishing its VPN, pass that interface name to `VpnEngine.start`, and restart/rebind safely when the underlying network changes. The VPN must fail closed if no usable physical interface can be identified. It must not silently substitute `auto`.

## Current boundary

The engine adapter and configuration builder are implemented as source code, but the Android service does not yet create the TUN interface or invoke the adapter. No live VPN connection is claimed.

Remaining work:

- Implement the foreground `VpnService` start/stop lifecycle.
- Discover and monitor the underlying physical network and interface name.
- Establish IPv4/IPv6 TUN addresses, routes, and DNS policy.
- Start Xray only after the TUN descriptor and physical interface are validated.
- Tear down Xray before closing the original `ParcelFileDescriptor`.
- Add instrumentation/device tests for network changes, IPv4, IPv6, DNS, and failure recovery.
- Verify the actual generated config with the pinned core on an Android device.

## Protocol compatibility notes

- The pinned Xray simplified VLESS outbound accepts top-level `address`, `port`, `id`, `encryption`, and optional `flow`.
- Reality's current configuration uses `realitySettings.password`; the pinned source maps that value to the internal public key and validates its 32-byte decoded length.
- WebSocket uses `wsSettings` with optional `path` and `host`.
- gRPC uses `grpcSettings.serviceName` and optional `authority`; TLS ALPN is set to `h2`.
- The parser accepts a deliberately limited transport set: TCP, WebSocket, and gRPC. XHTTP and other transports are not enabled by this adapter.

This document records implementation facts and outstanding verification, not a production-readiness claim.
