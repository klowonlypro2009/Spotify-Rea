# Spotify APK 9.2.8.2987 — static analysis notes

**Status:** detailed source research record; final consolidated TXT companion is maintained at `docs/research/Spotify_APK_9.2.8.2987_Complete_Analysis.txt`.
**Specimen:** `Spotify V9.2.8.2987 Premium.apk`
**Reported package/version:** `com.spotify.music.test`, version `9.2.8.2987`, version code `149442989`.
**Scope:** static inspection of the supplied APK exports, decoded resources, DEX/Smali archives, and embedded modification components.

## 1. Evidence handling

This document separates:
- **Observed:** directly present in the supplied manifest, resource inventory, DEX/Smali, or module metadata.
- **Indicated:** names, strings, or call paths that suggest intent but do not establish runtime behavior.
- **Unverified:** behavior that needs runtime observation, network-response capture, or further source tracing.

DEX/ELF header checks and archive integrity checks establish file-format consistency only. They do not prove that the APK is safe, authentic, or free of malicious behavior.

## 2. Package and binary inventory

**Specimen identity:** the uploaded APK is 130,206,544 bytes with SHA-256 `f9214581d27fbd48cab9d413dd78292da691aea9f83e9216e4d7d4c58040c746`. Package/version observations below refer to this exact modified specimen.


- Package: `com.spotify.music.test`.
- Version name: `9.2.8.2987`.
- Version code: `149442989`.
- Minimum SDK: 28.
- Target/compile SDK reported by decoded metadata: 37.
- Main application DEX inventory: 15 files (`classes.dex` through `classes15.dex`); 14 use DEX version 037 and one uses 039. A separate 3,656,684-byte `assets/lspatch/loader.dex` is a 16th top-level DEX payload (DEX 039, SHA-256 `0663e04d8aa33ea29f8619ce8111b53466557a596559e1941463734da3526af7`) and is not included in the 15-archive Smali census. The nested SpotXero module APK is not inspected.
- The supplied JADX export contains 46,619 Java source files. JADX marks 6,055 files with warnings and reports 393 explicit decompilation failures; decompiled output is therefore incomplete and must not be treated as authoritative source.
- The decoded package contains 12 standard native libraries under `lib/arm64-v8a` plus one embedded LSPatch loader library at `assets/lspatch/so/arm64-v8a/liblspatch.so` (13 top-level ELF payloads total). The 12 standard libraries are listed in `native_libraries.json`; the asset loader is counted separately.
- The inspected native libraries are ARM64 ELF64 little-endian AArch64. Header validity does not establish library safety.
- Subsequent uploads supplied 15 Smali ZIP archives (the base `smali.zip` plus `smali_classes2.zip` through `smali_classes15.zip`). They contain 114,004 `.smali` class files with 904,758,815 bytes of uncompressed Smali text; all 15 ZIP archives passed integrity testing.
- The 114,004 Smali class-file count exactly matches the earlier DEX metadata sum of 114,004 `class_defs_size` entries. This is a useful coverage cross-check, not proof that every instruction decompiles cleanly or that runtime behavior is understood.
- These uploads are APKTool-style Smali disassemblies, not the original raw DEX binaries. They provide broad class-level source evidence; native-library internals and runtime-selected paths still require separate analysis.


## 3. Android manifest and application surface

The decoded manifest reports 83 activities, 11 activity aliases, 37 services, 34 receivers, 14 providers, and 55 permission declarations. The launcher activity is `com.spotify.music.SpotifyMainActivity`.

Declared permissions span network access, Bluetooth, camera, microphone, location, media/storage, accounts, notifications, NFC, and foreground services. A declaration alone does not prove that a permission is exercised or that data is collected.

Package-visibility queries include several third-party applications. A package query is not evidence that the application reads another app's private data.

## 4. Resource and UI inventory

The APKTool-decoded archive contains 4,964 files and approximately 371.6 MB of uncompressed content. The inventory includes:
- 4,121 XML files across the decoded resource tree;
- 1,835 layout XML variants, including resource-qualifier variants;
- 2,144 drawable resource paths;
- 406 PNG and 213 WebP files;
- 12 Lottie files and 14 GLSL shader files;
- 27 OTF and 2 TTF files.

These are resource-path counts, not counts of unique screens or unique UI components.

### 4.1 Compiled-layout hierarchy spot checks

The supplied UI-resource ZIP contains binary Android XML. The resource table has now been consulted to resolve the primary IDs and most referenced layout/dimension/style names in these representative files; some runtime-only Compose content and themed values remain unresolved.

- `activity_now_playing.xml` is a full-screen `FrameLayout` shell with an `EncoreThemeInstaller`, two full-screen `CoordinatorLayout` layers named `snackbarContainer` and `content`, clipped `preview_container` and `quicksilver_card_container` surfaces, and a `tooltip_container`. This is a host/surface hierarchy rather than a static arrangement of every player control.
- `activity_now_playing_duo.xml` is a `ConstraintLayout` split into two 50%-width regions: a `transient_area` view on the left and a right-side frame containing `content`, `preview_container`, and `quicksilver_card_container`. The parent also contains the theme installer and tooltip container. This supports a two-pane Now Playing variant but does not establish when that variant is selected.
- `now_playing_bar.xml` is a `MotionLayout` using the `now_playing_bar_scene` motion description. Its constrained content container includes `cover_image`, `companion_content`, and a 16:9 `video_surface` initially GONE. The bar then includes `device_name_label`, a `tracks_carousel_view`, and action slots for `connect_destination_button`, `skippable_ad_view_stub`, `add_to_button`, and `play_pause_button`, plus `progress_bar`. Several action slots are initially GONE and are inflated/activated dynamically. The resolved default dimensions are 56dp bar height, 8dp content padding, 40dp action slots, and a 12dp carousel margin. This is a dynamic player bar that supports device destination, companion content and video, not a fixed row of only play/pause buttons. Its `now_playing_bar_scene` MotionScene defines `default_size` and `large_size` ConstraintSets: compact mode centers the carousel and chains action slots along the side; large mode moves the carousel toward the upper region and places Connect/skip/add/play controls in a bottom row, with the device-name label near the carousel. A 100 ms transition switches between those layouts.
- `now_playing_container_bottom_sheet.xml` is the full-size custom rounded `now_playing_container` configured with Material `BottomSheetBehavior`. It is hideable, skips the collapsed state, has a transition name, and uses the 16dp `spacer_16` corner radius. `now_playing_mini_container.xml` is a simple `FrameLayout` placeholder whose children are provided elsewhere.
- `layout_queue_sheet_content.xml` uses the app-specific `QueueInteractionLayout` as its root, with a vertical `queue_sheet` column, a `jam_header_container`, a `queue_header_container`, and a body frame containing both `queue_recycler_view` and the `queue_placeholder` ComposeView. Its bottom-sheet column references `core_bottom_sheet_max_width` (640dp). The earlier Smali trace of `QueueInteractionLayout.dispatchTouchEvent` confirms an ACTION_DOWN callback before normal dispatch.
- `layout_queue_controls.xml` is a `merge` hierarchy around the app-specific `QueueControlsLayout`. It contains `drop_shadow_container`, `queue_controls_content_area`, a `session_modifier_container`, and an `edit_mode_bar_container` that is initially GONE. A `reshuffle_button_container` is anchored to the session modifier area. Queue controls use 16dp horizontal padding. This is structural evidence of separate session modifiers and queue-edit controls.
- `search_fragment_layout.xml` is a `ConstraintLayout` with a `filter_compose` ComposeView initially GONE, a `filter_barrier` that tracks that surface, and a `content` RelativeLayout constrained below the barrier.
- `funkis_home.xml` uses a `CoordinatorLayout` with `AppBarLayout` and `CollapsingToolbarLayout`, a `toolbar_container` header, a horizontal `filters_container`, and a `funkis_subfeed_framelayout` whose behavior follows the app-bar scrolling view behavior. `playlist_root.xml` is only nested frame containers; its visible content is populated dynamically.
- The dedicated fullscreen lyrics route is implemented programmatically by `LyricsFullscreenPageActivity` and its page-element factory; the resource archive contains enter/exit activity animations but no dedicated `lyrics` layout XML. A filename-only layout inventory would therefore miss this screen.

These spot checks improve the structural UI map, but do not reconstruct text, exact colors, iconography, resolved dimension values, dynamic Compose content, or every responsive state. The remaining resource-table and screenshot comparison work is still outstanding.


Representative layouts include:
- Now Playing: `activity_now_playing.xml`, `activity_now_playing_duo.xml`, `now_playing_bar.xml`, `now_playing_mini_container.xml`, and `now_playing_container_bottom_sheet.xml`;
- Home/search/library: `funkis_home.xml`, `search_fragment_layout.xml`, `playlist_root.xml`, `playlist_header_layout.xml`, and `playlist_card.xml`;
- Other surfaces: login, browser, checkout, queue, settings, artist, album, track, and episode layouts.

The resource inventory is useful for mapping broad screen families and interaction surfaces. It does not authorize copying Spotify artwork, icons, fonts, branding, or layout source into Spotify REA.


### 4.2 Resource-wide compiled-layout widget census

A structural pass decoded the start-element names across all 1,835 layout XML variants in the UI-resource archive. All 1,835 parsed successfully. Counts below are element occurrences across variants, not unique screens:

| Element family | Occurrences |
|---|---:|
| `include` | 1,297 |
| `ViewStub` | 1,104 |
| `TextView` | 908 |
| `ConstraintLayout` | 522 |
| `FrameLayout` | 446 |
| `LinearLayout` | 401 |
| `merge` | 395 |
| `ImageView` | 292 |
| `RecyclerView` | 87 |
| `ComposeView` | 54 |
| `CoordinatorLayout` | 45 |
| `ScrollView` | 34 |
| `MotionLayout` | 2 |

The archive contains 204 distinct app-specific custom view class names (`com.spotify.*` / `app.*`), with 1,291 total occurrences. Frequently reused examples include `EncoreViewStub` (177), `EncoreTextView` (169), `EncoreButton` (139), `ArtworkView` (78), `ParagraphView` (69), and `SpotifyIconView` (32).

Now Playing component families include `TrackCarouselNowPlaying`, `TrackInfoView`, `FadingSeekBarView`, `NextButtonNowPlaying`, `PreviousButtonNowPlaying`, `OverlayHidingGradientBackgroundView`, `CancellableSeekBar`, the carousel/video surfaces and numerous Encore stubs. This supports a dynamic, modular player surface rather than a single static layout.

The 54 `ComposeView` nodes occur across 44 layout files; the 87 `RecyclerView` nodes occur across 83 layout files. Together with the high `include`/`ViewStub` counts, this demonstrates a mixed architecture of classic Android Views, reusable custom components, deferred view inflation, and embedded Compose content. It does not imply that the entire app is Compose-based.

The census is compiled-layout structure only. It does not resolve every resource ID, drawable/style/theme reference, localized string, screen state, or runtime-inflated subtree.

## 5. Modification code observed in the Smali export

### 5.1 Startup injection calls

In the supplied `smali_classes15/com/spotify/music/SpotifyMainActivity.smali`, the `onCreate(Bundle)` method contains direct calls to:
- `com.example.dialogo.DialogoManager.iniciarInyeccion(Context)`;
- `com.itshehzada.d.z(Context)`.

This establishes that the two methods are invoked from this activity's startup path in the inspected Smali. It does not, by itself, establish every downstream effect or whether the feature succeeds on a running device.

### 5.2 DialogoManager

The custom `DialogoManager` is implemented with Android views constructed in code rather than a conventional resource layout. Its startup method reads the `DialogPrefs` SharedPreferences file and the `dont_show_again` boolean; when the flag is false, it calls the main-dialog builder. Its strings and methods indicate a branded promotional dialog with channel rows, buttons such as “All Channels”, “Read More”, “Don't show again”, “Close”, and “Join Now”, plus animated button styling.

The dialog contains claims about premium access, ad-free playback, and disabled checks. These are promotional text claims, not proof that the advertised capabilities work or are safe. The module also includes Telegram destinations. Spotify REA should not reproduce this third-party promotion, its branding, or its destinations.

### 5.3 Obfuscated updater component

The `com.itshehzada` code contains a network updater path. The inspected Smali shows an HTTP connection, connect/read timeout configuration, response-stream reading, persistence of the response in SharedPreferences, and subsequent JSON parsing. Expected fields include package name, app name, version code, update URL, title, description, button labels, and an expiry flag.

The updater's live remote response and any current update destination were not verified. Do not follow or execute an unknown update URL based solely on this static evidence.

### 5.4 Embedded SpotXero/LSPatch module

The earlier module inventory identifies an embedded LSPatch payload and a SpotXero module scoped to `com.spotify.music.test`. Its metadata reports module API 102 and module version 1.2. Readable strings refer to ad responses/events/slots, premium-related flags, player restrictions, and hidden premium-tab settings.

Those strings indicate intended modification scope only. They do not prove that any individual hook is installed successfully or that the feature works at runtime. This report intentionally does not document or reproduce subscription, advertising, integrity, signature, or DRM bypass logic.


### 5.5 Native playback and external audio-effect sessions

The Smali export contains a native playback package with both an Android `AudioTrack` path and an Oboe renderer path. The evidence below is static; it does not establish which renderer is selected on every device or prove audible/runtime behavior.

Observed in `com.spotify.playbacknative.AudioDriver` and related classes:

- `AudioDriver` owns playback-driver state for sample rate, channel configuration, sample format, frame/byte sizing, buffer sizing, an audio-session ID, playback flags, and underrun tracking.
- The Java output path constructs/uses Android `AudioTrack` and reads its audio-session ID. It dispatches track-created and track-destroyed events through `AudioRenderer`.
- The driver tracks underruns, including Android's `AudioTrack.getUnderrunCount()`, and has explicit underrun-state handling/callbacks. This shows diagnostic handling exists; it does not demonstrate a measured underrun rate or prove that interruptions are eliminated.
- `AudioTrackAdapterImpl` wraps the platform track and exposes its session ID and routed output-device information. It also registers/removes route-change observation.
- `AudioRenderer` maintains listener dispatch for track-created/track-destroyed events and an atomic session-ID value.
- `OboeRenderer` maintains its own session ID, playback state, routed-device information, and track-created state. Its Smali also dispatches create/destroy events and handles session-ID changes. Therefore the inspected code contains more than one output implementation; do not assume every device uses the Java AudioTrack route.

