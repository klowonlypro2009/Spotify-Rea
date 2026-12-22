# Spotify REA — project continuity context

Last consolidated: 2026-12-21  
Repository: https://github.com/klowonlypro2009/Spotify-Rea  
Default branch: `main`  
Repository visibility was public when last checked. Do not change visibility, rename the repository, or alter repository settings without the owner's explicit instruction.

## Purpose

Build an independent native Android music player. The project is informed by functional observations from the Orpheon APK analysis, but all Spotify REA implementation code must be original and use supported APIs and properly licensed media sources. Do not copy decompiled source, proprietary assets, credentials, or DRM-bypass logic.

## How to continue this project without losing context

1. Read this file and `docs/research/findings-index.md` before continuing reverse-engineering or implementation work.
2. Read the relevant architecture document before changing playback, streaming, error, or metrics behavior.
3. Keep three categories separate: directly observed findings, interpretations, and Spotify REA design decisions.
4. Do not treat an unlocated symbol or behavior as proof that a feature does not exist elsewhere.
5. When a new APK export or source dump is supplied, analyze the actual supplied material, add its evidence to the relevant document, and update the findings index. Do not invent file contents or reuse unverified citations.
6. Before creating files, inspect the repository so existing work is updated rather than duplicated.
7. Do not claim the Android app builds until a Gradle project exists and a build has actually passed.
8. Before changing the playback adapter, read its current implementation and preserve the distinction between the state model and Media3-specific code.

The user commonly uses `@Thinking` to signal continuation with careful, detailed analysis. It is a continuation cue, not a request to skip evidence checks.

## Reverse-engineering baseline already reviewed

The project has reviewed playback-engine exports through `playback-engine-core-20.txt`. The detailed consolidated findings live in:
- `docs/architecture/playback-engine.md`
- `docs/architecture/streaming.md`
- `docs/architecture/error-recovery.md`
- `docs/architecture/playback-metrics.md`
- `docs/research/findings-index.md`

### Playback lifecycle and event model

- Player work uses a dedicated `engine-player` HandlerThread/Handler and coroutine/task-channel dispatch.
- Play, pause, and stop are separate tasks.
- Stop clears media items, active loader/resource references, playback state, and registered resource maps. It is distinct from full engine shutdown.
- Full shutdown separately releases resources and the DRM manager, tears down the player, quits the player thread, and closes/cancels asynchronous work.
- Player callbacks handle buffering, ready, ended, and error states.
- The error callback emits an error event and does not itself demonstrate automatic reload.
- Ordinary playback events can be suppressed while an in-flight operation counter is nonzero; error events bypass that suppression.
- Derived Playing/Paused/Buffering state events are emitted on state changes.
- Position events are ticked every 250 ms while an active resource exists and playback is actually playing.
- Seek completion emits a Seeked event. The measured seek time is wall-clock from request to completion, not necessarily pure rebuffer time.
- Audio-focus loss and becoming-noisy events are handled.

### Streaming and CDN behavior

- The custom loader sends HTTP byte-range requests to configured CDN URLs.
- It prefers the endpoint that most recently succeeded, then falls through other endpoints when requests or HTTP statuses fail. This is sticky-success plus sequential fallback, not simple round-robin.
- HTTP 200 and 206 are accepted. If 200 ignores Range, requested bytes are extracted locally.
- A 30,000 ms timeout wraps the observed request operation.
- Up to two initial range chunks may be preloaded into a concurrent cache and consumed by the data-source layer.
- Exhausting configured CDN endpoints results in an IOException with media identity and last-failure context.
- This is network-level CDN failover; it does not prove player-level or application-level retry.

### Metrics

The metrics object exposes total bytes, first qualifying response latency, initial buffering, stall count/duration/maximum, seek-related time, average bandwidth, and fetched-segment count.

The observed average throughput calculation is:

`averageBps = totalBytes * 8000 / accumulatedFetchTimeMs`

First qualifying response latency, startup buffering, rebuffering, and seek request-to-completion must remain distinct. Preload traffic should not silently be mixed with playback transfer metrics.

## Native Android scaffold

### Pinned toolchain

- Android Gradle Plugin: 9.5.3
- Gradle distribution: 9.6.0
- JDK: 17
- Kotlin: 2.2.10 through AGP 9.5 built-in Kotlin support
- compileSdk/targetSdk: 36
- minSdk: 26
- AndroidX Media3 ExoPlayer: 1.11.1

Version source notes and wrapper setup are in `docs/ANDROID_BUILD_SETUP.md`. The project uses AGP 9.5 built-in Kotlin (default KGP 2.2.10); do not add the legacy `org.jetbrains.kotlin.android` plugin.

### Modules and files added

- `:app`: Android application module with launcher `MainActivity`.
- `:core:playback`: Android library module.
- `PlaybackState.kt`: app-facing states (Idle, Buffering, Playing, Paused, Ended, Failed) and listener contract.
- `Media3PlaybackEngine.kt`: initial ExoPlayer adapter with set-media, play, pause, seek, stop, state callbacks, and idempotent release.
- `PlaybackStateTest.kt`: basic state-value/invariant tests.
- `PlaybackService.kt`: service-owned Media3 `MediaSessionService` that owns the engine and session.
- `MainActivity.kt`: multi-select local audio document picker and a `MediaController` client with play/pause/stop, previous/next, append-to-queue, shuffle/repeat, queue editing, seek/progress UI, and a Now Playing panel that renders the current MediaItem's metadata.
- `PlaybackService.kt`: service-owned metadata enrichment for the active local item. It reads embedded tags/artwork off the main thread and updates the current MediaItem metadata without interrupting playback when it is still active.
- `LocalTrackMetadataResolver.kt`: bounded embedded-tag/artwork reader. Cover art is downsampled and JPEG-compressed to a maximum 512 KiB before being published to MediaSession metadata.
- `LocalLibraryStore.kt`: versioned persistence for URI references, embedded metadata, separate artwork-cache keys, playlists, and playback snapshots. Audio files remain in their original locations.
- `LocalTrackMetadataResolver.kt`: bounded off-main-thread tag/artwork resolver used by both the service and library index.
- `LocalMediaItemFactory`: builds Media3 queue items from indexed metadata.
- `LocalLibraryCodecTest.kt`: JVM tests for versioned library serialization, playlist ordering, duplicate URI handling, malformed records, case-insensitive search, playlist edits, and edit boundaries.
- `LocalLibraryFilter` and `LocalLibraryEditor`: pure Kotlin logic for searching saved track names/playlists and editing playlist names and track order.
- `QueueSummary.kt`: pure Kotlin queue-position presentation model, covered by local unit tests.
- `QueueSummaryTest.kt`: empty, valid, unresolved, and invalid queue-position test cases.
- `QueueEditPolicy.kt` and `QueueEditPolicyTest.kt`: one-step queue move/remove boundary rules for the queue UI.
- `gradle/libs.versions.toml`: central versions for AGP, Media3, Media3 Session, and JUnit.
- `.github/workflows/android-ci.yml`: CI workflow that installs Android SDK platform 36 and Build Tools 36.0.0, runs playback-core unit tests, and assembles a debug APK. It uses concurrency cancellation to prevent redundant main-branch builds.

The app now has an initial service/controller background-playback architecture. The service owns the player; the activity owns only its controller connection. The ExoPlayer builder enables Media3 audio-focus handling and automatic pause when a headset route becomes noisy. Device testing is still required.

The initial in-session local queue is implemented. The queue integration and queue-summary tests passed in CI run #42: https://github.com/klowonlypro2009/Spotify-Rea/actions/runs/50792356047. The run uploaded `spotify-rea-debug` (artifact ID 17434306942, about 5.28 MB). Remote streaming, retry/recovery policy, playback metrics, and advanced audio controls remain future tasks. The first persistent local-library and saved-playlist implementation is now present; device validation remains outstanding. A device validation checklist is at `docs/testing/device-validation.md`.

### Build verification status

`gradle/wrapper/gradle-wrapper.properties` pins Gradle 9.6.0, and the matching `gradlew`, `gradlew.bat`, and `gradle/wrapper/gradle-wrapper.jar` are now committed. The workflow has been changed to call `./gradlew` so CI verifies the same wrapper and distribution used by local checkouts. The first scaffold build and unit-test pass was confirmed in GitHub Actions run #18: https://github.com/klowonlypro2009/Spotify-Rea/actions/runs/50787151722. Its debug APK artifact was uploaded as `spotify-rea-debug` (artifact ID 17432445734, approximately 5.3 MB; artifact retention is time-limited). The later seek-bar/progress UI revision also passed CI in run #24: https://github.com/klowonlypro2009/Spotify-Rea/actions/runs/50787694690. Its `spotify-rea-debug` artifact ID was 17431744136 (about 5.27 MB at check time). The wrapper-based CI build and playback-core unit tests passed in run #40: https://github.com/klowonlypro2009/Spotify-Rea/actions/runs/50788578976. It ran `./gradlew` against the committed wrapper and uploaded `spotify-rea-debug` (artifact ID 17431004946; about 5.27 MB at check time). API 37 preview was removed from the CI target because preview package naming was not reliable for the runner; the project uses stable API 36. The standard wrapper files are committed. On a local machine with Android SDK platform 36 and Build Tools 36.0.0 installed, run the documented `./gradlew` commands.

## Important unresolved research questions

- Exact Media3 LoadErrorPolicy and retry configuration in the analyzed application.
- Retry counts and delays after the custom loader exhausts its CDN endpoints.
- Whether another application-level consumer reloads a source after a terminal player error.
- Exact event-suppression counter semantics under overlapping operations.
- Exact reset boundaries for all metrics.

These are unresolved, not confirmed absent. Do not guess. A targeted code inspection is required before closing them.

## Directory plan

```text
app/src/main/kotlin/dev/spotifyrea/app/
  MainActivity.kt
  PlaybackService.kt
core/playback/
core/streaming/     (planned)
core/audio/         (planned)
data/               (planned)
docs/architecture/
  background-playback.md
docs/research/
.github/workflows/
  android-ci.yml
```

## Continuity and safety rules

- Never commit APK files, proprietary decompiled Smali dumps, private playback URLs, credentials, access tokens, signing keys, or secrets.
- Do not implement DRM circumvention. Use legitimate provider licensing and supported Android media interfaces.
- Keep class names from the analyzed APK in research notes only where useful for evidence traceability; do not mechanically port obfuscated structures into Kotlin.
- Keep the public-facing project independent and do not imply affiliation with Spotify.

