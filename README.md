# Spotify REA

An independent native Android music-player project focused on reliable playback, streaming, audio-session behavior, and useful playback diagnostics.

> **Project status:** native Android playback service, local-file playback controls, and seekable progress UI are implemented. Both the initial scaffold and seek-control revision passed CI; device validation is still outstanding.

## Project principles

- Build original code; do not copy decompiled application source or proprietary implementation.
- Use supported Android media APIs and properly licensed media sources.
- Keep playback, streaming, audio, data, and UI responsibilities separated.
- Treat observations from reverse-engineering research as evidence, not assumptions.
- Add tests for state transitions, retries, resource cleanup, and metrics as implementation proceeds.

## Current toolchain

- Android Gradle Plugin 9.5.3
- Gradle 9.6.0
- JDK 17
- Kotlin 2.2.10 through AGP built-in Kotlin support
- Android compile/target SDK 36; minimum SDK 26
- AndroidX Media3 1.11.1

The project uses stable Android SDK 36 instead of relying on the Android 17 preview platform in CI. See [Android build setup](docs/ANDROID_BUILD_SETUP.md).

## Repository layout

```text
Spotify-Rea/
├── README.md
├── PROJECT_CONTEXT.md
├── settings.gradle.kts
├── build.gradle.kts
├── gradle/
│   ├── libs.versions.toml
│   └── wrapper/
├── app/
│   ├── build.gradle.kts
│   └── src/main/
│       ├── AndroidManifest.xml
│       └── kotlin/dev/spotifyrea/app/
│           ├── MainActivity.kt
│           └── PlaybackService.kt
├── core/
│   ├── playback/
│   └── streaming/     # planned
└── docs/
    ├── architecture/
    ├── research/
    ├── testing/
    └── roadmap.md
```

## Implemented foundation

- Android application and launcher activity.
- Playback-core Android library and app-facing playback state model.
- Media3 ExoPlayer adapter with audio-focus handling and automatic pause on headset disconnection.
- Service-owned Media3 `MediaSession` and `MediaSessionService`.
- Activity-side `MediaController` connection.
- Multi-select local audio document picker that loads selected files into a Media3 queue.
- Add-to-queue action that appends files without interrupting the current track.
- A live queue panel with current-track highlighting, tap-to-play selection, remove actions, and move-up/move-down controls.
- Previous/next, shuffle, repeat (off/all/one), queue position, and play/pause/stop controls.
- Seekable progress bar with elapsed and total time display.
- Pure Kotlin queue-edit boundary tests plus playback-state and queue-summary invariant tests.
- GitHub Actions workflow for playback-core unit tests and debug APK assembly.

## Build verification

The first complete CI build and playback-core unit-test run passed in [workflow run #18](https://github.com/klowonlypro2009/Spotify-Rea/actions/runs/50787151722). The seek-bar UI passed in [workflow run #24](https://github.com/klowonlypro2009/Spotify-Rea/actions/runs/50787694690). The committed Gradle wrapper passed in [run #40](https://github.com/klowonlypro2009/Spotify-Rea/actions/runs/50788578976). The multi-file queue and its new unit tests passed in [run #42](https://github.com/klowonlypro2009/Spotify-Rea/actions/runs/50792356047). Append-to-queue, Shuffle, and Repeat passed in [run #44](https://github.com/klowonlypro2009/Spotify-Rea/actions/runs/50792939531). The append-after-ended fix passed in [run #45](https://github.com/klowonlypro2009/Spotify-Rea/actions/runs/50793230547), which uploaded the latest `spotify-rea-debug` artifact (ID `17432644914`, about 5.28 MB).

## Current limitations

- Background playback, notification, lock-screen, and headset behavior need physical-device/emulator validation.
- Streaming sources, saved playlists/media-library browsing, metadata artwork, metrics, and custom recovery are not implemented yet.

## Research baseline

The architecture documents record functional observations from the Orpheon APK analysis. They are a behavioral reference for an independent implementation, not a specification to copy.

Start with:
- [Project continuity context](PROJECT_CONTEXT.md)
- [Playback engine](docs/architecture/playback-engine.md)
- [Background playback and media session](docs/architecture/background-playback.md)
- [Streaming and CDN behavior](docs/architecture/streaming.md)
- [Error recovery](docs/architecture/error-recovery.md)
- [Playback metrics](docs/architecture/playback-metrics.md)
- [Research findings index](docs/research/findings-index.md)
- [Device validation checklist](docs/testing/device-validation.md)
- [Roadmap](docs/roadmap.md)

## Current status

- [x] Research documentation and repository structure.
- [x] Native Android Gradle project and launcher shell.
- [x] Media3 playback-core adapter and state model.
- [x] MediaSessionService and activity MediaController integration.
- [x] Local audio picker and basic player controls.
- [x] Audio-focus handling and noisy-route pause configuration.
- [x] Initial CI unit tests and debug APK assembly.
- [x] Seekable progress control and elapsed/total time display (CI passed in run #24).
- [x] Multi-file local queue and previous/next controls (CI passed in run #42).
- [x] Append-to-queue, shuffle, and repeat controls (CI passed in run #44).
- [x] Append-after-ended recovery explicitly starts the first newly appended track (CI passed in run #45).
- [x] Add a player-backed queue panel with current-track highlighting, tap-to-play, remove, and one-step reorder controls (shuffle-aware; CI verification runs on this commit).
- [x] Generate and commit Gradle wrapper scripts/JAR.
- [x] Verify the committed wrapper in CI (workflow run #40).
- [ ] Validate background playback and system controls on a device.
- [ ] Add streaming/data-source abstractions.
- [ ] Add error recovery, telemetry, and broader tests.

## Important note

This is an independent project. It is not affiliated with or endorsed by Spotify. Names used in research notes identify the analyzed subject, not code or assets to be copied.
