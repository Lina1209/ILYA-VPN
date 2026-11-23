# DNS, IPv6 and traffic-leak protection

## Current implementation status

ILYA VPN currently creates an Android `VpnService` interface with default IPv4 and IPv6 routes and explicit IPv4/IPv6 DNS servers. The Xray configuration uses the selected physical interface for its own outbound sockets to reduce the risk of routing those sockets back into the VPN. This is interface binding inside Xray, not Android `Network.bindSocket`; accordingly, the service does not call `VpnService.setUnderlyingNetworks()`, which Android documents for VPN channels explicitly bound to a `Network` object.

These source-level settings are not proof that DNS or user traffic cannot leak. A successful build is not a device-level leak test.

## Android system lockdown (recommended for testing)

For the strongest available Android-side fail-closed behavior, the user should enable the operating system's VPN lockdown controls after installing the app:

1. Open Android Settings.
2. Open Network & internet (the exact label varies by manufacturer).
3. Open VPN, then the settings/gear icon next to ILYA VPN.
4. Enable **Always-on VPN**.
5. Enable **Block connections without VPN**, if Android offers this option.

When lockdown is enabled, Android blocks network traffic that would otherwise bypass the selected VPN. The user must understand that internet access may stop when ILYA VPN is disconnected or unavailable. Menu names and availability vary by Android version and device manufacturer.

ILYA VPN must not claim this protection is active unless the operating system confirms the user's configuration; this project currently does not read or display that confirmation.

## Required device verification before release

Test on physical Android devices and record OS version, manufacturer, and result for each case:

- IPv4 traffic while connected and disconnected.
- IPv6-only and dual-stack networks.
- DNS queries over UDP and TCP, including IPv6 DNS.
- Wi-Fi loss, mobile-data loss, and Wi-Fi-to-mobile handover.
- Xray process failure and Android service termination.
- Reboot with Always-on VPN and Block connections without VPN enabled.
- App excluded/bypassed behavior (not yet implemented).

Use a controlled test server and independent DNS/IP leak test endpoints. Capture packet traces on a controlled network where possible. Verify that no traffic escapes outside the tunnel during startup, failure, disconnect, and handover.

## Known limitations

- Seamless Wi-Fi/mobile handover is not implemented. The current service stops the tunnel when its selected physical network is lost.
- App-level kill-switch behavior is not implemented. Use Android's system lockdown setting for testing.
- DNS routing, IPv6 handling, and Xray TUN behavior still require real-device packet-level validation.
- The UI now queries the VPN service for its current status when the screen opens. This improves status restoration but is not an independent packet-level proof that traffic is flowing.
- The service monitors the selected non-VPN internet network with a NetworkRequest callback and fails closed when that exact upstream is lost or loses internet capability. This avoids confusing the app's default network with the VPN overlay, which Android documents may itself be a virtual VPN network. A second available network does not trigger an automatic handover; seamless Wi-Fi/mobile handover is not implemented. Delayed callback events are guarded by a connection-generation token. Runtime behavior still requires device testing.
- Do not describe ILYA VPN as leak-proof until all device tests above pass.

## Release gate

A release candidate must have:
1. Passing CI build and unit tests.
2. Successful connection tests against a controlled VLESS server.
3. Packet-level IPv4, IPv6, and DNS leak tests.
4. Failure/recovery tests with Android lockdown enabled and disabled.
5. Documented device/OS test results.
