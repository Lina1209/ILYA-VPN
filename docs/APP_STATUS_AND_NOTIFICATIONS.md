# Connection status and notification behavior

## Current UI behavior

The Compose screen receives status broadcasts only while the screen is composed. The current status is held in UI memory and resets to the initial label after activity/process recreation.

The service sends status updates for startup, Xray-core startup, failure, cancellation, and disconnect. The UI registers its receiver and queries the service's authoritative current status when the screen is composed; the service replies with its in-memory status. This improves restoration while the service remains alive, but it is not durable state across service/process death.

The success label is deliberately **“Туннель запущен; связь с сервером не проверена”**. In the pinned AndroidLibXrayLite source, `StartLoop` builds and starts the Xray core and reports that the core is running. It does not establish that the remote VLESS server has completed a successful handshake or that user traffic has passed through it. A future connectivity probe must be implemented and tested before the UI can claim server reachability.

The service notification is the ongoing foreground-service notification. It reports the Xray startup boundary honestly and is not a packet-level connectivity or leak test.

## Android 13+ notification permission

The app declares `POST_NOTIFICATIONS` but does not currently request it at runtime.

Android documentation states that this permission is not required to launch a foreground service; the service must still supply a notification. If permission is denied on Android 13+, foreground-service notices are not shown in the notification drawer, although the system still shows them in the active-apps/Task Manager interface.

Do not make notification permission a false prerequisite for VPN consent or tunnel startup. Explain to users that allowing notifications makes the ongoing VPN status easier to see.

## Release improvements

Before release:
1. Add a permission explanation and optional runtime request for notifications on Android 13+.
2. Ensure VPN startup can proceed safely if notification permission is denied, subject to Android foreground-service rules.
3. Add an authoritative status query or state restoration mechanism for activity recreation.
4. Distinguish connecting, connected, disconnecting, disconnected, and failed states.
5. Never restore a stale "connected" label after process death without checking the actual service/core state.
6. Test app backgrounding, activity recreation, process termination, notification permission allow/deny, and Android system disconnect.

## References

- Android notification runtime permission: https://developer.android.com/develop/ui/compose/notifications/notification-permission
- Android 13 behavior changes: https://developer.android.com/about/versions/13/behavior-changes-13
