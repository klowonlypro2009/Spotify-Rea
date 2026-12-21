# Spotify REA

An independent native Android music-player project focused on reliable playback, streaming, audio-session behavior, and useful playback diagnostics.

> **Project status:** research and architecture foundation. The Android application and playback implementation have not been scaffolded yet.

## Project principles

- Build original code; do not copy decompiled application source or proprietary implementation.
- Use supported Android media APIs and properly licensed content sources.
- Keep playback, streaming, audio, data, and UI responsibilities separated.
- Treat observations from reverse-engineering research as evidence, not assumptions.
- Add tests for state transitions, retries, resource cleanup, and metrics as implementation begins.

## Planned technology

The intended direction is native Android with Kotlin, Gradle, and AndroidX Media3. Exact dependency versions and module boundaries will be selected when the build is scaffolded.

## Repository layout

```text
Spotify-Rea/
├── README.md
├── PROJECT_CONTEXT.md
├── docs/
│   ├── architecture/
│   │   ├── playback-engine.md
│   │   ├── streaming.md
│   │   ├── error-recovery.md
│   │   └── playback-metrics.md
│   ├── research/
│   │   └── findings-index.md
│   └── roadmap.md
├── app/
│   └── src/
├── core/
│   ├── playback/
│   ├── streaming/
│   └── audio/
├── data/
└── tests/
```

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

- [x] Create repository foundation and record the initial research baseline.
- [ ] Scaffold the native Android Gradle project.
- [ ] Implement a minimal Media3-backed playback service.
- [ ] Add streaming source and data-source abstractions.
- [ ] Add lifecycle, error recovery, and metrics tests.
- [ ] Add CI build and test workflow.

## Important note

This is an independent project. It is not affiliated with or endorsed by Spotify. Names used in reverse-engineering notes identify the analyzed research subject, not code or assets to be copied.