Observed in `com.spotify.playbacknative.AudioEffectsListener`:

- A concurrent map tracks positive session IDs. Track creation records a session as not yet published.
- The listener receives pause-state callbacks. A transition into active/unpaused playback sends Android's `OPEN_AUDIO_EFFECT_CONTROL_SESSION` broadcast; a pause sends `CLOSE_AUDIO_EFFECT_CONTROL_SESSION`. The per-session state is updated to avoid duplicate transitions.
- The open broadcast includes package name, music content type, and audio-session ID. The close broadcast includes package name and audio-session ID.
- Track destruction removes the session entry and sends close only when that session had previously been opened.

These call paths establish intent to notify compatible Android audio-effect controllers about the active playback session. They do not establish that a compatible effect app is installed, receives the broadcast, changes audio, or is safe. They also do not prove that the app's own equalizer is implemented by this listener.


The listener's wiring is also present in the inspected dependency graph, not just in its standalone class:
- The provider/factory code in `p/g2s.smali` constructs `AudioEffectsListener` with the application context and wraps it in `p/vh8`.
- The playback coordinator `p/yh8` receives that wrapper and calls `AudioRenderer.addListener(...)` with its `AudioEffectsListener` instance.
- The same constructor registers the Oboe stream statistics listener with `AudioRenderer`. The Oboe adapter class and the Java `AudioTrackAdapterImpl` both implement `AudioTrackAdapter`, so the common listener API can receive lifecycle events from either adapter path.
- This is static evidence of construction/registration wiring. It still does not prove which renderer is chosen during a given playback session or that an external effects app receives and applies the broadcasts.

Additional Oboe lifecycle and routing trace:
- `OboeRenderer.onAudioTrackCreated()` is idempotent: it flips its created flag and dispatches the shared `AudioRenderer` track-created event once. `onAudioTrackDestroyed()` dispatches destruction only when created, clears the flag, and detaches the renderer from the shared route-listener handler.
- If the Oboe session ID changes while its logical track is created, `onAudioSessionIdChanged()` dispatches track-destroyed for the old session, stores the new ID, then dispatches track-created for the new session. This gives listeners a close/reopen lifecycle boundary even when the renderer object remains alive.
- `onPaused(false)` attaches the renderer to the current shared route-listener handler when needed, posts route-change callbacks to the registered listener handlers, updates play state to PLAYING, and notifies the global audio-driver listeners. `onPaused(true)` sets PAUSED and sends the pause callback; the route attachment logic is only performed on the unpaused branch.
- `onRouteChanged(deviceId)` clears the routed-device facade for -1 or creates one for a valid ID, then posts the new state to each registered route listener. The Java `AudioTrackAdapterImpl` separately wraps Android `AudioTrack` routing callbacks and safely handles a missing/throwing routed-device query.
- These callbacks clarify lifecycle and route propagation for the Oboe adapter. They still do not establish that Oboe is selected on a particular device, identify the native stream's complete data path, or prove any route switch succeeds at runtime.

Additional native-driver observations:
- The normal `maybeStartPlayback(false)` path waits until the buffered-frame counter reaches 512 before calling `AudioTrack.play()`; the method has a separate override path and a track-ended exception.
- Underrun accounting reads `AudioTrack.getUnderrunCount()`, compares it with the last SDK count, and forwards underrun notifications through the native wrapper. The driver also tracks an in-underrun state and ignore windows. This is instrumentation/handling, not evidence of zero dropouts.
- Public ducking helpers call a ramp-down toward 0.25 over 200 ms and a ramp-up over 1000 ms. Scheduled volume updates are quantized in 50 ms steps. These are inspected constants and control paths; no listening test was performed.
- `flush()` notifies listeners of flush start/end, clears playback and buffered-frame state, pauses and recreates the AudioTrack in the normal open-track path, resets underrun suppression counters, and calls the native flush callback.
- `destroy()` marks the driver stopped/paused/closed, sends paused callbacks, destroys the track, abandons audio focus, calls the native destroy callback, and joins its handler thread with a bounded wait.


The clean-room implementation mapping now uses Media3's public `AnalyticsListener.onAudioUnderrun` callback to expose output-health signals in Spotify REA. The callback provides output-buffer size, buffer duration where known for PCM, and time since the buffer was last fed. These are standard Media3 diagnostic values, not a reproduction of Spotify's native driver. They do not report the exact number of audible glitches or the overall fraction of playback affected.


### 5.6 Playback lifecycle telemetry and Oboe stream diagnostics

The inspected Smali contains an event-to-message adapter at `p/mxy0`. Its `a(Lp/ylt0;)` method branches on internal event wrapper types, creates a corresponding structured message, and hands the completed message to `p/gs20.a(...)`. The observed event families are:

- `MediaPlaybackInitializationStart` and `MediaPlaybackInitializationEnd`
- `MediaPlaybackStallStart` and `MediaPlaybackStallEnd`
- `MediaPlaybackPlay` and `MediaPlaybackPause`
- `MediaPlaybackSeekStart` and `MediaPlaybackSeekEnd`
- `MediaPlaybackBeacon`
- `MediaPlaybackProfileChange`
- `MediaPlaybackError`

The protobuf message definitions expose contextual fields such as media URL, feature identifier, playback/session identifiers, player type, media duration and position, play state, speed, volume, network state, bitrate, playback destination, streaming type, surface, sequence number, battery/power-saver state, and media/buffer type. The error schema additionally has error code, message, type, and severity fields. The stall-end schema has segment-source fields. These are schema observations; they do not establish the values populated in every event or prove a successful remote upload.

A separate `OboeStreamStatsLogger` receives an Android Context and the same event-publisher abstraction. Its `onOboeStreamOpened` path constructs an `OboeStreamStats` message containing Android API level, output device type/name, hardware sample rate, hardware format, selected Oboe API label (`aaudio` or `opensles`), and USB vendor/product identifiers when available, then passes that message to `p/gs20.a(...)`.
- The `OboeStreamStats` schema assigns field numbers 1–8 to hardware sample rate, audio API, Android API level, hardware format, output-device type, output-device name, USB vendor ID, and USB product ID. Its hardware-format enum values are UNKNOWN (0), PCM16 (1), FLOAT32 (2), PCM24_PACKED (3), PCM32 (4), and IEC61937 (5).
- `AudioFeatures` defines audio types MUSIC and SPEECH, and usages MEDIA and ALARM. These are the input categories for the inspected audio-attribute mapping; they do not establish a distinct user-facing selector in the app.


This is evidence of structured playback and output-device telemetry construction. The inspected call sites do not establish the final network destination, transport, retention, or whether every event is emitted in ordinary playback. Treat actual payload contents and device identifiers as privacy-relevant. Spotify REA adopts local playback diagnostics only; it does not reproduce this message publisher or upload media URLs, playback identifiers, device names, or USB identifiers.


### 5.7 Music lyrics, timing models, and transcript separation

The inspected DEX contains a dedicated fullscreen music-lyrics route:
- com.spotify.lyrics.fullscreenview.page.LyricsFullscreenPageActivity exposes route URI lyrics/fullscreen, route ID LYRICS_FULLSCREEN, and page name lyrics. Its onCreate constructs a CoordinatorLayout and delegates content creation through a lyrics page element factory. It uses fullscreen activity enter/exit transitions. This explains why a dedicated lyrics page may exist without a resource filename named lyrics.
- The older LyricsResponse model contains sync type, timed lyric lines, provider/provider-lyrics identifiers and display name, an optional sync-lyrics URI, alternatives, language/RTL state, translation languages, and capability status.
- The older nested lyric-line/syllable model exposes start/end millisecond timing and a character-count field.
- LyricsV3Response exposes sync type, full and preview lines, provider, translation, language, and capability status. Its lyric-line model contains start/end milliseconds, words, and repeated sync-data entries. Each sync-data entry has start/end milliseconds and a character count; this supports finer segment/syllable-like timing in the schema, but does not alone prove exactly how the UI renders every segment.
- The V3 language model includes language code and RTL flag. Translation contains language plus translated lines. Provider contains name, provider lyrics ID, and display name.
- The adapter code in p/saj0.smali maps V3 line times/text, sync-data, translation, language/RTL and provider fields into an internal model. The older adapter p/eei.smali maps legacy line/syllable data and alternative lyrics fields.
- An offline lyrics view model TrackLyricsView exposes a hasLyrics boolean. This indicates an offline-lyrics capability flag, not proof that any particular lyrics payload is cached or playable offline.
- The legacy `ColorLyricsResponse` wraps a legacy lyrics response with optional color data (background, text, and highlight-text color values) plus a `hasVocalRemoval` flag. The adapter `p/eei` maps these fields into the internal lyrics model. These response fields indicate presentation/capability metadata; they do not prove that vocal removal is active or that the UI uses every color field.


Music lyrics must be distinguished from transcript/read-along features elsewhere in the DEX. The app also contains TranscriptListView, transcript-NPV/list UI layouts, ReadAlongTranscript, transcript search/match-boundary models, podcast/episode transcript metadata and ASR/transcription update structures. Those are separate content models and do not establish that a music transcript is a lyrics payload.

These are class/schema/call-path observations. They do not establish the source of lyric text, a public API, exact authorization/entitlement rules, payload delivery on a particular track, or the downstream network route. This repository does not use those private provider endpoints or copy returned lyrics. Spotify REA instead implements user-imported local LRC text as an independent feature.


### 5.8 Output format negotiation, routed-device observation, and auxiliary decoding

Additional static traces across the supplied Smali archives refine the native-output picture:

- `AudioDriver` stores sample-format state and consults `FloatPcmSupportDeviceSet` before using the float path. The inspected `open(IIIII)` branch distinguishes internal format requests 16 and 17; when the float request is allowed, it changes the Android AudioTrack encoding to `ENCODING_PCM_FLOAT` (4). Otherwise it follows the non-float path, with the default sample format initialized to 16-bit PCM (2).
- The active `AudioDriver.floatPcmAllowed()` path calls `isFloatPcmSupported()`. That check reads `Build.MANUFACTURER`, requires a Samsung manufacturer match, Android API 31 or later, and either the `com.samsung.feature.samsung_experience_mobile` or `com.samsung.feature.SAMSUNG_EXPERIENCE` package-manager feature. This is a vendor/API capability gate, not a general guarantee that every device supports float output. An Oboe-oriented overload accepts a caller-supplied fallback flag for non-Samsung devices, but no call site for that overload was found in the 15 supplied Smali archives.
- `OboeRenderer` tracks its current session ID, routed-device facade, and audio-track-created state. When the session ID changes while a track is marked created, it dispatches destroy for the prior session, updates the ID, then dispatches create for the replacement. `onPaused(false)` attaches route observation and updates play state; `onAudioTrackDestroyed()` dispatches destruction and detaches route observation. Route changes map an invalid device ID to no routed device and otherwise store an ID-only facade before posting listener callbacks through registered handlers.
- The default `AudioRouteListenerHandler` is a no-op. The inspected dependency path creates a concrete handler (`p/lh8`) from a Handler, installs it via `AudioRenderer.setAudioRouteListenerHandler`, and later restores the no-op handler during teardown. The concrete handler registers the adapter's routing listener and reports the currently routed device's ID, product name, device type, and address to an output callback; it unregisters on detach. If its route dispatcher has not started, it logs that route events will be lost.
- `UsbMixerPreference` exists but its inspected `getEnabled()` always returns false and `setEnabled()` is empty. Its embedded message says automatic USB mixer support requires an internal build. No call site referencing this class was found in the supplied Smali archives, so this specimen does not establish an enabled user-facing USB-mixer preference.
- `MediaCodecFileDecompressor` is an auxiliary class that opens a URI/path with `MediaExtractor`, selects an audio MIME track, creates a `MediaCodec` decoder, exposes format fields (MIME, duration, sample rate, channel count), forwards output buffers to a native callback, and supports seek/flush/destroy operations. No direct Java/Smali call site referencing this class was found in the 15 supplied Smali archives; its runtime reachability and product purpose remain unverified.

### Auxiliary MediaCodec file-decompression class (reachability unresolved)

A focused cross-archive reference scan of all 15 supplied Smali ZIPs identified the complete `com.spotify.playbacknative.MediaCodecFileDecompressor` class family in `smali_classes3`, but found no reference to its outer-class descriptor or fully qualified class name in any other Smali file. This is a negative static-reference result, not proof that the class is dead: reflection, JNI registration, generated code, or runtime-loaded components could still reach it.

The class itself exposes an auxiliary decode pipeline:
- `open(String)` creates a `MediaExtractor`, accepts either a URI string or (when an injected Context is available) a `content://` URI, scans tracks for the first `audio/*` MIME type, selects that track, creates a decoder through an injectable `MediaCodecFactory`, and configures it without a rendering Surface.
- The decode loop uses MediaCodec input/output buffers and reports decoded output through a private native `onOutputBuffer(ByteBuffer, int, int, boolean)` callback. A `NativeWrapper` is injected separately, and the object stores a native handle (`nThis`).
- It exposes output-format metadata including channel count, duration, MIME type, and sample rate; `seekToUs` seeks the extractor and flushes an executing codec; `destroy` stops/releases the codec and releases the extractor.
- Factory injection for MediaExtractor, MediaCodec, and the native wrapper makes the class independently testable/configurable in principle, but no test or runtime execution was available in this specimen review.

The inspected evidence does not establish the consumer of the native PCM callback, the native wrapper's downstream purpose, the supported input formats, whether the class is active in this APK, or whether it participates in ordinary music playback. Do not describe it as a verified playback decoder or audio-analysis feature without a caller/reachability trace. No implementation code was copied.
 
### Native library loading paths (static evidence)

