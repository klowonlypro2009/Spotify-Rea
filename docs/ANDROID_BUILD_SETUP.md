# Android build setup

This file records the initial toolchain chosen for the native Spotify REA project.

## Pinned toolchain

| Component | Version |
|---|---:|
| Android Gradle Plugin | 9.5.3 |
| Gradle distribution | 9.6.0 |
| JDK | 17 |
| Kotlin | 2.2.10 through AGP built-in Kotlin support |
| Android compile SDK | 36 |
| Android target SDK | 36 |
| Minimum Android SDK | 26 |
| Android SDK Build Tools | 36.0.0 |
| AndroidX Media3 ExoPlayer and Session | 1.11.1 |

AGP 9.5 provides built-in Kotlin support with its default Kotlin Gradle plugin version 2.2.10. The project intentionally does not apply the legacy `org.jetbrains.kotlin.android` plugin. The version catalog pins the Android plugin and Media3 dependency.

## Modules in the first scaffold

- `:app`: Android application and launcher activity.
- `:core:playback`: playback state model and initial Media3 adapter.
- App dependency `androidx.media3:media3-session`: service and controller APIs.

The `core/streaming`, `core/audio`, `data`, and `tests` directories remain planned areas and are not yet included as Gradle modules.

## Gradle wrapper note

The Gradle distribution is pinned in `gradle/wrapper/gradle-wrapper.properties`. The wrapper launcher scripts and wrapper JAR still need to be generated and committed before this repository can be built with `./gradlew` on a clean machine.

From a machine with Gradle 9.6.0 installed, generate the standard wrapper files from the repository root:

```bash
gradle wrapper --gradle-version 9.6.0 --distribution-type bin
```

Then commit the generated `gradlew`, `gradlew.bat`, and `gradle/wrapper/gradle-wrapper.jar`. Do not substitute a different Gradle version without rechecking AGP compatibility.

## First validation commands

After the wrapper files have been generated:

```bash
./gradlew :core:playback:test
./gradlew assembleDebug
```

The expected debug APK path after a successful build is:

```text
app/build/outputs/apk/debug/app-debug.apk
```

The repository also contains `.github/workflows/android-ci.yml`. It provisions Gradle 9.6.0 directly (so it does not depend on the wrapper yet), installs stable Android SDK platform 36 and Build Tools 36.0.0, runs `:core:playback:testDebugUnitTest` and `:app:assembleDebug`, and uploads the debug APK when successful.

The initial scaffold build and playback-core unit tests passed in [GitHub Actions run #18](https://github.com/klowonlypro2009/Spotify-Rea/actions/runs/50787151722). The later seek-bar UI revision also passed unit tests and debug APK assembly in [GitHub Actions run #24](https://github.com/klowonlypro2009/Spotify-Rea/actions/runs/50787694690), which uploaded the `spotify-rea-debug` artifact (artifact ID `17431744136`). Device playback still needs manual validation.
