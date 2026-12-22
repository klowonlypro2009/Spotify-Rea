# Playback error recovery

**Status:** partial evidence; several retry layers remain unresolved.

## 1. Recovery layers must be distinguished

Spotify REA should treat these as separate mechanisms:

1. **Endpoint failover:** try another CDN for the current byte-range request.
2. **Data-source or load retry:** retry a failed load operation according to the media-loading policy.
3. **Player recovery:** respond to a terminal player error, potentially by rebuilding or re-preparing a source.
4. **Application recovery:** decide whether to retry, show an error, move to another item, or wait for user action.

Evidence for one layer does not prove that another layer exists.

## 2. Confirmed loader-level behavior

The analyzed custom loader tries configured CDN endpoints in sequence, preferring the endpoint that most recently succeeded. Request exceptions and unacceptable HTTP responses lead to another endpoint attempt.

If every configured endpoint fails, the loader throws an `IOException` with the media identifier and last failure details. This confirms network-level endpoint fallback for a range request.

## 3. Confirmed player-error callback behavior

The analyzed player listener:
- extracts the error cause, message, and code name;
- removes a scheduled callback;
- clears a playback-state reference; and
- emits an error event with the current playback position.

The inspected callback did not itself show an automatic source reload or player-level retry.

## 4. Not yet confirmed

The reviewed exports did not establish:
- the configured Media3 `LoadErrorPolicy`;
- retry counts or retry delays;
- whether a load is retried after all CDN endpoints fail;
- whether an app-level coroutine or controller automatically reloads the item after a terminal player error; or
- whether recovery behavior differs by error type.

These are open research questions, not proof that retries are absent.

## 5. Spotify REA design proposal

Implement a bounded, observable recovery policy:

- Retry only errors classified as transient.
- Use a capped attempt count and backoff with jitter.
- Avoid retrying permanent failures such as unsupported media or invalid configuration.
- Prevent overlapping retries for the same playback session.
- Preserve the current item and requested position when recovery is safe.
- Cancel pending retries when the user stops playback, changes item, or releases the engine.
- Expose retry state and final failure reason to the UI.
- Record each endpoint attempt separately from each player-level retry.

The exact retry limits should be selected during implementation and documented as Spotify REA decisions, not presented as findings about the analyzed application.

## 6. Required tests

- Transient endpoint failure followed by success.
- All endpoints fail.
- Transient load failure followed by successful reload.
- Permanent failure is not retried.
- Retry cancellation after Stop or Release.
- A second item selection cancels stale retries from the previous item.
- Retry exhaustion produces one stable user-facing error.
- Repeated callbacks do not start duplicate recovery loops.

## 7. Next research task

Inspect the exact Media3 load-error policy references and search the application-level error-event consumer for retry/reload calls. Record the class/method evidence and distinguish source-level behavior from configured library defaults.


## 8. Spotify REA current runtime audit (2026-12-23)

The current branch's Media3PlaybackEngine has a terminal-error latch, not an application recovery loop:

- Player.Listener.onPlayerError creates PlaybackState.Failed from the Media3 message and error code, stores it in terminalFailure, and publishes it.
- Subsequent playback-state callbacks continue publishing that stored failure until setMedia() or stop() clears it. close() releases the player and removes listeners.
- No retry counter, scheduled retry, source reload, alternate-item advance, or retry classification is implemented in this engine.
- PlaybackService attaches metadata, snapshot, and audio-effect listeners, but the inspected service path does not install a player-error recovery coordinator.

This is a source-level statement about Spotify REA's current branch. It does not imply Media3 never performs internal load retries: the configured LoadErrorHandlingPolicy and the pinned library's effective defaults still need separate inspection. Endpoint failover, Media3 load retry, engine recovery, and UI/application recovery remain distinct layers.

**Current implementation gap:** transient errors become a stable terminal Failed state until a new media item is selected or Stop is issued. There is no automatic retry or user-facing retry action established by this audit. Keep the current behavior rather than adding speculative retries until error taxonomy, cancellation, stale-session protection, and service/UI ownership are specified and tested.


## 9. Qualification from Spotify APK native-binary inspection (2026-12-23)

The modified Spotify APK's liborbit-jni-spotify.so contains native AudioTrackPlayer/AudioRenderer diagnostics for restarting the current track after an error, advancing to the next track after an error, pausing after a timeout or audio-format negotiation failure, and increasing prebuffer/requesting a playback restart after an audio underrun. It also contains audio_output_underrun/audio_output_recovered and audio decode/data/decompressor error telemetry keys.

This means the earlier client-side PlayerError/notification trace must not be read as proof that the overall Spotify player has no recovery behavior. The Java/Smali paths establish error reporting, classification and selected feature handling; the native binary indicates additional recovery-oriented branches. Exact native predicates, retry counts, delays, source reload semantics, queue advancement conditions and successful runtime behavior remain unverified. The correct conclusion is **native recovery mechanisms are indicated but not reconstructed**, not “no recovery exists.” This APK observation is separate from Spotify REA's current Media3 engine behavior.


## 10. Native error handler control-flow confirmation

A cross-reference from the native AudioTrackPlayer error log strings into liborbit disassembly confirms that these are not only isolated diagnostics. One native handler has distinct pause branches for timeout and audio-format-negotiation failure. Other error categories pass through a helper gate whose result selects either a current-track restart path or a next-track path. The same binary has a conditional underrun path that logs a prebuffer increase and requests a playback restart.

The exact helper predicate, retry limit/backoff, failure-category mapping, stale-item protection and runtime success remain unknown. The APK has a native recovery branch, but the complete recovery policy is not reconstructed. Keep this distinct from REA's current Media3PlaybackEngine error latch and from the Java-side PlayerError notification/classification layer.