- The `p/c2` loader explicitly attempts `System.loadLibrary("orbit-jni-spotify")` and records an `orbit_library_load` event. After an `UnsatisfiedLinkError`, it iterates the device's `Build.SUPPORTED_ABIS` against a configured ABI list, resolves `/lib/<abi>/liborbit-jni-spotify.so` as an APK resource, extracts it to an app-accessible file, and loads the absolute path with `System.load`. If this fallback extraction also fails, the code attempts a ReLinker-based fallback (`p/r5u0`).
- The general `p/r5u0` loader caches library names already loaded, first tries `System.loadLibrary(name)`, and has a path-based extraction/re-link fallback. This is a generic loader; the inspected call does not identify every library name passed to it.
- Separate dependency loaders reference names such as `crashlytics`, `image_processing_util_jni`, `surface_util_jni`, `androidx.graphics.path`, `rootChecker`, and Rive's native loader. These are dependency/JNI load call sites, not proof that each library is a core playback component or that every path executes in ordinary playback.
- The modified specimen also contains an LSPatch `AppComponentFactory` path that resolves files below `assets/lspatch/so/` and calls `System.load` on the resolved path. This is the injected framework's asset-loader path and is not a Spotify REA implementation target.

The loader's owner/state contract is visible in adjacent Smali:
- Dependency-injection factory `p/g2s` constructs `p/nzu0` with a `Random` instance and an event/logger dependency. The holder maintains a four-value ABI allowlist (`arm64-v8a`, `x86_64`, `armeabi-v7a`, `x86`) and a ReactiveX `BehaviorSubject` initialized to `NOT_LOADED`.
- The status enum has four explicit values: `NOT_LOADED`, `LOADING`, `LOADED`, and `FAILED_TO_LOAD`. The load coroutine publishes LOADING before trying the standard loader, publishes LOADED after standard loading or a successful fallback, and publishes FAILED_TO_LOAD before propagating a final ReLinker exception.
- On the standard `System.loadLibrary` failure path, the code checks the device's `Build.SUPPORTED_ABIS` against the configured list and attempts APK-resource extraction for the matching ABI path. If all matching resource extractions fail, it invokes the ReLinker helper. The supplied APK's packaged base-library inventory is nevertheless arm64-v8a only, so the wider loader allowlist does not prove this specimen contains x86 or 32-bit payloads.
- After a successful manual extraction, the success diagnostic is sampled using `Random.nextFloat()` and a 0.99 threshold. This gates the diagnostic message only; it does not gate whether fallback loading is attempted.

This adds a concrete lifecycle/status model for the loader without proving that every downstream native module is initialized by the same library or that the load succeeded on a real device.

The original archived APK ZIP directory was subsequently inspected directly (metadata only; no native library was executed or extracted). It contains 4,643 entries with 4,643 unique entry names and no duplicate paths. The outer APK contains 13 `.so` entries in total, separated as follows:
- **12 base APK libraries**, all under `lib/arm64-v8a/`: `libandroidx.graphics.path.so`, `libc++_shared.so`, `libcomScore.so`, `libcrashlytics-common.so`, `libcrashlytics-handler.so`, `libcrashlytics-trampoline.so`, `libcrashlytics.so`, `libimage_processing_util_jni.so`, `liborbit-jni-spotify.so`, `librive-android.so`, `librootChecker.so`, and `libsurface_util_jni.so`.
- **1 injected framework library** under `assets/lspatch/so/arm64-v8a/`: `liblspatch.so`.

This resolves the prior 12-versus-13 discrepancy: the base APK inventory is 12, and 13 is the count when the separate LSPatch asset is included. No other `.so` entries outside those two locations were found in the outer APK directory. This establishes the packaged ABI paths, not runtime loading success, exported native behavior, or whether every dependency is reached.

The APK contains an `assets/lspatch/origin.apk` entry, but the outer ZIP entry's declared data interval overlaps 4,622 other payload ranges. The standard ZIP reader rejects access to the entry; it was intentionally left unopened. Therefore the nested APK's actual ZIP bytes, internal entry structure, and contents remain uninspected.

### Native ELF inspection: `liborbit-jni-spotify.so`

The base APK's largest native entry was separately read from the ZIP into a temporary inspection file and examined with `file`/`readelf`. The library was not loaded or executed:
- ZIP entry: `lib/arm64-v8a/liborbit-jni-spotify.so`, 11,810,800 bytes compressed and 26,647,184 bytes uncompressed.
- ELF: 64-bit, little-endian, AArch64 shared object (`ET_DYN`), stripped, marked for Android 21, built with NDK r27c. This is consistent with the outer APK's arm64-only native-library inventory.
- Dynamic dependencies (`DT_NEEDED`): `libandroid.so`, `liblog.so`, `libOpenSLES.so`, `libmediandk.so`, `libm.so`, `libdl.so`, and `libc.so`.
- The dynamic import table includes NDK `AMediaCodec_*` and `AMediaFormat_*` operations (decoder creation/configuration, input/output buffers, dequeue/queue, flush, output format) and Android media format keys. It also imports pthread, epoll/eventfd, dynamic-loader, logging, filesystem, and socket APIs (`socket`, `bind`, `sendto`, `recvfrom`, `connect`). These imports prove linkage to API families, not which code paths execute, what remote hosts are contacted, or whether the functionality belongs to ordinary music playback.
- Among the directly named app JNI exports are `JNI_OnLoad`, `JNI_OnUnload`, and `Java_com_spotify_scannables_scannables_tagreader_SPTTagReader_decodeWaveformTag`. `JNI_OnLoad` can register additional native methods dynamically, so this visible-name scan is not a complete Java/native binding map. The explicit waveform-tag export is a separate scannables/tag-reader entry point, not evidence of a playback entry point.

The ELF is stripped, and the exported/undefined symbol metadata does not disclose its internal source-level module boundaries or algorithms. Do not infer that the library is the entire playback engine, that its socket imports imply a private streaming endpoint, or that the MediaCodec imports prove the Java `MediaCodecFileDecompressor` class reaches it.

A header/dependency pass over every base APK library confirms that all 12 are AArch64. The following sizes and Android/NDK markers are from the ELF files themselves; they are not runtime-compatibility tests:

| Base library | Bytes | ELF/Android build marker |
|---|---:|---|
| `libandroidx.graphics.path.so` | 9,952 | Shared object; Android 23; NDK r27 |
| `libc++_shared.so` | 1,292,904 | Shared object; Android 21; NDK r27-beta1 |
| `libcomScore.so` | 1,839,240 | Shared object; Android 24; NDK r27b |
| `libcrashlytics-common.so` | 755,864 | Shared object; Android 21; NDK r25b |
| `libcrashlytics-handler.so` | 185,960 | Shared object; Android 21; NDK r25b |
| `libcrashlytics-trampoline.so` | 9,584 | PIE executable with `/system/bin/linker64` interpreter; Android 21; NDK r25b |
| `libcrashlytics.so` | 195,568 | Shared object; Android 21; NDK r25b |
| `libimage_processing_util_jni.so` | 29,008 | Shared object; Android 21; NDK r25c |
| `liborbit-jni-spotify.so` | 26,647,184 | Shared object; Android 21; NDK r27c |
| `librive-android.so` | 3,957,392 | Shared object; Android 21; NDK r27c |
| `librootChecker.so` | 6,808 | Shared object; Android 21; NDK r28c |
| `libsurface_util_jni.so` | 4,832 | Shared object; Android 21; NDK r25c |

Dependency names align with several library roles at a broad level: `librive-android.so` declares EGL/GLESv3 and Android bitmap JNI dependencies; the image/surface helpers depend on Android graphics APIs; Crashlytics has a three-library native cluster; and `libcomScore.so` is separately named. These names and dependencies are architectural hints only. No native file was executed, and their package names do not prove which feature paths are reached in this modified APK.

These traces show that device-specific output-format selection and route observation are distinct from the app's public AudioTrack/Oboe lifecycle callbacks. They do not justify copying proprietary device tables or collecting routed-device addresses. Spotify REA continues to use public Media3/Android output APIs and local diagnostics only; it does not copy these vendor-specific gates or device-address reporting.


### JNI declaration census across the supplied Smali archives

A second pass scanned all 15 integrity-checked Smali archives for class files declaring methods with the `.method … native` access flag. The scan found **861 native method declarations across 148 classes**. This is a Java/Kotlin-side JNI surface inventory; it is not a count of native functions in the ELF files, nor proof that each declaration is loaded or called in this APK session.

The namespace split is useful for avoiding false attribution:
- **Spotify namespaces:** 255 declarations across 69 classes.
- **Rive runtime:** 300 declarations across 50 classes, primarily artboard, animation, state-machine, rendering, and audio-engine bridge methods. These belong to the bundled Rive animation runtime, not Spotify playback.
- **comScore:** 288 declarations across 21 classes, covering analytics/configuration/event operations. These are an analytics dependency surface, not a media decoder.
- **Other bundled dependencies:** 18 declarations across 7 classes, including AndroidX camera/graphics helpers, Firebase Crashlytics NDK, and Ravelin's root-check helper.

The larger Spotify-owned JNI groupings include:
- **Connectivity:** 96 declarations across 24 classes, including native HTTP call/request wrappers, connection/policy providers, and authenticated/application scope bridges.
- **Core:** 24 across 3 classes, including application/authenticated scopes and HTTP connection wrappers.
- **Esperanto:** 19 across 6 classes, including native sync/stream transport and coroutine/observer cancellation bridges.
- **Core media renderer:** 16 across 2 classes, including `CmrBridge` and `NativeVideoSinkImpl`.
- **Authentication:** 14 across 5 classes; **Boombox audio sinks:** 10 across 2; **Cosmos routing:** 9 across 3.
- **Playback-native:** 4 across 2 classes: `AudioDriver` and `MediaCodecFileDecompressor`. Their presence is consistent with a native playback-support namespace, but does not by itself connect the decompressor to ordinary track playback.
- Smaller Spotify JNI groups cover local files/MediaStore, app storage, content delivery, event sending, remote config, settings, preferences, timers, logging, performance observation, offline foreground state, and platform CPU/clock helpers.

**What this establishes:** Spotify's app layer exposes a substantial native boundary across connectivity, transport, media rendering, audio sinks, local file access, and platform services. It also establishes that the count is heavily inflated by separate Rive and comScore dependency APIs; the 861 total must not be described as 861 playback methods.

### Confirmed native audio-sink chain in the media processing pipeline

A focused caller trace resolves an important reachability question that the JNI declaration census alone could not answer.

- `NativeFullAuthenticatedScopeImpl.audioSinkChainFactory()` is consumed by the obfuscated scope assembly path in `p/lqo`. That path stores both the associated Esperanto transport and native audio-sink factory in `p/pi8`.
- `p/pi8` implements the public `NativeAudioSinkChainFactory` interface and delegates `create(boolean, int, int, boolean, float, float)` to the injected native factory when present.
- The factory is passed into `p/d5w`, an audio-processing stage implementing the app's `p/fic` processing interface. The media-pipeline assembly path in `p/xue0` constructs this stage from the factory and passes it into the surrounding processing chain.
- `p/d5w` submits incoming PCM-like `ByteBuffer` ranges to `NativeAudioSinkChain.write(buffer, offset, length)`, then obtains output using `read(outputBuffer)`. It validates returned byte counts against buffer capacity and the configured frame-byte alignment, grows direct buffers when the native side requests more capacity, and forwards flush/reset/end-of-stream lifecycle calls.
- The adapter has an explicit fallback: if the native chain is unavailable or rejects a buffer, it copies the input buffer through unchanged and logs the condition. This means the native stage is optional at this adapter boundary rather than a prerequisite for every buffer to pass.
- The native handle API exposes `write`, `read`, `flush`, `eof`, `signalEndOfStream`, `setInputBuffer`, `setOutputBuffer`, and `destroy`. The factory's constructor parameters are present in the interface but their semantic meanings are not named in the inspected Smali, so they are not assigned speculative labels here.

**Conclusion:** unlike the standalone `MediaCodecFileDecompressor` (whose external caller remains unresolved), the native audio-sink chain is statically connected to a media-processing pipeline and has a concrete PCM-buffer handoff contract. This is strong evidence of an integrated native audio-processing stage in the inspected app architecture. It does **not** reveal the native DSP algorithms, prove which effects are active in a given playback session, or establish that this chain performs file decoding, streaming, or the complete audio output path.

The separate `AudioDriver` class extends `AudioRenderer`, owns an `AudioTrackAdapterImpl`, tracks an audio-session ID, and declares native callbacks for buffer underrun, flush, and destruction. Its Smali also contains volume/ducking state and Android playback-position callbacks. This supports the class's intended Android output-driver role, but a cross-archive search found no ordinary Smali constructor callsite for `AudioDriver` (only the class's own constructors and static ducking helpers are referenced). Native/reflection-driven construction remains possible, so its runtime reachability is unresolved; do not treat this class as a confirmed active output path in this specimen.

### Audio-normalization mode selects native or Esperanto sink processing

A follow-up trace through the media-pipeline constructor resolves the previously opaque mode branch:
- The three-valued enum is explicitly named `DISABLED`, `ENABLED_NO_NORMALIZATION`, and `ENABLED_WITH_NORMALIZATION`.
- The pipeline builder (`p/xue0`) receives two separate values of this enum. If the second value is not DISABLED, it constructs the native `p/d5w` processing stage using the native audio-sink factory. Its boolean constructor flag is true only for ENABLED_WITH_NORMALIZATION; ENABLED_NO_NORMALIZATION still constructs the stage but passes false.
- If the second value is DISABLED, the builder can instead construct `p/di8`, an Esperanto-backed sink-chain processor, when the first mode is enabled and the transport-backed wrapper dependency exists. Its boolean flag is likewise true only for ENABLED_WITH_NORMALIZATION. If both relevant conditions are disabled/unavailable, no such stage is inserted at this point.
- The native processor's reinitialization path passes the audio-format object's first two integer fields, a boolean indicating whether a two-float configuration object is present, and those two floats into the native factory. A follow-up trace resolves the float source and aggregation: the serialized `MeasuredLoudness` model has named fields `loudness`, `true_peak`, and `max_momentary_loudness`. The containing serialized item (`p/g6n`) separately carries an optional float field and an optional `MeasuredLoudness` object. The pipeline aggregator (`p/wm01`) selects the first element of its related item list (verified from the `p/oci.M0` implementation), reads that item's optional float (defaulting to 0 when absent), adds it to `MeasuredLoudness.loudness`, and pairs that sum with `MeasuredLoudness.true_peak`. The wrapper request writes the resulting values into two distinct float fields. `max_momentary_loudness` is present in the metadata model but is not read by this particular two-float aggregation path. The exact meaning of the added optional float is not established, so it is not labeled as a target or compensation value.
- The Esperanto wrapper path is more explicit: it builds an `AudioFormat` message from the sample-rate-like integer and a mapped format enum, then builds a `CreateRequest` carrying the normalization boolean and, when present, both float values. It invokes the `spotify.audio_sink_chain_wrapper_esperanto.proto.AudioSinkChainWrapperService` Create method through the app's Esperanto client and receives a request/chain ID. Subsequent write/read/flush/EOF/destroy operations use the same wrapper service and ID.
- The wrapper processor explicitly logs that it passes audio through unprocessed when no request ID is returned. Thus the transport-backed branch also has a graceful pass-through path.

