# Research findings index

This index consolidates the project notes from the Orpheon playback-engine analysis (Exports 1–20). It is a guide to what the reviewed material supports and what still needs a targeted check.

## Evidence labels

- **Confirmed in reviewed exports:** directly observed in the analyzed code or class behavior discussed during the review.
- **Interpretation:** a reasonable architectural reading of observed behavior; keep it distinct from a direct code fact.
- **Unresolved:** the available exports did not establish the answer.
- **Project decision:** a proposed design choice for Spotify REA, not a claim about the analyzed application.

## Confirmed findings

| Area | Finding |
|---|---|
| Player execution | A dedicated `engine-player` HandlerThread and Handler are used for player work. |
| Task dispatch | Play, pause, and stop are dispatched as separate task types. |
| Stop lifecycle | Stop clears media items, active loader/resource references, playback state, and registered resource maps. |
| Full release | Engine shutdown separately releases resources and DRM manager, tears down the player, quits the thread, and closes/cancels asynchronous work. |
| Player states | Buffering, ready, and ended callbacks are handled. |
| Event dispatch | A central dispatcher emits playback events; errors bypass ordinary event suppression. |
| State events | Playing, paused, and buffering states are emitted when the derived state changes. |
| Position updates | A ticker emits position updates every 250 ms while playback is active and playing. |
| Seek | Seek completion emits a seeked event; measured elapsed time is request-to-completion wall-clock time. |
| CDN failover | The custom loader prefers its last successful endpoint and falls through configured endpoints on request/status failure. |
| HTTP | Range requests accept 200 and 206; 200 responses are locally range-extracted. |
| Timeout | The observed range-request operation is wrapped with a 30-second timeout. |
| Preload/cache | Up to two initial range chunks may be preloaded and stored in a concurrent cache for later consumption. |
| Metrics | The metrics object exposes byte, first-response latency, startup buffering, stall, seek, bandwidth, and segment fields. |

## Important interpretations and cautions

- Network-level CDN fallback is not the same as player-level retry.
- A player-error callback emitting an error event does not prove that no other layer retries.
- Stop is distinct from full engine release.
- Seek request-to-completion time may include work beyond rebuffering.
- Preload requests and playback requests should be distinguishable when interpreting transfer metrics.

## Unresolved research questions

1. What exact Media3 LoadErrorPolicy implementation/configuration is used?
2. What retry counts and retry delays apply to loading operations?
3. Does another application-level consumer reload the source after a terminal player error?
4. What is the precise nesting/concurrency behavior of the event-suppression counter during overlapping operations?
5. What are the exact reset boundaries for every loader and playback metric?
6. Which DRM behavior is required by legitimate supported content providers, and what licensed APIs are available?

## Original APK container-integrity check



The archived outer APK ZIP has 4,643 unique central-directory filenames, but its `assets/lspatch/origin.apk` local data range overlaps 4,622 other entry payload ranges. The standard ZIP reader rejects that entry as overlapping; it was not extracted or executed. This concerns the outer ZIP entry layout only; the nested archive's internal contents/structure remain uninspected. Exact offsets, byte length, overlap count, and the safe-reader error are recorded in `spotify-apk-9.2.8.2987-analysis.md`.

## Source handling

The reviewed exports are research inputs. Do not commit APKs, proprietary decompiled source, credentials, tokens, or private media URLs to this repository. Record concise behavioral findings and evidence references instead. Re-check the original export or exact class before changing a finding from unresolved to confirmed.


## Visual/UI analysis

A separate screenshot-based Orpheon UI analysis is recorded in [orpheon-ui-analysis.md](orpheon-ui-analysis.md). It describes Home, Search, Library, shared visual hierarchy, the current Spotify REA screenshot mismatch, and a safe implementation order. These are visual observations and clean-room design decisions, not decompiled UI source findings.

## Spotify APK static analysis

