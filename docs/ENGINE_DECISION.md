# Android VPN engine evaluation

Status: evaluation recorded; no native engine is bundled or started yet.

## Candidate A: Xray via AndroidLibXrayLite

Upstream: https://github.com/2dust/AndroidLibXrayLite

- The upstream repository builds an Android Go binding with gomobile.
- Its current source declares Xray-core as a dependency and documents a source-build workflow.
- The repository's LICENSE is GNU LGPL v3.
- This is a strong candidate for the VLESS / Reality profile already represented by the app's parser.

Important integration work remains:
- Build and pin a reviewed Android AAR for a specific upstream commit.
- Inspect the exact generated Java/Kotlin API before writing an adapter.
- Confirm the chosen Xray build's supported TUN mode.
- Implement and test the Android VpnService file-descriptor handoff and packet forwarding. A local proxy alone is not a VPN tunnel.
- Audit native ABIs, crash handling, shutdown, DNS, IPv6, and reconnect behavior.
- Preserve LGPL notices and meet the applicable source/relinking requirements before distributing an APK.

## Candidate B: sing-box via libbox

Upstream Android binding: https://github.com/singbox-android/libbox

- The Android binding README documents a Gradle/JitPack dependency and a separately published AAR.
- The binding repository's LICENSE is GNU GPL v3.
- It is a technically relevant alternative, but its copyleft obligations may affect how the whole distributed application must be licensed and supplied.

Do not add this dependency until the product's distribution/licensing approach is consciously chosen.

## Current direction

Prefer evaluating Xray through AndroidLibXrayLite first because it is directly aligned with the VLESS parser and has an LGPLv3 library license. This is a provisional engineering choice, not a claim that integration is complete or that every protocol feature is supported.

No engine artifact is downloaded, no unverified native binary is committed, and no dependency is added to Gradle in this step.

## Release gates

1. Pin an upstream commit and record its license and notices.
2. Reproducibly build the Android binding for supported ABIs.
3. Verify the generated API against the exact pinned build.
4. Demonstrate end-to-end packet forwarding on a physical Android device.
5. Verify IPv4, IPv6, DNS, disconnect cleanup, and failure behavior.
6. Only then expose a real Connect action in the UI.
