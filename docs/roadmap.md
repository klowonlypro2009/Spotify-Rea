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

**Status:** source scaffold and wrapper-based build passed CI; device validation remains.

- [x] Create the Android Gradle project using Kotlin.
- [x] Select stable Android Gradle Plugin, Gradle, Kotlin, and Media3 versions.
- [x] Add the app and playback-core modules.
- [x] Add a launcher activity and playback-state model.
- [x] Add initial Media3 adapter and state tests.
- [x] Add GitHub Actions workflow for unit tests and debug APK assembly.
- [x] Confirm first CI build and playback-core unit tests pass (workflow run #18).
- [x] Confirm CI builds with the committed Gradle wrapper (workflow run #40).
- [x] Generate and commit `gradlew`, `gradlew.bat`, and `gradle-wrapper.jar`.

**Exit criteria:** clean checkout can sync, build, test, and install the application using the repository's wrapper.

## Phase 2 — Playback lifecycle and session

**Status:** service/controller architecture, seek UI, multi-file queue, append, shuffle, repeat, and an editable queue panel implemented; device validation remains.

- [x] Add a Media3 `MediaSessionService` as the owner of the playback engine.
- [x] Connect activity controls through `MediaController`.
- [x] Configure built-in audio-focus handling.
- [x] Configure automatic pause when audio is rerouted from a headset to device speaker.
- [x] Add a local audio document picker and basic playback controls.
- [x] Add a seekable progress bar and elapsed/total time display.
- [x] Confirm CI passes for the seek UI revision (workflow run #24).
- [x] Add multi-file local selection and an in-session Media3 queue with previous/next controls (CI passed in run #42).
- [x] Add append-to-queue without interrupting current playback (CI passed in run #44).
- [x] Add shuffle and repeat off/all/one controls (CI passed in run #44).
- [x] Verify append-after-ended code path compiles and passes CI (run #45); runtime device validation remains in the device checklist.
- [x] Add a player-backed queue panel with current-track highlighting, track selection, remove, and move-up/move-down controls; manual reordering is disabled while shuffle is enabled.
- [x] Add unit tests for queue edit boundary rules.
- [ ] Validate background playback, notification, lock-screen, queue append/skip, shuffle, and repeat controls on a device.
- [ ] Add audio-focus, service recreation, and lifecycle tests.
- [x] Add Activity-side embedded title, artist, album, and artwork presentation for the current local track (CI verified; device behavior remains to be checked).
- [x] Enrich the active MediaItem's MediaSession metadata with embedded title, artist, album, and bounded cover art (CI verified; notification/lock-screen display still needs device validation).
- [x] Add a private on-device library of imported audio document references.
- [x] Add saved playlists with create, play, append-to-queue, save-current-queue, and delete actions.
- [x] Add case-insensitive local library search across track names and matching playlists.
- [x] Add playlist rename, track removal, and track reordering.
- [x] Add indexed embedded-metadata search and artist/album browsing.

**Exit criteria:** multiple local test media items can be queued, skipped, seeked, controlled outside the activity, and released deterministically.

## Phase 3 — Streaming and data

- [ ] Define media-source and data-source interfaces.
- [ ] Add supported remote and local source support.
- [x] Add Radio Browser station search with validated official HTTPS API endpoints, bounded JSON parsing, HTTPS stream URL filtering, stale-request protection, and direct Media3 playback (CI run `51232158345` passed; device/network playback validation remains).
- [x] Add private on-device Radio Browser favorites/recent history, Search/Favorites/Recent UI tabs, per-station favorite controls, bounded station details, and directory attribution with automated persistence tests.
- [x] Add a separate bounded Radio Browser queue with persistent ordering, add/remove/reorder/clear actions, sequential Media3 playback, and automated persistence/boundary tests (CI run for commit `11ffa81` passed; physical-device/network playback validation remains).
- [x] Keep Radio Browser stream queues out of the local-file playback snapshot so live streams cannot be restored as missing local documents; the previously saved local queue snapshot is preserved when switching to radio.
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

- [x] Add the first Now Playing card implementation (CI verified).
- [x] Reduce oversized artwork and tighten the empty-state player hierarchy after first real-device screenshot review (CI verification pending; physical-device visual validation remains).
- [x] Add the first Classic-inspired navigation shell: Home, Search, Library, persistent mini-player, album-art carousel, and full-screen player (CI verified; device screenshot review remains).
- [ ] Add dedicated artist, album, and playlist detail surfaces, plus a refined settings screen and accessibility checks.
- [ ] Add accessibility, notification/media controls, and background playback behavior.
- [x] Publish a persistent preview APK from successful main-branch CI builds and retain the development signing certificate between preview builds (automated publication verified in run #63; repeat cache-restore verification is running in the next build).
- [ ] Add device/API-level testing, privacy review, and production release documentation.

**Exit criteria:** a stable, independently implemented Android player with documented supported sources and limitations.

## Working rule

Do not move an item to “confirmed” merely because it is plausible or typical of Media3. Keep research findings separate from Spotify REA design decisions.


## Local metadata and session recovery

- [x] Index embedded title, artist, and album tags asynchronously for saved local files.
- [x] Search by filename and embedded tags, and browse artist/album groups.
- [x] Cache bounded cover art outside the preferences snapshot and show it in library rows.
- [x] Restore the saved local queue, position, shuffle/repeat modes, and play intent.
- [x] Add Media3 media-button playback resumption for a recreated service.
- [ ] Complete physical-device checks for indexing, image cache, URI permissions, and restart/resumption behavior.


## UI screenshot refinement — 2026-12-22

- [x] Remove duplicate Library CTA/search panel that inflated vertical height.
- [x] Align Library title and primary actions on one toolbar row.
- [x] Replace Home's redundant "Jump back in" and bottom duplicate import actions with compact top actions and Liked Songs/Local Files shortcuts.
- [x] Add persistent local Liked Songs using a system playlist entry in the existing versioned library snapshot.
- [x] Tighten Home/Search/Library spacing and retain each page's independent scrolling viewport with fixed bottom navigation.
- [ ] Validate the new screen proportions and content fit on the user's Android device.


## Orpheon feature-parity implementation

See [feature-parity-roadmap.md](feature-parity-roadmap.md) for the complete capability inventory, existing REA coverage, dependencies, safety boundaries and implementation order.

- [x] First new feature: service-owned Sleep Timer with duration presets, cancel command, persistence across PlaybackService recreation, and pause without queue deletion.
- [ ] Verify timer expiry and service recreation on a physical device.


## Authorized remote audio streaming

- [x] Add an in-app direct HTTPS stream entry point that plays authorized audio URLs through the existing service-owned Media3 player, with URL validation and remote-source metadata.
- [x] Keep remote stream items out of the local-file playback snapshot so a server URL is not restored as a missing local document.
- [ ] Add authenticated music-server catalog browsing (for example, a user-configured Subsonic-compatible/Navidrome server), credential storage, search, album/artist browsing, and server playlists.
- [ ] Validate supported formats, redirects, seeking, buffering, reconnect behavior, and background playback against a real authorized server on physical devices.

The APK reverse-engineering report is used as an architectural reference for service-owned playback, queue transitions, player state, and error handling. It does not provide a verified Spotify private audio-delivery protocol or reusable credentials.