A separate working record covers the modified Spotify Android APK version 9.2.8.2987, including manifest/resource inventories, startup injection calls, third-party updater/dialog code, evidence limits, and clean-room implementation boundaries: [spotify-apk-9.2.8.2987-analysis.md](spotify-apk-9.2.8.2987-analysis.md). This is not a source-code port and is not the final consolidated TXT report.


## Spotify APK UI layout analysis

The compiled XML structure and REA feature-gap comparison are recorded separately in [spotify-ui-layout-analysis.md](spotify-ui-layout-analysis.md). These files were decoded from the supplied UI-resource archive. Primary IDs and most referenced layout/dimension/style names were resolved for selected layouts; remaining theme/runtime/Compose details and visual states still require device evidence.


## Playlist Lens state and item metadata

Playlist-level schemas distinguish requested from applied Lens state and carry Lens identifiers/revisions/status, per-item sourceLens attribution, available signals, and separately returned Lens-removed items. These are general playlist API models and are not assumed to be Smart Shuffle-specific; details are in section 5.14 of [spotify-apk-9.2.8.2987-analysis.md](spotify-apk-9.2.8.2987-analysis.md).

## Crossfade and Automix analysis

The modified Spotify APK contains separate crossfade preference/settings routes, native gapless/crossfade transition-selection strings and fade metadata, remote-device crossfade capability fields, and a distinct Automix protocol/recipe subsystem. The evidence and limitations are recorded in section 5.13 of [spotify-apk-9.2.8.2987-analysis.md](spotify-apk-9.2.8.2987-analysis.md). No live feature activation or audible runtime behavior was tested; Spotify REA's separate dual-player crossfade work remains not wired to PlaybackService and not device-validated.

## Auxiliary MediaCodec file-decompression class

A focused scan of all 15 Smali archives found the `MediaCodecFileDecompressor` class family and its MediaExtractor/MediaCodec decode path, but no cross-archive caller or reflective class-name reference. Its native PCM callback consumer and runtime reachability remain unresolved; see section 5.8 of [spotify-apk-9.2.8.2987-analysis.md](spotify-apk-9.2.8.2987-analysis.md).

## Music lyrics analysis and REA local implementation

The APK's dedicated fullscreen lyrics page and timed legacy/V3 response structures are described in spotify-apk-9.2.8.2987-analysis.md under section 5.7. Spotify REA's existing inline, user-imported LRC implementation and limits are documented in ../architecture/lyrics.md.


## Smart Shuffle and playlist Lens analysis

Smart Shuffle has a distinct mode state, feature gates, playback-history signal payload, and a playlist-service per-item signal send path. The separate batch-signal and RequestLenses APIs are also mapped. See section 5.14 of [spotify-apk-9.2.8.2987-analysis.md](spotify-apk-9.2.8.2987-analysis.md); recommendation scoring and runtime service results remain unknown.

## Sleep timer and queue command analysis

The APK's timer command/state bridge, three independent restriction flags, nudge bottom-sheet component and Remote Config page gate, plus separate queue command shapes are documented in section 5.9 of [spotify-apk-9.2.8.2987-analysis.md](spotify-apk-9.2.8.2987-analysis.md). Timer expiration/fade/stop ownership remains unresolved; resource evidence only establishes a nudge surface, not the full picker UI.

## Remote output and device-control analysis

The APK's media-route service, Cast configuration, Connect device/group state schemas and Android Auto service component are analyzed in section 5.10 of the main APK report. REA's supported-provider boundary and current non-implementation are recorded in ../architecture/device-output.md.


## Audio-normalization sink mode selection
The two float inputs are now traced to the serialized `MeasuredLoudness` model: one is measured true-peak, and the other is measured loudness plus an optional float from a related list entry. The optional added value's semantics remain unknown. The adapter also models max-momentary loudness, but this particular two-float sink request does not pass that field directly. See the detailed analysis subsection.