**Conclusion:** the source contains two alternative implementations of the same normalization-related sink-processing stage: a native factory/chain and an Esperanto service-wrapper chain. The explicit enum determines whether the stage is disabled, enabled without normalization, or enabled with normalization; the pipeline builder chooses the native or wrapper-backed implementation according to its two mode inputs and dependency availability.

The mode values are not hard-coded at the processing-stage callsite: the media-renderer assembly path (`p/bgb`) reads two distinct `gic` enum values from fields `L0` and `M0` of its renderer configuration object (`p/xdb`), packages them with the native factory and Esperanto wrapper dependencies in `p/bg4`, then passes that configuration into `p/xue0`. The inspected trace therefore establishes that the selected native-versus-wrapper path is driven by renderer configuration inputs. The obfuscated field names and absence of a resolved configuration source prevent attributing either value to a specific user setting, Remote Config key, or server response.

**Limits:** these are client-side construction and protocol-call traces, not proof that a backend accepted a request in a live session, that any particular mode was selected for this specimen's user/session, or that a specific loudness algorithm/target/limiter is used. The two floating-point values are preserved as opaque parameters rather than guessed to be gain, LUFS, or true-peak values. This mechanism is distinct from the separate `AudioHosted` loudness metadata model and does not prove that metadata is applied directly as gain.

**What remains unresolved:** the stripped `liborbit-jni-spotify.so` exports only a limited set of ordinary symbol names in the visible dynamic-symbol table, and `JNI_OnLoad` may register methods dynamically. The supplied Smali does not map each declared native method to a specific packaged `.so`, reveal the native implementation, or prove runtime reachability. The explicit waveform-tag export remains a scannables/tag-reader path. In particular, the native declarations do not prove the `MediaCodecFileDecompressor` class participates in normal playback.

No native library was loaded or executed during this census, and no proprietary implementation was copied.

### 5.9 Sleep timer and queue command models

The inspected player command model defines a typed timer choice:
- `TimerType.Clear` has no data.
- `TimerType.Duration` carries `durationSeconds: long`.
- `TimerType.EndOfTrack` is a marker choice.
- `SetSleepTimerCommand` uses endpoint name `set_sleep_timer` and carries timer type plus command options/logging params.
- The Esperanto request is a oneof-like `timerType_`/case with fields for clear (3), duration (4), and end-of-track (5). The duration case wraps `google.protobuf.Duration`.
- A separate player sleep-timer state model has `None`, `Timestamp(timestamp: long)`, and `EndOfTrack` variants.

### SleepTimerControllerDaemon: separate lifecycle controller

A further dependency-injection trace finds a separately registered daemon named `SleepTimerControllerDaemon` in the application composition path (`p/bdt` -> `p/h5w1.o`). Its factory creates controller `p/cve1` with two lifecycle-observer registries, a Flowable/event bridge, a feature-command dispatcher, and two RxJava schedulers.

The controller:
- Subscribes to an event Flowable held by its shared event bridge and registers itself with both observer registries.
- Cancels any previous coroutine job before installing its new subscription.
- On shutdown, cancels that coroutine job, clears the stored subscription, stops both observer registries, and disposes its tracked RxJava subscriptions.
- Handles three singleton event variants plus a separate `vwe1` event class. One event path dispatches a `Pause` feature command identified as `SleepTimerController`; the `vwe1` path interacts with the shared feature-timing adapter using the explicit `SLEEP_TIMER` category, wraps a feature pause in a 30,000 ms delayed RxJava sequence, and updates the adapter before and after the delay. Another event cancels the tracked disposable group; one event is a no-op.
- The shared feature-timing category enum also contains `AUDIO_FOCUS`, `BYOM`, `VOICE_SESSION`, and `WORKOUT_CUE`, so the adapter is a general feature timer/notification mechanism rather than a dedicated playback-stop clock.

This is evidence of a real lifecycle-managed controller associated with sleep-timer functionality, separate from the player `SetSleepTimer` command and `PlayerState.sleepTimer` model. However, the event classes are obfuscated and the inspected callsites do not establish their user-facing meanings, so the 30-second sequence must not be described as the actual playback sleep-timer countdown or track-stop mechanism. The server/player timer enforcement path remains unresolved.

This confirms the command/state shapes for clear, duration and end-of-current-track. It does not alone establish the UI presets, enforcement clock, fade-out semantics, or the exact action on expiration.

The request and state paths were traced further in the Smali bridge:
- The request adapter (`p/gyy0`, coroutine body) converts `Duration.durationSeconds` to the `seconds` field of a protobuf `google.protobuf.Duration`, selects separate EndOfTrack or Clear oneof branches, and calls `ContextPlayer.SetSleepTimer` through the Esperanto client.
- The player-state converter (`p/jj10`, `apply`) reads the optional sleep-timer field from `ContextPlayerState` and maps Timestamp, EndOfTrack, and None into the app's `SleepTimer` model before attaching it to `PlayerState`. Unknown/empty oneof state falls back to None in the inspected conversion path.
- Restriction adaptation (`p/s3i0`) checks three independent reason collections: `disallowSleepTimerClearReasons`, `disallowSleepTimerDurationReasons`, and `disallowSleepTimerEndOfTrackReasons`. Each corresponding disallowed flag is true when its reason collection is non-empty.
- A player-state-to-Bundle adapter (`p/ril0`) exports the current type (Timestamp, EndOfTrack, or None), the timestamp value when applicable, and three separate clear/duration/end-of-track disallowed flags under `com.spotify.music.extra.*` keys.

This supports a backend-facing command/state bridge and restriction-aware client presentation. It still does not reveal who owns the expiration clock, whether a fade is applied, how playback is stopped at expiry, or whether the timer continues under every playback/connection state.

Additional UI/feature evidence was found, but it covers a **nudge** rather than the full timer picker:
- The supplied UI-resource archive contains one timer-specific layout, `sleep_timer_nudge_bottom_sheet.xml`, plus a density-qualified `ic_sleep_timer_nudge` drawable family and a bottom-sheet background. Its decoded binary XML includes a `LinearLayout`, an `EncoreButton`, and an `EncoreTextView`; this archive did not contain a dedicated full sleep-timer picker layout by name.
- The component registry descriptor `p/p34` labels one registered page implementation as `Implementation of sleep timer nudge bottom sheet` and maps that entry to `p/hwe1`. The feature-property adapter `p/j95` reads `android-sleep-timer-nudge:enable_page_api`, so the page API path is Remote Config gated. The flag's server-delivered value and actual page launch were not observed.
- A separate action-model builder (`p/mqe1`) constructs records named `set_sleep_timer_end_of_item`, `set_sleep_timer_in_minutes`, and `remove_sleep_timer`, with metadata keys `sleep_item` and `sleep_time_in_minutes`. These are an additional app action/event representation; they are not the `ContextPlayer.SetSleepTimer` Esperanto request itself and do not prove those action records were dispatched.
 The timestamp field's exact unit and epoch interpretation also remain unverified from this trace.

Queue command models also distinguish three operations:
- `AddToQueueCommand` holds a single `ContextTrack`.
- `PlayAsNextInQueueCommand` holds a list of `ContextTrack` items, supporting a dedicated multi-track play-next operation at the command model level.
- `SetQueueCommand` holds a queue revision string plus separate next-track and previous-track lists. Its factory from `PlayerQueue` copies revision, next tracks and previous tracks into the command.

The queue interaction container `QueueInteractionLayout` subclasses `CoordinatorLayout` and exposes an `onUserInteraction` callback. Its `dispatchTouchEvent` invokes that callback when the masked touch action is ACTION_DOWN, then delegates normal event dispatch to the superclass. This is direct evidence of a touch-interaction hook; the callback's higher-level purpose is not proven by this class alone.

Spotify REA already has local append-to-end, queue selection, safe removal/reordering, drag-and-drop, snapshot persistence and restoration, a persisted duration sleep timer, an end-of-current-track timer, and cancellation. A dedicated play-next row action was added independently because the APK's command model distinguishes play-next from append-to-end and manual reorder.


### 5.10 Android media-button, Bluetooth, and output-device integration

The app-specific media-button receiver `com.spotify.mediasession.mediasession.receiver.MediaButtonReceiver` reads the `android.intent.extra.KEY_EVENT` extra and only continues the primary path for ACTION_DOWN. It filters repeated key-down events except for the headset-hook/play-pause keys (key codes 85 and 79). Its dispatch helper treats PLAY (126), HEADSETHOOK (85) and headset-hook (79) as the main media-button path, invoking the music-app idle/lock coordinator and scheduling a named background-start task. Other key codes are routed to an optional pause-intent decoupler. If the app is not already considered active, it uses `goAsync()` and RxJava schedulers before dispatching the work. This is evidence of asynchronous media-button/background-start handling, not proof of exact behavior for every headset, car, or remote-control implementation.

The app-specific Bluetooth receiver `com.spotify.bluetooth.deviceconnectionreceiverimpl.BluetoothConnectionStateReceiver`:
- accepts the Android A2DP profile connection-state action;
- additionally accepts the LE Audio connection-state action from Android 12/API 31 onward;
- reads the profile state and handles connected (2) and disconnected (0), ignoring intermediate/unknown states;
- obtains the `BluetoothDevice` extra using the API-33 typed parcelable overload on Android 13/API 33+ and the compatible legacy overload on earlier versions; and
- dispatches connected/disconnected callbacks across a registered plugin/handler collection.

This establishes connection-event fan-out to registered handlers; it does not prove the player automatically switches routes, begins playback, resumes on connection, or that every plugin performs audio work.

`AudioDeviceInfoFacade` wraps Android `AudioDeviceInfo` data including device ID, product name, type, and address. Its address helper reads `AudioDeviceInfo.getAddress()` on API 28+ and returns no address on earlier Android versions. Device names and addresses can be sensitive; the static class does not establish that each field is emitted remotely. The separate Oboe stream-statistics path described above constructs device metadata for a telemetry message, but final upload/retention remain unverified.

The dependency contains AndroidX Media3 legacy session/media-button support classes as well. Their presence is library code and should not be attributed to Spotify-specific behavior without an app call site or manifest registration.


### 5.10 Remote-device, Cast, group-control, and Android Auto components

The supplied DEX and resources contain a separate remote-output subsystem:

- `SpotifyMediaRouteProviderService` is an app-specific route-provider service built on an internal compatibility base (`p/tfl0`). The base exposes a Messenger/Binder binding adapter (`onBind` delegates to a version-selected helper) and selects different service-helper implementations according to Android API/extension level. During provider setup it checks the configured integration-mode state, schedules a handler callback, asks a provider factory for the route provider, and rejects a provider whose package name differs from the hosting service. `onDestroy` removes the scheduled callback; when the plugin-started flag is set it shuts down the service-plugin collection, then releases the provider helper. This is concrete route-provider service infrastructure and package isolation, not proof of successful device discovery or remote playback.
- `CastOptionsProvider` builds Google Cast SDK options. `getAdditionalSessionProviders` returns null in the inspected method. Its shared options factory selects between a newer output-switcher builder and an older output-switcher builder based on two booleans read from the Cast integration-mode state object; both paths carry the application receiver/application ID and output-switcher feature flags into the options builder. This is configuration/feature-selection evidence, not proof of successful Cast connection or content delivery.
- `AndroidAutoService` extends the AndroidX Car App service base. Its observed `onCreate` acquires the application idle-manager lock and logs service startup; `onDestroy` releases that lock before delegating to the car-service superclass. The inspected class does not itself contain the car browsing templates, playback controller, navigation model, or the complete Android Auto session flow. Treat it as a registered service lifecycle component, not evidence that the full car experience is usable on the supplied build.
- `ConnectMessages.StateResponse` is a structured device-state model with running/connected flags, local name, local-playback choice, a device list, active/current-device flags, backend-sync state, and presentation information.
- Its nested `Device` model has a broad set of state fields: local/public/self/group/offline/active/disabled/being-activated flags; discovery method; display name/model/brand; capability data; local/alias/deduplication identifiers; connection-state identifier; authentication-with-current-user state; optional output-peripheral data; group data; incarnation information; and logical playback identifier.
- `OutputPeripheral` carries name, brand, model, category and connection type.
- The separate `ArtisanalCastGroupControlSnapshot` schema carries availability, connection state, generation, group devices, a mutation and the active group connection-state identifier. `ArtisanalCastGroupControlMemberVolumeRequest` carries a raw endpoint ID and a double volume level. These schemas describe multi-device group-control state and per-member volume requests; the message definitions alone do not establish an active UI or successful operation.
- `AndroidAutoService` is an app-specific service class extending an AndroidX Car App base class. Its observed `onCreate`/`onDestroy` paths initialize and release dependencies including an idle manager. This confirms a car-app service component, but the inspected slice does not establish the complete car template/navigation/playback experience.
- The UI-resource archive includes connect-dialog/device-label resources and device-category illustrations for phone, speaker, TV, computer, tablet, car, watch, console and multi-speaker/group devices. Resource presence is not proof that every device type is discoverable or supported on this build.