## Queue management UI

The current Activity renders queue rows directly from the connected Media3 Player; it does not maintain a duplicate mutable queue. Rows identify the current item, allow selecting a track, and expose remove plus one-step move-up/move-down controls. All mutating actions check `COMMAND_CHANGE_MEDIA_ITEMS`; selecting a non-current row checks `COMMAND_SEEK_TO_MEDIA_ITEM`. Manual reorder controls are disabled while shuffle is active because the panel presents playlist order, not a separately resolved shuffle traversal. Queue action boundary rules are covered by pure Kotlin tests. Physical-device validation is still required.


## Metadata index and playback recovery milestone

Embedded title, artist, and album metadata is indexed asynchronously for imported library tracks. The library codec is version 2 and reads existing version-1 preferences. Search covers filenames and embedded tags, with selectable artist and album groups. Compressed cover art is stored as separate app-private JPEG cache files; only a SHA-256-derived cache filename is stored in preferences.

Playback snapshots store the local URI queue, current index and position, shuffle/repeat modes, and play intent. Activity reconnection can rebuild an empty player from the snapshot. MediaSessionService registers Media3's MediaButtonReceiver and implements onPlaybackResumption for explicit media-button requests after service recreation. The app does not yet use MediaLibraryService, so Android's dedicated System UI resumption notification is not claimed. Physical-device validation remains outstanding.

## Now Playing UI polish — 2026-12-21

The initial Now Playing presentation milestone is implemented on `main` (see commit `cc626de34cd64bf5a69d59fb6fe59009c419e6ec` and follow-up interaction styling commits). `MainActivity` now groups the large adaptive artwork, centered title/artist/album, seek bar, elapsed/total time, playback status, previous/play/next controls, shuffle/repeat/stop into a rounded dark card. The queue and library panels appear below the primary playback surface; file selection/import actions are grouped after them.

Implementation details:
- Artwork scales to the available screen width, clips to rounded corners, and uses a centered placeholder for missing or invalid artwork.
- Current-track artwork descriptions update with the active title; empty state restores the generic artwork description.
- Primary Play/Pause uses a green control surface; secondary controls use dark surfaces.
- Buttons use bounded touch ripples, a visible keyboard-focus outline, and distinct disabled text/background states.
- The Activity remains a MediaController client; the playback service, queue ownership, metadata resolver, seek logic, and library persistence were not replaced.

Documentation:
- `docs/roadmap.md` records the Now Playing milestone as implemented while keeping the wider UX/release work open.
- `docs/testing/device-validation.md` has manual checks for compact/landscape layouts, artwork fallback and rapid track changes, metadata truncation, progress/status, controls, scrolling, and TalkBack.

Do not call the screen device-verified until those manual checks have been performed on a physical device/emulator. CI can validate Kotlin compilation, unit tests, and APK assembly; it cannot validate the visual layout, touch/focus rendering, or TalkBack behavior. Latest UI commits at time of this note: `cc626de34cd64bf5a69d59fb6fe59009c419e6ec` (layout and docs) and `a6f6ecce0fb17c509dc6706539ec9ae3479bbe77` (touch feedback). Verify the current `main` head and latest CI run before using those as final identifiers.


## Preview build distribution — 2026-12-21

The public repository landing page is the README. It now directs users to a stable preview APK URL instead of requiring an Actions artifact ZIP:

- Download URL: https://github.com/klowonlypro2009/Spotify-Rea/releases/download/preview/Spotify-REA-preview.apk
- Release page: https://github.com/klowonlypro2009/Spotify-Rea/releases/tag/preview
- Installation and upgrade troubleshooting: `docs/INSTALLING.md`

The Android CI workflow has been updated to:
- cache the generated debug keystore between main-branch builds so preview APKs can update one another;
- retain the Actions artifact for 30 days as a fallback;
- publish or replace a `preview` GitHub Release asset only after tests and APK assembly pass.

This is a development signing key for preview builds, not a production signing key. APKs generated by older CI runs may have a different certificate, so do not uninstall an existing build without considering that app-private library and playlist data will be removed. Verify the new workflow run and release asset before claiming the direct download is live. Physical-device validation remains outstanding.


## Verified preview distribution — 2026-12-21

- CI run #63 succeeded on commit `289a446000146518d8deca64b4fe01e6560e9bfb`: https://github.com/klowonlypro2009/Spotify-Rea/actions/runs/50811476363
- Both the Android unit-test/APK-build job and the persistent preview-publication job completed successfully.
- The `preview` GitHub Release points to that commit and contains `Spotify-REA-preview.apk` (5,532,475 bytes; SHA-256 `34b06c3d1c5a645fb12548f3031aaa6f9cf4a4e7198756f78dc51151c01b9c52`).
- Stable download URL: https://github.com/klowonlypro2009/Spotify-Rea/releases/download/preview/Spotify-REA-preview.apk
- First-run signing-cache logs show a cache miss followed by a successful save of `spotify-rea-preview-debug-signing-v1`. The next successful CI run must confirm a cache hit before treating repeat-install continuity as verified.
- The Actions fallback artifact now has a 30-day retention period. The preview release is the permanent download path.
- This verifies automated build and publication, not installation or playback on a physical device. Minimum Android version remains API 26 (Android 8.0), and device validation is still required.


## UI screenshot review — 2026-12-21

The user installed and shared a screenshot of the app on a physical phone. The first Now Playing implementation was judged visibly poor: the 288dp artwork placeholder dominated the viewport, the play glyph was oversized in the empty state, the card consumed excessive vertical space, and disabled controls looked uniformly dead. This is a confirmed visual review finding, not a hypothetical checklist item.

Follow-up UI pass:
- Reduce the maximum artwork dimension from 288dp to 208dp.
- Tighten card padding and artwork margins.
- Use a neutral gallery placeholder instead of a large play triangle when no art exists.
- Use compact transport glyphs for previous/play/next and keep accessible content descriptions.
- Improve disabled button contrast and reduce the appearance of a green disabled primary action.
- Keep this as a first corrective pass; it is not a claim that the UI is now polished. A new phone screenshot and device validation are required.


## Classic interface implementation — 2026-12-21

The user's selected direction is the **Classic** look from the Orpheon reference. The first clean-room implementation is committed in Spotify REA's own programmatic Android Views code. It uses the Orpheon Classic screenshots as visual references, but does not copy Orpheon source code, third-party source, brand assets, or artwork.

Initial Classic UI:
- Home landing page with category chips, two-column quick links, a horizontal album-art carousel for locally indexed tracks, recent track rows, and playlist rows.
- Search and Your Library bottom-navigation destinations backed by the existing local library index/search and playlist editing code.
- Persistent green-tinted mini-player with current artwork, title, artist/album and play/pause/queue controls.
- Separate full-screen player with cover artwork over a dark green gradient, metadata, seek bar, elapsed/total time, transport controls, shuffle/repeat and an Up Next queue.
- Existing Media3 PlaybackService, session/controller ownership, persisted local library, file picker, metadata resolver, and queue editor remain in place.

The first source commit is `90504734ede289e640a4042b1332b540aea0f55b`; a follow-up refinement is recorded in the current branch history. CI verifies compile/tests/APK packaging, but visual quality and interaction still require a fresh physical-phone screenshot. Artist, album and playlist-specific detail pages and settings are not complete yet.


## Physical-device screenshot refinement — 2026-12-22

The user supplied current Spotify REA screenshots of Home, Search and Library plus Orpheon Classic reference screens. Confirmed discrepancies:
- Home has a redundant "Jump back in" block and duplicated large import buttons; remove them.
- Library renders its new title/filter/sort toolbar plus a legacy nested Library panel containing a count and "New playlist"/"Save queue" actions. This is the primary source of unnecessary vertical height; remove the legacy wrapper and attach the collection rows directly.
- Library title and add/search/more actions should share one compact row.
- Home should lead with compact category chips, Liked Songs and Local Files shortcuts, followed by local album / playlist / recent / artist shelves.
- Search browse grid already follows the two-column reference reasonably well; tighten only spacing/card height.
- Fixed bottom navigation must remain outside the scrollable content, with Home/Search/Library pages independently scrollable; avoid nested scroll containers and hide scroll indicators.
- A persistent local-only Liked Songs playlist is added using the existing versioned LocalLibraryStore snapshot, avoiding a new storage format. Track rows get like/unlike actions.
- Existing Orpheon engine reverse-engineering findings remain architectural guidance only: keep service-owned Media3 player/session, controller-only Activity, event-driven playback state, resilient empty queue, asynchronous metadata/artwork decoding, and persistent queue snapshot semantics. No proprietary source code or proprietary artwork is copied.


## Orpheon visual analysis refresh — 2026-12-22

Read `docs/research/orpheon-ui-analysis.md` before the next UI iteration. Its screenshots-based review records the visual anatomy of Home, Search, Library, the system-bar safe-area defect, remaining differences, and the implementation order. Keep visual observation separate from the playback reverse-engineering findings in `docs/research/findings-index.md`.

The latest capture showed the Home brand mark behind the status bar. The app targets API 36; the root view now applies status/navigation/display-cutout insets. This should move the content into the safe area and keep bottom navigation above the gesture-navigation handle. Re-check on the physical device; an automated APK build cannot verify runtime insets on the user's OEM skin.


The latest screenshot correction also consolidates the Home brand mark and All/Music/Playlists categories into one horizontal top strip. Add/import/playlist/queue actions are in the strip's overflow menu. This follows the visual hierarchy documented in `docs/research/orpheon-ui-analysis.md` and saves one full row of vertical space.


## Orpheon feature implementation program — 2026-12-22

The full staged feature inventory and dependency order are in `docs/feature-parity-roadmap.md`. Treat the Orpheon README as a capability reference only; Spotify REA remains an independent implementation. Preserve legal provider boundaries and no DRM circumvention.

### First new feature: Sleep Timer

- Service-owned, not Activity-owned, so it continues when Home/Search/Library is not visible.
- Uses MediaSession custom commands available to the app's trusted controller.
- Persists an epoch deadline in private app storage and restores it when PlaybackService is recreated.
- Presets: 15, 30, 45, 60, 90 and 120 minutes.
- Cancellation supported.
- At expiry, pause current playback without deleting the queue or clearing the current item.
- Pure timing policy lives in playback-core and has unit tests.
- Physical device expiry/recreation tests remain required.


