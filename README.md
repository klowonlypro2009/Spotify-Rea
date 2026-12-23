# Spotify REA

**A native Android music player for the music files on your device.**

[![Android CI](https://github.com/klowonlypro2009/Spotify-Rea/actions/workflows/android-ci.yml/badge.svg?branch=main)](https://github.com/klowonlypro2009/Spotify-Rea/actions/workflows/android-ci.yml)

Spotify REA is an independent Android project built around a service-owned player, a local music library, saved playlists, and a focused Now Playing screen. The implementation uses AndroidX Media3 and supported Android media APIs.

> **Status: active development — release paused.** Automated tests and debug builds run in GitHub Actions, but physical-device validation is still in progress. The existing public preview APK is from an older commit and does not include current `main`; it is not a current build or a release candidate. No replacement APK will be published until the project owner explicitly approves a release.

## Installation status

Do not use the older public preview release to validate the current source. The [installation and troubleshooting guide](docs/INSTALLING.md) explains the current hold and how to protect data in an already-installed test build.

Normal pushes and pull requests run unit tests, assemble both debug and release variants, and upload temporary Actions artifacts. The unsigned release APK is a build-validation artifact only; it is not installable as a production release until it is signed with the project's protected release key. Updating the public preview release is a separate manual workflow-dispatch action that requires `publish_preview=true`; that action is intentionally not being triggered during ongoing development.

## What is implemented

- **Playback service:** Media3 ExoPlayer is owned by a `MediaSessionService`, so playback is not owned by the Activity.
- **Local file playback:** choose one or multiple audio files through Android's system document picker.
- **Queue controls:** previous/next, seek, shuffle, repeat, append, **Play Next**, remove, and reorder without interrupting the current track.
- **Local library:** import and remember document references without copying the original audio files into the app.
- **Saved playlists:** create, rename, edit, reorder, play, append, and save the current queue.
- **Search and browsing:** search filenames and embedded tags, and browse by artist or album.
- **Now Playing:** artwork, title, artist, album, progress, elapsed/total time, playback controls, and user-imported synced LRC lyrics in inline and fullscreen views, with per-track timing adjustment and tap-to-seek.
- **Session recovery:** save queue and playback position, and restore them when the service is recreated.
- **External audio-effect handoff:** publish the active Android audio session to compatible effect controllers; diagnostics also displays the session ID and Media3 output-underrun signals. Device/vendor support still requires validation.
- **Remote output:** not implemented; only a supported provider/SDK with explicit user authorization can be added. Spotify Connect's private backend protocol is not copied.

## What is not ready yet

- Online music streaming and provider integrations are not implemented.
- Physical-device checks for background playback, notifications, lock-screen controls, audio routing, and service recovery are not complete.
- Accessibility and layout checks across a range of Android devices remain in progress.

These limits are tracked in the [roadmap](docs/roadmap.md) and [device-validation checklist](docs/testing/device-validation.md).

## Build from source

**Toolchain:** Android Gradle Plugin 9.5.3, Gradle 9.6.0, JDK 17, Android SDK 36, and Media3 1.11.1. Minimum Android version: API 26 (Android 8.0).

Run from the repository root:

```bash
./gradlew :core:playback:testDebugUnitTest :core:lyrics:testDebugUnitTest :core:streaming:testDebugUnitTest :app:testDebugUnitTest :app:assembleDebug
```

The debug APK is written to:

```text
app/build/outputs/apk/debug/app-debug.apk
```

The [Android CI workflow](.github/workflows/android-ci.yml) runs unit tests and assembles both debug and release variants on pushes and pull requests. Each successful run uploads a temporary `spotify-rea-debug` artifact for device testing and a `spotify-rea-release-unsigned` artifact to verify release-variant compilation and packaging. The unsigned artifact is not a distributable release. Gradle supports optional environment-based production signing; see the [release process](docs/RELEASE_PROCESS.md). Installation testing of the signed artifact and owner approval are still required before publication. The public preview release is updated only by a separate manual dispatch with `publish_preview=true`, and remains on hold until explicitly approved.

## Project documentation

- [Orpheon feature-parity roadmap](docs/feature-parity-roadmap.md)

- [Project continuity context](PROJECT_CONTEXT.md)
- [Architecture and playback research](docs/architecture/)
- [Audio output and external effect sessions](docs/architecture/audio-output.md)
- [Research findings index](docs/research/findings-index.md)
- [Spotify APK compiled UI layout analysis](docs/research/spotify-ui-layout-analysis.md)
- [Local synced lyrics](docs/architecture/lyrics.md)
- [Remote output and device handoff](docs/architecture/device-output.md)
- [Installation and troubleshooting](docs/INSTALLING.md)
- [Device validation checklist](docs/testing/device-validation.md)
- [Roadmap](docs/roadmap.md)

## Independence

Spotify REA is an independent project and is not affiliated with, endorsed by, or sponsored by Spotify. The project uses original implementation code and does not include proprietary Spotify assets or decompiled application source.