The pipeline builder uses a three-state enum—DISABLED, ENABLED_NO_NORMALIZATION, ENABLED_WITH_NORMALIZATION—to select a sink-processing stage. It can construct either a native audio-sink chain or an Esperanto service-wrapper chain, depending on the separate mode inputs and dependency availability. Both paths pass two float configuration values when present; their exact semantics are not inferred. The wrapper has explicit Create/Write/Read/Flush/EOF/Destroy calls and pass-through behavior when no request ID is available. This proves client-side wiring, not live backend acceptance or a specific normalization algorithm. See the detailed subsection in [spotify-apk-9.2.8.2987-analysis.md](spotify-apk-9.2.8.2987-analysis.md).

## Confirmed native audio-sink pipeline reachability

The native audio-sink factory is retrieved from the native authenticated scope, adapted by `p/pi8`, and injected into the `p/d5w` audio-processing stage assembled by `p/xue0`. The stage passes input ByteBuffers through native `write`/ `read` calls, validates output alignment/capacity, handles flush/EOF, and falls back to unprocessed pass-through when the native chain is unavailable or rejects input. This confirms a native audio-processing stage is integrated into the media pipeline, but does not reveal its DSP algorithms or establish that it performs decoding or the entire output path. See the corresponding subsection in [spotify-apk-9.2.8.2987-analysis.md](spotify-apk-9.2.8.2987-analysis.md).

## Native-library loader lifecycle

The obfuscated loader is supplied through a DI factory, exposes NOT_LOADED/LOADING/LOADED/FAILED_TO_LOAD states, and attempts standard loading, ABI-aware extraction from APK resources, then a ReLinker fallback. Its configured ABI list is broader than the specimen's arm64-only packaged native libraries. Exact runtime success remains unknown; see section 5.8 of [spotify-apk-9.2.8.2987-analysis.md](spotify-apk-9.2.8.2987-analysis.md).

## SleepTimerControllerDaemon lifecycle

The app composition path registers a distinct `SleepTimerControllerDaemon`, whose controller subscribes to a shared event Flowable, registers with two lifecycle observers, dispatches a feature pause, and uses a 30-second delayed RxJava sequence for one obfuscated event. That sequence is tagged with the shared `SLEEP_TIMER` feature category; the same generic timer adapter also supports AUDIO_FOCUS, BYOM, VOICE_SESSION, and WORKOUT_CUE. Shutdown cancels its coroutine job, stops both observers, and disposes tracked subscriptions. The event semantics are unresolved; this must not be confused with the player sleep-timer countdown or stop enforcement. See the sleep-timer subsection in [spotify-apk-9.2.8.2987-analysis.md](spotify-apk-9.2.8.2987-analysis.md).

## JNI declaration census

A class-wide scan of all 15 Smali archives found 861 Java/Kotlin native-method declarations across 148 classes. The initial namespace census separates Spotify, Rive, comScore and other bundled dependencies. A subsequent ELF cross-match maps 594 declarations directly to Java_ exports across six libraries and finds exact class-descriptor strings for another 238 declarations across 64 classes in liborbit-jni-spotify.so (consistent with dynamic registration, but not a method-by-method registration proof). Twenty-nine declarations remain unmatched by those two methods; see the detailed cross-match section in [spotify-apk-9.2.8.2987-analysis.md](spotify-apk-9.2.8.2987-analysis.md).

## Crossfade settings-route selection and duration units

The crossfade preference adapter reads separate `crossfade_enabled` and `use_playback_settings_crossfade` Remote Config properties. The latter selects between a newer Playback Settings API path (typed boolean plus duration in milliseconds, converted from an integer seconds input) and the legacy Settings Esperanto path (separate Boolean and seconds fields). Both local property defaults are false; server values and live service results remain unknown. See the additional trace under section 5.13 of [spotify-apk-9.2.8.2987-analysis.md](spotify-apk-9.2.8.2987-analysis.md).

## Oboe renderer session and route lifecycle

