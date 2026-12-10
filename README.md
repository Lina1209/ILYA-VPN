# ILYA VPN

**ILYA VPN — Lina1209 Mirror Studio**

An Android VPN client built around Android `VpnService` and a pinned Xray-based VLESS engine.

## Implemented in the current development branch

- Jetpack Compose connection UI and VLESS profile input.
- Android VPN permission flow and foreground `VpnService` lifecycle.
- VLESS parsing and validation for TCP, WebSocket and gRPC, with TLS or REALITY.
- Pinned AndroidLibXrayLite/Xray dependency fetched by CI and verified by SHA-256.
- Android-owned IPv4/IPv6 TUN interface, DNS configuration and explicit TUN-to-VLESS routing.
- Physical upstream monitoring and fail-closed teardown when the selected network is lost.
- Encrypted local profile persistence using AES-GCM with a non-exportable Android Keystore key; service recreation attempts to rebuild the tunnel from the saved profile.
- Xray startup and proxy-path reachability diagnostics. The UI distinguishes tunnel startup from a verified internet connection through the proxy.
- Unit tests for profile parsing, Xray configuration and safe failure classification.

## Verification status — not a production release yet

The latest recorded Android CI run on the development branch passed dependency verification, unit tests and debug APK assembly. The main branch CI also passed. These results prove compilation and the automated tests only.

**A successful live VLESS connection on a physical Android device has not yet been confirmed.** The previous device test reached Android TUN/Xray startup and failed at the TUN descriptor stage. A later diagnostic build improves error classification but does not itself repair the native failure.

Before release, test the exact candidate APK against a controlled VLESS server on a physical Android device. Confirm:
- Android accepts the TUN descriptor and Xray establishes the connection.
- The in-app proxy-path reachability check succeeds and real traffic passes through the VLESS server.
- IPv4, IPv6, UDP/TCP DNS and VLESS endpoint hostname bootstrap behavior using packet captures and resolver/server logs.
- Startup, disconnect, Wi-Fi loss, process termination, reboot and Android Always-on VPN / Block connections without VPN behavior.

A green CI run, successful JSON parsing, Xray startup callback or “tunnel started” message is not proof of end-to-end connectivity or leak protection.

## Known limitations

- Seamless Wi-Fi/mobile handover is not implemented; the selected upstream loss stops the tunnel.
- An independent app-level kill switch is not implemented. Android's system lockdown is separate and must be enabled and tested by the user.
- App exclusions/split tunneling are not implemented.
- Packet-level DNS/IPv4/IPv6 leak verification and release signing remain release gates.
- Android 14+ foreground-service eligibility and behavior must be checked on supported physical devices.

See `docs/DEVELOPMENT_STATUS.md`, `docs/LEAK_PROTECTION.md` and `docs/PHYSICAL_DEVICE_LEAK_TEST_PLAN.md`.

## Security principles

- Never commit VLESS subscription links, UUIDs, private keys, passwords, signing keys or other secrets.
- Keep server credentials out of source code, screenshots and logs.
- Publish only device/OS test results that have actually been observed.
- Do not claim that the app bypasses every restriction, is anonymous, undetectable or leak-free without evidence.

## Build

The pinned Xray AAR is fetched and verified by CI. For a local Android build:

```bash
bash scripts/fetch-xray-aar.sh
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

The binary `app/libs/libv2ray.aar` is intentionally not committed to Git.

## Branding

ILYA VPN — Lina1209 Mirror Studio