The exact remote transport, authentication flow, backend endpoints, eligibility rules, discovery implementation, and runtime behavior are not established by this static slice. The repository must not copy private Connect protocols, tokens, receiver authentication, or Spotify backend services. A future REA remote-output feature needs a supported provider/SDK and explicit user authorization; local Media3 playback remains independent.


### 5.11 Playback-quality and source-strategy model

A further static trace shows that playback quality is represented as a structured state model, not only as a single bitrate label:

- `BitrateLevel` declares `UNKNOWN`, `LOW`, `NORMAL`, `HIGH`, `VERY_HIGH`, `HIFI`, `HIFI_24`, and `PETREL`. These are enum identifiers; the enum itself does not define numeric bitrates, sample rates, codecs, or guarantee that every tier is available to this build/account/device.
- `BitrateStrategy` declares `UNKNOWN`, `BEST_MATCHING`, `BACKEND_ADVISED`, `OFFLINED_FILE`, `CACHED_FILE`, and `LOCAL_FILE`. This separates source-selection strategy labels from the requested/selected quality tier.
- The `PlaybackQuality` model contains the selected bitrate level, strategy, target bitrate level, whether target bitrate is available, HiFi status, highest available quality, file origin, current playing sample rate, playing bit depth, hardware sample rate, resampled flag, and a quality-restriction reason. Its default `EMPTY` model sets quality/strategy to UNKNOWN, HiFi to NONE, target bitrate unavailable, and numeric format values to zero.
- Companion enums define HiFi status as `NONE`, `OFF`, or `ON`; file origin as `UNKNOWN`, `INTERNAL`, `EXTERNAL`, `LOCAL`, or `GENERATED`; and quality restriction as `NONE` or `HARDWARE_SAMPLE_RATE`.
- The adapter `p/jj10` maps the playback-quality submessage from an Esperanto player-state response into `PlaybackQuality`, including playing sample rate, playing bit depth, the resampled flag, and a translated restriction reason. The consumer `p/b6i1` reads bit depth/resampling/restriction reason and emits an internal quality-presentation state. This is stronger evidence of an active quality-state path than the enum definitions alone, but it still does not establish an exact screen or exact displayed copy.

- The adapter `p/nki0.a(...)` consumes player-quality state and source/connection context, branches on backend-advised, cached, offlined, and local-file strategies, and constructs an internal quality presentation model with the selected/target levels and source classification. A second consumer `p/arg1` reads the current `PlaybackQuality.bitrateLevel()` and distinguishes LOW from other tiers when computing a boolean result. These call paths establish consumption of the model, but not the exact user-visible text or a specific bitrate in kbps.
- Serialization/configuration helpers reference HIFI, HIFI_24 and PETREL as distinct values. Their presence is not evidence that a particular stream was delivered at 24-bit depth or that those tiers are generally enabled.

No exact numeric bitrate mapping, transport negotiation result, or captured decoder output for a particular song was recovered in this pass. Do not infer actual quality from a requested tier or from a model enum. Spotify REA remains a local-file player; its diagnostics display the format reported by Media3's decoder and explicitly do not claim Spotify-style streaming-quality tiers.


### 5.12 Loudness metadata, analyzer responses, and output-volume control

The Smali contains three separate loudness/volume-related structures which should not be conflated:

- The content protocol model `com.spotify.contentagnostic.v2.AudioHosted` has separate `fileNorm` and `groupNorm` fields. Each is a `NormalizationParams` message with `loudnessDb` and `truePeakDb` float fields. Across the supplied 15 Smali archives, the `NormalizationParams` type itself is referenced only by this hosted-audio message model; no direct reference from the native playback driver or an active gain processor was found. This establishes per-file/group loudness metadata shape, not that the player consumes these floats or applies a particular gain algorithm.
- A separate `PlaybackSettingsEsperantoService` device-settings protocol is more concrete: `GetDeviceSettingsRequest` and `SetDeviceSettingsRequest` both carry a device ID; the GET response contains status plus a `DeviceSettings` message, while the SET request contains a repeated field-update collection plus logging parameters. `DeviceSettings` explicitly defines `normalize` (boolean, field 12) and `normalizeLevel` (integer, field 13), plus `equalizerEnabled` (boolean, field 14) and six float gain fields: low shelf (15), low peak (16), low-mid peak (17), high-mid peak (18), high peak (19), and high shelf (20). It also carries stream-quality and media-mode values.
- The read coroutine (`p/fr3`) invokes the provider with `GetDeviceSettingsRequest`. The inspected write method `p/wis0.a(Boolean, Integer)` builds `FieldUpdate` entries whose enum names resolve to `NORMALIZE` and `NORMALIZE_LEVEL` (fields 12 and 13), then packages those updates with the selected remote device ID into `SetDeviceSettingsRequest`; the coroutine adapter `p/vis0` submits that request through the PlaybackSettings service. This confirms a remote-device normalization toggle/level write path. Although the request schema can carry a repeated set of field updates, this specific method does not populate the six equalizer-gain fields.
- The remote equalizer adapter (`p/ur10.a`) guards against missing device-settings support, obtains the selected remote device ID, invokes `GetDeviceSettings`, checks the response status, then reads `equalizerEnabled` plus all six gain values. It converts those values into six typed slider models (`LowShelf`, `LowPeak`, `LowMidPeak`, `HighMidPeak`, `HighPeak`, `HighShelf`) using the `audio.equalizer.*_gain_v2` string keys. The corresponding `p/cqa` enum contains those six control names. This is direct evidence of a six-control remote equalizer settings UI path; it does not reveal gain units, allowable numeric ranges, filter Q/frequency, or the remote playback DSP implementation.
- The feature/configuration adapter `p/jh4` exposes two settings under `android-boombox-settings-normalizevolume`: `enable_controlling_remote_device_normalization` and `use_playback_settings_normalization`. Its lazy fallback can inherit both values from another settings instance; `p/je4` reads the two backing settings and constructs the adapter. A separate `should-override-normalization` feature flag also exists (`p/bjs0`). This supports feature-gated normalization settings, including remote-device settings, but the supplied traces do not establish when the selected normalize level is applied to decoded audio or how gain/true-peak limiting is calculated.
- `LoudnessResponseOuterClass.LoudnessResponse` is a separate analyzer response schema containing a repeated loudness-value list, playback ID, and position. It is an analyzer/protocol result, not itself a playback volume instruction.
- `AudioDriver.VolumeHandler` handles message code 1 by taking a float volume value, applying it to the current Android `AudioTrack` when an adapter exists, and updating the driver's own volume state while holding the driver lock. This is a real output-volume control path. It is distinct from both the hosted-audio loudness metadata and the device-settings normalize toggle/level path.

For REA, keep three concepts separate: user output volume, any future local-file loudness normalization derived from metadata the app can legitimately read, and per-device normalization preferences. A setting model or backend field is not an audio processor. Do not claim Spotify-style normalization until a clean-room gain stage, peak protection, setting semantics, and measured tests are implemented.

### 5.13 Crossfade and Automix transition subsystems

The crossfade evidence has three distinct layers: user settings/protocol state, the native audio-transition selector, and the separate Automix transition subsystem. These should not be treated as interchangeable.

**User crossfade preference and settings routes**
- `PlaybackSettingsEsperantoService.UserSettings` contains `crossfade` (boolean, field 10) and `crossfadeDurationMs` (integer, field 11). `UserSettingChange` carries presence/value pairs for both fields; the playback-settings field enum identifies GAPLESS as field 9, CROSSFADE as field 10, and CROSSFADE_DURATION_MS as field 11.
- The setting mutation adapter `p/tzp.N(seconds, ...)` checks two Remote Config properties. `android-boombox-settings:crossfade_enabled` gates the feature, while `android-boombox-settings:use_playback_settings_crossfade` selects the newer Playback Settings path. In that path, positive seconds write `CROSSFADE=true` and `CROSSFADE_DURATION_MS=seconds*1000` through `spotify.playback_settings.esperanto.proto.PlaybackSettings.SetSettings`; zero/disabled writes `CROSSFADE=false` without a duration update.
- When the newer route flag is false, the mutation is routed through the older Settings Esperanto mechanism. The legacy `SettingsState` schema keeps GAPLESS (field 11), AUTOMIX (12), NORMALIZE (13), CROSSFADE (15), and CROSSFADE_TIME_SECONDS (16) as separate settings. `p/e0c1` contains calls to `spotify.settings.esperanto.proto.Settings.SetCrossfade` and `SetCrossfadeTimeSeconds`, with Boolean and Int32 payloads respectively. This confirms two client-side setting routes, not which route/flag was active at runtime in this specimen.
- The mobile settings item identifier `mobile-settings-item-crossfade` and a specialized crossfade setting-state model are present. An inter-app `CrossfadeState` serializer carries `isEnabled` and `duration`, and a dispatcher registers `com.spotify.get_crossfade`; these are evidence of internal/inter-app state plumbing, not proof of a public, generally available API.

**Crossfade settings-route selection and duration units (additional trace)**
- The Remote Config adapter for `android-boombox-settings` reads two independent booleans: `crossfade_enabled` and `use_playback_settings_crossfade`. The parser supplies false as the local default for both; `p/mh4` can inherit the values from a lazily resolved settings instance. The server-delivered values for this specimen remain unknown.
- The setting mutation adapter `p/tzp` dispatches according to the second flag. When `use_playback_settings_crossfade` is true, its newer route writes a typed `CROSSFADE` field update whose boolean is true only for a positive requested duration. For a positive duration it also writes `CROSSFADE_DURATION_MS` after multiplying the input integer (seconds) by 1,000, then sends the updates through `PlaybackSettings.SetSettings`. A zero duration sends the disabled boolean without a duration update.
- When the newer-route flag is false, the adapter uses the older Settings Esperanto path. The legacy schema exposes distinct `SetCrossfade` and `SetCrossfadeTimeSeconds` operations, with separate Boolean and Int32 payloads. The legacy `SettingsState` model stores `crossfade` and `crossfadeTimeSeconds` separately from `gapless` and `automix`.
- This trace clarifies the configuration and unit conversion at the client settings boundary. It does not reveal the active Remote Config values, prove a successful settings-service response, or connect the preference mutation to a particular native transition decision during playback.

**Native transition selection and fade metadata**
- Static strings in `liborbit-jni-spotify.so` include transition-selection diagnostics: `getAudioTransition: none` for episode/placeholder, ad, missing now/next, or unmatched conditions; `gapless` for album/local cases and when crossfade setting is zero; and `crossfade` for the fade API or when the crossfade setting is less than the tested track length. These strings show a compiled selector distinguishes transition types and ineligible contexts. They do not disclose the exact predicate represented by “length” or the complete precedence of every condition.
- Additional native diagnostics include `Using normal crossfade fallback transition`, current/next fade metadata values, fade-in/fade-out duration and start markers, and a guard that skips a crossfade seek when the position was already set during prepare. The binary also contains `music_track_blocking_suppressed_by_crossfade`. Together, these are stronger evidence of native transition execution paths than the settings schemas alone, but the stripped ELF and string table do not reveal the exact PCM mixing algorithm, gain curves, timing calculations, or audible result.
- The same library contains the feature/product-state names `enable-crossfade-product-state`, `enable-gapless-product-state`, and config keys such as `audio.crossfade_v2`, `audio.crossfade.time_v2`, and `audio.gapless_v2`. Presence of these flags does not prove a remote flag was enabled or the native path was reachable in the modified APK session.

**Remote-device capability is separate from the user preference**
- `ConnectMessages.StateResponse.Device` has separate `supports_gapless` (field 48) and `supports_crossfade` (field 49) booleans. A device capability report is not the same as the account/user crossfade setting, and does not prove the remote device accepted or performed a crossfade.
- Remote-config properties also expose `crossfade_enabled` and `use_playback_settings_crossfade`. Their defaults in the local property holder are not evidence of the server-delivered Remote Config values at runtime.

**Automix is a separate, richer transition subsystem**
- The native library has a dedicated Automix implementation family (`AutomixSetupImpl`, `AutomixEsperantoSetup`, `AutomixBundleEsperantoSetup`, `AutomixPreview`) and native diagnostic strings calculating automatic transitions for current and next items.
- The Automix client wrapper `p/d18` calls the `spotify.automix.esperanto.proto.Automix` service through `CoroutineClientBase.callSingle` for `GetComputedTransitions`, `GetMaxTransitionLength`, `GetBeatmatchOptOutTransitionDuration`, `AdjustTransitionRecipeForItemSpeeds`, style lookups, and jogwheel/looping blocks; the wrapper parses the corresponding typed protobuf responses. This is direct evidence of client request/response plumbing, not proof that a service returned data in this APK session. It is distinct from the simple user crossfade preference.
- A separate playable-metadata adapter (`p/ljq`) looks up the `automix.auto_transition_recipe` key in an item's metadata map. When present, `p/tjm1` Base64-decodes it as `TransitionOuterClass.Transition` and maps it into an internal Automix transition model; invalid Base64/protobuf data is logged and treated as absent. This shows a concrete recipe-metadata decoding path, while leaving the recipe's source, delivery, and runtime use unverified.
- Supporting schemas carry track pairs/overlap identities, computed presets/transitions, cuepoint collections, fade-in/fade-out cuepoints, and mixing bundles. A transition recipe can contain volume, EQ, filter and FX automation/style data. The transition schema includes normalized/unnormalized transition-audio URI fields, transition/fade end times, transition-audio duration, true-peak and loudness metadata.
- Related feature names include `automix_enabled`, `audio.automix`, `automix_mode`, `enable-automix-shuffle-scorer`, `automix_mode_for_user_playlists`, and `enable_automix`. These indicate feature-gated product and protocol support, not that Automix was enabled, returned a recipe, or executed during inspection.

