# Physical-device DNS, IPv4 and IPv6 verification plan

## Purpose

This checklist is a release gate, not a claim that the current implementation is leak-free. Run it on physical Android devices with a controlled VLESS server and a test network whose packet flow and DNS resolver logs can be inspected.

Record device model, Android version, build commit, network type, server region, date, and the result of every case. Do not include private VLESS links, UUIDs, keys, or subscription URLs in screenshots or reports.

## Test setup

- Install the exact debug/release candidate APK built by CI and record its commit SHA-256.
- Use a VLESS endpoint controlled by the project owner. Confirm its TLS/REALITY certificate and server logs independently.
- Prepare a controlled DNS resolver or a test domain with unique query labels so requests can be identified in resolver logs.
- Capture packets at the physical network gateway and, where possible, at the VPN server. Filter for the device's physical IP and the VLESS endpoint.
- Keep Android's Always-on VPN / Block connections without VPN setting disabled for the first baseline tests; repeat critical cases with lockdown enabled.
- Use a second independent IP/DNS observation endpoint only as supplemental evidence. Public leak-test websites alone are not sufficient evidence.

## Required cases

| Case | Procedure | Expected result |
|---|---|---|
| IPv4 full tunnel | Connect, then request an IPv4-only test endpoint | Device traffic exits through the VLESS server; gateway sees only the encrypted connection to the VLESS endpoint, not direct test traffic |
| IPv6 full tunnel | Connect on a dual-stack network, request an IPv6-only endpoint | IPv6 traffic either exits through the VLESS server or is unavailable; it must not escape directly |
| VLESS endpoint bootstrap DNS | Connect using a profile whose VLESS server address is a hostname; capture from before tapping Connect | Identify the resolver and network used for the proxy-hostname lookup. Record this separately from user DNS; do not assume it is tunneled. Repeat after disconnect/reconnect and compare with an IP-literal endpoint retaining the correct TLS/REALITY SNI. |
| DNS over UDP | Resolve a unique test name while connected | Resolver sees the query arriving through the VPN server path; physical access network does not see a direct DNS query from the device |
| DNS over TCP | Force a TCP DNS query to the configured resolver | Same tunnel-only expectation as UDP |
| IPv6 DNS | Resolve through the configured IPv6 DNS address | No direct IPv6 DNS packet escapes the physical interface |
| Startup window | Capture packets from tapping Connect until connection is confirmed | No user traffic escapes directly before the tunnel is established; if that cannot be guaranteed, require Android lockdown for the release profile |
| Disconnect | Disconnect while generating test traffic | Traffic stops or follows the documented Android lockdown behavior; it must not silently continue outside the tunnel |
| Wi-Fi loss | Disable Wi-Fi while connected | Service reports safe disconnect; no direct traffic escapes over another interface during transition |
| Wi-Fi to mobile | Switch to mobile data while the original Wi-Fi remains available | The current implementation may stop the tunnel; it must not keep using a stale interface or leak direct traffic |
| Xray failure | Stop/crash the native core in a controlled test build | VPN does not report Connected; traffic is blocked or remains under Android lockdown |
| Android service/process death | Terminate the app/service in a controlled test | Record Android's actual behavior with and without lockdown; no leak-free claim unless packet capture proves it |
| Reboot with lockdown | Enable Always-on VPN and Block connections without VPN, then reboot | Device traffic remains blocked until Android has an active VPN, then uses the tunnel |

## Evidence and pass criteria

For every test, retain:

1. Android logcat around the test (redact personal data and all connection credentials).
2. Gateway packet capture showing whether direct DNS or user traffic escaped.
3. VPN server packet capture or access logs showing expected traffic arrival.
4. DNS resolver logs for unique test labels.
5. Screen recording or screenshots of app status and Android VPN/lockdown settings.

A case passes only when the observed packet path matches the expected result. A successful UI status, a successful build, or a public leak-test website result alone is not enough.

## Current limitations

- The app does not implement its own independent kill switch. Android's **Block connections without VPN** is the available system-level lockdown control and must be enabled/tested separately.
- Seamless Wi-Fi/mobile handover is not implemented; the service is designed to stop when the selected physical network changes or is lost.
- DNS is configured through Android's VPN interface and routed through the Xray TUN inbound. This routing design still needs packet-level verification.
- App exclusions/allowlisting are not implemented.
- Do not advertise “zero leaks”, “anonymous”, or “undetectable”. Publish only the specific device/OS test results actually obtained.
