# Persistent VPN profile and recovery

## Implemented behavior

- The last valid VLESS link is stored in app-private preferences encrypted with AES-GCM.
- The encryption key is generated and held by Android Keystore; it is not stored with the profile.
- The main screen restores the saved profile after an activity or app restart.
- The VPN service uses `START_STICKY` and attempts to rebuild the tunnel from the saved profile if Android recreates the service with a null start Intent.
- The manifest advertises Android's built-in Always-on VPN capability. The user must explicitly enable Always-on VPN in Android system VPN settings if automatic recovery after reboot is desired.
- Manual disconnect stops the service. It does not erase the saved profile.
- If the user clears app data or uninstalls the app, the profile and Keystore key are removed.

## Important Android limits

- Android and device manufacturers may stop background work or restrict automatic starts.
- Always-on VPN is controlled by Android Settings and requires the user to enable it. This app does not silently enable itself.
- A force-stop, revoked VPN permission, deleted app data, or a missing/invalid profile prevents automatic reconnection.
- Restoring a profile is not proof of connectivity. The service must establish a fresh tunnel and run its connection probe before showing a verified connection.

## Physical-device release checks

1. Save a VLESS profile, close and reopen the app, and confirm the field is restored.
2. Connect, press Home, lock the screen, and confirm the VPN notification remains.
3. Reopen the app and confirm the displayed state comes from the service, not a stale UI label.
4. Enable Android Always-on VPN for ILYA VPN, reboot, and confirm the system starts a fresh connection.
5. Test manual disconnect and confirm it remains disconnected.
6. Clear app data and confirm no stale profile or connected status is shown.
7. Repeat on Android 13, 14, and 15 devices where available, including vendor battery-management settings.

A successful CI build is not a substitute for these physical-device checks.
