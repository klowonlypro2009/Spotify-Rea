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

The Gradle 9.6.0 distribution is pinned in `gradle/wrapper/gradle-wrapper.properties`. The standard `gradlew`, `gradlew.bat`, and `gradle/wrapper/gradle-wrapper.jar` files are committed. A clean checkout can use the wrapper directly; the first invocation downloads the pinned Gradle distribution.

Do not replace the wrapper JAR or change the distribution URL casually. Keep the wrapper files and `gradle-wrapper.properties` aligned to the same Gradle release.

## First validation commands

From the repository root:

```bash
./gradlew :core:playback:test
./gradlew assembleDebug
```

The expected debug APK path after a successful build is:

```text
app/build/outputs/apk/debug/app-debug.apk
```

The repository also contains `.github/workflows/android-ci.yml`. It installs stable Android SDK platform 36 and Build Tools 36.0.0, uses `gradle/actions/setup-gradle` for caching, runs `./gradlew :core:playback:testDebugUnitTest :app:assembleDebug`, and uploads the debug APK when successful. The CI workflow therefore tests the committed wrapper rather than a separately installed Gradle command.

The initial scaffold build and playback-core unit tests passed in [GitHub Actions run #18](https://github.com/klowonlypro2009/Spotify-Rea/actions/runs/50787151722). The seek-bar UI revision passed unit tests and debug APK assembly in [GitHub Actions run #24](https://github.com/klowonlypro2009/Spotify-Rea/actions/runs/50787694690). The committed wrapper was verified by [run #40](https://github.com/klowonlypro2009/Spotify-Rea/actions/runs/50788578976). The multi-file queue and queue-summary unit tests passed in [run #42](https://github.com/klowonlypro2009/Spotify-Rea/actions/runs/50792356047). Append-to-queue, Shuffle, and Repeat passed in [run #44](https://github.com/klowonlypro2009/Spotify-Rea/actions/runs/50792939531). The append-after-ended fix passed in [run #45](https://github.com/klowonlypro2009/Spotify-Rea/actions/runs/50793230547), which uploaded `spotify-rea-debug` (artifact ID `17432644914`, about 5.28 MB). Device playback still needs manual validation.