**Related playlist-level Lens and item-attribution models (not Smart Shuffle-specific proof)**
- The legacy `PlaylistRequest.LensState` message separates `requestedLenses` (field 1, repeated `PlaylistRequest.Lens`) from `appliedLenses` (field 2, repeated `LensModelProto.LensState`). In this legacy request model, a `PlaylistRequest.Lens` carries a `name` string (field 1).
- In the newer Playlist4 schema, `AppliedLenses` contains repeated `LensState` values. Each `LensState` carries `identifier` (string, field 1), `revision` (field 2), and `status` (message field 3); the `LensStatus` message itself carries an integer `httpCode` (field 1). A separate Esperanto `LensDefinition` carries `identifier`, `active`, and `removeByPrefix` fields.
- Playlist4 `ItemAttributes` has a typed `sourceLens` field (field 13) pointing to `LensModelProto.Lens`, plus per-item `availableSignals` (field 14). `ListItems` separately contains `availableSignals` (field 5) and `lensRemovedItems` (field 7), in addition to normal `items` and `metaItems`.
- These schemas show that playlist APIs can preserve requested/applied Lens state, attribute an item to a Lens, advertise available signals, and return a separate set of Lens-removed items. They do not define the user-facing meaning or ranking behavior of each Lens, and they do not establish that every Lens state originates from Smart Shuffle. The Smart Shuffle-specific `RequestLenses` and `EmitSignals` client plumbing described above remains separate evidence.

**Interpretation and limits**
- The compiled library contains a real crossfade/gapless decision path and references to native fade metadata, while Automix has a separate rich recipe/protocol model. This is stronger than merely finding a UI setting, but does not prove any specific crossfade/Automix feature was active in the modified APK at runtime.
- The exact transition-length predicate, curve shape, source of per-track fade metadata, beat-match math, audio-clock synchronization, output mixing path, fallback trigger, and remote-device enforcement remain unresolved. No live service endpoint was called and no native code was executed for this analysis.
- Spotify REA's current crossfade work is a clean-room prototype/design path. It must not be described as audible or production-complete until the service coordinator, queue/session handoff, transition scheduling and physical-device playback validation are complete. Do not copy Spotify's native code, protocol endpoints, transition audio, tokens, or assets.

### 5.14 Smart Shuffle state, signals, and Lens integration

Smart Shuffle is a distinct playback mode, not just another label for ordinary shuffle. The evidence spans UI/mode telemetry, user settings, Remote Config, typed playback-history signals, and playlist Lens APIs. It does not disclose the recommendation/ranking algorithm.

**Mode, settings, and UI surface**
- The shuffle-mode telemetry builder (`p/r9f1`) emits `select_shuffle_mode` with `previous_mode` and `selected_mode`. It explicitly distinguishes `linear`, `shuffle`, and `smart_shuffle`; a Smart Shuffle button selection is represented as `selected_mode=smart_shuffle`, not ordinary `shuffle`.
- `PlaybackSettingsEsperantoService.UserSettings` contains a separate `disableSmartShuffle` boolean (field 6). This is distinct from the crossfade, normalization, and quality fields in the same settings family.
- A playlist-state adapter (`p/spz0`) reads the `smart-shuffle` key from a state map and maps `AVAILABLE`, `FORCED`, and `UNAVAILABLE` into a typed three-state enum. The `FORCED` branch consults an additional playlist-state predicate before resolving to `FORCED` or `AVAILABLE`; missing/unrecognized values fall back to `UNAVAILABLE`. This is a client availability/state model, not a recommendation algorithm.
- The app contains an Encore `SmartShuffleButtonView`, a Smart Shuffle play-mode picker, and explicit upsell/learn-more/recommendation routes: `spotify:internal:contextual-shuffle:upsell:smart-shuffle`, `spotify:internal:smart-shuffle:learn-more`, `spotify:smart-shuffle:playmodepicker`, `spotify:smart-shuffle:playmodepicker:learnmore`, `spotify:smart-shuffle-recommendations:card`, and `spotify:smart-shuffle-recommendations:page`. Route registration and UI classes establish client support surfaces, not proof every route was reachable/enabled in the inspected session.
- The play-mode picker launcher checks FragmentManager state before showing the picker and logs a guarded failure when the manager is destroyed or its state has already been saved. This is a lifecycle-aware presentation guard, not proof the picker was successfully opened in the analyzed session.

**Remote Config and availability controls**
- The `android-system-smart-shuffle` property adapter (`p/yb5`) reads flags for Jam support and Jam/Connect state restoration; delayed tap signaling; Smart-vs-linear state detection; education snackbar; liked-songs and playlist defaults; user-created playlist support; phased Spotify Sets support; third-party playlist support; recommendation counts; Lens timeout values (including a Connect-specific timeout); reset-signal behavior; centralized shuffle state; and whether to use the Player Signals API for reset and Smart Shuffle.
- These properties show that behavior is feature-gated and adjusted for playlist type, Jam, Connect and state synchronization. The APK's local property holder does not reveal the server-delivered Remote Config values in this run, so no specific flag can be called active based on static defaults.

**Signal payload and playback-history model**
- `com.spotify.smartshuffle.signalsimpl.proto.SignalPayloadProto.SignalPayload` contains `playHistory` (field 1), `signalReference` (field 2), and `curationDisabled` (field 3). `PlayHistory` contains a `current` item (field 1) and repeated `history` items (field 2).
- Both `CurrentItem` and `HistoryItem` carry a track URI (field 1), item ID (field 2), start timestamp (field 3), time played in milliseconds (field 4), and track length in milliseconds (field 5). This is a structured playback-context payload, not a list of recommendation scores or a ranking formula.
- The Smart Shuffle signal adapter (`p/xaf1`) receives a typed `SignalPayload`; its coroutine path serializes the protobuf with `toByteString()` and passes the bytes plus list/item context through the playlist provider. The provider builds a `PlaylistMultiItemSignalRequest` with item ID (field 1), list URI (field 2), and repeated signals (field 3), then invokes `PlaylistService.EmitItemSignals` through the playlist Esperanto client. This confirms an implemented client-side signal-send path; it does not show the actual signal values sent during this specimen's use.
- A response handler logs successful Smart Shuffle signal submission and maps a failed response to `SendSignalFailedException`. These are success/error branches in the client code, not evidence that a live server accepted a signal during this analysis.

**Playlist Lens and batch-signal protocol**
- A separate `PlaylistMultiSignalRequest` carries a list URI (field 1), repeated signals (field 2), and repeated Lens entries (field 3). Its playlist client operation is `PlaylistService.EmitSignals`; the typed response includes overall status and repeated signal results.
- `PlaylistLensRequest` carries a URI (field 1) and repeated Lens entries (field 2), and the client exposes `PlaylistService.RequestLenses`. The inspected `PlaylistLensResponse` contains a response status. The request model alone does not prove a successful Lens fetch or establish the semantics of every Lens type.
- `com.spotify.scrollsita.v1.SmartShuffle` is a typed Scrollsita section/entity containing `entityUri` (field 1); its builder adds it as a distinct section kind alongside other content-section types. This is a content/navigation representation and should not be confused with the full Smart Shuffle recommendation engine.
- The client contains an explicit `Lens signal not allowed for context` branch, and a separate playback-result callback logs `Success starting lens Smart Shuffle playback`. Those strings identify validation and success-handling paths; they do not prove the inspected APK session actually started Lens playback.

**Interpretation and limits**
- The evidence confirms that the client distinguishes three shuffle modes, carries playback history into Smart Shuffle signal payloads, submits per-item signals through the playlist service, and has batch-signal/Lens request plumbing. This is materially more than a Smart Shuffle button or feature-name string.
- No recommendation ranking formula, scoring weights, candidate-generation logic, model, or playlist selection algorithm was recovered from the supplied Smali. No live service responses, recommendation values, or actual signal contents were observed; Remote Config activation and successful Lens use remain unverified.
- Spotify REA should not attempt to clone proprietary recommendation logic or call Spotify's private services. A clean-room Smart Shuffle can be designed independently from a local library using transparent signals (recent play history, skips, repeats, liked state, and user exclusions), with deterministic tests and user controls; that would be a separate implementation, not parity proven by these static findings.

## 6. Security and provenance cautions

- The APK is a modified third-party package, not a clean official Spotify build.
- The outer APK ZIP central directory contains 4,643 entries with 4,643 unique filenames, but the local compressed-data interval declared for `assets/lspatch/origin.apk` is structurally overlapping. Its data range is byte offset 9,613,312 through 127,698,181 (118,084,869 bytes) and overlaps 4,622 of the other 4,642 entry payload ranges. Python's standard ZIP reader rejects opening this entry with `BadZipFile: Overlapped entries: 'assets/lspatch/origin.apk' (possible zip bomb)`. The file was not extracted or executed.
- This finding is about the outer APK ZIP entry layout. The nested `origin.apk` contents were not inspected; no claim is made about its own internal ZIP structure. Treat the embedded asset as untrusted and leave it unopened.
- The APK contains third-party injection/updater code. Treat it as untrusted.
- Do not install or execute unknown payloads merely to validate a static hypothesis.
- Do not commit APKs, DEX/Smali dumps, decompiled Spotify source, embedded module binaries, credentials, tokens, signing material, private URLs, or proprietary assets to this repository.

## 7. Clean-room implementation mapping for Spotify REA

Spotify REA remains an independent local Android music player. The current project already has a service-owned Media3 player, queue and session restoration, a local library, playlists, search, artist/album catalog pages, Now Playing, sleep timer, playback speed, skip-silence, equalizer, playback diagnostics, and optional next-item preloading. It now also has a clean-room Android audio-effect session lifecycle policy wired to Media3's audio-session-ID and active-playback callbacks; the service publishes standard open/close control-session broadcasts, while its own PCM equalizer remains a separate in-process path.

The APK resource and class inventory can guide further **behavioral research** and UI completeness checks. It does not supply reusable Spotify implementation code. Any new capability must be designed independently with Android/Media3 APIs and legal, authorized media sources.

Candidate areas for later evaluation:
1. Compare the app's current Home, Search, Library, playlist, artist, album, queue, and Now Playing flows against the screen families observed in the resource inventory.
2. Trace playback and audio-processing behavior only where the observed behavior can be reproduced independently with supported APIs.
3. Add streaming only behind a documented provider contract and authorized content source.
4. Keep diagnostics, recovery, and media-session behavior testable and distinct from UI presentation.
5. Validate UI and background playback on physical Android devices before calling them complete.

No feature should be marked complete from a resource name, DEX string, or decompiler output alone.

**Additional Spotify REA audio-path source audit (clean-room implementation, not APK behavior)**

- `Media3PlaybackEngine` constructs one ExoPlayer with `EqualizerRenderersFactory`, which supplies a `DefaultAudioSink` containing `TenBandEqualizerProcessor`. The same ExoPlayer is exposed as `sessionPlayer`; this confirms the current REA service is a single-player output architecture, not a dual-player crossfade runtime.
- The equalizer processor advertises support only for PCM 16-bit and PCM float input with valid channel count and sample rate. Other encodings return `AudioProcessor.AudioFormat.NOT_SET` so they are not processed by this EQ stage. The processor runs ten per-channel peaking biquad sections, smooths gain/preamp targets over approximately 25 ms in blocks up to 128 frames, and applies a soft limiter above its knee. When flat and settled, it copies input bytes unchanged. This is REA implementation evidence, not a reconstruction of Spotify's proprietary DSP.
- `Media3PlaybackEngine` registers `AnalyticsListener.onAudioUnderrun` and records callback count plus the latest buffer size, buffer duration, and elapsed-since-feed values. `AudioUnderrunTracker` explicitly defines the count as callback events, not audible-glitch duration or a normalized underrun rate; buffer duration may be absent for non-PCM output.
- `PlaybackService.onDestroy()` persists the playback snapshot, removes the periodic snapshot callback and player listeners, closes the audio-effect session policy, shuts down metadata work, releases `MediaSession`, then closes the playback engine/ExoPlayer. This is a concrete service teardown order in the current source. It does not prove behavior across abrupt process death or every Android lifecycle edge case.
- Android CI run #372 passed on commit `b94ba0ddd927035b551d72c27e5bbd7d729ca81e`: unit tests and debug APK build succeeded; the persistent-preview publication job was skipped. The later TXT-companion commit has its own CI run pending. Physical-device audio quality, codec/route combinations, and external-effect compatibility remain unverified.

## 8. Remaining investigation

- Continue tracing selected playback/audio classes in the supplied DEX/Smali archives and record exact evidence without exporting proprietary implementation code. The complete 15-archive Smali set was re-accessed from the user's Library in this session, all ZIP integrity checks passed, and the archive census again totals 114,004 Smali class files; targeted instruction-level follow-up can continue from this verified set.
- The earlier CI runs #347, #348, #363, #366, #367, #368, #369 and #371 are superseded by #372. The current PR #17 remains open/draft and unmerged; CI validates the repository build/test path, not physical-device behavior or audio quality.
- Remaining static-analysis gaps are now narrower: exact JNI registration for the final unmatched wrappers, complete native transition/recovery control flow, effective Remote Config/player-setting values, and runtime source selection. The native binary contains intended class-registration and recovery paths, but no device trace confirms which branches execute.
- Identify which screen families are materially missing from Spotify REA before proposing UI changes.
- Keep static observations separate from runtime validation.
- A source audit of the current REA branch confirms `PlaybackService.onCreate()` constructs one `Media3PlaybackEngine` and builds `MediaSession` around its `sessionPlayer`; `onDestroy()` releases the MediaSession before closing the engine. The service file contains no crossfade coordinator references. The dual-player pair, queue synchronizer, state machine, and command/focus bridge remain isolated primitives; no audible crossfade is wired into the service. This confirms the existing design note's integration boundary against the current source, but is not a device test.
- The static analysis is now substantially complete across manifest, UI resources, Smali, native libraries, playback/error handling, queue/Smart Shuffle, sleep timer and crossfade/Automix. The final consolidated TXT is still deferred until a final evidence/limitations review; no runtime claims will be added without device or live-service evidence.


**Additional Spotify REA playback recovery and crossfade source audit (2026-12-23)**

**Playback error-state behavior**
- Media3PlaybackEngine.playerListener.onPlayerError converts the Media3 error message/code to PlaybackState.Failed, stores it in terminalFailure, and publishes the failure.
- publishPlayerState() checks terminalFailure first and republishes it rather than deriving a new state from later player callbacks. The latch is cleared by setMedia() and stop(); close() removes listeners and releases ExoPlayer.
- The inspected PlaybackService listener setup has no application-level retry/reload coordinator. The engine does not classify transient/permanent errors, schedule retries, reload the source, or automatically advance the queue after failure.
- This does not establish that Media3 itself performs no load retries. The configured/effective LoadErrorHandlingPolicy and library defaults remain a separate unresolved layer. Do not conflate endpoint failover, load retry, player recovery, and application recovery.

