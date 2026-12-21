# Spotify REA

An independent native Android music-player project focused on reliable playback, streaming, audio-session behavior, and useful playback diagnostics.

> **Project status:** native Android scaffold committed. The Gradle wrapper launchers still need to be generated, and a successful Android build has not yet been verified.

## Project principles

- Build original code; do not copy decompiled application source or proprietary implementation.
- Use supported Android media APIs and properly licensed content sources.
- Keep playback, streaming, audio, data, and UI responsibilities separated.
- Treat observations from reverse-engineering research as evidence, not assumptions.
- Add tests for state transitions, retries, resource cleanup, and metrics as implementation proceeds.

## Current toolchain

- Android Gradle Plugin 9.6.0
- Gradle 9.9.3
- JDK 17
- Kotlin 2.5.0 through AGP built-in Kotlin support
- Android compile/target SDK 37; minimum SDK 26
- AndroidX Media3 ExoPlayer 1.11.1

See [Android build setup](docs/ANDROID_BUILD_SETUP.md) for the pinned versions and wrapper bootstrap instructions.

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
├── core/
│   ├── playback/
│   │   ├── build.gradle.kts
│   │   └── src/
│   ├── streaming/     # planned
│   └── audio/         # planned
├── data/              # planned
├── tests/             # project-level test area, planned
└── docs/
    ├── architecture/
    ├── research/
    └── roadmap.md
```

## Implemented foundation

- Android application module with a launcher activity.
- Playback-core Android library module.
- App-facing playback state model.
- Initial Media3 ExoPlayer adapter for setting a URI, play, pause, seek, stop, state callbacks, and release.
- Unit tests for playback-state value invariants.

The playback adapter is not yet connected to a foreground `MediaSessionService`, media-library UI, or a production streaming source. It must be owned by a suitable playback lifecycle component before background playback is considered implemented.

## Research baseline

The architecture documents record findings from the Orpheon APK analysis carried out during this project. They describe observed behavior at a functional level and explicitly call out unresolved questions. They are not a specification to reproduce proprietary code.

Start with:
- [Project continuity context](PROJECT_CONTEXT.md)
- [Playback engine](docs/architecture/playback-engine.md)
- [Streaming and CDN behavior](docs/architecture/streaming.md)
- [Error recovery](docs/architecture/error-recovery.md)
- [Playback metrics](docs/architecture/playback-metrics.md)
- [Research findings index](docs/research/findings-index.md)
- [Roadmap](docs/roadmap.md)

## Current status

- [x] Establish research documentation and repository structure.
- [x] Add native Android Gradle project files and launcher shell.
- [x] Add initial Media3 playback-core adapter and state model.
- [ ] Generate and commit Gradle wrapper scripts/JAR.
- [ ] Run unit tests and build the debug APK on an Android SDK-equipped machine.
- [ ] Add MediaSessionService and audio-focus lifecycle handling.
- [ ] Add streaming source and data-source abstractions.
- [ ] Add error recovery, metrics, and broader test coverage.
- [ ] Add CI build and test workflow.

## Important note

This is an independent project. It is not affiliated with or endorsed by Spotify. Names used in reverse-engineering notes identify the analyzed research subject, not code or assets to be copied.
