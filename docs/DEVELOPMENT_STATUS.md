# Development status

## Implemented in the current development branch

- Android Gradle project configuration and Jetpack Compose connection screen.
- Android `VpnService` creates a full-route IPv4/IPv6 TUN interface and configures DNS resolvers.
- VLESS share-link parser for TCP, WebSocket and gRPC transports with TLS or REALITY validation.
- Pinned AndroidLibXrayLite/Xray engine adapter; the CI workflow fetches the AAR and verifies its SHA-256 before building.
- Xray configuration builder for simplified VLESS outbound, REALITY/TLS settings, physical-interface binding, and an explicit Android-TUN-to-VLESS routing rule.
- Foreground service status broadcasts and cleanup paths for connection failure, user disconnect, service destruction, and VPN permission revocation.
- Android 14+ VPN foreground service uses the documented `systemExempted` type for VPN apps configured through the system VPN settings.
- Unit tests for VLESS parsing and generated Xray configuration.
- Documentation for dependency pinning, API review, configuration compatibility, and leak-protection test requirements.

## Not yet verified

- The current GitHub Actions build and unit tests must complete successfully on the latest commit. Android's `systemExempted` eligibility must also be verified on Android 14+ devices with the app authorized/configured as a VPN.
- A real Android device must confirm the pinned AAR loads, accepts the TUN descriptor, and establishes a connection to a controlled VLESS server.
- IPv4, IPv6, UDP/TCP DNS, physical-network loss, process termination, and Android VPN lockdown behavior require packet-level/device testing.
- Seamless Wi-Fi/mobile handover, split tunneling, persistent profile storage, and release signing are not implemented.

## Release gate

Do not describe or distribute this development build as a proven, leak-free VPN until CI passes and the real-device network and failure tests above have been completed and recorded. A successful configuration parse or Xray start callback alone is not proof of end-to-end connectivity or leak protection.
