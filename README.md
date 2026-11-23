# ILYA VPN

**ILYA VPN — Lina1209 Mirror Studio**

An Android VPN client project built around Android `VpnService` and a pinned Xray-based VLESS engine.

## Current implementation

The repository now contains:

- Android Compose connection UI and VLESS profile input.
- Android VPN permission flow and foreground `VpnService` lifecycle.
- VLESS link parsing and validation for TCP, WebSocket and gRPC profiles.
- TLS and REALITY profile mapping into the pinned Xray configuration.
- Android-owned TUN interface passed to the Xray core.
- Explicit TUN-to-VLESS routing and outbound binding to the selected physical interface.
- Physical upstream monitoring with fail-closed teardown when the selected network is lost or loses internet capability.
- CI checks that fetch the pinned Xray AAR, verify its SHA-256, run unit tests and assemble a debug APK.

## Verification status

A successful CI build proves that the source compiles and the automated unit tests pass. It does **not** prove that a live VPN server connection works on every device or that DNS, IPv4 and IPv6 traffic cannot leak.

Before a production release, the project still requires physical-device tests with a controlled VLESS server, packet-level DNS/IPv4/IPv6 verification, startup and failure testing, and Android Always-on VPN / Block connections without VPN testing. See:

- `docs/DEVELOPMENT_STATUS.md`
- `docs/LEAK_PROTECTION.md`
- `docs/PHYSICAL_DEVICE_LEAK_TEST_PLAN.md`
- `docs/XRAY_CONFIG_COMPATIBILITY.md`

Known limitations include no seamless Wi-Fi/mobile handover, no app-level independent kill switch, and no app-exclusion/allowlisting UI. Android system lockdown is a separate OS setting and is not currently detected by the app.

## Security principles

- Never commit VLESS subscription links, UUIDs, private keys, passwords, signing keys, or other secrets.
- Keep server credentials out of source code, screenshots and logs.
- Validate imported connection links before use.
- Do not claim that the app bypasses every restriction, is anonymous, or is undetectable.
- Publish only device/OS test results that have actually been observed.

## Build

The pinned Xray AAR is fetched and verified by CI. For a local Android build:

```bash
bash scripts/fetch-xray-aar.sh
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

The binary `app/libs/libv2ray.aar` is intentionally not committed to Git.

## Branding

ILYA VPN — Lina1209 Mirror Studio
