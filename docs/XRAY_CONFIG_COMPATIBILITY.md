# Xray configuration compatibility review

## Pinned source

The Android client uses the pinned AndroidLibXrayLite release documented in `docs/XRAY_DEPENDENCY_PIN.md`. Its Xray-core dependency is pinned to commit `676eaf66f8f0` (the full commit is recorded in the dependency pin document).

Source files reviewed from that exact Xray-core revision:

- `infra/conf/vless.go`
- `infra/conf/tun.go`

Upstream source links:
- https://github.com/XTLS/Xray-core/blob/676eaf66f8f0/infra/conf/vless.go
- https://github.com/XTLS/Xray-core/blob/676eaf66f8f0/infra/conf/tun.go

## Confirmed configuration shape

### VLESS outbound

The pinned parser supports both the simplified outbound form (`address`, `port`, `id`, `flow`, and `encryption` directly inside `settings`) and the explicit `vnext` / `users` form. The app uses the simplified form because it is directly documented and was the previously reviewed project format. The two forms must not be described as one valid and the other invalid for this pinned core.

### Android TUN

The pinned TUN configuration supports `mtu` and `autoOutboundsInterface`. On Android, Xray consumes the externally supplied TUN file descriptor. A concrete physical interface name is required for outbound-interface binding on Android; automatic interface selection is not supported by the Android TUN implementation. The service therefore supplies the physical interface name it discovered before starting Xray.

This binding is important to prevent Xray's own server connections from looping back into the VPN TUN. If the physical interface cannot be bound, the connection should fail rather than silently use an unbound route.

### Traffic routing

The builder maps the share-link transport `ws` to Xray's JSON transport name `websocket`; the pinned parser does not accept `ws` as a transport name. TCP maps to `tcp`, and gRPC maps to `grpc`. The builder explicitly adds a field routing rule from inbound tag `android-tun` to outbound tag `vless-proxy`. Xray otherwise uses the first outbound as its fallback when no routing rule matches; the explicit rule makes the intended full-tunnel path auditable and testable. Android supplies DNS servers on the VPN interface, so DNS packets arriving through TUN are also forwarded through the VLESS outbound as ordinary UDP/TCP traffic. This is a configuration-level expectation, not proof against DNS leaks; device-level packet tests remain mandatory.

### REALITY

The pinned configuration uses the `password` key for the client's X25519 public key in `realitySettings`. The builder maps the VLESS share-link `pbk` value to this field. The upstream documentation notes that this field was formerly named `publicKey`.

## Automated tests

`XrayConfigBuilderTest` checks:

- simplified VLESS outbound fields;
- explicit physical-interface binding, MTU, and TUN-to-VLESS routing;
- REALITY key, SNI, fingerprint, and short ID mapping;
- rejection of profiles without TLS or REALITY;
- rejection of invalid interface names;
- WebSocket and gRPC transport settings.

### VLESS server hostname bootstrap

The VLESS `address` may be a hostname. The current builder does not declare a dedicated Xray DNS server or an explicit outbound domain-resolution strategy for resolving that proxy endpoint. The exact bootstrap resolver path used by the pinned Android core and Android process must therefore be verified on a physical device; it must not be assumed to travel inside the established tunnel. A hostname lookup for the VPN server is distinct from user DNS traffic, but it can reveal the VPN endpoint being contacted to the access network.

For controlled testing, capture DNS traffic from before Connect is tapped through successful tunnel startup, using a profile whose VLESS address is a hostname. Record whether the lookup uses the Android/system resolver, which network carries it, and whether it repeats after reconnect. Where the server operator can provide a stable literal IP, an IP address in the VLESS endpoint together with the original TLS/REALITY `serverName` avoids this DNS bootstrap dependency. Do not remove SNI/REALITY server-name validation when doing so.

These tests validate generated JSON structure only. They do not prove that a live server connection succeeds, that Android accepts the native TUN FD, or that DNS/IPv4/IPv6 traffic is leak-free. Those still require a successful CI build and real-device testing.
