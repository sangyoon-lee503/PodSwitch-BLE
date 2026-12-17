# Credits and notices

- [PodSwitch](https://github.com/Felip6499/PodSwitch/tree/967e9727cd509777cfd688ef1fe28f9db38bb1ad) by Felip6499 provides the original application, artwork and switching logic. The [MIT notice](LICENSE) is also packaged as `assets/PodSwitch-LICENSE.txt` in Android builds. The Android changes in this preview use the same license.
- The [Gradle 8.9](https://github.com/gradle/gradle/tree/v8.9.0) wrapper scripts and JAR are build tools. See the distribution's [license file](third-party/gradle/LICENSE) and [notice](third-party/gradle/NOTICE). The distribution checksum is pinned in [wrapper settings](android/gradle/wrapper/gradle-wrapper.properties).
- Android, Jetpack Compose, Kotlin, JUnit and Robolectric dependencies resolve during a build. See [app dependencies](android/app/build.gradle.kts) and [plugin versions](android/build.gradle.kts). This source preview does not distribute an APK. Review the resolved runtime dependency licenses and include applicable notices before a binary release.

This fork is maintained independently. Product names identify the devices and software used for testing.
