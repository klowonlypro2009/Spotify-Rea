# Spotify REA

An independent native Android music-player project focused on reliable playback, streaming, audio-session behavior, and useful playback diagnostics.

> **Project status:** Android playback-service scaffold and local-file playback flow are committed. CI validation is being corrected; background playback still needs device validation.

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
│   │   ├── build.gradle.kts
│   │   └── src/
│   ├── streaming/     # planned
│   └── audio/         # planned
├── data/              # planned
└── docs/
    ├── architecture/
    ├── research/
    └── roadmap.md
```

## Implemented foundation

- Android application and launcher activity.
- Playback-core Android library and app-facing playback state model.
- Media3 ExoPlayer adapter with audio-focus handling and automatic pause on headset disconnection.
- Service-owned Media3 `MediaSession` and `MediaSessionService`.
- Activity-side `MediaController` connection.
- Local audio document picker and basic play/pause/stop controls.
- Basic unit tests for playback-state value invariants.
- GitHub Actions workflow for playback-core unit tests and debug APK assembly.

## Current limitations

- A passing CI build has not yet been confirmed.
- The Gradle wrapper scripts and JAR are not yet committed.
- Background playback, notification, lock-screen, and headset behavior need physical-device/emulator validation.
- Streaming sources, playlists, media-library browsing, metrics, and custom recovery are not implemented yet.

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
- [Roadmap](docs/roadmap.md)

## Current status

- [x] Research documentation and repository structure.
- [x] Native Android Gradle project and launcher shell.
- [x] Media3 playback-core adapter and state model.
- [x] MediaSessionService and activity MediaController integration.
- [x] Local audio picker and basic player controls.
- [x] Audio-focus handling and noisy-route pause configuration.
- [x] GitHub Actions build/test workflow.
- [ ] Confirm CI build and unit tests pass.
- [ ] Generate and commit Gradle wrapper scripts/JAR.
- [ ] Validate background playback and system controls on a device.
- [ ] Add streaming/data-source abstractions.
- [ ] Add error recovery, telemetry, and broader tests.

## Important note

This is an independent project. It is not affiliated with or endorsed by Spotify. Names used in research notes identify the analyzed subject, not code or assets to be copied.