Sleep Timer permissions were tightened in the follow-up review commit: private timer custom commands are added only for trusted controllers. Untrusted/system media controllers retain Media3's default read-only command set.


## Feature 2 — Playback speed

- Added speed presets: 0.5×, 0.75×, 1×, 1.25×, 1.5×, 1.75×, 2×.
- Activity uses MediaController.setPlaybackSpeed only when COMMAND_SET_SPEED_AND_PITCH is available.
- PlaybackService restores the saved speed on service creation and persists changes from onPlaybackParametersChanged.
- Speed options are accessible from Home overflow and the Now Playing overflow.
- Pure preset validation and label formatting are unit tested.
- Do not publish a public APK automatically during feature development. GitHub Actions must continue testing/assembling and uploading temporary CI artifacts, but publish-preview now requires manual workflow_dispatch with publish_preview=true. Keep release disabled until the user explicitly requests release.


## Feature 3 — Skip Silence

- Added an ExoPlayer-only control method to `Media3PlaybackEngine`, keeping the ExoPlayer unstable API out of the Activity and generic Player abstraction.
- PlaybackService exposes the setting as a trusted-controller-only MediaSession custom command.
- The preference is persisted in private playback preferences and restored when the service is recreated.
- On/Off controls are available from Home and Now Playing overflow menus.
- This applies to REA's local ExoPlayer playback path. Do not imply all future provider/extension audio sources support silence skipping.
- CI verification and physical-device listen testing remain required.


## Feature 4 — Ten-band equalizer

- Added an independent DSP model in playback-core: 31 Hz to 16 kHz, ten bands, -12 to +12 dB and preamp -12 to +12 dB.
- Added common listening presets and a Custom curve.
- Added a Media3 BaseAudioProcessor with per-channel RBJ peaking biquads, smoothed setting transitions, 16-bit/float PCM support, and soft output limiting.
- Flat/off mode copies PCM bytes without sample modification.
- Wired the processor into ExoPlayer's DefaultAudioSink via a custom DefaultRenderersFactory.
- Added app-private persistence and service startup restoration.
- Added a scrollable 10-band UI in Home/Now Playing overflow.
- The EQ applies only to REA's local ExoPlayer PCM path; hardware routing / offload can vary by device. CI and device audio validation remain required.


## Feature 5 — Playback diagnostics ("Stats for nerds")

- Engine exposes the decoder-reported audio Format through its playback abstraction.
- PlaybackService returns trusted-only diagnostics through a read-only MediaSession custom command: available Format fields, buffered-ahead duration, seek/live flags, player state, speed, skip silence and EQ state, plus AudioManager connected-output/mixer information.
- MainActivity refreshes its diagnostics dialog once per second only while visible and cancels polling when dismissed.
- Decoder-reported input format, Android mixer rate and merely connected outputs are labeled separately. No Bluetooth codec or absent bitrate is invented.
- CI verification and device-specific output-route validation remain required.


## Feature 6 — Sleep at end of current track

- Added an end-of-current-track mode to the service-owned timer.
- Stores the target MediaItem ID in private preferences and restores it after service recreation/playback resumption.
- Watches the current item and pauses in the media-item transition callback before the next item continues; Repeat One and state-ended cases are handled.
- Uses a short position watcher near the end as a fallback when duration is known; if paused, it waits for playback to resume.
- If the original item cannot be restored after service recreation, cancels the mode rather than unexpectedly pausing a different track.
- Uses the same service-owned pause path as the duration timer and does not clear the queue.
- CI verification and physical-device timing tests remain required.


## Feature 7 — MusicBrainz catalog search

- Added public MusicBrainz JSON search for recordings, release groups (albums) and artists.
- Client uses HTTPS, a meaningful User-Agent, one-request-per-second throttling, connect/read timeouts, a 1 MiB response cap and at most 20 results.
- Search UI keeps local library matches separate from catalog metadata and starts provider requests only on explicit tap, not on each keystroke.
- Catalog results open their MusicBrainz record and are clearly metadata-only; they do not queue or claim to play audio.
- Query validation, normalization and rate-slot calculations have unit tests.
- CI verification pending.


## Feature 8 — In-app artist and album catalog detail pages

- Artist lookup includes release groups for an in-app discography.
- Release-group lookup includes releases; the provider then looks up the selected release with recordings/media to render its tracklist.
- Every additional lookup passes through the same one-request-per-second throttle.
- Search result taps on artist/album results open an in-app detail page. The Search tab stays selected and Android Back returns to the previous page.
- Album rows show track positions, titles, credited artists and durations only when provided by the catalog. These are not playable queue rows.
- MusicBrainz's own page remains available from the detail screen.
- CI verification pending.


## Latest verified continuation — 2026-12-22

- Commit `d7422ff11f201e6339e3ac92250aaf9c7845d40b` added in-app MusicBrainz artist and release-group detail pages. GitHub Actions run #87 passed unit tests and debug APK assembly; its persistent-preview publish job was skipped. Do not publish or send a finished APK until the user explicitly requests release.
- Commit `307cde8157520a47eecba7da253d0edc404c644e` added MusicBrainz search pagination using 20-result `limit`/`offset` pages, result counts, guarded Load more, retry, stale-response protection, and page-boundary tests. GitHub Actions run #88 passed unit tests and debug APK assembly; artifact `spotify-rea-debug` uploaded. The persistent preview publish job was skipped. Manual device verification is still pending.
- Keep device-only checks explicitly pending. CI success does not establish physical-device playback, audio quality, Android Auto, notification, Bluetooth, or install success.


## Current catalog detail extension — 2026-12-22

- Added the in-app recording detail flow on top of the artist and album pages: recording lookup requests artist credits, ISRCs and associated releases; release rows open the corresponding MusicBrainz release page. Duration and ISRC metadata are shown when the service supplies them.
- Catalog metadata remains non-playable. A MusicBrainz recording or release does not provide an authorized audio stream; no catalog row is added to the local playback queue.
- Recording detail pages passed GitHub Actions run #90 for commit `24b8b37342f3500434b26336ac5bc76bc230b5ad`: unit tests and debug APK assembly succeeded; publish job skipped. Catalog pages now cover recordings, artists, albums, pagination, and associated release links. Device testing is still outstanding.


## Recording detail CI result — 2026-12-22

- GitHub Actions run #90 (`50978858291`) passed unit tests and debug APK assembly for commit `24b8b37342f3500434b26336ac5bc76bc230b5ad`; the preview publish job was skipped.
- Recording lookup is bounded to 25 linked releases, uses the shared MusicBrainz request limiter and response cap, and displays duration/ISRCs only when present in catalog metadata.
- Device-only UI, navigation, slow-network and provider-response validation remains pending.


## Catalog-to-local candidate suggestions — 2026-12-22

- Added read-only MusicBrainz recording-to-local-file suggestions using normalized title, artist and associated-release title similarities. Diacritics and punctuation are normalized; URI duplicates are removed; candidates are ranked and limited.
- Scores are explicitly heuristic estimates, not probabilities or verified identities. The user must select a candidate and confirm before the chosen local URI is played.
- No local metadata, embedded tags, queue, or persistent catalog link is changed by displaying suggestions. Persistent confirmed matches and an override/tag-write policy remain future work. This implementation passed GitHub Actions run #92 (`50979889421`) for commit `23b5de18b350e03020adc0bff1febd122fe4eddc`; the unit tests and debug APK assembly succeeded and preview publishing was skipped. Manual device verification is still pending.


## Local catalog matcher CI result — 2026-12-22

- CI run #92 passed the eight `MusicBrainzLocalMatchPolicyTest` cases and assembled the debug APK.
- The heuristic matcher remains read-only and suggestion-only. There is no persistent catalog ID field, no automatic tag mutation and no claim that a score represents probability.
- Physical-device validation is outstanding, particularly checking false positives, ranking and the confirmation dialog.


## Queue drag-and-drop — 2026-12-22

- Added an explicit long-press drag grip to each queue row. Drop targets call Media3 `moveMediaItem` only when the queue edit command is available and shuffle is off.
- Existing accessible up/down controls remain. Drag indexes are checked by `QueueEditPolicy.dropTarget`; invalid, out-of-range and same-position drops are no-ops.
- Media3 remains the queue source of truth. The existing playback snapshot persists ordered queue URIs, current index, position, shuffle and repeat state; MediaSession resumption reconstructs that order. Reordered-queue round-trip and malformed-snapshot tests passed CI run #99 (`50982150953`). Physical-device gesture, service-restart and resumption validation remain pending.


## Queue drag reorder CI result — 2026-12-22

- The test placement fix landed in `a20a137235eaa54d44bb0a2e94f9e364a58b2ad9`. GitHub Actions run #96 (`50981234733`) passed all unit tests and debug APK assembly; the persistent preview publish job was skipped.
- Drag reorder is implemented in the queue UI alongside the existing move-up/move-down controls. It is disabled while shuffle is active and guarded against invalid indexes.
- Media3 remains the queue source of truth. The existing playback snapshot persists ordered queue URIs, current index, position, shuffle and repeat state; MediaSession resumption reconstructs that order. Reordered-queue round-trip and malformed-snapshot tests passed CI run #99 (`50982150953`). Physical-device gesture, service-restart and resumption validation remain pending.


## Playback snapshot hardening and Home visual density — 2026-12-22

- Commit `75f12f00b7751da651377940843a036bd428bb09` hardened playback snapshot decoding: malformed boolean flags, unsupported repeat values, negative positions, invalid Base64 queue entries and blank queue entries now invalidate the snapshot rather than silently altering restored playback state. Added queue-order/current-index round-trip and malformed-state tests.
- Commit `c3db6d252fd62c341632e5ff6d400d502430ee31` corrected the nullable assertion in the new restoration test. GitHub Actions run #99 (`50982150953`) passed unit tests and debug APK assembly; the preview publishing job was skipped. No APK was released.
- The next visual pass replaces tall empty album/playlist/recent Home cards with compact horizontal action rows. The new UI still needs physical-device screenshot and tap-target validation.


## Latest Home compact-state verification — 2026-12-22

