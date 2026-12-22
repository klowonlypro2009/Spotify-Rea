# Spotify REA

**A native Android music player for the music files on your device.**

[**Download the latest preview APK**](https://github.com/klowonlypro2009/Spotify-Rea/releases/download/preview/Spotify-REA-preview.apk) · [Preview release page](https://github.com/klowonlypro2009/Spotify-Rea/releases/tag/preview) · [Installation help](docs/INSTALLING.md)

[![Android CI](https://github.com/klowonlypro2009/Spotify-Rea/actions/workflows/android-ci.yml/badge.svg?branch=main)](https://github.com/klowonlypro2009/Spotify-Rea/actions/workflows/android-ci.yml)

Spotify REA is an independent Android project built around a service-owned player, a local music library, saved playlists, and a focused Now Playing screen. The implementation uses AndroidX Media3 and supported Android media APIs.

> **Status: preview.** The project builds and its automated unit tests pass in GitHub Actions. Physical-device testing is still in progress, so this is a test build rather than a production release.

## Download and install

1. Download **Spotify-REA-preview.apk** from the link above. This is the APK itself, not an Actions ZIP file.
2. Open the downloaded APK on an Android device running **Android 8.0 or later**.
3. When Android asks, allow your browser or file manager to install apps from that source, then continue with Install.

The preview link is kept stable and is updated after a successful build from `main`. See the [installation and troubleshooting guide](docs/INSTALLING.md) before replacing an older test build; Android may reject an update if it was signed with a different key.

## What is implemented

- **Playback service:** Media3 ExoPlayer is owned by a `MediaSessionService`, so playback is not owned by the Activity.
- **Local file playback:** choose one or multiple audio files through Android's system document picker.
- **Queue controls:** previous/next, seek, shuffle, repeat, append without interrupting the current track, remove, and reorder.
- **Local library:** import and remember document references without copying the original audio files into the app.
- **Saved playlists:** create, rename, edit, reorder, play, append, and save the current queue.
- **Search and browsing:** search filenames and embedded tags, and browse by artist or album.
- **Now Playing:** artwork, title, artist, album, progress, elapsed/total time, and playback controls.
- **Session recovery:** save queue and playback position, and restore them when the service is recreated.

## What is not ready yet

- Online music streaming and provider integrations are not implemented.
- Physical-device checks for background playback, notifications, lock-screen controls, audio routing, and service recovery are not complete.
- Accessibility and layout checks across a range of Android devices remain in progress.

These limits are tracked in the [roadmap](docs/roadmap.md) and [device-validation checklist](docs/testing/device-validation.md).

## Build from source

**Toolchain:** Android Gradle Plugin 9.5.3, Gradle 9.6.0, JDK 17, Android SDK 36, and Media3 1.11.1. Minimum Android version: API 26 (Android 8.0).

Run from the repository root:

```bash
./gradlew :core:playback:testDebugUnitTest :app:testDebugUnitTest :app:assembleDebug
```

The debug APK is written to:

```text
app/build/outputs/apk/debug/app-debug.apk
```

The [Android CI workflow](.github/workflows/android-ci.yml) runs the same tests and build on pushes and pull requests. Successful builds publish a persistent preview APK release; the temporary Actions artifact remains available as a secondary build output.

## Project documentation

- [Orpheon feature-parity roadmap](docs/feature-parity-roadmap.md)

- [Project continuity context](PROJECT_CONTEXT.md)
- [Architecture and playback research](docs/architecture/)
- [Research findings index](docs/research/findings-index.md)
- [Installation and troubleshooting](docs/INSTALLING.md)
- [Device validation checklist](docs/testing/device-validation.md)
- [Roadmap](docs/roadmap.md)

## Independence

Spotify REA is an independent project and is not affiliated with, endorsed by, or sponsored by Spotify. The project uses original implementation code and does not include proprietary Spotify assets or decompiled application source.
