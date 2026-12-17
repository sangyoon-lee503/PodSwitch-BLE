# Testing the Android preview

Start with low volume and a non-sensitive audio clip. Enable only one switching app on the phone. Record the build, phone and earbud models, Android version, screen state, mode and chosen trigger. A connection request, the system accepting it and audible playback are three different observations.

## On a phone

| Scenario | Action | What to record |
| --- | --- | --- |
| Diagnostic alone | Turn switching off. Select the paired target. Run Check BLE signal with the earbuds in use, then again after 30 seconds in the closed case. | Address, name only, no match or error. First match time. The button itself must never connect. |
| Automatic with BLE enabled | Start with the earbuds playing from a computer. Pause that audio. Start a fresh clip on the phone. | Did audio reach the earbuds? Approximate time from Play to actual sound. Was any sound audible on the speaker? |
| Closed case | Close the case, wait 30 seconds and start new playback on the phone. | Count trials and unwanted prompts. If a prompt appears, note the status codes. Some models still advertise in the case. |
| Screen locked | With the phone locked, start playback using an available media control. Repeat with the screen on. | Record misses and differences. The on-screen diagnostic is separate. |
| Cancel | Stop playback immediately, disable switching during the scan, or change the target. | No later request from the canceled or invalidated check. |
| Repeat | Keep one clip playing. Then stop it fully and start another. | At most one automatic request per eligible start. No automatic retry after timeout. |
| Permissions | Deny Nearby devices, or turn Bluetooth off. | No automatic attempt. The diagnostic should indicate the missing prerequisite or error. |
| Ask me first | Allow notifications. Start playback, dismiss the prompt, then repeat and choose Connect. | No request until accepted. Verify actual audio separately. |
| Optional immediate mode | Explicitly disable the BLE check. Repeat the worn trial. Turn it back on after testing. | Compare latency. Prompts can return. No automatic fallback into this mode. |
| Return to computer | Stop phone playback. Start media on the computer with upstream PodSwitch enabled. | Record return separately. Android does not control the computer's switch. |

Space trials out to avoid Android scan throttling. Record counts as successes or prompts per number of starts. Keep an unmatched result distinct from a scan error. Omit private device identifiers from reports.

## Automated checks

From the Android directory, run the following with JDK 17 and Android SDK 35.

```sh
./gradlew --no-configuration-cache :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease
```

Without local signing configuration, the release APK is unsigned. Tests exercise decisions, cancellation, the 1,800 ms boundary, duplicate events, settings, Android scan options and launcher interactions using simulated data. Robolectric cannot verify RF reception, manufacturer-specific Bluetooth behavior, Android Keystore on physical hardware, power consumption or audible routing.
