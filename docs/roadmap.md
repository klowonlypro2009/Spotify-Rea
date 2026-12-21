# Spotify REA roadmap

This roadmap separates research closure from implementation. A phase is complete only when its acceptance criteria are met.

## Phase 0 — Repository and research foundation

**Status:** substantially complete; repository visibility and deeper evidence traceability remain open.

- [x] Confirm repository and default branch.
- [x] Consolidate playback lifecycle, streaming, error, and metric findings into project notes.
- [ ] Verify that the GitHub repository's visibility is appropriate for the research material.
- [ ] Add source/export references for each low-level finding where practical.

**Exit criteria:** a reviewed architecture baseline with confirmed, inferred, and unresolved items clearly separated.

## Phase 1 — Android project scaffold

**Status:** source/configuration scaffold committed; Gradle wrapper and first build verification remain.

- [x] Create the Android Gradle project using Kotlin.
- [x] Select compatible Android Gradle Plugin, Kotlin, Gradle, and Media3 versions.
- [x] Add the app module and the first core playback module.
- [x] Add a minimal launcher activity.
- [x] Add the playback state model and initial Media3 adapter.
- [x] Add basic playback-state unit tests.
- [ ] Generate and commit `gradlew`, `gradlew.bat`, and `gradle-wrapper.jar`.
- [ ] Run unit tests and build the debug APK on an Android SDK-equipped machine.
- [ ] Add CI build and test workflow.

**Exit criteria:** clean checkout can sync, build, test, and run a placeholder application.

## Phase 2 — Playback lifecycle and session

- [ ] Add a Media3 `MediaSessionService` as the owner of the playback engine.
- [ ] Connect media-session controls and notification/system media controls.
- [ ] Add audio-focus and noisy-route handling.
- [ ] Define source replacement and release behavior.
- [ ] Add lifecycle and state-mapping tests.

**Exit criteria:** a local test media item plays, remains controllable outside the activity, and releases resources deterministically.

## Phase 3 — Streaming and data

- [ ] Define media-source and data-source interfaces.
- [ ] Add supported remote and local source support.
- [ ] Add bounded buffering/cache behavior only where justified.
- [ ] Add endpoint selection/failover only for services and media the project is authorized to access.
- [ ] Test range reads, cancellation, timeout, and cleanup.

**Exit criteria:** streaming works through supported APIs with observable, tested failure behavior.

## Phase 4 — Resilience and metrics

- [ ] Define transient versus permanent error classification.
- [ ] Implement bounded retry and cancellation behavior.
- [ ] Record startup, rebuffer, seek, transfer, and session metrics with clear units.
- [ ] Add tests for retries, retries exhausted, and metric reset boundaries.

**Exit criteria:** failures are observable and recovery cannot create duplicate or stale playback sessions.

## Phase 5 — User experience and release readiness

- [ ] Build the playback UI and media-library experience.
- [ ] Add accessibility, notification/media controls, and background playback behavior.
- [ ] Add device/API-level testing, privacy review, and release documentation.

**Exit criteria:** a stable, independently implemented Android player with documented supported sources and limitations.

## Working rule

Do not move an item to “confirmed” merely because it is plausible or typical of Media3. Keep research findings separate from Spotify REA design decisions.