The Oboe adapter dispatches idempotent track-created/destroyed notifications. A session-ID change while created is represented as destroy-old then create-new; pause/unpause updates play state and notifies driver listeners; unpaused playback attaches to a shared route-listener handler; route changes update a device facade and post callbacks to registered handlers; destruction detaches from route observation. This clarifies the Java-side lifecycle without proving Oboe selection or successful runtime routing. See section 5.5 of [spotify-apk-9.2.8.2987-analysis.md](spotify-apk-9.2.8.2987-analysis.md).


## Spotify REA playback recovery and crossfade integration audit

The current Media3PlaybackEngine latches PlaybackState.Failed after onPlayerError and clears it only on a new setMedia() or stop(); no app-level retry/reload coordinator was found in the inspected PlaybackService/engine path. This does not rule out Media3's internal load retry policy, which still needs separate inspection. The distinction between endpoint failover, load retry, player recovery and application recovery is documented in [error-recovery.md](../architecture/error-recovery.md).

The crossfade groundwork is more advanced than a pure policy spike: it includes a two-ExoPlayer owner, a queue/traversal snapshot synchronizer that fails closed on ambiguous timelines or IDs, a logical MediaSession player facade, a pair-level audio-focus controller, a command interceptor, and a transition state machine with asynchronous seek alignment (100 ms tolerance; up to three alignment attempts). However, these remain disconnected from PlaybackService: no service-owned transition coordinator schedules preparation/progress/promotion, no setting UI is wired, and the production service still exposes the single-player Media3PlaybackEngine. There is no audible crossfade yet. See [crossfade-design.md](../architecture/crossfade-design.md).


## Spotify REA queue restoration and sleep-timer boundary audit

The service snapshots local queue URIs, current index/position, shuffle/repeat state, play intent and the Smart Shuffle permutation on player events and a five-second interval. An initially empty service does not erase a prior snapshot until it has observed a real queue; an intentional empty queue then clears the snapshot. Restoration filters unavailable URI entries, remaps the current index and shuffle order, preserves position only when the saved current item survives, and otherwise restarts at the first available item with a fresh shuffle cycle. Both the Activity's explicit restoration path and MediaSession's playback-resumption callback are present. The end-of-track sleep timer tracks the target media ID, handles Repeat One and queue transitions, and also polls near the end boundary; this is REA behavior, not a finding about the modified Spotify APK.


## Spotify APK PlayerError taxonomy and notification path

The APK's PlayerError model is not just a generic decoder failure: its ErrorType enum includes playback/start/stuck/timeout classes, unavailable/offline and auto-stopped tracks, content/region/license restrictions, queue-revision mismatch, and command restrictions. A client mapper converts selected error types and reason tokens (offline, licensor restriction, explicit-content filtering, user ban, and auto-stop) into a smaller set of UI/error categories with resource and telemetry identifiers. A separately registered PlaybackErrorNotifierDaemon builds an RxJava observable pipeline with distinct-until-changed and switchMap behavior; its terminal listener error is logged. The mapper/notifier evidence is not proof of automatic source reload or retry. Details are in the playback-error subsection of the main APK analysis.


### PlayerError event-stream correlation detail

A further trace found a feature-specific stream adapter: p/ao6.f() seeds a BehaviorSubject with a synthetic SUCCESS PlayerError, subscribes to the adapter selected by htv1.o(), and forwards subsequent PlayerError values. For the r920 adapter, htv1.o() issues a typed GetError request through the injected player service, applies an error fallback and maps the response into PlayerError. The free-tier artist command path combines a play-command result with the latest error-stream value via withLatestFrom before mapping the combined result. This is evidence of error-state correlation for that feature path, not a generic retry/reload mechanism.


### PlayerError reason-to-category classifier

A separate PlayerError classifier (p/yhy0) converts error enums plus reason tokens into internal numeric categories and retains the relevant context or track URI. It explicitly distinguishes offline/unplayable states, user capping, not-available, user-streaming-disallowed, age/explicit-content filters, local-file-not-found, skip-next restriction, all-tracks-unplayable, video restriction/error cases, TIMEOUT, and a specific playback-error reason. The numeric categories are internal mappings; user-facing resource text was not resolved. This is error classification/presentation data, not retry evidence.