- Commit `0a3564e5a8647d6d992ee00347e8424d728e1007` replaced tall empty album/playlist/recent shelves with compact horizontal action rows. The full row is focusable and clickable, with short explanatory text and a direct action.
- GitHub Actions run #100 (`50982471429`) passed the unit-test and debug APK assembly workflow; persistent preview publishing was skipped.
- Device screenshots and narrow-screen tap-target validation remain pending. The local app is not being represented as pixel-identical to Orpheon until device screenshots are compared.


## Search Browse all artwork implementation — 2026-12-22

- Replaced generic text glyphs in the six Search browse cards with original custom Canvas artwork drawn by `BrowseCardArtworkView`: record, waveform, artist silhouettes, album stack, playlist sheets and local-file folder/music note.
- Cards remain local-library navigation only. The "New releases" label was changed to "Recently added" to avoid implying a remote streaming catalog.
- The change keeps the 2-column card layout and adds clipped rounded outlines, focusability, and accessible card labels. GitHub Actions run #102 (`50983305151`) passed; real-device screenshots and tap-target validation remain pending.


## Library playlist row refinement — 2026-12-22

- Converted saved playlist rows from five always-visible action buttons to an image-led 50dp collage, compact name/count area, Play, and a single options menu.
- Collage tiles use existing local artwork cached by the library store; empty playlists use a built-in local glyph placeholder. No remote images are loaded.
- Options retain Add to queue, Edit tracks, Rename, and confirmed Delete. The full row is focusable and can play the playlist.
- GitHub Actions run #103 (`50983772886`) passed; narrow-device screenshot/tap-target validation remains pending.


## Playlist artwork lookup optimization — 2026-12-22

- Playlist collage rendering now reuses the single `LocalLibrarySnapshot` already obtained by `renderLibrary()`. It builds one URI-to-track lookup per render and passes that map to every row.
- This avoids reopening and decoding the library store once for each playlist. Artwork files are still decoded asynchronously by the existing single-thread artwork executor.
- GitHub Actions run #104 (`50984224355`) passed. Device performance with a large library remains part of manual validation.


## Catalog local-match responsiveness fix — 2026-12-22

- The recording detail page previously loaded the library snapshot and ranked every local candidate synchronously on the UI thread. This has been moved to a dedicated `catalog-local-match` executor.
- The page now displays a short loading status while the snapshot and similarity ranking run in the background. Results are applied only if the same catalog detail request is still active and visible; stale results from previous detail pages are ignored.
- The matcher remains read-only and still requires explicit user confirmation before playing the chosen local file. GitHub Actions run #105 (`50984599079`) passed; large-library device validation remains pending.


## Now Playing responsive artwork sizing — 2026-12-22

- The main Now Playing cover is now capped by both available screen width and 40% of the display height, with a 160dp minimum and 310dp maximum. Short displays get a smaller square cover while wider/taller phones and tablets retain a large artwork-first layout.
- The page remains a vertical ScrollView and the queue remains collapsed by default, so controls stay reachable without clipping or assuming one exact device size.
- GitHub Actions run #106 (`50985037055`) passed. Small-height, landscape and edge-to-edge device validation remains pending.


## Consolidated UI verification — 2026-12-22

- Search Browse all geometric artwork: CI run #102 passed.
- Library playlist rows and local artwork collages: CI run #103 passed.
- Reused playlist artwork track lookup: CI run #104 passed.
- Background catalog-to-local matching and stale-result guard: CI run #105 passed.
- Responsive Now Playing artwork sizing: CI run #106 passed.
- These successes cover automated tests/build only. Device screenshot, narrow-display, accessibility, large-library and install validation are still outstanding.
- Queue-order persistence is already implemented by `PlaybackSnapshot` / `PlaybackSnapshotCodec` and MediaSession resumption; it is not an unfinished feature. Validate it on a physical device after dragging items and restarting the service.


## Now Playing vertical balance refinement — 2026-12-22

- Replaced the fixed 8dp artwork top margin with a height-aware 16/24/28dp spacing policy, moving the cover lower on normal and tall displays while keeping compact windows tighter.
- Replaced the 40%-height cap and forced 160dp minimum with a 36%-height cap and no artificial minimum, so short or split-screen windows can shrink the artwork instead of forcing it beyond the available layout.
- Added pure Kotlin policy tests for display-height caps, content-width caps, compact layouts, and spacing thresholds.
- GitHub Actions run #108 (`50985880916`) passed unit tests and debug APK assembly for commit `e5f1ee0d62ac8777bd5540d3959eed4d08ac0f67`; the debug artifact uploaded and the persistent preview-publishing job was skipped.
- Physical-device screenshots, landscape/split-screen, tap-target, and edge-to-edge checks remain pending. Do not claim visual parity until screenshots are compared on hardware.


## Release hold and continuity checkpoint — 2026-12-22

- Current `main` head: `e5f1ee0d62ac8777bd5540d3959eed4d08ac0f67` (`ui: balance Now Playing artwork on compact screens`).
- CI run #108 (`50985880916`) passed the unit-test and debug-APK assembly job. The `spotify-rea-debug` artifact uploaded. The public preview-publishing job was skipped.
- The existing public `preview` tag still points to older commit `1ddb2e4c7cf2cd413496c6c6fe7b83c247d10357`; it does not represent current `main`. Its APK is an older debug test build.
- The workflow publishes a replacement preview only through manual `workflow_dispatch` with `publish_preview=true`. Do not dispatch that workflow or update the tag/release until the project owner explicitly authorizes a release.
- The repository visibility was observed as `public` on 2026-12-22. Do not change visibility without explicit owner instruction.
- README and installation guidance were corrected so the old preview is not presented as the latest/current APK.
- Work remains in development: no physical-device verification has been reported for the newest Now Playing layout. Continue recording automated CI and device-only validation separately.
- Durable project history and decisions belong in this file; do not claim that account-level Memory was updated when the project memory feature is unavailable.


## Centralized Settings page — 2026-12-22

- Added a dedicated scrollable Settings page reachable from the Home overflow and Now Playing overflow menus.
- The Playback section routes to the existing service-backed Sleep Timer, Playback Speed, Skip Silence, Equalizer and Stats for nerds dialogs. No duplicate controls, fake state or parallel preference store were introduced.
- Added a short About section that accurately describes Spotify REA as a local audio player using the Android media service.
- Home and Now Playing entry points passed GitHub Actions run #110 (`50986843910`). The Library-header shortcut and all three menu entry points passed GitHub Actions run #112 (`50987255773`). Physical-device navigation, tap-target and font-scaling checks remain pending.


## Settings navigation CI result — 2026-12-22

- Home overflow and Now Playing overflow Settings access passed run #110 (`50986843910`).
- The Library-header shortcut passed run #112 (`50987255773`), confirming all three entry points compile and the debug APK assembles.
- The Settings page reuses existing service-backed dialogs for Sleep Timer, Playback Speed, Skip Silence, Equalizer and Stats for nerds. It does not add duplicate preference state.
- Device checks for return navigation, mini-player visibility, font scaling and touch targets remain outstanding.


## Smart Shuffle implementation checkpoint — 2026-12-22

- Added a pure Kotlin SmartShufflePolicy that keeps the currently playing queue index first, randomizes the remaining indices using a reproducible seed, and guarantees every queue index appears exactly once in a cycle. Added JVM tests for empty/single queues, current-item anchoring, full-permutation coverage, invalid current indices, and seed determinism.
- Added a service-trusted MediaSession custom command. Media3PlaybackEngine applies the tested policy using Media3's ShuffleOrder.DefaultShuffleOrder; the Activity's shuffle control now requests Smart Shuffle rather than directly toggling Media3's default order.
- Playback snapshot v2 now stores the exact complete shuffle traversal. Service and Activity restoration remap the stored order to the actually restored queue (including the case where unavailable URI entries are omitted) and resume at the stored current item. Legacy v1 snapshots without the order remain readable and start a new cycle anchored at the saved current track.
- Queue membership/order changes while shuffle is on intentionally start a fresh complete cycle from the active track to avoid stale indexes. The service-owned Media3 player remains the source of truth; there is no Activity-side queue mirror.
- CI run #113 (`50988016482`) passed the first Smart Shuffle implementation; CI run #116 (`50988664700`) passed the Media3 forward/backward traversal test; CI run #120 (`50990092718`) passed snapshot v2 persistence/restoration and the complete test/debug build. Physical-device validation remains required for full-cycle traversal, queue edits, Repeat All, append/remove during shuffle, and service recreation.
- No preview APK was published, no release tag was moved, and no release workflow was dispatched.


## Crossfade design spike — 2026-12-22

- Added `docs/architecture/crossfade-design.md` after checking the current Media3 upstream crossfade discussion and relevant audio-output APIs.
- The upstream crossfade request remains open. Contributor discussion documents why delayed `AudioProcessor` buffering cannot reliably implement user-triggered Pause/Next fades; a dual-ExoPlayer/ForwardingPlayer approach is mentioned as experimentation, not as a supported production recipe.
- The design recommends an isolated, disabled-by-default dual-player prototype only after defining a single logical MediaSession player, one audio-focus owner, queue/Smart Shuffle integration, sleep-timer semantics, pause/seek/skip cancellation, EQ consistency, and device resource limits.
- No crossfade code or setting has been added. Crossfade remains unfinished pending an isolated prototype and physical-device acceptance tests.


## Smart Shuffle Media3 traversal test — 2026-12-22

- Added a second-level JVM test using Media3's actual `ShuffleOrder.DefaultShuffleOrder`. It checks the cycle starts on the playing queue item, visits every queue index exactly once in the forward direction, reaches Media3's end sentinel, and returns the exact reverse traversal through previous-index calls.
- This supplements the pure `SmartShufflePolicy` tests; Media3 forward/backward traversal passed in CI run #116 (`50988664700`).


## Smart Shuffle snapshot v2 and restoration review — 2026-12-22

- The full shuffled index permutation is persisted in playback snapshot v2. The decoder accepts legacy v1 snapshots and rejects a malformed v2 permutation rather than silently using a partial or duplicate order.
- The Activity and MediaSession resumption paths preserve the saved current item, position, and order while mapping old queue indexes to the filtered restored queue. If a queue URI is unavailable, the current position resets only when the saved current URI itself could not be restored.
- The engine detects queue membership/order changes while shuffle is active and starts a fresh cycle from the active item. This behavior avoids stale index permutations but must still be verified against real queue mutation and player event ordering on device.
- The combined snapshot v2 and restoration implementation plus corrected test fixtures is commit `3b0fd15a384b4165c6416fdd96da5e1848154354`. GitHub Actions run #120 (`50990092718`) passed all unit tests and debug APK assembly; the temporary `spotify-rea-debug` artifact uploaded and the persistent preview publication job was skipped.