**Crossfade groundwork and integration boundary**
- CrossfadeQueueSynchronizer.capture() reads the active ExoPlayer's real timeline and shuffle/repeat traversal, verifies one timeline window per queue item, nonblank unique media IDs, timeline/queue identity and URI agreement, and checks its reconstructed traversal against the player's actual nextMediaItemIndex. It returns no snapshot for Repeat One, no next item, ambiguous/mismatched timeline state, or invalid traversal. This is a fail-closed queue mirror, not proof that a service currently uses it.
- applyToStandby() installs the same underlying queue and exact shuffle permutation on the standby player, positions it at the next traversal item, mirrors repeat/shuffle, playback parameters, track-selection parameters, playlist metadata, audio attributes and skip-silence, and leaves it paused/muted. Preparation and readiness remain the future coordinator's responsibility.
- CrossfadeSessionPlayer delegates MediaSession state/commands to one active Player and can promote a different delegate on the shared application looper. Its interceptor hooks allow a future service coordinator to cancel/invalidate standby state before play/pause/seek/queue/traversal/volume operations. Without the interceptor, it forwards normally.
- CrossfadeExoPlayerPair owns two ExoPlayers built with the REA equalizer sink and handleAudioFocus=false; it applies shared master volume multiplied by outgoing/incoming gains, and exposes explicit start/cancel/promote/recycle operations. Pair close releases the logical active delegate and the inactive player.
- CrossfadePairCommandController owns one Android audio-focus request for the pair and routes focus grant/loss to both players. Its own documentation explicitly leaves queue preparation, standby mirroring, transition scheduling and promotion to a separate coordinator.
- CrossfadeTransitionMachine is a pure state machine. It handles readiness, asynchronous incoming seek alignment, progress, pause/resume, cancellation and promotion commands. It rejects stale queue revisions/current media IDs, cancels a backward seek during fade, uses a 100 ms seek-alignment tolerance, and permits up to three alignment attempts before cancellation. It does not schedule itself or execute commands.
- PlaybackService.onCreate() still creates Media3PlaybackEngine and attaches its single sessionPlayer to MediaSession; the inspected service contains no pair/coordinator construction or crossfade-setting wiring. Therefore the current app has tested crossfade primitives but no integrated or audible crossfade. Device audio validation has not occurred.
- These are Spotify REA source observations, not behavior recovered from the modified Spotify APK.


**Additional Spotify REA queue restoration and sleep-timer audit (2026-12-23)**

- PlaybackService persists the local queue URI list, current index, current position, shuffle/repeat settings, play intent and current Smart Shuffle traversal. Snapshot writes are triggered by player events and a five-second periodic callback. An empty newly created service preserves an existing snapshot until it has observed a non-empty queue; after a real queue has existed, an empty queue is treated as an intentional clear.
- The explicit Activity restoration path and MediaSession.onPlaybackResumption both rebuild MediaItems from saved URI strings and the current local-library metadata index, retaining a fallback title when metadata is unavailable. Unavailable/malformed URI entries are filtered. PlaybackQueueRestorePolicy remaps the saved current item and shuffle permutation into the filtered queue; if the saved current item is missing, it starts at index zero and resets position to zero/fresh shuffle cycle. Invalid or duplicate saved mappings are rejected; invalid saved shuffle permutations are discarded.
- MediaSession resumption delays re-enabling Smart Shuffle until the restored media items exist, then applies the remapped saved order. The Activity restoration path sets the restored items, reapplies shuffle/repeat, prepares, and resumes only when the snapshot's saved play-intent flag is true.
- End-of-track sleep timer stores the target media ID and arms only when that item is restored in the current session. It finishes on Repeat One transition or when the logical item changes after arming; a 250 ms polling loop also pauses within a 250 ms end window while actively playing. If the target item was not restored after service recreation, it cancels rather than pausing an unrelated new item. Timer completion pauses without clearing the queue.
- These are current Spotify REA source observations. They do not validate process-death timing on hardware, nor describe the modified Spotify APK's timer implementation.


**Additional Spotify APK PlayerError taxonomy and notification mapping**

- The serialized PlayerError model carries an ErrorType plus track/context/view identifiers and reason text. The ErrorType enum includes playback/start/stuck/timeout/reporting errors, offline and unplayable-track states, auto-stopped one/all tracks, playback/client-version sunset, license changes, queue-revision mismatch, multiple command restrictions (play/pause/resume/skip/seek/repeat/shuffle/queue/sleep timer), and video-specific restriction/error types. This is a client model taxonomy; the enum does not itself prove which values occurred at runtime.
- A client mapping function in p/mby converts PlayerError into a smaller UI/error category. It has explicit handling for TRACK_UNAVAILABLE_OFFLINE, ONE_TRACK_UNPLAYABLE and AUDIOBOOK_NOT_PLAYABLE, and inspects reason tokens for not_available_offline, licensor_restricted/track, explicit_content_filtered and banned_by_user. It also groups ONE_TRACK_UNPLAYABLE_AUTO_STOPPED and ALL_TRACKS_UNPLAYABLE_AUTO_STOPPED. Other errors fall through to a generic category. The category object supplies resource IDs and numeric telemetry identifiers; resource text was not resolved in this pass, so no user-facing wording is inferred.
- The composition path registers a daemon named PlaybackErrorNotifierDaemon. Its factory creates an RxJava-backed observer pipeline that maps an event type, applies distinctUntilChanged, switchMaps into a dependency-provided observable, observes on the Android scheduler, and subscribes with a consumer plus an error logger. The listener's terminal error message is 'Failed to listen for playback errors.' This establishes a separate error-notification observer path, but the exact event semantics and user-facing effect are not fully resolved.
- The same plugin-registration table contains descriptors named ReinventFreePlayerErrorListener and PlayerSunsetErrorObserver with injected dependencies and boolean flags. The registration labels alone do not establish their detailed behavior or whether they are enabled in the analyzed runtime.
- None of these static paths proves automatic player reload, queue retry, endpoint retry, or successful recovery. Keep error presentation/notification distinct from recovery behavior; the exact runtime retry path remains unresolved.


**PlayerError observable and command-result correlation trace**

- The focused stream adapter p/ao6.f() constructs a BehaviorSubject initialized with a synthetic PlayerError whose ErrorType is SUCCESS, subscribes to htv1.o(a1z0), forwards each emitted PlayerError into the subject, and exposes the subject through an Observable.create wrapper with disposal cleanup.
- htv1.o() selects the error source based on the supplied player-adapter implementation. For the r920 variant, it constructs a typed EsGetErrorRequest, invokes the injected player service to obtain an Observable, applies an onErrorResumeNext fallback, and maps the result through qi10 into PlayerError. For another adapter variant, it reads an existing Observable from a state holder; the generic interface path maps its a() stream. This is static client-side plumbing; no live request or response was observed.
- The associated ao6.b() helper combines a command-result Single converted to Observable with the latest PlayerError stream using withLatestFrom, takes the first combined result, and maps it through a feature-specific result handler. Its c()/d() call paths construct PlayCommand requests for a free-tier-artist context. This establishes that this particular feature correlates a play-command response with the most recent player error, rather than relying only on the command result.
- This flow is feature-specific and does not establish a general-purpose player recovery policy. No retry schedule, source reload, or automatic queue recovery was identified in these methods.


**PlayerError reason-to-category classifier**

- The p/yhy0 constructor accepts a PlayerError and a boolean context flag, then assigns an internal numeric category based on ErrorType and, for selected types, the exact reasons string.
- For ONE_TRACK_UNPLAYABLE_AUTO_STOPPED it distinguishes user_capping_reached, not_available, user_streaming_disallowed, age_restriction_filtered, explicit_content_filtered and local_file_not_found. It also maps TOGGLE_SHUFFLE_RESTRICTED differently based on the supplied boolean flag; recognizes SKIP_TO_NEXT_RESTRICTED with mft_disallow; and handles ALL_TRACKS_UNPLAYABLE_AUTO_STOPPED with offline, age/explicit-content, and banned-by-user reason checks.
- Additional mappings cover video playback/georestriction/unsupported-version/manifest-deleted/country/unavailable/catalogue-restricted categories, PLAY_RESTRICTED with gaia.content_not_supported, TIMEOUT, and PLAYBACK_ERROR with the playback_error_ad_detection_failed reason. Unmatched cases fall back to a generic internal category.
- The classifier stores either context URI or track URI alongside the numeric category. These numbers are internal identifiers; the resource text/UI wording was not resolved in this pass. The constructor classifies an error for downstream handling and does not itself retry or recover playback.


**PlayerError protocol-to-model field mapping**

- The p/qi10 converter maps the typed EsContextPlayerError error value into the app's ErrorType enum, builds a PlayerError, and conditionally copies track_uri, context_uri, view_uri and interaction_id from the event's data map.
- It reads the reasons field first. If absent, it falls back to the playback_error entry and writes that value into PlayerError.reasons. Missing optional fields remain unset; this is not evidence that every event supplies all identifiers or a reason.
- This closes the static schema bridge between the typed error event and the client-side PlayerError object used by the stream/classifier paths above. No live payload values were observed.


**Additional Spotify APK sleep-timer command/state bridge audit**

- The SetSleepTimer command adapter constructs a typed SetSleepTimerRequest and serializes three TimerType variants: Duration (durationSeconds converted to protobuf Duration), EndOfTrack, and Clear. It carries optional command options and logging parameters, then sends the request through the ContextPlayer client and maps the returned Single.
- The player-state model exposes SleepTimer variants None, Timestamp and EndOfTrack; the Esperanto context-player state contains a sleepTimer field. This is a state model, not proof of a local countdown implementation.
- Restrictions contain separate reason sets for disallowing duration, end-of-track and clear operations. The ErrorType enum includes SET_SLEEP_TIMER_RESTRICTED.
- Together these findings confirm that the app issues timer commands to the player service and consumes timer state/restrictions. The inspected client adapter does not implement expiry or audible fade/stop locally; those semantics remain on the player-service side and were not recovered from this static pass. The SleepTimerControllerDaemon's generic 30-second feature-timing event path remains a separate mechanism, not evidence of timer enforcement.


**Native audio engine binary cross-check — liborbit-jni-spotify.so**

- The decoded package contains 12 standard libraries under lib/arm64-v8a plus the separately inventoried LSPatch asset loader. The largest base-app audio-relevant library is liborbit-jni-spotify.so (26,647,184 bytes; ELF64 AArch64 shared object; SHA-256 5c6480e0f4ab7afc847346ab72c2a55c0e5c3dc4c0769c06b841436d5700b6e0).
- Its dynamic dependencies include libandroid.so, liblog.so, libOpenSLES.so, libmediandk.so, libm.so, libdl.so and libc.so. Its undefined dynamic symbols include AMediaCodec create/configure/start/flush/dequeue/get-buffer/queue/release functions, AMediaFormat accessors, and ANativeWindow acquire/fromSurface/release. This confirms native MediaCodec and native-window API use within the library; it does not by itself identify the specific app feature or prove that a given decoder path was selected at runtime.
- The string table includes class descriptors for com/spotify/playbacknative/AudioDriver, com/spotify/playbacknative/MediaCodecFileDecompressor, com/spotify/playbacknative/OboeRenderer, com/spotify/boombox/audiosinkimpl/NativeAudioSinkChainFactoryImpl and NativeAudioSinkChainHandleImpl. It also includes explicit failure diagnostics for finding/constructing AudioDriver and MediaCodecFileDecompressor, registering their native methods, and creating OboeRenderer/MediaCodecFileDecompressor instances. This is stronger evidence than the Smali declaration census alone: the native library contains an intended reflective/JNI bridge to these Java-side classes. It still does not prove successful registration or construction on a real device.
- The native output stack's diagnostics identify AudioRendererImpl, AudioTrackPlayer, OboeRenderer, AAudio and OpenSL ES. The library has a DT_NEEDED dependency on libOpenSLES.so, while libaaudio.so appears as a runtime-loaded library string with AAudioLoader failure messages; therefore AAudio appears to be dynamically resolved rather than a declared ELF dependency. Native strings describe Oboe/AAudio stream setup (sample rate, channel count, buffer size/capacity, performance mode, sharing mode, session ID, device ID, privacy/spatialization flags), OpenSL ES fallback behavior and unsupported-setting warnings. These strings describe available code/configuration paths, not the renderer selected on the specimen device.
- Renderer-related configuration keys include oboe_audio_api, oboe_performance_mode, oboe_callback_buffer_size_ms, oboe_underrun_check_mode, ignore_underruns_after_track_end_for_ms, enable_oboe_stream_stats, oboe_presentation_tracking, oboe_legacy_close_delay_ms, oboe_float_pcm_non_samsung, oboe_float_pcm_samsung_below_android_12 and use_av_asset_decompressor. No effective Remote Config values were recovered; key presence does not prove a setting was enabled.
- The binary contains audio pipeline diagnostics such as audio_output_underrun, audio_output_recovered, playback_audio_driver_dropped_buffers, playback_error_audio_decode, playback_error_audio_data_unsupported, playback_error_audio_data_corrupt, playback_error_audio_decompressor and playback_error_audio_data_mp4_sample_count. Track/renderer log strings include 'audio underrun: increasing prebuffer and requesting playback restart', 'AudioTrackPlayer: restarting current track due to error', 'AudioTrackPlayer: play next track due to error', 'AudioTrackPlayer: pausing playback due to timeout' and 'AudioTrackPlayer: pausing playback due to audio format negotiation failure'. These strings show that the native binary includes diagnostic paths for underrun mitigation and track restart/advance/timeout handling; without full native control-flow reconstruction or runtime traces, they do not establish exact predicates, whether those branches execute, or successful recovery.
- The library exports JNI_OnLoad and JNI_OnUnload plus one explicit Java_ entry for the scannables waveform-tag decoder. AudioDriver and MediaCodecFileDecompressor registration diagnostics indicate other JNI bindings are registered dynamically rather than exposed as ordinary Java_ exports. The 861 Smali native declarations across the app must not be attributed wholesale to this one library; a complete class-to-library registration map remains unresolved.
- This binary cross-check updates the earlier reachability note: AudioDriver and MediaCodecFileDecompressor still have no ordinary Smali constructor callsite in the scanned archives, but native-side class lookup/construction/registration attempts are explicitly present. Their intended native bridge is therefore supported; successful runtime reachability remains unverified.


