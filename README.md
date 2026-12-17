# PodSwitch BLE

[한국어](README.ko.md) · [How to test](TESTING.md) · [Privacy](PRIVACY.md)

An independent Android fork of [PodSwitch by Felip6499](https://github.com/Felip6499/PodSwitch). When playback starts on your phone, PodSwitch can try to move your Bluetooth headphones from a computer to the phone. This fork checks for a fresh Bluetooth Low Energy (BLE) signal before it makes that request.

**Why check first?** With the earbuds in their case, starting a video on the phone could trigger an unwanted Bluetooth prompt. A short scan can skip that request when the paired address is absent. The trade-off is a possible delay or a missed switch.

### Choose how to switch

| Setting | What happens on new playback |
| --- | --- |
| Ask me first | A notification lets you decide. Tapping Connect uses the upstream manual path. |
| Switch automatically, BLE check on | A matching address must appear before the 1.8-second deadline. One request at most, with no automatic retry. |
| Switch automatically, BLE check off | One immediate request. Use this option if your headphones do not advertise. Prompts may return. |

The app starts disabled, with **Ask me first** and **Media** selected. The BLE check is on by default for automatic switching. A timeout never turns it off. The separate **Check BLE signal** button works even when switching is off and never requests a connection.

### Try it

1. Pair the headphones with Android and your computer. Disable any other PodSwitch instance on the same phone. To switch back from your computer, use [upstream PodSwitch](https://github.com/Felip6499/PodSwitch) there.
2. Grant Nearby devices access and allow notifications for prompts. Select your headphones under **Target device**.
3. While the headphones are playing from the computer, tap **Check BLE signal**. Look for an address match. Repeat after closing the case. The check can take up to seven seconds.
4. Select **Switch automatically**, keep **Check BLE signal first** on and start with **Media** only. Enable switching. Pause the computer and start fresh playback on the phone at low volume. Check where the audio actually plays.

### What has been tested

A tester used a Galaxy Z Fold7, Galaxy Buds4 Pro and a MacBook Air. The early prototype missed the earbuds. With extended advertisements enabled, the diagnostic saw the paired address during use and no match in a closed-case trial. In everyday use with the v4 prototype, the tester reported that switching worked in both directions, the speed was acceptable and no unwanted connection prompts appeared while the earbuds were in the case. The tester did not count playback starts or measure latency.

This source preview adds bilingual UI and an explicit immediate mode. Long-term prompt frequency, latency, battery use, screen-off behavior, call routing and other models still need field testing. See the [test matrix](TESTING.md).

### Limits

- BLE advertisements indicate radio activity. They cannot prove that headphones are worn or ready for audio. Devices may rotate addresses, stop advertising or keep advertising inside the case.
- The automatic scan filters on the paired address. The diagnostic can also show a name-only match. A name alone never authorizes automatic switching.
- Android or the manufacturer can restrict scans or the non-public A2DP connection method used by upstream. A system acknowledgement does not prove successful audio routing. The first moments of playback may come from the phone speaker.
- Switching follows playback starts. There is no simultaneous audio, cross-device arbitration or guaranteed return after calls. Calls and notifications are optional triggers.

### Build from source

Android 12 or later (API 31+). Use JDK 17, Android SDK 35 and Build Tools 35.0.0. Set `ANDROID_HOME` to your SDK. The included Gradle 8.9 wrapper pins the distribution checksum.

```sh
cd android
./gradlew --no-configuration-cache :app:testDebugUnitTest :app:assembleDebug
```

On Windows use `gradlew.bat`. The first build downloads dependencies and an Android 15 runtime for Robolectric. The local debug APK is in `app/build/outputs/apk/debug/`. The application ID is `com.podswitch.blefork`. It installs separately from upstream and the private test builds. No signing key is included.

### Credits

Based on [PodSwitch at 967e972](https://github.com/Felip6499/PodSwitch/tree/967e9727cd509777cfd688ef1fe28f9db38bb1ad). This preview changes Android only. Use upstream for desktop builds. The underlying switching engine and app artwork come from upstream. See [LICENSE](LICENSE) for the MIT notice and [third-party notices](THIRD_PARTY.md) for build tooling.

The contributor identified the problem and tested the prototypes on physical devices. OpenAI Codex assisted with implementation, automated tests and documentation.
