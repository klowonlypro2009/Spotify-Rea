# Local playback crossfade — design spike

**Status:** design research plus pure eligibility/window policy. No crossfade engine, second player, audio mixer, or UI setting has been implemented.

**Research checked:** 2026-12-22. Media3 is pinned to 1.11.1 in this repository.

## Goal and constraints

Add an optional, user-configurable overlap between consecutive local queue entries without replacing Spotify REA's service-owned MediaSession architecture or regressing the existing equalizer, playback speed, skip-silence, Smart Shuffle, queue editing, sleep timer, audio-focus, or playback-resumption behavior.

Crossfade is not merely a fade on the current player's volume. A true crossfade requires two independently decoded audio sources to contribute to the output during the same interval. A one-player fade-out/fade-in is a separate, simpler feature and must not be labelled crossfade.

## Media3 research

- The Media3 repository's fade/crossfade request remains open as of this review: https://github.com/androidx/media/issues/2
- A Media3 contributor explained that buffering audio in an `AudioProcessor` can delay a normal end-of-stream fade, but cannot reliably react to immediate pause/skip because the relevant audio may already have passed through the processor. The same discussion describes an experiment with two ExoPlayer instances inside a `ForwardingPlayer`; it is a community experiment, not a supported crossfade API or a production recipe. See https://github.com/androidx/media/issues/2#issuecomment-2242577674 and the two-player experiment at https://github.com/androidx/media/issues/2#issuecomment-2433466622.
- A related Media3 discussion (not a crossfade feature request) asks about seamless switching between alternate audio versions. A Media3 maintainer suggests multiple ExoPlayer instances with coordinated clocks as a workaround, while warning that precise audio synchronization can be difficult and that both players' commands need coordinated handling: https://github.com/androidx/media/issues/2581
- Media3's `AudioSink` is the audio-buffer output boundary; Spotify REA currently supplies a custom `DefaultAudioSink` with its ten-band equalizer processor. Replacing or copying the sink would put a core, already-working audio path at risk. API reference: https://developer.android.com/reference/androidx/media3/exoplayer/audio/AudioSink