**Crossfade and Automix settings-to-engine integration trace (2026-12-23)**

**Settings and feature gates**
- The settings command mapper exposes separate SetCrossfade(BoolValue), SetCrossfadeTimeSeconds(Int32Value), SetGapless(BoolValue) and SetAutomix(BoolValue) actions. The crossfade and duration calls are routed through the Settings Esperanto service and parse an Empty response. These are distinct settings controls; crossfade, gapless and Automix must not be treated as one toggle.
- A player-settings observer reads two property streams, audio.crossfade_v2 and audio.crossfade.time_v2, maps them and combines the latest values with distinct-until-changed behavior.
- The Android Boombox Remote Config parser reads android-boombox-settings:crossfade_enabled and android-boombox-settings:use_playback_settings_crossfade. Both parser fallback values are true, but the effective Remote Config values for the specimen were not available. Defaults do not prove the feature was enabled in the analyzed session.

**Automix transition computation and recipe adjustment**
- The client builds GetComputedTransitions requests from TrackPair records containing trackAUri, trackBUri, itemSpeedA and itemSpeedB. It sends the list through the Automix Esperanto service.
- The response model contains beatmatchOverrideAllowed and rankedTransitions. Each ComputedTransition carries a computedScore, an Overlap object and rankedPresets. Overlap fields include bpmA/bpmB, startA/startB positions, duration in milliseconds and bars, isBeatmatched, speedA/speedB, itemSpeedA/itemSpeedB, track URIs, row IDs, playable URIs and playable-beats hashes. No live values were observed.
- The client also queries GetMaxTransitionLength and GetBeatmatchOptOutTransitionDuration. It reads the returned ranked candidates, identifies beatmatched overlaps, and applies a duration-based selection/filtering step before building its transition result. The server-side score calculation and complete candidate-ranking policy are not recovered; no scoring algorithm is inferred from field names alone.
- AdjustTransitionRecipeForItemSpeeds accepts a transitionRecipe string plus newItemSpeedA and newItemSpeedB, and returns an adjusted transitionRecipe string. This establishes a recipe-adjustment step when playback item speeds change, not the math used to adjust it.
- GetVolumeStylesForVolumeStyleId accepts volume-style IDs (and an optional selected ID) and returns volume styles plus value-semantics metadata. The native data model includes VolumeAutomation, VolumeStyleCurves and transition volume/EQ/filter/FX curve overrides. The native binary also contains a GetMixingBundle protocol string/schema, but no ordinary Smali callsite for that method was found in this pass; native use or dead/unused schema remains unresolved.

**Native transition execution evidence**
- The liborbit native binary contains AudioTrackPlayer/transition diagnostics including “Transition to prepared track”, “getAudioTransition: crossfade (fade API)”, “getAudioTransition: gapless (crossfade setting 0)”, “getAudioTransition: gapless (fade API)” and “getAudioTransition: crossfade (crossfade setting < length)”. These are concrete native branch labels showing that the binary contains both crossfade and gapless transition paths. They do not reveal which branch ran in the specimen.
- Native strings and schemas include fade-in/fade-out duration, start/end volume, per-part gain curves, EQ low/mid/high curves, filter curves, FX curves, bed volume and transition URIs. This is richer than a simple UI preference or a two-volume-ramp model; the data model can express multi-part transition recipes and automation.
- Auto-transition configuration names include heuristic/pro/everywhere enable flags, backend transition selection, min/max transition length, speed-difference limits, downbeat confidence, beatmatchability, vocal activity, key and genre score weights, cuepoint scoring/selection and beat-hash validation. These are configuration keys only; effective values and scoring behavior remain unknown.
- Overall, the APK contains a real service-assisted Automix candidate/recipe pipeline and native audio transition executor. This updates the earlier “static strings only” uncertainty: transition components and call paths are statically connected. It still does not prove the modded specimen received transition metadata, had the flags enabled, or played a crossfade during a real session. The exact native DSP curve execution, audio-clock synchronization and device output behavior require runtime instrumentation.


**JNI declaration-to-native-binary cross-match (2026-12-23)**

- Compared every Smali native-method declaration against the direct Java_ dynamic exports of the extracted native libraries using JNI class/method name mangling. 594 declarations match direct exports across the package's native libraries.
- libcomScore.so exports 289 Java_ symbols; 285 match declarations from 19 classes (285/288). The three unmatched declarations are in comScore util/unittest helpers, consistent with test-only wrappers not exported in this binary.
- librive-android.so exports 301 Java_ symbols; all 300 declarations from 50 Rive classes match (one extra exported symbol remains outside the scanned declarations).
- libimage_processing_util_jni.so matches five declarations from one class; libsurface_util_jni.so matches one declaration; librootChecker.so matches two declarations from one class (it has one additional Java_ export not declared in the scanned Smali set).
- liborbit-jni-spotify.so exposes one direct Java_ export for SPTTagReader.decodeWaveformTag. Separately, exact class descriptor strings for 64 classes containing 238 native declarations occur in its string table, alongside JNI_OnLoad/JNI_OnUnload and native-registration failure diagnostics. Treat those 238 as strong class-to-library associations consistent with dynamic registration, not as 238 individually proven RegisterNatives entries.
- The remaining 29 declarations not matched by either a direct Java_ symbol or an exact liborbit class descriptor are: three comScore unit-test helpers; eight AndroidX graphics/path methods and two Crashlytics methods in libraries that expose JNI_OnLoad-style registration; and 16 Spotify declarations across NativePublisherRegistration, NativeRuntimeScope, MediaStoreReader, NativeLoginControllerFactory and NativeEventSender. MediaStoreReader also has a native registration failure diagnostic in liborbit. The exact class-to-library map for these remaining wrappers is unresolved.
- This is a much stronger result than the initial 861-declaration census, but it is still not a complete native registration table. A direct export match proves the binary exports the named JNI symbol; a string-table class match only supports intended class association; neither alone proves that a method was called in the analyzed session.


**Recovery-path qualification from native audio binary**

The earlier PlayerError observer and classifier trace covers client error reporting/presentation, not the entire player recovery system. The liborbit binary contains AudioTrackPlayer diagnostics for restarting the current track after an error, advancing to the next track after an error, pausing after timeout or audio-format negotiation failure, and increasing prebuffer/requesting playback restart after an underrun. It also contains audio_output_underrun and audio_output_recovered telemetry keys plus decode, unsupported/corrupt data, decompressor, MP4 sample-count and DRM-denied error keys. These strings indicate native recovery-oriented paths and error reporting in addition to the Java/Smali observer.

Exact native branch predicates, retry limits, delay/backoff, source reload semantics, whether next-track advancement is conditional on failure type, and whether any branch executed in the specimen are not established by string inspection. The APK conclusion is therefore “native recovery mechanisms are indicated but not reconstructed,” not “no recovery exists.”


**Native branch-level crossfade selector audit (2026-12-23)**

The liborbit native disassembly confirms that the getAudioTransition diagnostic strings are referenced by a single branch selector, rather than being unrelated strings. The selector checks per-item flags on both current/next objects, then evaluates crossfade-setting and track-length-related values. Its explicit outcomes include fade-API crossfade, gapless when the crossfade setting is zero, crossfade when the configured value is below the relevant length, and gapless via the fade API. The exact meanings of all object offsets and the complete predicate are not reconstructed. A separate native branch compares beatmatchability-related floating-point values and emits the low-beatmatchability fallback-transition diagnostic before continuing transition construction. This establishes a real native selection/fallback path while leaving its exact algorithm and effective configuration unknown.

**Native branch-level error recovery audit (2026-12-23)**

A disassembly cross-reference to the AudioTrackPlayer error messages shows one native handler with distinct timeout and audio-format-negotiation pause branches. For other error categories it calls a helper gate; one result logs “restarting current track due to error”, while the alternate result logs “play next track due to error”, then proceeds through separate state/command handling. This is stronger than a string-only observation: native control flow contains a retry-current-versus-advance decision. The helper's exact predicate, retry limits/backoff and relationship to the Java PlayerError enum remain unresolved. The underrun message's xref is also on a conditional native path that logs a prebuffer increase/playback-restart request; the precise scheduling and success conditions are not recovered.

**Current research state**

- All 15 supplied Smali archives were re-accessed from the user's Library and passed ZIP integrity checks; the 114,004-class census was revalidated.
- The decoded output package's 12 ARM64 native libraries were extracted and inspected; liborbit-jni-spotify.so was checked for ELF dependencies, MediaCodec/ANativeWindow imports, JNI registration diagnostics, audio-renderer configuration and native crossfade/recovery branches.
- JNI declaration-to-binary cross-matching is recorded above; a complete RegisterNatives table is still not available.
- Latest successful pre-report repository CI: run #372 on commit `b94ba0ddd927035b551d72c27e5bbd7d729ca81e` (unit tests/debug APK passed; preview publication skipped). PR #17 remains open, draft and unmerged; the TXT-companion commit is included on the same feature branch.
- Remaining proof gaps are runtime-only: effective feature flags, service responses, active native renderer/transition path, actual retry outcomes, and physical-device audio behavior.


**Native Java bridge method-level cross-check**

- NativeAudioSinkChainFactoryImpl exposes native createNative(ZIIZFF) and destroy methods. NativeAudioSinkChainHandleImpl exposes native write(ByteBuffer, offset, length), read(ByteBuffer), flush, EOF, input/output-buffer setup, end-of-stream signaling and destroy. These signatures align with the Smali audio-sink stage's write/read/flush/EOF lifecycle already traced above.
- AudioDriver exposes native callbacks onBufferUnderrun, onDestroy and onFlush; its Java wrapper also owns an AudioTrackAdapterImpl and a volume handler. MediaCodecFileDecompressor exposes native onOutputBuffer(ByteBuffer, size, offset, endOfStream), while its Java side uses MediaExtractor/MediaCodec factories and supports seek/flush/destroy. The native library contains matching class descriptors and registration-failure diagnostics.
- This gives a coherent bridge inventory across the native audio-sink stage, AudioDriver callbacks and MediaCodec decompressor callback. It still does not establish that all of these classes were instantiated in the specimen session, nor that the Java MediaCodec wrapper and the library's NDK AMediaCodec imports are the same decode path.


## 9. Static-analysis coverage checkpoint

| Area | Static coverage | Remaining proof gap |
|---|---|---|
| APK identity, package metadata and manifest | Package/version, 83 activities, 37 services, 34 receivers, providers, permissions and exported surface inventoried. | No device-side component launch/permission trace. |
| Resources and UI | 4,623 resource entries, 1,835 compiled layout variants parsed, widget/custom-view census and selected screen hierarchies documented. | Runtime theme, Compose content, responsive states and actual screen capture not validated. |
| Smali | All 15 archives revalidated; 114,004 Smali classes scanned; playback, queue, timer, Smart Shuffle, errors, settings and native wrappers traced selectively. | Not every method in every class was manually disassembled; obfuscated/unused paths remain. |
| Native libraries | 12 standard ARM64 libraries plus the separate LSPatch asset loader inventoried; liborbit ELF dependencies, JNI exports, class strings, media APIs, renderer, transition and recovery branches inspected. | Full JNI RegisterNatives table, complete native control-flow reconstruction and runtime renderer selection remain unknown. |
| Playback/audio | Native sink-chain interface, AudioDriver, MediaCodec decompressor, Oboe/AAudio/OpenSL ES, underrun/error paths, normalization stage and volume controls documented. | Actual output backend, codec/route combinations, effective flags and audible quality require device testing. |
| Crossfade/Automix | Settings APIs, player-setting properties, transition requests/recipes, volume-style lookup and native selector/fallback branches traced. | Live service responses, feature-flag values, exact scoring/DSP curves and active session behavior are unavailable. |
| Queue, Smart Shuffle and sleep timer | Client models, command/state bridges, signal emission and timer lifecycle boundaries documented. | Backend recommendation algorithm, live Lens responses and server-side timer expiry/stop behavior remain unverified. |
| Modified-package modules | LSPatch/SpotXero metadata, startup hooks, dialog and updater behavior inventoried at a safe high level. | No DRM, subscription, ad, integrity or payment bypass implementation is analyzed or reproduced. |
| Runtime/device validation | Static evidence and limitations are documented. | No runtime instrumentation or physical-device session was supplied for this pass. |

**Assessment:** the static research is substantially complete. The remaining gaps are concentrated in dynamic configuration, service responses, complete native registration/control flow and physical-device behavior. These are explicitly marked unresolved rather than inferred.


**Additional packaged integration/provenance assets**

- assets/rcs_overrides.json is an empty JSON array in the decoded package. This means no local override entries are embedded in that file; it does not reveal the effective server-side Remote Config values.
- assets/app_remote_allow_list.csv contains package names paired with certificate-digest strings. A Smali loader opens this asset, iterates its lines and parses the entries into a Map; the downstream consumer/enforcement semantics were not fully traced, and the full third-party package list is not reproduced here.
- assets/crashlytics-build.properties reports package_name=com.spotify.music while the specimen manifest package is com.spotify.music.test. This is a build-metadata mismatch, not proof of a runtime identity change.
- The package also contains baseline ART profile assets (baseline.prof and baseline.profm), license metadata and LSPatch module metadata. The SpotXero module binary itself is not reverse-engineered for ad, entitlement, DRM, integrity or payment circumvention.
- The separately embedded `assets/lspatch/so/arm64-v8a/liblspatch.so` is a 477,320-byte ELF64 AArch64 shared object (SHA-256 `95c949a9033a34f26d53b4c7cc2441968a0e6d23184a675fc0db0f8e9764e624`) with dependencies on liblog, libz, libm, libdl and libc. It is inventoried as an asset loader only; its implementation is not reverse-engineered here.

