# Development status

## Implemented in the current development branch

- Android Gradle project and Jetpack Compose connection screen.
- Android `VpnService` creates a full-route IPv4/IPv6 TUN interface and configures DNS resolvers.
- VLESS share-link parser for TCP, WebSocket and gRPC transports with TLS or REALITY validation.
- Pinned AndroidLibXrayLite/Xray engine adapter; CI fetches the AAR and verifies its SHA-256.
- Xray configuration builder for the pinned simplified VLESS outbound form, REALITY/TLS, physical-interface binding and explicit Android-TUN-to-VLESS routing.
- Foreground service lifecycle, physical upstream monitoring, ordered cleanup and safe status reporting.
- Encrypted local VLESS profile persistence using AES-GCM and a non-exportable Android Keystore key; service recreation attempts to restore the saved profile and rebuild the tunnel.
- Xray proxy-path reachability probe after core startup. The app distinguishes a started tunnel from a verified connection through the proxy.
- Unit tests for VLESS parsing, generated Xray configuration and safe native failure classification.
- CI workflow that verifies the pinned Xray dependency, runs unit tests and assembles a debug APK.

## Automated verification recorded

- Development branch `fix/tun-startup-diagnostic-reasons`: GitHub Actions run #100 completed successfully; dependency verification, unit tests, debug APK assembly and artifact upload all passed.
- `main`: GitHub Actions run #101 completed successfully with the same checks.
- These are compile/unit-test/build results only. They are not physical-device or server-connectivity tests.

## Not yet verified — release blockers

- A physical Android device must confirm that the pinned native AAR loads and accepts the Android TUN descriptor.
- A controlled VLESS server connection must succeed, and real traffic must be verified through the proxy path.
- IPv4, IPv6, UDP/TCP DNS and proxy-hostname bootstrap DNS require packet-level tests.
- Startup, disconnect, physical-network loss, Xray failure, process termination, reboot and Android VPN lockdown behavior require device tests.
- Android 14+ foreground-service eligibility must be confirmed on supported devices.
- Release signing and a reproducible release APK are not yet verified.

## Known limitations

- Seamless Wi-Fi/mobile handover is not implemented. Loss of the selected physical upstream stops the tunnel rather than silently switching to another network.
- An independent app-level kill switch is not implemented. Android's **Always-on VPN** and **Block connections without VPN** are OS-level controls and must be enabled and tested separately.
- App exclusions/split tunneling are not implemented.
- Encrypted profile storage is implemented in the development branch, but recovery of a live connection after process death/reboot still requires device verification.

## Release gate

Do not describe or distribute this development build as a proven, leak-free production VPN until:
1. CI passes on the exact release commit.
2. A physical Android device connects to a controlled VLESS server.
3. Real traffic and the proxy-path reachability check succeed.
4. Packet-level IPv4, IPv6 and DNS tests pass.
5. Failure/recovery tests with Android lockdown enabled and disabled are recorded.
6. Release signing and the exact distributed APK are verified.

A successful configuration parse, Xray startup callback, UI status or CI build alone is not proof of end-to-end connectivity or leak protection.
