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

The pinned parser supports the simplified outbound form with `address`, `port`, `id`, `flow`, and `encryption` directly inside the VLESS outbound `settings`. The current builder's simplified shape is therefore intentional; it should not be rewritten to the older `vnext/users` form without a compatibility reason.

### Android TUN

The pinned TUN configuration supports `mtu` and `autoOutboundsInterface`. On Android, Xray consumes the externally supplied TUN file descriptor. A concrete physical interface name is required for outbound-interface binding on Android; automatic interface selection is not supported by the Android TUN implementation. The service therefore supplies the physical interface name it discovered before starting Xray.

This binding is important to prevent Xray's own server connections from looping back into the VPN TUN. If the physical interface cannot be bound, the connection should fail rather than silently use an unbound route.

### Traffic routing

The builder explicitly adds a field routing rule from inbound tag `android-tun` to outbound tag `vless-proxy`. Xray otherwise uses the first outbound as its fallback when no routing rule matches; the explicit rule makes the intended full-tunnel path auditable and testable. Android supplies DNS servers on the VPN interface, so DNS packets arriving through TUN are also forwarded through the VLESS outbound as ordinary UDP/TCP traffic. This is a configuration-level expectation, not proof against DNS leaks; device-level packet tests remain mandatory.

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

These tests validate generated JSON structure only. They do not prove that a live server connection succeeds, that Android accepts the native TUN FD, or that DNS/IPv4/IPv6 traffic is leak-free. Those still require a successful CI build and real-device testing.