### PlayerError protocol conversion fields

The protobuf-to-PlayerError converter maps the typed error enum, then conditionally copies track_uri, context_uri, view_uri and interaction_id from the event data map. It takes reasons when present and otherwise falls back to playback_error. This establishes the data shape used by the feature-specific error stream; it does not establish the live contents of any server event.


## Spotify APK sleep-timer command and state bridge

The client serializes SetSleepTimerCommand into a typed SetSleepTimer request with Duration(seconds), EndOfTrack or Clear variants, then maps the service result. PlayerState exposes a SleepTimer oneof with None, Timestamp and EndOfTrack; restrictions separately carry reasons for disallowing duration, end-of-track and clear operations, and ErrorType includes SET_SLEEP_TIMER_RESTRICTED. This confirms a service-owned command/state bridge, but not the timer's actual expiration, pause/stop, or fade implementation. Keep it separate from SleepTimerControllerDaemon's feature-timing events.


## Native audio engine binary cross-check (liborbit-jni-spotify.so)

The APK's 26,647,184-byte ARM64 ELF64 liborbit-jni-spotify.so depends on libOpenSLES.so and libmediandk.so and imports AMediaCodec/AMediaFormat and ANativeWindow APIs. Its string table identifies AudioDriver, OboeRenderer, MediaCodecFileDecompressor, AudioTrackPlayer, NativeAudioSinkChainFactoryImpl and NativeAudioSinkChainHandleImpl. It contains explicit native-registration failure diagnostics for AudioDriver and MediaCodecFileDecompressor, as well as renderer creation/driver failures. It also contains AAudio dynamic-loader, OpenSL ES and Oboe diagnostics, renderer tuning keys, underrun/recovery messages and track restart/advance/timeout diagnostics. This materially strengthens intended native reachability, but does not prove a particular device selected a specific renderer or that any recovery branch ran. The one directly exported Java_ JNI symbol is the scannables waveform-tag decoder; JNI_OnLoad/JNI_OnUnload are exported, and other native registrations are not mapped one-to-one in this pass.


## Spotify APK crossfade / Automix settings-to-engine trace

Crossfade is now traced beyond native strings. The settings command mapper sends SetCrossfade(BoolValue), SetCrossfadeTimeSeconds(Int32Value), SetGapless(BoolValue) and SetAutomix(BoolValue) to the Settings Esperanto service. A player-settings observer combines the audio.crossfade_v2 and audio.crossfade.time_v2 property streams. Remote Config parses android-boombox-settings:crossfade_enabled and use_playback_settings_crossfade (both default true in the parser; effective remote values are unknown).

The Automix client builds GetComputedTransitions requests from TrackPair objects containing trackAUri, trackBUri and itemSpeedA/B. Responses carry beatmatchOverrideAllowed and rankedTransitions; each ComputedTransition has computedScore, overlap metadata and rankedPresets. Overlap includes BPMs, transition start positions/duration, isBeatmatched, speed/item-speed values, track/playable URIs, row IDs and beat hashes. The client also calls GetMaxTransitionLength and GetBeatmatchOptOutTransitionDuration, filters/chooses among returned candidates using beatmatch and duration information, and can call AdjustTransitionRecipeForItemSpeeds with a recipe plus new item speeds. A separate GetVolumeStylesForVolumeStyleId call fetches volume-style/semantics data. Native binary strings show the transition engine selects crossfade/fade-API or gapless paths and includes volume/EQ/filter/FX automation data. This establishes a real service-assisted Automix and native transition subsystem, but not the effective settings or actual path active in this modified APK runtime. See the main analysis for boundaries.


### JNI declaration-to-binary cross-match update