## Smart Shuffle snapshot test correction — 2026-12-22

- CI run #118 (`50989595370`) compiled the changed Kotlin sources but exposed two test-fixture mistakes: the new test strings used literal backslash-n delimiters. The fixtures were corrected to use actual newline delimiters; run #120 (`50990092718`) then passed the full test suite and debug APK assembly.


## Crossfade eligibility policy — 2026-12-22

- Added pure `CrossfadePolicy` in the playback core. It evaluates configured duration, queue size, current/next indexes, known durations, and live-item flags, then computes a fade start and overlap duration.
- The overlap is clamped to at most half of the shorter track. Disabled mode, one-item queue, no next item, same-item/Repeat One traversal, live or unknown-duration sources, invalid configured range, and effectively zero-length windows are rejected.
- The caller contract requires the active Media3 player's `nextMediaItemIndex`, preserving Smart Shuffle and Repeat All order rather than calculating the next item from playlist position.
- This is pure scheduling logic only. No second ExoPlayer, audio mixing, fade scheduler, Settings control, or user-facing Crossfade toggle has been added. GitHub Actions run #123 (`50990632774`) passed the Crossfade policy tests and debug APK build; physical-device audio validation is still pending.


## Crossfade policy CI checkpoint — 2026-12-22

- Commit `bb7579c6e07198847262e7d9c2c8f6474690a615` adds `CrossfadePolicy` and ten JVM tests for eligibility, short-track clamping, repeat-one/single-item rejection, missing next entry, unknown/invalid durations, live items, configured duration bounds, and Repeat All traversal wrap.
- GitHub Actions run #123 (`50990632774`) passed `:core:playback:testDebugUnitTest`, `:app:testDebugUnitTest`, and `:app:assembleDebug`; the temporary `spotify-rea-debug` artifact uploaded. The persistent preview-publishing job was skipped.
- The policy is not an audible crossfade. A service-owned dual-player prototype, a single audio-focus owner, media/metadata handoff, audio mixing, Settings control, and physical-device listening tests remain outstanding.


## Missing-current-track restore edge case — 2026-12-22

- Extracted queue-index remapping into pure `PlaybackQueueRestorePolicy`, shared by Activity restoration and MediaSession resumption.
- If a non-current URI is unavailable, its index is removed from the saved shuffle order while preserving the current item, position, and remaining cycle. If the saved current URI is unavailable, restoration falls back to the first available item at position zero and discards the old order so a fresh complete cycle is generated.
- Added JVM tests for complete and partial restores, missing current versus non-current items, legacy/disabled shuffle, malformed orders, and invalid index maps. GitHub Actions run #129 (`50991757670`) passed the full playback/app unit suites and debug APK assembly; temporary CI artifact uploaded and persistent preview publication skipped.


## Restore-policy test expectation correction — 2026-12-22

- CI run #127 (`50991446515`) compiled the new restore-policy code but one test expected the wrong remapped order for a missing non-current item. The implementation correctly filtered the missing original queue index and mapped the surviving order to the restored queue; the fixture expectation was corrected to `[1, 0, 2]`. CI run #129 (`50991757670`) then passed.


## Crossfade audio-focus and preload research — 2026-12-22

- Media3 issue #1798 remains open. Its report says two ExoPlayers both configured to handle audio focus can interfere so only one plays in the described scenarios; disabling focus handling on both lets both play but removes automatic call interruption. The reporter later states they solved their case with one manager-level focus handler aware of every active ExoPlayer. This reinforces that a service-owned single audio-focus coordinator is a hard requirement for a dual-player prototype.
- Media3 `ExoPlayer.PreloadConfiguration` offers single-player playlist preloading, disabled by default, to reduce join latency for the next item. It does not mix two audio sources, so it is not crossfade. The current design treats it as a separate lower-risk optimization and requires validation with custom Smart Shuffle order before activation.
- Crossfade remains unimplemented at the audio-output level. No second player or Settings switch has been added.


## Crossfade policy boundary tests merged — 2026-12-22

- Expanded `CrossfadePolicyTest` with explicit checks for invalid current indexes and queue sizes, next-track duration clamping, the maximum configured duration, and the exact minimum effective-overlap boundary.
- PR #1 was squash-merged as `e7c78971c9d48c807b3812f67beda12f28e8efd7`. PR CI run #124 (`50990902956`) passed unit tests, debug APK assembly, and artifact upload; preview publication was skipped. Main CI run #126 (`50991161151`) also passed.
- These tests validate eligibility/window math only. No dual-player crossfade, audio mixer, fade scheduler, Settings toggle, or physical-device audio validation is complete.

## Local Search category filters — 2026-12-22

- Added local Search result scopes: All, Songs, and Playlists. The filter is applied after existing query matching, preserving track/playlist matching and result order.
- Search category filtering uses a pure `LocalSearchFilterPolicy`; MusicBrainz catalog metadata results remain in their separate, explicitly non-playable catalog panel.
- Added unit tests for all scopes, ordering, empty result sets, and preserving the original matching snapshot. The filter chips are keyboard-focusable and use 48dp minimum height.
- PR #2 CI run #130 (`50992057903`) passed unit tests, debug APK assembly, and artifact upload; preview publication was skipped. After aligning the branch with main commit `5a35124`, rebased PR CI run #132 (`50992594724`) also passed unit tests, debug APK assembly, and artifact upload; preview publication remained skipped.
- Physical-device screenshot review, narrow-width and large-font layout checks, and touch interaction validation remain pending. Advanced catalog filters remain planned.


## Optional next-track playlist preloading — 2026-12-22

- Added a Playback settings option for Media3 1.11.1's single-player playlist preloader. The preference is off by default and persisted by PlaybackService.
- When enabled, the engine targets three seconds of next-item preloading and recalculates configuration on queue membership/order changes, Smart Shuffle changes, and repeat-mode changes. It relies on Media3's timeline traversal, not a separately calculated next index; Media3's `MediaPeriodQueue` calls `Timeline.getNextWindowIndex` with the active repeat mode and shuffle flag.
- The effective preload target is disabled for empty/single-item queues and Repeat One. DefaultLoadControl continues preloading only when no player load is active. No custom LoadControl, second player, audio mixer, or audio-focus changes were introduced.
- Added JVM tests for default-off, target duration, empty/single-item queue, Repeat One bypass, and Repeat All eligibility.
- Draft PR #3 CI run #135 (`50996668352`) passed unit tests, debug APK assembly, and artifact upload. The persistent preview-publishing job was skipped.
- This feature may reduce join/start delay but does not make two tracks audible at once. It is not crossfade. Device latency, memory/battery, shuffle/repeat, local URI and service-recreation tests remain pending.


## Crossfade equal-power gain policy groundwork — 2026-12-22

- Created isolated branch `work/crossfade-gain-policy` from main commit `f9f8b487ea5d030353939f759719b69cca93338e`.
- Added pure `CrossfadeGainPolicy.at(progress)`, using cosine/sine quarter-waves to calculate complementary outgoing/incoming gain values. Progress must be finite and is clamped to [0, 1]; exact transition endpoints return exact zero/full values.
- Added JVM coverage for start/end, midpoint, squared-gain normalization across 101 samples, bounds and monotonic direction, clamping, and rejection of NaN.
- This is mathematical groundwork only. It is not wired to the playback engine or service, does not mix audio, and does not make Crossfade an implemented feature. Peak/clipping behavior with correlated material and real-device listening remain unresolved.


## MediaSession logical-player architecture discovery — 2026-12-22

- Verified the pinned AndroidX Media3 1.11.1 source for `ForwardingSimpleBasePlayer`: https://github.com/androidx/media/blob/1.11.1/libraries/common/src/main/java/androidx/media3/common/ForwardingSimpleBasePlayer.java.
- It provides a protected `setPlayer` delegate-swap API, migrates its listener from the old player to the new one, checks for identical application loopers, and invalidates wrapper state. This is the preferred candidate for a MediaSession-facing logical Player in a dual-player prototype.
- Important constraints: both ExoPlayers must share the same looper; a subclass should expose only service-controlled promotion; the service must release both players because the base release handler only releases the current delegate; and the standby queue/repeat/shuffle/playback parameters must be synchronized before promotion.
- The wrapper alone does not coordinate commands to both players during overlap, audio focus, clock drift, EQ/speed, metadata/snapshot timing, or sleep-timer semantics. No dual-player runtime code has been added.


## Crossfade transition state machine groundwork — 2026-12-22

- Created isolated branch `work/crossfade-transition-machine` from main commit `86effd159fb508b59322afd31a4ba7df7b644c56`.
- Added `CrossfadeTransitionMachine`, a pure Kotlin coordinator contract that emits prepare/start/gain/pause/resume/promote/release/cancel commands. It uses the existing `CrossfadePolicy` eligibility/window calculation and `CrossfadeGainPolicy` equal-power gain curve.
- The state machine gates overlap on readiness and window-start position, validates transition IDs and queue revision on async readiness/position callbacks, preserves gains through pause/resume, and cancels stale incoming audio on queue changes, backwards seek, explicit cancellation, or re-arm.
- Added JVM tests for the lifecycle, traversal index, readiness, start/midpoint/end, duplicate completion, pause/resume, stale callbacks, queue mutation, seek cancellation, explicit cancellation, and re-arming.
- This is a command-producing pure policy. It does not create or control ExoPlayers, synchronize clocks/positions, own audio focus, or change the service's single-player MediaSession path. The real dual-player coordinator remains unimplemented.


- Refinement: if standby preparation completes during the overlap, the machine seeks the incoming item to the elapsed overlap offset before starting it with the current gain. If readiness arrives at or after the window end, it cancels instead of emitting an artificial instantaneous promotion. Added tests for both cases.


- Refinement: the startup command sequence is now explicitly `SeekIncoming` → `SetGains` → `StartIncoming`, so the incoming player's volume is set before it can become audible. Tests assert this order.


