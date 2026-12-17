# Privacy in the Android preview

PodSwitch BLE runs on the phone. Its manifest has no Internet, microphone, location, contacts or call-log permission. It includes no analytics or crash reporting service. Building from source can download dependencies on the developer's computer.

## What happens on the phone

- **Nearby devices.** Bluetooth Connect lets the app display paired devices, check the current output and request a connection to the selected device. The picker can display an address if the device has no name. Bluetooth Scan uses `neverForLocation`. The app does not derive physical location. Both permissions are checked for automatic switching, including immediate mode.
- **Automatic check.** On an eligible playback start the app can scan for the paired address for up to 1.8 seconds, including extended advertisements. There is no continuous BLE scan. A stale result, matching name alone or strong signal never enables a request.
- **Manual diagnostic.** While its screen is open, the diagnostic can receive nearby advertisements for up to seven seconds without a device filter. It compares addresses and exact advertised names in memory. The display can show match type, timing, advertisement type, counts or an error. Leaving the screen cancels the diagnostic. It does not request a connection. If enabled, the separate switching service can still respond to playback.
- **Playback detection.** Android provides playback state, audio categories and audio mode. These help distinguish media, calls and notification sounds, including alarms. The app does not record sound or read message text or phone numbers.
- **Notifications and startup.** A connected-device foreground service watches for playback when enabled. The ongoing notification and optional prompts can appear on the lock screen according to Android settings. The boot receiver can restart the service if previously enabled.

## What remains

Local preferences store the enabled state, mode, categories, BLE preference and an HMAC-SHA256 token for the paired target. The key lives in Android Keystore. This token allows the app to recognize the selection on this installation. The app does not write raw device names, addresses or packets to preferences, files or app logs. The last six service status codes and the diagnostic result are kept in memory. Android manages its own pairings, logs and system settings separately.

Disable switching to stop the service. Clear app storage or uninstall to remove saved preferences. For bug reports, share only the model, OS version, generic status, timing and outcome. Omit personal names, hardware addresses, packet captures and unredacted screenshots.