A concrete community implementation is the merged [react-native-track-player crossfade PR #38](https://github.com/lovegaoshi/react-native-track-player/pull/38). It rotates two ExoPlayer instances and uses a custom two-player `ForwardingPlayer` plus explicit preloading/switch operations. This demonstrates the size of the adaptation required; it is not a supported Media3 feature or evidence of reliability on Spotify REA's target devices.

These sources do not establish that dual-player crossfade will work reliably on all supported Android devices. They justify a prototype, not a production integration.

## Options considered

### 1. Buffer audio in the existing AudioProcessor — reject for true crossfade

This is a single input stream. Delaying several seconds of decoded PCM to shape an end-of-stream fade cannot by itself mix the next track. Contributor testing also identified that already-buffered audio cannot respond promptly to a user pressing Pause or Next. It may be suitable for carefully scoped end-of-stream processing, but not for the required interactive crossfade lifecycle.

### 2. Two ExoPlayer instances with a service-owned logical Player — prototype candidate

Prepare the next local item in a secondary player while the current player remains the audible/foreground item. At the eligible overlap boundary, start the secondary player and apply complementary volume envelopes to the two players. Once the handoff completes, promote the incoming player and recycle/reprepare the outgoing instance for the next queue item.

A logical MediaSession-facing player/controller must hide the implementation detail and present exactly one queue, current item, position, duration, playback state, and metadata. All user, notification, headset, and system-controller actions must be translated by the service to the correct active/preloading instance.

This is the most practical candidate to prototype, but it is not approved for production until clock drift, focus ownership, queue semantics, metadata handoff, and resource use are measured on devices. Do not assume two independent ExoPlayers have perfectly synchronized clocks just because both are started from one handler.

### 3. Custom multi-source renderer/audio mixer — defer

A real mixer could offer tighter sample-level control, but would require ownership of decoding/output timing, format negotiation, buffering, audio focus, and integration with the current EQ/audio sink. This would be a large architectural change and is not justified before the dual-player prototype is evaluated.

### 4. Single-player playlist preloading — lower-risk gap-reduction fallback, not crossfade

Media3 provides `ExoPlayer.PreloadConfiguration` for preloading the next playlist item; it is disabled by default and accepts a target preload duration. The official guide says playlist preloading is intended to reduce join latency and starts only when the active player is not loading media needed for current playback. It does not make two items audible at once and therefore is not a crossfade. API reference: https://developer.android.com/reference/androidx/media3/exoplayer/ExoPlayer.PreloadConfiguration; guide: https://developer.android.com/blog/posts/elevating-media-playback-introducing-preloading-with-media3-part-1.

This may be a useful separate optimization if true crossfade proves unsafe. Before enabling it, test whether Media3's playlist preloader follows the custom Smart Shuffle order and whether the target preload duration is acceptable for local storage/memory usage. Do not label this fallback Crossfade.

**Spotify REA implementation checkpoint — CI PR run #135 passed:**

- The Playback settings page now exposes an off-by-default `Preload next track` option. When enabled, the service persists the preference and configures Media3 with a three-second target.
- The engine reapplies the configuration when queue membership/order, shuffle mode, or repeat mode changes. Media3 1.11.1's `MediaPeriodQueue` obtains the next window using the timeline's current repeat mode and shuffle flag, so the preload follows the actual traversal rather than calculating `currentIndex + 1`. Source: https://github.com/androidx/media/blob/1.11.1/libraries/exoplayer/src/main/java/androidx/media3/exoplayer/MediaPeriodQueue.java.
- Spotify REA disables the effective target for empty/single-item queues and Repeat One. The default Media3 load control continues preloading only when no player loading state is active, and reserves a separate preload buffer target. Source: https://developer.android.com/reference/androidx/media3/exoplayer/DefaultLoadControl.
- This feature only prepares samples for the next item; it does not mix audio or overlap tracks. It is not crossfade. Device validation of latency, memory/battery use, route changes and service recreation is still required.

## Proposed prototype contract

The prototype must remain behind a disabled-by-default setting and use local test files only.

Eligibility:
- The current and next queue items both exist and are playable.
- The current item's duration is known and greater than the selected overlap.
- The queue traversal determines the next item; do not assume the next playlist index when Smart Shuffle is active.
- Single-item queues, unknown-duration items, live items, and Repeat One do not crossfade.
- Repeat Off at the final item ends normally. Repeat All may crossfade from the last traversal item to the first only after that behavior is explicitly implemented and tested.
- A queue edit, source error, sleep timer, service shutdown, or resumption request invalidates any preloaded item that is no longer the next traversal item.

Initial user setting proposal: Off by default, with 3, 5, 8, and 10 second presets. These are design defaults to validate, not committed UI requirements.

Transition semantics:
- Pause freezes both audible players at their current positions and gains, then resumes without restarting the overlap.
- Stop terminates both players and clears pending crossfade work.
- Manual Next cancels the in-flight overlap and immediately hands off to the requested queue item; it must not play stale preloaded audio.
- Previous during overlap must have a deterministic rule and tests before implementation (recommended: cancel the overlap and return to the prior logical queue item).
- Repeat One bypasses crossfade so the same item can repeat without overlapping itself.
- Sleep Timer's end-of-current-track mode must still mean the logical current track's end. The current service observes media-item transitions to complete this timer; a crossfade handoff that reports the next item early could pause too soon. Preserve the timer's intended end boundary explicitly.
- The service snapshot and MediaSession metadata must change at one defined logical handoff point. Do not expose the preload player's title/artwork as the current track before that point.

## Audio focus and ownership
- **Do not enable built-in audio-focus handling on both players.** Media3 issue #1798 reports that with two ExoPlayers both configured with `handleAudioFocus=true`, only one played in the reported scenarios; disabling focus handling on both allowed both to play, but removed automatic phone-call interruption behavior. The reporter resolved their product case with a manager-level focus handler that knew about all active ExoPlayers. This issue remains open: https://github.com/androidx/media/issues/1798.
- The prototype must have one service-owned focus coordinator. It should acquire/release focus once, handle transient loss, permanent loss, ducking, phone calls, and route changes, then fan the appropriate state changes to the audible players. Do not assume the current `MediaSessionService` focus behavior automatically coordinates two independent ExoPlayers.
- Media3's `Player.setAudioAttributes(audioAttributes, handleAudioFocus)` explicitly controls whether that player handles focus; changing audio attributes during playback can recreate the audio track and cause a short gap/new audio session id. API reference: https://developer.android.com/reference/androidx/media3/common/Player#setAudioAttributes(androidx.media3.common.AudioAttributes,boolean).
- Both player pipelines must apply the configured EQ and playback-speed behavior consistently. Confirm skip-silence and effects do not create discontinuities during overlap.
- Define the gain curve and check clipping/loudness with correlated and uncorrelated content. Equal-power curves are a candidate, not an automatic guarantee against clipping.
- Release both players on service destruction and on unrecoverable preparation failure. Keep background playback and notification controls attached to the logical player.

## Required prototype tests / acceptance gates

1. **Deterministic policy tests:** eligible/ineligible queue boundaries, known/unknown duration, repeat modes, Smart Shuffle next-item selection, overlap clamping, and invalidation after insert/remove/reorder.
2. **Timing tests:** start and end of overlap, pause/resume mid-overlap, seek across the overlap boundary, Next/Previous during overlap, and drift between the two playback positions.
3. **Service tests:** metadata handoff, queue snapshot, service recreation, Bluetooth/media-button control, notification actions, and one-and-only-one audio-focus owner.
4. **Existing feature regression:** Equalizer on/off and presets, playback speed, skip silence, both sleep-timer modes, queue drag/drop, Repeat One/All, Smart Shuffle, and local URI permission failures.
5. **Device matrix:** at least a low-memory Android 8/API 26 device and a recent Android device; speaker, wired/USB where available, and Bluetooth output; mixed sample rates, channel counts, and codecs; app backgrounding and route interruption; memory, CPU, battery and thermal observation.
6. **Listening checks:** no audible gap, click, abrupt level jump, duplicate/stale track, clipping, or unexpected volume drop across multiple genres and recording levels.

Do not mark Crossfade complete, expose the setting by default, or claim Orpheon parity until these gates pass.

## Decision

Proceed with a small isolated dual-player prototype only after the Smart Shuffle and current playback-service CI state is stable. Keep the existing single-player path as the default and rollback path. If synchronization, focus ownership, or resource usage is unreliable on API 26 hardware, prefer a clear end-of-track fade option rather than shipping a broken crossfade.


## Pure scheduling policy added

`core/playback/CrossfadePolicy.kt` now defines a deterministic request/window calculation. It rejects disabled mode, invalid configured durations, single-item queues, missing/invalid next indexes, a same-item next transition (including Repeat One), unknown/invalid durations, and live items. For eligible items it clamps overlap to at most half of either track and computes the current-track fade start position.

The caller must use the active player's `nextMediaItemIndex`, not `currentIndex + 1`, so repeat and Smart Shuffle traversal remain authoritative. This policy does not preload, start, mix, fade, or own players. It is groundwork for the prototype and is not an audible Crossfade feature.


## Pure equal-power gain policy added

`core/playback/CrossfadeGainPolicy.kt` now defines a deterministic equal-power gain pair for a normalized transition progress value. It clamps finite progress to the closed interval [0, 1], rejects non-finite input, and uses complementary cosine/sine quarter-waves. The policy tests the exact endpoints, midpoint, bounded/monotonic gains, clamping, and the squared-gain invariant across 101 sample points.

This is only the gain calculation needed by a future two-source overlap. It is not connected to an ExoPlayer, does not schedule a fade, and does not change the audio output. Equal-power normalization does not guarantee that correlated source material cannot clip; measured loudness and peak behavior are still required before selecting a production curve.


## MediaSession logical-player candidate verified against Media3 1.11.1

The pinned Media3 1.11.1 source includes `ForwardingSimpleBasePlayer`. It extends `SimpleBasePlayer`, forwards commands/state to a delegate, and provides a protected `setPlayer` method for replacing that delegate. The replacement method removes the forwarding listener from the old player, attaches it to the new player, initializes the new delegate state, checks that both players use the same application looper, and invalidates the logical player's state. This is a much stronger prototype candidate than a hand-written full `Player` implementation or a static `ForwardingPlayer`.

Pinned source: https://github.com/androidx/media/blob/1.11.1/libraries/common/src/main/java/androidx/media3/common/ForwardingSimpleBasePlayer.java

Important limits to preserve in a prototype:
- Subclass the forwarding player and expose a narrowly scoped promotion method; only the service-owned coordinator should be able to switch delegates.
- Both ExoPlayers must use the same application looper.
- The service must own and release both ExoPlayers. The forwarding base class's default release handler releases only its current delegate, not both instances.
- The standby player's playlist, repeat mode, shuffle order, playback parameters and relevant commands must be synchronized before promotion so the MediaSession does not suddenly expose a truncated or stale queue.
- Commands during the overlap (pause, stop, seek, queue edit, Next and Previous) need explicit fan-out or cancellation rules; normal forwarding reaches only the current delegate.
- The wrapper's state/listener handoff does not solve audio focus, clock drift, sample-accurate synchronization, equalizer pipeline behavior, or the end-of-track sleep-timer boundary.

This confirms a viable *logical player abstraction* for the next prototype, not a validated audio crossfade implementation. Keep the existing player as the fallback until the full service and device acceptance gates pass.


## Deterministic transition coordinator state machine added

`core/playback/CrossfadeTransitionMachine.kt` expresses the service-side transition lifecycle as a pure command-producing state machine. It accepts a queue-revision token, current/next media IDs, the caller-supplied traversal index and the existing `CrossfadePolicy` request. It requests incoming preparation, rejects stale readiness callbacks, and enters a distinct `SEEKING` phase when the current position reaches the overlap window. It maps normalized progress through `CrossfadeGainPolicy` and emits promotion/release commands only after the incoming source is aligned and the fade completes.

Pause/resume preserves accepted overlap progress after the incoming player has started. Before that point, a pause during the asynchronous seek cancels the pending start. Queue revision changes, explicit cancellation (for example manual Next/Previous, seek, source error, timer stop or service teardown), and backwards position movement during seeking/fading cancel the incoming source, restore the outgoing gain, and release the outgoing boundary hold. Re-arming cancels an old prepared item before requesting the new one.

This remains a pure coordinator contract: no Player, ExoPlayer, Handler, audio focus, or UI is touched. The future service owner must serialize all calls on the player application looper and execute commands safely. In particular, it must not promote an incoming player until the relevant media item and queue state have been synchronized with the logical MediaSession player. The state machine does not solve clock drift or synchronize the incoming position; those remain explicit prototype tasks.

JVM tests cover readiness gating, queue traversal index handoff, seek-confirmation gating, stale seek request IDs, outgoing-position drift/re-seek, bounded alignment retries, window-end/backward-seek/pause cancellation, start/midpoint/completion, exactly-once promotion, pause/resume, queue mutation, and re-arming. It is orchestration groundwork, not an audible crossfade feature.


#### Late readiness and missed-window handling

If the incoming player finishes preparation after the overlap has begun but before it ends, the machine requests a seek to the elapsed overlap offset. The incoming player remains at zero gain and is not started while this seek is pending. The `SeekIncoming` command carries a unique seek-request ID; the coordinator must wait for the corresponding Media3 post-seek position observation and call `onIncomingSeekCompleted` with the actual incoming position and the latest outgoing position. If the outgoing player advanced while the seek was in flight, the machine issues a new seek to the updated offset with a fresh request ID. A stale completion cannot start the incoming player. A maximum of three alignment attempts is allowed; persistent misalignment cancels the preload and returns to normal playback. If the window ends before alignment completes, the machine cancels rather than emitting a pretend instantaneous crossfade.


At the overlap start, the machine first enables the outgoing `pauseAtEndOfMediaItems` hold, then emits `SeekIncoming`; it does not emit `SetGains` or `StartIncoming` in this batch. Once the seek callback is accepted and the actual incoming position is within 100 ms of the latest outgoing overlap offset, the machine emits `SetGains` followed by `StartIncoming`. The 100 ms bound and three-attempt limit fail closed if seek alignment is unreliable. Cancellation while seeking restores outgoing full gain, removes the boundary hold, and clears the standby source. This ordering prevents a newly-started standby player from briefly emitting at its default full volume or starting at an incorrect track offset.


Position updates also carry the logical current media ID, not only the queue revision. The queue may remain unchanged while normal playback advances to another item; the machine cancels if the current ID no longer matches the item whose end boundary armed the transition. This protects against stale fade callbacks after a normal media-item transition.


## MediaSession logical-player facade prototype added

`core/playback/CrossfadeSessionPlayer.kt` now subclasses Media3 1.11.1 `ForwardingSimpleBasePlayer`. Its `promoteTo` method swaps the delegated active `Player`, relying on Media3 to move the forwarding listener and invalidate logical state. Media3 checks the two players have the same application looper. The facade rejects self-promotion and promotion after release.

The facade deliberately releases only its current delegate when `release()` is called. The future service-owned pair manager must release the inactive player separately, exactly once. This keeps player ownership explicit and avoids assuming the wrapper owns both player instances. This is an isolated component; it has not replaced the service's existing single-player session.

Robolectric tests use a small local `SimpleBasePlayer` fake to cover current-item state before/after promotion, active-delegate release semantics, rejection of self-promotion, and rejection of promotion after release. The test harness avoids depending on Media3's full test-utils bundle. It does not validate audio focus, queue mirroring, player synchronization, or audible overlap.


## Service-owned audio-focus policy groundwork

`core/playback/CrossfadeAudioFocusPolicy.kt` now models the focus lifecycle for a future service-owned group of players. It emits commands for requesting/abandoning focus, playing/pausing the pair, and applying/removing ducking. The policy distinguishes granted, delayed and failed focus requests; does not start audio before a grant; preserves user playback intent through transient loss; resumes only when focus returns; ducks both players together; and clears playback intent on permanent loss or explicit pause/stop.

This is intentionally a pure, instance-owned policy. It has no Android `AudioManager` adapter and is not wired into `PlaybackService` yet. The future adapter must create one reusable `AudioFocusRequest` at service scope, use the same request object when abandoning focus, serialize callbacks/commands on the player looper, and fan focus changes to both players. It must not let either ExoPlayer independently request focus.

Relevant platform contracts:
- Android requires an `AudioFocusRequest` for requests from API 26 onward and the same request object when abandoning focus: https://developer.android.com/media/optimize/audio-focus.
- Delayed focus must not start playback until a later gain callback; request failure must not start audio: https://developer.android.com/reference/android/media/AudioFocusRequest.
- Android describes transient ducking and transient/permanent loss behavior: https://developer.android.com/reference/android/media/AudioFocusRequest.
- Media3's multiple-ExoPlayer audio-focus report documents a case where two players each handling focus interfered; the reporter said a manager-level focus handler resolved their product case: https://github.com/androidx/media/issues/1798.

JVM tests cover initial state, single outstanding request, granted/delayed/failed results, transient pause/resume, duck/restore, permanent loss, explicit pause/stop, stale gain callbacks, and re-request after permanent loss. This policy is not itself an Android audio-focus implementation or audible crossfade.


#### Automatic versus manual ducking

Android 8+ automatically ducks all active players belonging to an app when another app requests `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`, provided the focus request did not opt into `setWillPauseWhenDucked(true)`. In that default mode the app normally receives no duck callback, and the platform also restores the volume. The future adapter must therefore choose one path deliberately:
- Prefer platform automatic ducking and do not also apply `SetDucked(true)` for the same focus loss; or
- Opt into receiving the duck callback and implement the pair-wide duck/pause behavior itself, with no automatic platform duck applied on top.

The pure policy's `LOSS_TRANSIENT_CAN_DUCK` branch represents the second/manual path when a callback is actually delivered. The Android adapter must not infer that every duck request produces this callback. Android also requires focus to be requested immediately before playback (the MediaSession `onPlay` path), and apps targeting API 35+ must be topmost or running a foreground service when requesting focus.


## Outgoing playlist end-boundary hold

A dual-player transition must stop the outgoing ExoPlayer from automatically advancing its playlist while the incoming player is audibly overlapping it. Media3 1.11.1 exposes unstable `ExoPlayer.setPauseAtEndOfMediaItems(true)`, which pauses the player at the end of each window instead of advancing and reports `PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM` to listeners. Pinned API source: https://github.com/androidx/media/blob/1.11.1/libraries/exoplayer/src/main/java/androidx/media3/exoplayer/ExoPlayer.java.

The transition machine now emits `SetOutgoingPauseAtEnd(true)` when the fade starts. It emits `SetOutgoingPauseAtEnd(false)` on cancellation before the incoming item is cancelled. This is deliberately not enabled while only preparing or waiting for readiness, so a missed/late preload does not stall normal playlist playback before an overlap begins.

At successful completion, `ReleaseOutgoing` is a service-manager responsibility: pause/clear the old player's queue first, then reset its pause-at-end flag before reusing it as standby. On cancellation, the executor must preserve the user's actual play/pause intent: if the outgoing player already paused at the media-item boundary, disabling the hold alone may not be sufficient; resume it only when the logical playback intent is still active. Do not blindly call play after a user pause or sleep-timer stop.

JVM tests now assert that the hold is enabled before incoming playback starts (after incoming seek and before gain/start), and that it is removed before an in-flight incoming source is cancelled. The actual ExoPlayer behavior and queue transition still require Android integration/device testing.


#### Boundary callback and outgoing-player reuse

Because `pauseAtEndOfMediaItems` makes the outgoing player stop at the item boundary, the runtime must not rely only on periodic `isPlaying == true` polling to finish the fade. It should also listen for `PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM` and immediately feed the held player's final position into the transition machine, then execute promotion on the shared player looper. That logical promotion is the point where MediaSession metadata and the existing end-of-track Sleep Timer listener should observe the new item.

On successful handoff, do not simply set the old player's pause-at-end property to false while its old queue is still installed. The pair manager should pause/stop and clear the old queue first, reset its pause-at-end flag, then populate it as the next standby player. On cancellation before successful handoff, restore outgoing gain and clear the boundary hold; if the player has already paused at the boundary, resume it only when the service's logical play intent is still true. Focus transient loss should pause/resume both players while keeping the hold; permanent focus loss should cancel the transition and clear the hold.

Repeat One remains ineligible, so this boundary hold is never used to overlap the same item with itself.


## Android audio-focus controller adapter prototype

`core/playback/CrossfadeAudioFocusController.kt` now adapts `CrossfadeAudioFocusPolicy` to the Android API. It creates one reusable `AudioFocusRequest` with media/music attributes, delayed-gain support, a listener bound to the shared player handler, and `willPauseWhenDucked=false`. The same request instance is passed to both `requestAudioFocus` and `abandonAudioFocusRequest`. Public entry points enforce the same player looper, and the controller forwards pair-level play/pause commands only after focus is granted.

The adapter deliberately selects platform automatic ducking: Android 8+ ducks every active player from the app and restores them without requiring an app callback when `willPauseWhenDucked=false`. Therefore it ignores `AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK` defensively rather than applying another manual attenuation. This avoids double-ducking the two ExoPlayers. Transient focus loss pauses the pair and preserves user intent; gain resumes; permanent loss pauses and abandons focus. Close is idempotent and abandons any outstanding request.

This component is not wired into `PlaybackService`, and it does not create or control ExoPlayers. The future service must call `requestPlayback()` from the MediaSession play path immediately before starting the pair; both players must set `handleAudioFocus=false` and receive the pair commands through the same handler. API 35+ requires the app to be topmost or running a foreground service when it requests focus. Android guidance: https://developer.android.com/media/optimize/audio-focus.

Robolectric tests cover granted/delayed/failed requests, shared request identity on abandon, transient loss/regain, automatic duck behavior, pause cancellation of delayed gain, and idempotent close. Physical interruption behavior still requires device validation.


## Two-ExoPlayer ownership primitive added

`core/playback/CrossfadeExoPlayerPair.kt` now creates and owns two ExoPlayers with the same explicit application looper, media/music audio attributes, and ten-band EQ renderer pipeline. Both players are configured with `handleAudioFocus=false`; the pair must use the single service-owned `CrossfadeAudioFocusController`. The active player starts at unity volume and the standby player starts muted. The class exposes a single `CrossfadeSessionPlayer` façade for MediaSession.

The pair provides bounded outgoing/incoming gain updates, outgoing pause-at-media-item-end control, incoming start after the standby is confirmed READY and on the expected media ID, pair pause/resume for focus changes, cancellation of incoming playback, logical promotion, and clearing/resetting the old outgoing player before it is reused as standby. Both players are released exactly once by the pair owner: the logical facade releases its active delegate and the pair releases the inactive player.

This primitive intentionally does not synchronize queues, reconstruct the active player's shuffle order, mirror metadata/playback parameters, schedule the transition machine, or wire audio focus. The service coordinator must mirror the complete queue and traversal semantics before preparing the standby player, feed transition commands in order, and preserve logical playback intent when cancelling. Do not attach this façade to the existing service until those queue/session requirements are implemented and tested.

Robolectric tests cover distinct players/shared looper, initial active/standby gain, bounded gain changes, active-only boundary hold, standby cancellation/muting, outgoing clear-before-hold-reset, and idempotent release. No audible overlap is asserted by these tests.


## Queue and shuffle traversal synchronizer added

`core/playback/CrossfadeQueueTraversalPolicy.kt` reconstructs the complete queue traversal by walking the active `Timeline` backwards from the current window with repeat disabled, then forwards with repeat disabled. This yields the underlying `ShuffleOrder` permutation without mutating the live source player. It then checks the resulting order against `Player.nextMediaItemIndex`, which is authoritative for the actual current repeat/shuffle mode. Repeat One, no next item, incomplete/duplicate/out-of-range permutations, and disagreement with the active player's next index all fail closed.

`core/playback/CrossfadeQueueSynchronizer.kt` captures a snapshot only when the local-audio queue is one window per media item and every timeline window agrees with its corresponding playlist item. It also requires unique nonblank media IDs because the transition machine uses those IDs to reject stale callbacks. The snapshot records the queue revision, underlying MediaItems, current and next indices, repeat mode, shuffle flag, full traversal permutation, playback speed/parameters, track-selection parameters, playlist metadata, audio attributes, skip-silence state and application looper.

Applying a snapshot clears the standby queue, disables its prior shuffle/repeat state, installs the original queue order with the active next item selected at position zero, applies the exact `DefaultShuffleOrder` permutation, restores repeat/shuffle and the copied playback/audio settings, then leaves the standby muted and not playing. The synchronizer does not call `prepare()`; the transition coordinator must do that after it arms the corresponding queue revision and then wait for READY before starting the fade. If capture fails, `synchronize()` clears standby so a stale item cannot play accidentally.

JVM tests cover sequential traversal, a shuffle permutation with the current item in the middle, Repeat All wraparound, Repeat One bypass, final item with Repeat Off, single-item queues, malformed traversal, actual-next-index mismatch, and Robolectric mirroring into a real standby ExoPlayer including queue, shuffle, repeat, speed, playlist metadata, audio attributes and skip-silence state.

This is still an isolated queue synchronization component. It is not yet invoked by `PlaybackService`, does not run the transition machine, and does not make Crossfade audible. Queue revision ownership, MediaSession metadata/snapshot handoff and device audio validation remain service-integration tasks.


## Arm after standby preparation when the next duration is not pre-indexed

The current local-library model stores display name/title/artist/album/artwork but not track duration. A newly installed standby queue therefore cannot always provide a next-item duration before it is prepared. The transition state machine now exposes `armPrepared(request, queueRevision, currentMediaId, nextMediaId)`: the service coordinator first synchronizes the exact queue/shuffle traversal, prepares standby, waits for `STATE_READY`, reads the active and standby players' measured durations, and only then builds `CrossfadePolicy.Request` and arms the overlap. `armPrepared` enters READY without emitting another `PrepareIncoming` command.

This method requires the previous transition to be idle or completed; the coordinator must explicitly cancel and execute any prior cleanup before replacing the prepared standby item. It returns null for unknown/invalid durations or an ineligible queue boundary, and the caller must clear the standby preload and allow normal playback. It rejects identical current/next IDs and stale/negative queue revisions. Do not estimate duration from title, file size, or remote catalog metadata. If the current item changes or the queue/repeat/shuffle generation changes while standby is preparing, discard the stale standby snapshot rather than arming it.

This two-phase path complements the existing `arm()` path for callers that already have both durations. The state machine tests cover READY arming without duplicate preparation, measured next-duration clamping, unknown-duration bypass, and rejection when another transition is pending. No service wiring or audible crossfade is added here.


## MediaSession command interception and master-volume handling

`CrossfadeSessionPlayer` now exposes an optional `CrossfadeSessionCommandInterceptor`. When installed, Play/Pause are routed to the service coordinator instead of being forwarded to only the active ExoPlayer; this lets the shared `CrossfadeAudioFocusController` grant focus before either player is started and pause both players together. Stop is intercepted before the active delegate stops. Seek/Next/Previous, queue insert/remove/move/replace/set, repeat/shuffle, playback-speed, and track-selection changes are announced before the active delegate applies them, allowing the coordinator to cancel stale standby work or mirror settings.

MediaSession volume changes are also intercepted. `CrossfadeExoPlayerPair` keeps a master volume independent from the outgoing/incoming crossfade multipliers and sets each actual ExoPlayer volume to `masterVolume * sourceGain`. Its logical player reports the master volume through a state provider, rather than exposing the temporarily attenuated outgoing track gain as the user's slider value. This prevents volume slider movement from changing the fade curve or leaving the standby stream at a different master loudness.

Media3's volume handler distinguishes `SET_VOLUME`, `MUTE`, and `UNMUTE`; the interceptor preserves this operation type instead of treating every request as a slider value. The pair stores the last non-zero master level, applies mute to both players, and restores that remembered level on unmute while preserving the outgoing/incoming gain envelope. The logical player publishes both current master volume and the unmute volume, so Media3's mute/unmute state machine remains consistent. Robolectric coverage exercises these operations with and without the coordinator interceptor.

The interceptor is optional; without it, `CrossfadeSessionPlayer` remains a transparent forwarding wrapper. `CrossfadePairCommandController` is now available as the first service-facing command/focus bridge, but `PlaybackService` does not install it yet. It routes Play/Pause through the single `CrossfadeAudioFocusController`, applies pair-wide Stop cleanup, cancels standby and outgoing boundary holds before Seek/queue/traversal mutation, increments a service-owned queue revision for queue and traversal changes, mirrors playback parameters and track-selection parameters to the standby, and routes MediaSession volume operations to `pair.applyMasterVolumeOperation(volume, operationType)`. It deliberately does not synchronize or prepare queues, schedule transitions, or start standby; those remain the next coordinator layer.

Robolectric tests cover focus-gated Play/Pause routing without directly toggling one ExoPlayer, Stop interception, Seek/queue mutation callbacks, repeat/shuffle/speed/track-selection callbacks, transparent fallback, and master-volume preservation while the outgoing/incoming fade gains change. Physical-device playback remains unvalidated.


A Robolectric regression test verifies that delegate promotion updates `currentMediaItem` and delivers one `Player.Listener.onMediaItemTransition` for the incoming item after the shared application looper dispatches queued events. The test explicitly drains the looper before asserting the listener callback; checking synchronously immediately after `setPlayer` can observe the new current item before its listener notification is delivered. The service's metadata and Sleep Timer listeners can remain attached to the logical player, and the coordinator must not separately synthesize a duplicate media-item transition. End-to-end Sleep Timer behavior still needs a service integration test.


The command interceptor wraps nested Media3 queue operations with a re-entrancy guard. In particular, `handleReplaceMediaItems` may internally call add/remove handlers; the guard ensures one logical replace command emits only one `onQueueMutationRequested` callback and one queue-generation invalidation. A Robolectric regression test checks replacement of a queue item results in exactly one callback.


The pair also installs a master-volume setter on the logical player itself. If the optional service command interceptor has not yet been installed, MediaSession volume calls still update the pair master volume rather than only the active delegate. Once the interceptor is installed, its volume callback takes precedence. In both cases the logical `getVolume()` returns the master setting while physical ExoPlayer volumes remain master × crossfade gain. This keeps the low-level pair correct both before and after coordinator attachment.


## Pair command/focus bridge

`CrossfadePairCommandController` implements `CrossfadeSessionCommandInterceptor` for a service-owned `CrossfadeExoPlayerPair`. It installs itself on the pair's logical MediaSession player and owns one `CrossfadeAudioFocusController` on the same application looper.

Play requests are held behind the shared Android audio-focus result; only a granted or later-gained focus request calls `pair.playForFocusGain()`. Pause and transient focus loss pause the pair. Stop clears standby and releases any outgoing pause-at-end hold before the active delegate is stopped. Seek, queue edits, repeat/shuffle changes and an explicit logical-current-item transition callback clear stale standby state, restore outgoing gain and advance the queue revision. Playback parameters, track-selection parameters and the distinct Media3 volume operations are forwarded to both players / the pair-level master-volume policy.

On boundary cancellation, the pair reports whether its outgoing hold had already stopped playback. The controller resumes that outgoing player only when the focus policy still reports both playback requested and `FOCUSED`; explicit Pause/Stop, transient/permanent focus loss and teardown cannot be undone by releasing the hold. The coordinator receives focus/command events before any stale standby acknowledgement can commit.

This controller owns neither ExoPlayer and does not create or prepare standby content. It does not schedule the transition machine, mirror queues, attach to `PlaybackService`, or enable audible crossfade. Its `close()` abandons focus and deliberately leaves pair release to the service owner. The closed interceptor remains installed until the logical player is released, so a late MediaSession Play cannot silently fall back to an unfocused single ExoPlayer. Teardown order is MediaSession release, controller close, then pair close. The runtime remains on the existing single-player engine until a later integration milestone covers queue synchronization, transition execution, promotion, metadata/snapshot continuity and Sleep Timer behavior together.


## Transition coordinator prototype

`core/playback/CrossfadeTransitionCoordinator.kt` is the first end-to-end coordinator around the existing pair, queue synchronizer, command/focus controller, and pure transition machine. It is not wired into `PlaybackService`.

The coordinator starts disabled by default. When explicitly enabled by its future configuration provider, `prepareNext()` captures and mirrors the active ExoPlayer's exact traversal into standby, requests preparation while standby remains muted and paused, and waits for `STATE_READY`. It then validates the captured queue revision and current/next media IDs, reads the measured durations from both players, and uses `CrossfadePolicy` + `armPrepared`. Unknown durations, Repeat One, missing next item, invalid timeline identity, and other ineligible states clear standby instead of guessing.

While the machine is READY/SEEKING/FADING, a 50 ms player-looper ticker feeds the active position into the state machine. A standby seek request stores its transition/request/media token before calling `seekTo`; acknowledgement is based on an actual standby seek-discontinuity observation (or an immediate post-seek position already within the alignment tolerance), and supplies both actual standby and latest active positions to `onIncomingSeekCompleted`. The machine therefore remains the authority for stale tokens, seek drift, the bounded retry count and the 100 ms alignment window. Gains are applied before incoming playback starts.

The executor maps boundary hold, gains, incoming start, pause/resume, promotion, outgoing reuse and cancellation commands to `CrossfadeExoPlayerPair`. It subscribes to the command controller's typed focus/command event stream: a user pause pauses the fade while preserving resumable state, transient focus loss pauses both players and preserves the in-flight fade, and permanent focus loss cancels the transition without resuming. Stop also cancels with resume disabled. Seek/queue/traversal invalidations cancel stale work before a queued standby seek can be acknowledged. Releasing an already-hit outgoing boundary resumes the active track only when the controller still reports playback requested and shared focus `FOCUSED`. It listens to the logical MediaSession player for track transitions, seeks, queue/traversal changes and play intent. On successful promotion it advances the logical queue generation, clears the old outgoing player, then defers preparation of the next candidate until that cleanup is finished. The command controller and pair remain externally owned; `close()` removes listeners and cancels coordinator work but does not release either dependency.

Robolectric coverage verifies disabled-by-default behavior, exact next-item mirroring without starting standby, Repeat One and final-item fail-closed behavior, refresh after service configuration changes, logical item generation changes, and listener/resource cleanup. It does not yet prove audible overlap, codec/device compatibility, audio-focus behavior on physical hardware, or all Sleep Timer/notification/snapshot semantics. `PlaybackService` and `Media3PlaybackEngine` remain unchanged; do not expose a Crossfade setting or switch the service runtime until a separate integration milestone preserves those behaviors and passes device tests.