A symbol-level cross-check was performed against the extracted native ELF libraries. 594 Smali native-method declarations match direct Java_ JNI exports across libcomScore.so (285/288, with the three unmatched declarations in comScore unit-test helpers), librive-android.so (300/300), libimage_processing_util_jni.so (5), libsurface_util_jni.so (1), librootChecker.so (2) and liborbit-jni-spotify.so (the SPTTagReader waveform-tag method). Separately, exact class-descriptor strings for 64 classes containing 238 native declarations occur in liborbit-jni-spotify.so, consistent with dynamic JNI registration; these are class-level associations, not a method-by-method registration proof. Remaining unmatched declarations are concentrated in AndroidX path and Crashlytics dynamic-registration libraries plus a small set of Spotify native wrappers whose exact library mapping remains unresolved. This replaces the earlier declaration-only census with a stronger, but still incomplete, binary cross-check.


### Recovery-path qualification after native ELF inspection

The APK's liborbit native binary includes AudioTrackPlayer diagnostics for current-track restart after errors, next-track advance after errors, timeout/format-negotiation pause, and underrun prebuffer increase plus playback restart. It also contains audio_output_underrun/audio_output_recovered and decode/data/decompressor error telemetry keys. Therefore the Java/Smali PlayerError notification path is not the whole recovery story: native recovery-oriented paths are indicated, but exact predicates/retry behavior and runtime success remain unresolved. Do not claim the APK has no recovery; the native path has not been reconstructed.


### Native branch-level transition and recovery confirmation

Native disassembly now confirms the liborbit getAudioTransition logs are in a branch selector that checks per-item flags on current/next tracks and crossfade-setting/track-length-related values, with fade-API crossfade, gapless and configured-crossfade outcomes. A separate native branch checks beatmatchability-related floating-point values and enters a low-beatmatchability fallback-transition path. Another AudioTrackPlayer error handler contains separate timeout/format-negotiation pause branches and a helper-gated choice between restarting the current track and playing the next track. Exact field meanings, helper predicates, retry limits/backoff and runtime branch execution remain unresolved. This supersedes a string-only reading: native control-flow branches are present, but the full algorithm is not reconstructed.

**Latest research/CI checkpoint:** all 15 Smali archives revalidated; the native library cross-check and Automix/error branch audits are recorded in the main report. CI run #371 passed on branch head 70fbf77425e31540d4e402136533a62268c1d0ba (unit tests and debug APK build passed; preview publication skipped). PR #17 remains open/draft/unmerged.


The native bridge inventory is now cross-checked at the method-signature level: the audio-sink factory/handle expose create/write/read/flush/EOF/buffer/EOS/destroy methods, AudioDriver exposes underrun/destroy/flush callbacks, and MediaCodecFileDecompressor exposes an output-buffer callback. This ties the Smali interfaces to the liborbit class strings and native registration diagnostics without claiming runtime construction.


**Specimen identity:** the analyzed modified APK is 130,206,544 bytes, SHA-256 `f9214581d27fbd48cab9d413dd78292da691aea9f83e9216e4d7d4c58040c746`. The static coverage checkpoint and remaining runtime-only gaps are summarized in section 9 of the main APK analysis.


**Packaged integration assets:** assets/rcs_overrides.json is empty; app_remote_allow_list.csv is parsed by a Smali asset loader into a Map, but its downstream enforcement consumer is unresolved; Crashlytics build metadata says com.spotify.music while the test specimen manifest says com.spotify.music.test. These are static package observations, not proof of active Remote Config or runtime identity behavior.


**Inventory reconciliation:** the 15 main DEX files are accompanied by a separate DEX 039 LSPatch loader asset (not in the Smali census). The 12 standard `lib/arm64-v8a` libraries are accompanied by a separate ELF64 AArch64 `assets/lspatch/so/arm64-v8a/liblspatch.so`; together these are 16 top-level DEX payloads and 13 top-level ELF payloads, excluding code inside the uninspected nested SpotXero module APK.