- Refinement: transition position updates now require both the queue revision and the logical current media ID to match the armed plan. A natural track transition can occur without a queue edit; the machine cancels stale work when the current ID changes. Added a regression test for this case.


## Crossfade MediaSession facade prototype — 2026-12-22

- Created isolated branch `work/crossfade-session-player` from main commit `41b064405e878761dfb9c80edc0c6c5a4bb34e2d`.
- Added `CrossfadeSessionPlayer`, a thin `ForwardingSimpleBasePlayer` subclass using the exact Media3 1.11.1 `setPlayer` delegate-swap API. It rejects self-promotion and changes after release.
- The facade's release path releases only its currently delegated player. The service-owned pair manager must release the other (standby) player separately and exactly once.
- Added Robolectric tests using a small local `SimpleBasePlayer` fake for logical current-item handoff, active delegate release, self-promotion rejection, and promotion-after-release rejection. Only Robolectric 4.18.1 was added as a test dependency; no production runtime code or MediaSession wiring has changed yet.
- This facade is an isolated prototype component, not an audible crossfade implementation. Audio focus, queue synchronization, command routing to both players, EQ/speed parity, clock drift and physical-device listening remain outstanding.


## Crossfade audio-focus policy groundwork — 2026-12-22

- Created isolated branch `work/crossfade-audio-focus-policy` from main commit `adc3194757d8e6d2d8117224ad2b86af71f5fe7c`.
- Added instance-owned pure `CrossfadeAudioFocusPolicy` with phases for idle, waiting, focused and transient loss; handles granted/delayed/failed request results and gain/permanent-loss/transient-loss/duck callbacks.
- Policy emits explicit commands to request/abandon one focus request and fan play, pause and duck state to the player pair. It does not start audio before focus is granted, preserves user intent for transient loss, and ignores stale gain after pause/permanent loss.
- Added JVM tests for request de-duplication, delayed gain, request failure, transient resume, duck/restore, permanent loss, pause/stop, stale callbacks and re-request.
- Platform references: https://developer.android.com/media/optimize/audio-focus and https://developer.android.com/reference/android/media/AudioFocusRequest. Media3 multi-ExoPlayer focus issue: https://github.com/androidx/media/issues/1798.
- This remains pure policy only. No AudioManager adapter, service wiring, second ExoPlayer, or user-facing Crossfade setting has been added. The Android adapter must own one reusable AudioFocusRequest for both players and execute all group commands on their shared application looper.


- Platform nuance: Android 8+ normally performs automatic ducking for all active players in the app without delivering a duck callback, unless the request opts into manual duck handling via `setWillPauseWhenDucked(true)`. The eventual adapter must choose automatic or manual ducking and never apply both. For API 35+ the request must occur while the app is topmost or running a foreground service, and focus should be requested from the MediaSession play path.


## Crossfade outgoing end-boundary hold — 2026-12-22

- Created isolated branch `work/crossfade-end-boundary` from main commit `95e19feefcb084121e9a022a72d5187f927563f3`.
- Media3 1.11.1 exposes unstable `ExoPlayer.setPauseAtEndOfMediaItems(true)`, which prevents the outgoing player from auto-advancing at the logical current item boundary while the incoming player overlaps. Pinned source: https://github.com/androidx/media/blob/1.11.1/libraries/exoplayer/src/main/java/androidx/media3/exoplayer/ExoPlayer.java.
- Added `SetOutgoingPauseAtEnd(transitionId, enabled)` commands to `CrossfadeTransitionMachine`. It enables the hold on fade start and disables it when an active fade is cancelled. The hold is not enabled during preparation/readiness waiting.
- Tests cover enable-before-start sequencing and disable-before-cancelling incoming audio.
- Integration rule: on successful promotion, the service manager must pause/clear the outgoing player's old queue before resetting its pause-at-end property and reusing it. On cancellation, preserve user intent; if outgoing already reached the end and auto-paused, resume only if logical play intent remains active. Never blindly resume after user pause or sleep-timer stop.
- No ExoPlayer/service runtime integration is added yet.


- Additional runtime requirement: because pause-at-end can stop normal position polling at the outgoing boundary, the service manager must listen for `PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM` and feed the final position to the transition machine to promote immediately. On successful completion, pause/clear outgoing queue before resetting its hold flag and reusing it. On cancellation, clear the hold and resume the outgoing player only if logical play intent remains true. Transient focus loss preserves the hold; permanent focus loss cancels the transition.
- Added a regression test proving re-arming during a fade resets the outgoing boundary hold before cancelling the old standby and preparing a different next item.


## Android crossfade audio-focus adapter prototype — 2026-12-22

- Created isolated branch `work/crossfade-audio-focus-adapter` from main commit `001b92fd410dd34dfc43d88a0551e5a7e6ad3f0d`.
- Added `CrossfadeAudioFocusController`, an Android adapter around the pure `CrossfadeAudioFocusPolicy`. It owns exactly one reusable `AudioFocusRequest` with media/music attributes, delayed-gain support and a listener on the shared player handler; the exact same request instance is reused for abandon.
- Chooses Android platform automatic ducking with `willPauseWhenDucked=false`; adapter ignores `AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK` callbacks defensively to avoid applying an additional manual attenuation. Transient loss pauses both players while preserving intent, focus gain resumes, permanent loss pauses and abandons.
- Public methods enforce access on the player handler looper. Service integration must call request from MediaSession play path immediately before starting playback. Both ExoPlayers must set `handleAudioFocus=false` and execute pair commands on that same looper.
- Added Robolectric tests for granted/delayed/failed focus, reuse of request on abandon, transient interruption/regain, auto-duck behavior, stale gain after pause, and idempotent close.
- No `PlaybackService` wiring or second player creation has been added. Android phone-call, navigation prompt, Bluetooth and API 35 foreground-service behavior still need device validation. Official guidance: https://developer.android.com/media/optimize/audio-focus.


## Crossfade two-player ownership primitive — 2026-12-22

- Created isolated branch `work/crossfade-player-pair-owner` from main commit `5b520275075ea00eacd8c5feb4058748d3500cc7`.
- Added `CrossfadeExoPlayerPair`, which creates and owns two ExoPlayers on one explicit application looper, applies the same media/music attributes and ten-band EQ renderer factory to each, and sets `handleAudioFocus=false` on both. It exposes one `CrossfadeSessionPlayer`; active starts at volume 1 and standby at volume 0.
- Added operations for equal-power gain application, outgoing pause-at-item-end, READY/expected-media-ID-gated incoming start, pair pause/resume, incoming cancellation, logical promotion, and clearing/resetting the outgoing player before standby reuse.
- Pair close releases the active delegate through the logical player and releases the inactive player itself. Operations enforce the shared looper and reject use after close.
- Added Robolectric tests for player distinction/shared looper, initial mute state, gain bounds, active-only boundary hold, standby cleanup, outgoing queue clear before boundary reset, and idempotent release.
- Important unfinished work: no queue/shuffle synchronization, MediaSession play-command gating, metadata/snapshot handoff, transition-machine executor, or AudioManager controller wiring has been added. This is an ownership primitive only; do not connect it to `PlaybackService` or expose a setting until those behaviors are implemented and validated.


## Crossfade queue/shuffle synchronizer prototype — 2026-12-22

- Created isolated branch `work/crossfade-queue-mirroring` from main commit `50003d65cfee9b905f444f9c75cf1a8f6c00cc8c`.
- Added pure `CrossfadeQueueTraversalPolicy`: walks Timeline previous/next links with repeat off to reconstruct the full underlying traversal order, then verifies the calculated next index against the active player's actual `nextMediaItemIndex` for its repeat mode. Repeat One, no next item, incomplete/invalid traversal and mismatches fail closed.
- Added `CrossfadeQueueSynchronizer`: captures queue items, current/next indices, queue revision, repeat/shuffle settings, full traversal permutation, playback/track-selection parameters, playlist metadata, audio attributes, skip-silence state and app looper. It validates one window per item, matching timeline/playlist IDs and URIs, and distinct nonblank IDs because transition callbacks key on media ID.
- `applyToStandby` clears old standby state, installs underlying MediaItems with the active next entry selected at position zero, applies the exact `DefaultShuffleOrder`, restores repeat/shuffle and playback/audio settings, and keeps standby muted/unprepared. It deliberately does not call prepare; coordinator arms the matching revision and decides when to prepare/wait READY. `synchronize` clears standby if capture is ineligible to prevent stale next-track playback.
- Added JUnit traversal tests for sequential, mid-permutation shuffle, Repeat All wraparound, Repeat One, final Repeat Off, single-item, malformed permutation and next-index mismatch; added Robolectric actual ExoPlayer mirror tests including queue/shuffle/repeat/speed/metadata/audio attributes/skip silence.
- No PlaybackService wiring, transition-machine execution, or audible Crossfade setting yet. Queue-revision ownership, logical metadata/snapshot handoff and device validation remain outstanding.

- Queue revision contract: the service must increment the supplied generation whenever queue membership/order, shuffle mode/order, repeat mode, or the selected next traversal item changes. The next item can change without the MediaItem list changing, so treating queueRevision as list-edit-only would permit stale preloads.


## Crossfade arm-after-prepare path — 2026-12-22

- Created isolated branch `work/crossfade-arm-after-prepare` from main commit `46c215d305ebefde8e271c174b7b1366e64713ca`.
- Current `LocalLibraryTrack` stores tags/artwork but not duration. The next item's duration may be unknown until the standby ExoPlayer is prepared.
- Added `CrossfadeTransitionMachine.armPrepared(...)`: called after exact queue mirroring and standby reaches READY, with a request built from measured active/standby durations. It enters READY without emitting another `PrepareIncoming` command. It returns null when eligibility/window cannot be computed and rejects identical IDs, negative queue revision and replacing a still-pending transition.
- Coordinator contract: explicitly cancel/execute old transition cleanup before replacing standby; verify the captured queue revision/current item still match when READY arrives; read measured durations; call `armPrepared`; if null, clear standby and continue normal playback. Never guess duration from file size/title/catalog.
- Existing `arm()` remains for cases where both durations are already known. No PlaybackService wiring or audible crossfade has been introduced.


## Crossfade MediaSession command interception — 2026-12-22

