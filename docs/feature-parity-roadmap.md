# Orpheon feature parity roadmap

**Purpose:** track a staged, independent implementation of Orpheon's user-facing capabilities in Spotify REA. This is a behavioral feature map, not a source-code port.

**Reference:** [Orpheon README and feature list](https://github.com/kota-zo/Orpheon). Orpheon is GPL-3.0; Spotify REA continues to use its own implementation and assets unless the project owner explicitly approves a compatible relicensing plan. No decompiled code, DRM circumvention, private tokens, or unauthorized content sources are part of this work.

## Existing Spotify REA capabilities

- [x] Service-owned Media3 playback engine and MediaSession.
- [x] Local document picker and multi-file queue.
- [x] Play/pause/stop, previous/next, seek, shuffle and repeat off/all/one.
- [x] Append queue without interrupting the current item.
- [x] Queue selection, removal, reordering controls.
- [x] Persistent local library, saved playlists and playlist editing.
- [x] Search by filename and embedded title/artist/album tags.
- [x] Artist and album grouping from local metadata.
- [x] Embedded artwork in Now Playing and library.
- [x] Queue/session restoration and media-button resumption.
- [x] Home, Search, Library, mini-player and full player screens.
- [x] Persistent Liked Songs collection.

## Feature groups still to implement

### 1. Local playback enhancements

- [x] Sleep timer with service-owned countdown, presets, cancellation, queue-preserving pause, persisted deadline, and trusted-controller-only custom commands.
- [x] End-of-current-track timer mode with current-item identity tracking, transition/Repeat One handling and queue-preserving pause (CI run #84 passed; device timing pending).
- [x] Playback speed presets (0.5× to 2×), MediaController control, and service-persisted preference (CI run #78 passed).
- [x] Skip silence toggle through a trusted MediaSession command, using ExoPlayer's supported local playback capability and a persisted preference (CI run #79 passed; physical-device behavior pending).
- [x] 10-band equalizer with a PCM AudioProcessor, independent RBJ peaking filters, presets, editable bands/preamp, persisted state, and flat/off bit-preserving bypass (CI run #82 passed; physical-device audio validation pending).
- [x] Read-only playback diagnostics ("Stats for nerds") with decoder-reported codec/container/rate/channels/bitrate, buffer ahead, seek/live state, processing options, and carefully labeled connected-output/mixer information (CI run #83 passed; device-specific output validation pending).
- [x] Optional next-track playlist preloading using Media3 1.11.1 (off by default, persisted in Playback settings, three-second target, disabled for empty/single-item queues and Repeat One; uses the active queue/shuffle/repeat traversal; CI PR run #135 passed; device latency and resource validation remain pending). This reduces start gaps but is not crossfade.
- [ ] Crossfade for local queues with overlap handling and audio-focus safety (design/policy tests, service-owned dual-player engine, synchronized standby queue, prepared-transition scheduler, fade-gain handoff, shared audio-focus bridge, persisted 3/5/8/10-second setting, and MediaSession integration are implemented; Android CI run #406 passed for implementation commit `8eb0231`; physical-device audible-transition, interruption, and queue-race checks remain pending).
- [x] Smart shuffle: service-owned randomized cycle anchored at the current item, with every other queue entry visited once before wrap; Media3 forward/backward traversal and snapshot v2 restoration tests pass CI runs #116 and #120 (physical-device traversal/queue-edit validation pending).
- [x] Queue drag-and-drop, title selection, move-up/down, Play Next, and removal resolve captured rows against the live queue by media ID; guarded drop targets and shuffle restrictions prevent stale-index edits. Android CI run #280 passed; external-controller race/device validation remains pending. Queue order and current index are still persisted/restored through the service playback snapshot and MediaSession resumption.
- [x] Queue row **Play Next** action places a selected track immediately after the current item, preserves the current playback item, and is disabled when shuffle is active. Android CI run #280 passed; physical-device validation remains pending.

### 2. Discovery and catalog metadata

- [x] Catalog search independent of playable audio sources (MusicBrainz recordings, release groups and artists; CI run #86 passed).
- [x] MusicBrainz JSON adapter with explicit User-Agent, one-request-per-second throttle, timeouts and bounded responses.
- [x] Apple iTunes Search API metadata provider for song, album and artist search, plus album tracklist lookup (metadata-only; bounded responses, timeouts, conservative request spacing, HTTPS store-link validation, and no artwork/preview reuse; Android CI run #418 passed on commit `81a6c13`; physical-device UX/network validation remains pending).
- [x] Dedicated artist detail pages with MusicBrainz release-group discography (CI run #87 passed).
- [x] Dedicated album detail pages with release-backed tracklists (CI run #87 passed).
- [x] Recording detail pages with duration, ISRCs and associated release links (CI run #90 passed; manual device validation pending).
- [x] Read-only catalog-to-local-file heuristic suggestions with confidence labels and explicit user-confirmed Play action (Android CI run #418 passed on commit `81a6c13`; no local-file mutation or automatic replacement).
- [ ] Persistent verified catalog links, manual override and any tag-write policy; keep separate from read-only matching until designed and tested.
- [ ] Search filters (local results now support All/Songs/Playlists scopes; rebased PR #2 CI run #132 passed on main commit `5a35124`; advanced catalog filters and physical-device UI/accessibility validation remain planned).
- [x] Public catalog search pagination (MusicBrainz offset pages, guarded Load more and retry, automated page-boundary tests; CI run #88 passed; manual device validation pending).

### 3. Lyrics and song information

- [x] User-imported local LRC lyrics: bounded parsing, private per-track storage, file metadata offsets, ±10-minute per-track manual calibration in 250 ms steps, inline and fullscreen readers, active-line scrolling/highlighting, and tap-to-seek. Filename lookup/import run off the UI thread and only temporary source-document access is used. Manual calibration passed CI #291 and fullscreen integration passed Android CI #300. Device timing/scroll/provider checks remain outstanding.
- [ ] Provider-supplied timed lyrics and automatic metadata matching through an authorized lyrics source; no Spotify private API or lyrics scraping.
- [ ] Word-by-word/syllable highlighting and per-character timing; the local LRC renderer currently highlights whole lines only.
- [x] Per-track manual LRC sync offset in 250 ms steps, reset action, ±10-minute bound, and private persistence keyed by hashed local track URI; policy tests passed Android CI #291. Physical-device timing validation and line/word display preferences remain planned.
- [ ] Translation and romanization through selected providers.
- [ ] Song meaning/annotation links through a supported provider; no scraping that violates provider terms.

### 4. Live Radio

- [ ] Optional Live Radio feature switch.
- [x] Radio Browser station search with HTTPS stream filtering, bounded response parsing, duplicate-ID handling, validated station metadata, Search-page UI, retry/error states, and direct Media3 playback (Android CI run `51232158345` passed; physical-device/network validation remains).
- [x] Station detail dialog showing available provider metadata and Radio Browser directory attribution; station logo display remains deferred until provider image rights/attribution are verified.
- [x] Private on-device favorites and most-recent-first history with bounded storage, duplicate handling, automated persistence/codec tests, and Search/Favorites/Recent tabs with per-station favorite controls.
- [x] Radio playback queue distinct from local-file queues: persistent bounded 50-station queue, add/remove/reorder/clear controls, sequential Media3 playback, and local-snapshot isolation (CI run for commit `11ffa81` passed; physical-device/network playback validation remains).

### 5. Authorized offline sources

- [ ] Download provider contract and user-visible source identity.
- [ ] Offline download manager for content the user is authorized to download.
- [ ] Pause/resume/cancel/retry with bounded storage and integrity checks.
- [ ] Encrypted private download storage and key lifecycle.
- [ ] Playlist-following downloads with clear deletion and quota behavior.
- [ ] Optional on-device AAC conversion only where format/codec licensing and user intent permit.
- [ ] No DRM circumvention and no downloads from sources that do not grant download rights.

### 6. Extension ecosystem (security-sensitive)

- [ ] Extension manifest and typed capability model.
- [ ] Sandboxed runtime with strict CPU, memory, network and execution budgets.
- [ ] Permission preview before install; deny-by-default capability grants.
- [ ] Audio-source, lyric-source, catalog, download-source and Home-section interfaces.
- [ ] Per-extension settings, enable/disable, source order and conflict handling.
- [ ] Signed/versioned updates with explicit consent when permissions increase.
- [ ] Extension logs, revocation and safe uninstall cleanup.
- [ ] Desktop test runner and conformance tests before third-party publishing.

### 7. Android and connected-device integration

- [ ] Validate lock-screen and notification metadata/actions on real devices.
- [ ] Android Auto media browsing and controls.
- [ ] Home-screen Now Playing widget.
- [ ] Bluetooth output route and connected headphone name where Android exposes it.
- [ ] Wear OS controls as a later companion milestone.
- [ ] Optional Cast/LAN output only after a supported protocol and security model are selected.

### 8. Personalization and insight

- [ ] Settings screen: centralized Playback settings page and About section route to existing service-backed controls (CI runs #110 and #112 passed; Home, Library and Now Playing entry points implemented); appearance, language, data saver and remaining preferences remain planned.
- [ ] AMOLED theme, accent color and contrast-safe color palettes.
- [ ] Language selection and localized strings.
- [ ] Data saver and battery saver behavior.
- [ ] On-device listening history and top-track/artist/album recap.
- [ ] Profile and account surfaces only where an actual account/provider integration exists.
- [ ] Podcast/show browsing only where a legal metadata and playable-source integration exists.

## Recommended implementation order

The sequence is dependency-driven: finish local player controls before building metadata catalog and lyrics providers; define provider contracts before offline downloads and extensions; validate MediaSession and Android Auto behavior before adding companion-device surfaces.

1. **Local playback enhancements** — Sleep Timer and crossfade implementation are in place. Next: physical-device validation, true audible-transition checks, and further queue/playback refinements. Optional next-track preloading is implemented separately and is not crossfade.
2. **Catalog/discovery** — MusicBrainz and Apple iTunes metadata search are implemented; continue with physical-device validation, catalog filters, and persistent verified local matches.
3. **Lyrics** — track matching, synced display, offset, translation.
4. **Live Radio** — independent station data model and streaming session.
5. **Offline** — authorized download sources and encrypted local storage.
6. **Extensions** — sandbox, permission/consent model, provider APIs.
7. **Connected devices** — Auto, widget, Wear OS, cast/LAN, route details.
8. **Personalization/recap** — settings, theme, localization, data saver, history.

## Acceptance rule

A feature moves to completed only after:
- its behavior and limits are documented;
- pure logic has automated tests where applicable;
- build/test CI passes;
- user-facing controls are wired to the real implementation; and
- device-only behavior is explicitly marked pending until tested on hardware.

Do not mark a feature done just because a button or screen exists.
