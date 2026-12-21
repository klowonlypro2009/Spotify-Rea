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

**Status:** source/configuration scaffold committed; wrapper and first successful CI build remain.

- [x] Create the Android Gradle project using Kotlin.
- [x] Select Android Gradle Plugin, Gradle, Kotlin, and Media3 versions.
- [x] Add the app and playback-core modules.
- [x] Add a launcher activity and playback-state model.
- [x] Add initial Media3 adapter and state tests.
- [x] Add GitHub Actions workflow for unit tests and debug APK assembly.
- [ ] Confirm first CI build and test run passes.
- [ ] Generate and commit `gradlew`, `gradlew.bat`, and `gradle-wrapper.jar`.

**Exit criteria:** clean checkout can sync, build, test, and install the placeholder application.

## Phase 2 — Playback lifecycle and session

**Status:** initial architecture implemented; device testing and hardening remain.

- [x] Add a Media3 `MediaSessionService` as the owner of the playback engine.
- [x] Connect activity controls through `MediaController`.
- [x] Configure built-in audio-focus handling.
- [x] Configure automatic pause when audio is rerouted from a headset to device speaker.
- [x] Add a local audio document picker and basic playback controls.
- [ ] Validate background playback, notification, and lock-screen controls on a device.
- [ ] Add audio-focus, service recreation, and lifecycle tests.
- [ ] Add metadata artwork and playlist queue support.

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