- Created isolated branch `work/crossfade-session-command-interception` from main commit `7943a860fc5a82e76721dd962319fa6b20664b82`.
- Added optional `CrossfadeSessionCommandInterceptor` to `CrossfadeSessionPlayer`. With it installed, MediaSession Play/Pause route to the coordinator (instead of direct single-player forwarding), Stop is intercepted before active stop, and Seek/Next/Previous, queue set/add/move/remove/replace, repeat/shuffle, playback parameters and track-selection changes notify coordinator before delegating. No interceptor means transparent forwarding as before.
- Added master-volume separation to `CrossfadeExoPlayerPair`: `masterVolume` is independent from outgoing/incoming source gains and actual player volumes are master × gain. `CrossfadeSessionPlayer` reports master volume through its logical state provider, and MediaSession volume command calls coordinator hook so the pair stays balanced during the fade.
- Added Robolectric tests for Play/Pause interception (neither ExoPlayer starts until coordinator action), Stop, seek/queue events, repeat/shuffle/settings events, transparent fallback, and master-volume persistence when crossfade gains change.
- No service coordinator/interceptor installation or audible Crossfade integration has been added yet. The next coordinator should route Play/Pause/Stop through `CrossfadeAudioFocusController`, pair methods, cancel on seek/queue changes, increment revision for repeat/shuffle, mirror speed/track selection, and route volume to `pair.applyMasterVolumeOperation(volume, operationType)`.

- Added a Robolectric regression test that confirms delegate promotion changes `currentMediaItem` and delivers one `onMediaItemTransition` after the shared application looper dispatches queued events. Tests must drain the looper before asserting listener delivery; coordinator must not synthesize a duplicate transition. End-to-end service Sleep Timer behavior remains an integration test.

- Queue command interception uses a re-entrancy guard because Media3 implements Replace Media Items using add/remove hooks. One public replacement now emits one queue invalidation callback; a Robolectric regression test verifies it.

- Fallback detail: `CrossfadeExoPlayerPair` installs its own logical-volume setter so MediaSession volume commands update master volume even before the optional command interceptor is attached. Once attached, interceptor `onVolumeRequested` takes precedence. Both paths keep physical volumes at master × source gain and logical volume equal to the user's master setting.


- Media3 volume operation fidelity: `CrossfadeSessionCommandInterceptor.onVolumeRequested` now carries both the requested value and Media3 operation type. `CrossfadeSessionPlayer` exposes its logical master value and remembered non-zero unmute value; the pair applies SET_VOLUME, MUTE, and UNMUTE to both ExoPlayers while retaining source gains. The last non-zero master volume is restored by UNMUTE; direct slider SET_VOLUME(0) also preserves the prior non-zero restore point.
- Added Robolectric coverage for pair-wide mute/unmute with the interceptor installed and through the pair-owned fallback volume setter.
- CI run #196 on the earlier PR #13 commit failed only in the promotion-listener assertion; priming the outgoing facade state before attaching the test listener was committed as `a6026fd68c21571ee2f30590dd4d23ac97abe695`. PR CI run #203 and post-merge main CI run #204 both passed.


## Crossfade seek acknowledgement and alignment gate — 2026-12-22

- Created isolated branch `work/crossfade-seek-acknowledgement` from main commit `ff0af146f2b1b5a7517a71648ef2b2e6ce02ec3c` after PR #13 and main CI run #204 passed.
- Refined `CrossfadeTransitionMachine` with a separate `SEEKING` phase. Entering the overlap now enables the outgoing end-boundary hold and emits a uniquely identified `SeekIncoming` request only. It does **not** set incoming gain or start incoming playback in that command batch.
- Added `onIncomingSeekCompleted(...)`: only the active transition + seek request + incoming media ID + queue revision + outgoing media ID can advance. The coordinator must call it after it observes the standby player's actual post-seek position.
- If the outgoing source advances while standby seek is pending, the machine requests a new seek to the latest elapsed overlap offset with a new request ID. Playback starts only after actual standby position is within 100 ms of the current desired offset; it then emits `SetGains` followed by `StartIncoming`.
- Alignment is bounded to three seek attempts. Persistent misalignment cancels and clears standby; reaching the overlap end, a backward seek, queue/current-item invalidation, or pause during seek also cancels and removes the outgoing boundary hold. Old callbacks cannot start a cancelled/superseded transition.
- Tests cover stale IDs/revisions, late readiness, drift while seeking, stale superseded seek completions, the 100 ms acceptance window, bounded retries, pause/backward-seek/window-end cleanup, and unchanged fade/pause/resume/promotion behavior.
- This remains a pure state-machine prerequisite. No service coordinator or audible crossfade is wired yet; PlaybackService remains on the single-player engine. PR CI run #207 passed unit tests and debug APK assembly; merge commit `061acdbd8e9d84dc05df5a4d5902a2e9aa0428e7` is on main and post-merge CI run #208 passed.


## Crossfade pair command/focus bridge — 2026-12-22

- Created isolated branch `work/crossfade-pair-command-controller` from PR #14 merge commit `061acdbd8e9d84dc05df5a4d5902a2e9aa0428e7`.
- Added `CrossfadePairCommandController`, which installs `CrossfadeSessionCommandInterceptor` on a service-owned pair and owns exactly one `CrossfadeAudioFocusController` on the pair's application looper.
- MediaSession Play waits for the shared audio-focus result before calling `pair.playForFocusGain()`; Pause and focus interruption pause the pair; Stop clears standby and outgoing boundary hold before the active delegate stops.
- Seek, queue mutation and repeat/shuffle changes cancel stale standby state, restore outgoing gain, release pause-at-end, and advance a service-owned queue revision. The service can also call `onLogicalMediaItemChanged()` on actual current-item transitions (including normal traversal/promotion) to invalidate stale standby. Playback speed and track-selection parameter changes are mirrored to standby. Media3 SET_VOLUME/MUTE/UNMUTE go through the pair master-volume policy.
- Controller close clears standby and outgoing boundary state, abandons focus, and does not release the pair. Its closed interceptor deliberately remains installed until the MediaSession player is released, so a late Play command fails closed rather than falling back to single-player playback. Required teardown order: release MediaSession, close controller, then close pair.
- Added Robolectric tests for delayed focus, focus transient loss/gain, play/pause, stop cleanup, seek cleanup, queue/traversal revision, parameter mirroring, volume/mute, and close ownership.
- This is the command/focus bridge only: it does not synchronize/prepare queues, execute the transition machine, schedule ticks/seeks, promote players, or wire into `PlaybackService`. No audible crossfade or setting is enabled. CI validation is pending for the latest fail-closed teardown revision.

## Spotify APK research integration — 2026-12-22

The modified Spotify APK 9.2.8.2987 has a working static-analysis record at `docs/research/spotify-apk-9.2.8.2987-analysis.md`. It documents the package/resource inventory, verified startup call sites for third-party injection code, the promotional dialog and remote updater evidence, SpotXero/LSPatch metadata, and strict limits on what the static evidence proves.

A clean-room streaming foundation was added in `:core:streaming`:
- `StickyEndpointSelector` validates unique HTTPS endpoints and orders them by configured order until a successful endpoint is recorded.
- The most recently successful endpoint is preferred on later requests, with remaining configured endpoints as fallbacks.
- This is policy-only; it does not issue HTTP requests or implement a Media3 DataSource.
- Unit tests cover order, sticky preference, reset, invalid IDs, duplicate IDs, and HTTPS validation.

The module is included in Gradle settings and Android CI. Do not claim online streaming is implemented until a provider contract, authorized source, Media3 data-source integration, request cancellation/timeouts, status/range validation, and device tests exist. Never copy Spotify decompiled code, assets, tokens, private URLs, or subscription/DRM bypass logic.


## Native audio and external effect-session bridge — 2026-12-22

Static Smali inspection of the supplied Spotify 9.2.8.2987 specimen identified a Java AudioTrack output path, an Oboe renderer path, track/session listeners, underrun bookkeeping, and an AudioEffectsListener that opens/closes Android external audio-effect control sessions as playback starts/pauses and when an opened track is destroyed.

The listener registration path is now traced through the supplied archives: the provider code constructs AudioEffectsListener, and the playback coordinator registers it with AudioRenderer. Both AudioTrackAdapterImpl and OboeRenderer implement the shared AudioTrackAdapter interface. The native driver also exposes a 512-frame normal start gate, Android underrun counter handling, 200 ms/1000 ms volume ducking ramps toward a 0.25 floor in 50 ms steps, and explicit flush/destroy callbacks. These are static observations, not device-performance measurements.

A clean-room equivalent Android integration was added to the existing feature branch:

- Added `AudioEffectSessionPolicy` in `:core:playback`. It emits OPEN/CLOSE actions only for a positive session ID while playback is active, closes the old session before replacing it, ignores duplicate events, and closes idempotently during teardown.
- Added seven JUnit tests covering delayed ID arrival, pause/resume, session replacement, invalid IDs, idempotent teardown, and duplicate callbacks.
- Wired `PlaybackService` to Media3 `Player.Listener.onAudioSessionIdChanged`, `onPlaybackStateChanged`, and `onPlayWhenReadyChanged`. The service opens the Android AudioEffect control session once a positive session ID is available and playback has been requested outside IDLE/ENDED states, so it stays open during buffering and can prepare before audio starts. Pause, stop, end, session replacement, and teardown close the appropriate session. OPEN includes music content type; broadcast exceptions are isolated from playback.
- Added `docs/architecture/audio-output.md` to explain the boundary between external effect controllers and REA's own ten-band PCM equalizer.
- Added the current positive audio-session ID to the playback-statistics bundle and exposed it as a row in the diagnostics panel so device validation can verify whether Media3 has supplied a session identifier.

Current-turn commits:
- Policy: `1e37ba8a7fb134d17b9a2b0b1f17a80d32c1a224`
- Tests: `86d47f2127d964a79a6b1adcb4d5efb41d415d67`
- Architecture note: `213d4b72ec61096d8bdba08a6837549b1ba25a8f`
- PlaybackService wiring: `9e6f4326dd01e1b4c0a8f07574691edd2ec65d5a`

A local Kotlin compilation/smoke run passed 12 assertions against the policy logic. This is not the Android Gradle test task, not a Media3 compile, and not a physical-device test. The complete Android build and broadcast reception remain unverified pending successful CI and device validation. The PR stays draft and unmerged.


## Media3 output-underrun diagnostics — 2026-12-22

Added clean-room output-health diagnostics based on Media3's public `AnalyticsListener.onAudioUnderrun` callback:

