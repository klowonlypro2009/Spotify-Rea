# Spotify REA roadmap

This roadmap separates research closure from implementation. A phase is complete only when its acceptance criteria are met.

## Phase 0 — Repository and research foundation

**Status:** in progress; initial documentation structure is being created.

- [x] Confirm repository and default branch.
- [x] Consolidate playback lifecycle, streaming, error, and metric findings into project notes.
- [ ] Verify that the GitHub repository's visibility is appropriate for the research material.
- [ ] Add source/export references for each low-level finding where practical.

**Exit criteria:** a reviewed architecture baseline with confirmed, inferred, and unresolved items clearly separated.

## Phase 1 — Android project scaffold

- Create the Gradle Android project using Kotlin.
- Select compatible Android Gradle Plugin, Kotlin, and Media3 versions.
- Add app and core module boundaries.
- Add formatting/static analysis and a basic CI build.
- Add a minimal application shell and launch test.

**Exit criteria:** clean checkout can sync, build, and run a placeholder application.

## Phase 2 — Playback foundation

- Define playback domain models and events.
- Add a Media3 player adapter.
- Implement play, pause, seek, stop, and release.
- Implement lifecycle-safe player ownership and audio-focus handling.
- Add deterministic unit tests for state mapping and resource cleanup.

**Exit criteria:** a local test media item plays and all lifecycle operations are covered by tests.

## Phase 3 — Streaming and data

- Define media-source and data-source interfaces.
- Add supported remote and local source support.
- Add bounded buffering/cache behavior only where justified.
- Add endpoint selection/failover only for services and media the project is authorized to access.
- Test range reads, cancellation, timeout, and cleanup.

**Exit criteria:** streaming works through supported APIs with observable, tested failure behavior.

## Phase 4 — Resilience and metrics

- Define transient versus permanent error classification.
- Implement bounded retry and cancellation behavior.
- Record startup, rebuffer, seek, transfer, and session metrics with clear units.
- Add tests for retries, retries exhausted, and metric reset boundaries.

**Exit criteria:** failures are observable and recovery cannot create duplicate or stale playback sessions.

## Phase 5 — User experience and release readiness

- Build the playback UI and media-library experience.
- Add accessibility, notification/media controls, and background playback behavior.
- Add device/API-level testing, privacy review, and release documentation.

**Exit criteria:** a stable, independently implemented Android player with documented supported sources and limitations.

## Working rule

Do not move an item to “confirmed” merely because it is plausible or typical of Media3. Keep research findings separate from Spotify REA design decisions.
