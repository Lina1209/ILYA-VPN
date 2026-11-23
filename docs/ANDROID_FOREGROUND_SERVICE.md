# Android foreground VPN service eligibility

## Current manifest choice

The VPN service declares:

- `android:foregroundServiceType="systemExempted"`
- `FOREGROUND_SERVICE`
- `FOREGROUND_SERVICE_SYSTEM_EXEMPTED`

This is not a general-purpose exemption for arbitrary background work. Android documents active VPN apps configured through the system VPN settings as an eligible use case for this foreground-service type.

The app must obtain Android VPN consent through `VpnService.prepare()` and establish its VPN through the platform `VpnService` flow. Do not reuse this service type for unrelated background tasks.

## Platform caveats

- Android 14 and later enforce foreground-service type eligibility at runtime. A successful Gradle build does not prove the runtime eligibility path on every device.
- Verify on physical devices across the supported Android range, including Android 14 and 15, that the system consent flow completes and the service can enter foreground state before and after TUN establishment.
- Record any `ForegroundServiceTypeNotAllowedException`, foreground-start restriction, notification, or vendor-specific battery-management behavior.
- Android 13 and later may require notification permission for normal notification visibility. The VPN service must still handle the permission being denied without falsely reporting a connected state.

## Release gate

Before release, test:
1. First launch and VPN consent.
2. Starting the foreground service after consent.
3. Establishing and revoking the VPN.
4. Returning the app to background while connected.
5. Disconnecting from the app and from Android system VPN settings.
6. Notification permission granted and denied.
7. Android 14+ runtime behavior on at least one physical device.

The manifest declaration and CI compilation are necessary but are not device-level proof of compliance or successful operation.