- New `AudioUnderrunTracker` records event count and the latest buffer size, available buffer duration, and elapsed time since last feed. It is synchronized and returns immutable snapshots.
- `Media3PlaybackEngine` registers/unregisters one analytics listener with its lifetime and exposes the tracker snapshot to the service.
- `PlaybackService` adds those values to the existing playback stats response.
- `MainActivity` displays them in a new **Audio output health** section.
- Five unit tests cover empty state, multiple events, unavailable timing, invalid buffer size, and reset.

Interpretation: this is a callback count since the current engine instance was created, not an audible-glitch count, underrun rate, or guarantee of clean playback. It does not tune buffers, alter routing, retry playback, or persist history.


## Playback telemetry analysis — 2026-12-22

A fresh pass through the Smali event adapter `p/mxy0` identified structured event conversion for initialization start/end, stall start/end, play/pause, seek start/end, playback beacon, profile change, and playback error. The associated protobuf schemas expose contextual media, session, playback, network, format, buffering, device-state, and error fields. The inspected adapter sends completed messages to a publisher abstraction (`p/gs20`); the final network destination and retention were not verified.

The native Oboe stream logger's `onOboeStreamOpened` path creates a structured event with Android API level, selected Oboe API label, hardware sample rate/format, output device type/name, and optional USB vendor/product identifiers. These fields are privacy-relevant; schema construction does not prove that a particular event was uploaded.

REA deliberately does not reproduce this telemetry publisher. Its new Media3 underrun snapshot remains in memory and is delivered only to the app's diagnostics panel; no media URL, playback ID, device name, or USB identifier is added to that path.


## Spotify APK compiled UI layout analysis — 2026-12-22

The previously supplied `Spotify_UI_Resources.zip` was reopened from the Library and its compiled binary AXML decoded for selected layouts. The new `docs/research/spotify-ui-layout-analysis.md` records the structures and limits. Key confirmed structures: `activity_now_playing_duo.xml` has two 50%-width-constrained panes; `now_playing_bar.xml` is a MotionLayout with artwork, an initially hidden 16:9 video surface, CarouselView, deferred view stubs and progress line; queue sheet/control layouts separate the scrolling queue, session modifiers and hidden edit-mode bar; Search and Home mix traditional Android Views with Compose. The inventory also contains many search entity rows and podcast/episode/profile/login/browser/checkout resources.

REA currently uses programmatic Android Views: its full player is a vertical ScrollView with a vertical Now Playing panel and inline queue list; its mini-player is a compact one-row control with artwork, metadata, play/pause and queue. Candidate UI gaps are an adaptive two-pane player for wide windows, a dedicated queue sheet/edit mode, and richer mini-player transitions. These are recorded as candidates, not implemented claims. Filename counts do not prove feature reachability: 71 filenames containing `radio` include generic radio-button layouts; no `lyrics`-named layout was found, which does not prove lyrics are absent from Compose or dynamic UI.


### Local synced lyrics integration

- Added user-imported LRC support to Now Playing. The UI imports bounded `.lrc` text on a worker thread, stores it in private app storage keyed by local track URI, and highlights the current line from the Media3 playback position.
- The `:core:lyrics` module is included in Gradle settings, linked into the app, and explicitly tested in Android CI. Parser tests include timestamp overflow rejection.
- Lyrics are local-only; no online lyrics provider, network request, or upload is implemented. Storage and UI need physical-device validation.


## Local synced lyrics milestone — 2026-12-22

Static analysis confirmed a dedicated music lyrics fullscreen Activity, legacy and V3 timed-lyrics response models, line start/end times, finer sync-data timing, translations, language/RTL flags and provider metadata. Transcript/read-along models are separate and must not be conflated with music lyrics. Exact provider routes/authorization and live delivery behavior remain unverified.

Spotify REA already had an in-progress inline lyrics panel and asynchronous import/render workflow. This branch now supplies the missing integration dependencies and contracts:
- Added the :core:lyrics Android library module and app dependency, with its unit tests included in Android CI.
- The existing MainActivity imports user-selected .lrc files in a background executor, stores validated contents privately per local media URI, and renders a five-line window centered on the currently timed line.
- The lyrics parser handles metadata, fractional timestamps, multiple timestamp tags per source line, stable timestamp sorting, bounded offsets, invalid/oversized input and overflow-safe arithmetic.
- The file picker now captures the active local-track URI before opening and associates the result with that exact track even if playback advances while the picker is visible.
- Tests cover metadata, precision, multi-timestamp lines, sorting, offsets, invalid input, oversized data, overflow and timeline lookup.

No provider API, scraped lyrics, copied response payloads, media URLs, or third-party telemetry are used. Whole-line synchronized highlighting is implemented; word/syllable highlighting, translations, automatic provider matching and physical-device timing checks remain outstanding. Full implementation notes are in docs/architecture/lyrics.md.


## Queue and sleep-timer analysis — 2026-12-22

Static Smali evidence shows the APK's timer command has three variants: Clear, Duration(durationSeconds), and EndOfTrack. Its player state model has None, Timestamp, and EndOfTrack. The Esperanto request encodes clear/duration/end-of-track as distinct oneof variants. This establishes model shapes, not exact preset values or timer enforcement/fade semantics.

The APK also has separate queue command models:
- AddToQueueCommand takes one ContextTrack.
- PlayAsNextInQueueCommand takes a list of ContextTrack items.
- SetQueueCommand carries queue revision, next tracks and previous tracks.
QueueInteractionLayout exposes a callback fired at ACTION_DOWN before forwarding the touch event to CoordinatorLayout.

Spotify REA already provides append, selection, reordering, removal, drag/drop and snapshot persistence; its duration and end-of-current-track sleep-timer modes plus cancellation are already implemented. A clean-room **Play next** action was added to the queue row. It resolves the selected row against the live Media3 queue by media ID and calculates the final destination immediately after the current item, including the correct index shift when moving an earlier item. It is disabled under shuffle to avoid implying deterministic next-item placement. Four new policy tests cover earlier/later moves, current/already-next no-ops, and invalid indexes.


## Android system-control analysis — 2026-12-22

The supplied Smali contains an app-specific MediaButtonReceiver that reads media-button KeyEvents, filters key-down/repeat events, and routes primary play/headset-hook events through the app idle/lock coordinator and an asynchronous background-start task. Other keycodes use a pause-intent decoupler. This is not proof of all remote/headset behaviors.

The app-specific BluetoothConnectionStateReceiver accepts A2DP state changes and, on API 31+, LE Audio state changes; connected/disconnected states are fanned out to registered handlers. This does not prove automatic playback or forced output-route switching.

AudioDeviceInfoFacade wraps Android AudioDeviceInfo ID, product name, type and (API 28+) address. Device names/addresses are privacy-relevant. AndroidX Media3 legacy media-button/session classes are dependency implementation, not automatically Spotify application logic.

These findings are documented in research section 5.9. Spotify REA already has a MediaSessionService-backed player, MediaController, previous/next/play/pause commands and Android media-session state. Real lock-screen, Bluetooth remote, route and notification behavior still needs physical-device validation; do not infer success from static APK call paths.


## Remote output / Spotify Connect / Cast / Android Auto analysis — 2026-12-22

Static Smali shows an app-specific SpotifyMediaRouteProviderService with dependency injection, handler callback cleanup, service-plugin teardown and superclass lifecycle calls. CastOptionsProvider creates Google Cast configuration, with new and legacy output-switcher options; its additional-session-provider list is empty in the inspected method. ConnectMessages.StateResponse and its Device/OutputPeripheral models describe device connection, local playback, active/backend-sync flags, capabilities, device identity/presentation, group membership and output peripherals. ArtisanalCastGroupControlSnapshot and ArtisanalCastGroupControlMemberVolumeRequest describe group state and per-endpoint volume. AndroidAutoService extends an AndroidX Car App base and has dependency/idle-manager lifecycle setup. Connect-dialog/device-label layouts and device-category art are present.

These findings establish subsystem components and schema shapes, not successful device discovery, connection, remote playback, exact endpoint authentication, or car-screen functionality. REA remains local Media3 playback. Remote device handoff and group playback are explicitly not implemented until a supported SDK/provider and authorized source are selected; no Spotify private protocol or credentials are used.


### Per-track synced lyric calibration — 2026-12-22

- Added pure `LyricsOffsetPolicy` with ±600,000 ms bounds, 250 ms UI steps, clamping, stable timestamp ordering, and saturating arithmetic. Unit tests cover positive/negative adjustment, zero clamping, stable ties, limits, and overflow.
- Now Playing exposes −250 ms / +250 ms / Reset controls only after valid local LRC is available. Manual offset is layered on top of the LRC metadata offset; the stored source text is not modified.
- Per-track offsets are stored in private SharedPreferences under a SHA-256-derived media-URI key. Switching tracks restores the corresponding offset. Malformed preference values safely default to zero.
- Physical-device checks for perceived timing, persistence, small-screen layout, and rapid track switching are required before marking the UI validated.


### Playback quality model analysis — 2026-12-22

- Traced `BitrateLevel`, `BitrateStrategy`, and `PlaybackQuality` in the supplied Smali. The state model distinguishes current/target/highest quality, source strategy, HiFi status, file origin, sample rate, bit depth, hardware sample rate, resampling state, and restrictions.
- Confirmed strategy values include backend-advised, best-matching, cached, offlined, and local-file modes. Enum labels do not provide numeric bitrate mappings or prove a given quality tier was played.
- The `p/nki0` adapter consumes player quality and source context; `p/arg1` also checks the current tier. These are active consumption call paths, but exact UI strings and delivered kbps remain unverified.
- Spotify REA continues to show actual Media3 decoder-reported format for local files rather than pretending to support Spotify streaming-quality tiers.


### Fullscreen synced lyrics reader — 2026-12-22

- Added a fullscreen reader opened from Now Playing when a valid local LRC is loaded. It is a recycled ListView, not a LinearLayout containing one TextView for every line, to keep long files bounded in view allocation.
- The fullscreen surface uses the same parsed/manual-offset timeline as the inline renderer. It highlights the active line, scrolls when the active index changes, and seeks to an adjusted line timestamp when tapped without forcing playback to start.
- The view closes on track change and Activity destruction; device testing is still required for rotation/recreation, TalkBack, large files, and timing responsiveness.
