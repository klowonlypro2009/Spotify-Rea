# Audio output and external effects

## Purpose

Spotify REA keeps audio output inside its service-owned Media3 player. The DSP equalizer is a separate in-process PCM processor. This document describes the additional Android audio-session lifecycle used to let compatible system or third-party effect controllers recognize the active playback session.

## Session lifecycle

The AudioEffectSessionPolicy coordinates the platform session identifier and playback-active state. It emits a small sequence of OPEN and CLOSE actions:

- A session is opened when a positive audio-session ID is available and Media3 has a play request while outside the IDLE and ENDED states. This permits the effect controller to prepare before audio becomes audible.
- The session remains open through buffering transitions while playback is still requested; a user pause, stop/IDLE state, or ENDED state closes it.
- Resuming or restarting opens it again when the session is eligible.
- Replacing the session closes the old ID before opening the new one.
- A missing/non-positive ID never produces an open action.
- Service teardown closes any still-published session and is idempotent.

PlaybackService translates these actions to Android's AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION and ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION broadcasts. Both broadcasts include the application package and session ID. The open action also identifies the content as music. The same service keeps the latest positive session ID in its playback-statistics response, and the diagnostics panel displays it beside the connected output and mixer information.

This is a handoff to compatible external effect-control applications; it does not create or configure a vendor equalizer itself. Devices without a compatible effect controller may simply have no receiver for the broadcasts. REA's own ten-band PCM equalizer remains independent.

## Ownership and constraints

- PlaybackService owns the policy for exactly the lifetime of its Media3 player. Media3 state and playWhenReady callbacks determine when the session is eligible; a transient buffering state does not close an otherwise requested session.
- The service responds to Media3 audio-session-ID and isPlaying callbacks.
- Broadcast delivery is best-effort and must never interrupt playback.
- The service closes the active session before releasing the player.
- Do not assume that a positive audio-session ID proves a specific hardware route or output format.
- Physical-device validation is required to confirm whether a particular ROM or vendor effect app responds.


## Underrun diagnostics

The playback engine registers a Media3 `AnalyticsListener` and records `onAudioUnderrun` callbacks in a thread-safe `AudioUnderrunTracker`.

The playback-statistics command exposes:
- the number of underrun callbacks observed since this playback-engine instance was created;
- the last reported output buffer size in bytes;
- the last buffer duration when Media3 reports a known PCM duration;
- the last elapsed time since audio was written to the output buffer.

The diagnostics panel displays these values under **Audio output health**. A missing buffer duration is represented as unavailable; Media3 reports an unset duration for non-PCM output. The count is an event count, not an underrun rate and not a measurement of audible glitch duration. An underrun callback should be interpreted as an output-starvation signal, not proof that a user heard a glitch.

The tracker is reset when the playback engine is recreated. It does not persist history to disk and does not change playback, retry policy, buffer sizes, or audio routing.


## Privacy boundary

The APK specimen's event schemas include media/session identifiers and device metadata such as output names and optional USB identifiers. The precise downstream destination and retention were not established by the inspected code paths, so those events should not be treated as harmless diagnostics.

REA's new underrun path is intentionally local: the Media3 callback updates an in-memory tracker, the service returns a small snapshot through its playback-statistics command, and the app displays that snapshot. It does not serialize media URLs, playback/session identifiers, output device names, or USB identifiers into a telemetry message. The tracker is recreated with the player and is not persisted.

## Research relationship

The analyzed APK contains a native AudioEffectsListener that tracks output session IDs and sends the same Android open/close control-session broadcasts when playback becomes active or paused. Its AudioTrackAdapterImpl exposes the platform session ID and routed device, and its alternate Oboe renderer maintains its own session/route state. REA independently uses Media3 and only adopts the public Android effect-session contract, not the APK's proprietary playback implementation. Static call-site tracing also found the listener being registered through the playback coordinator with AudioRenderer; both the Java AudioTrack adapter and OboeRenderer implement the shared AudioTrackAdapter interface.
