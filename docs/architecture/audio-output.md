# Audio output and external effects

## Purpose

Spotify REA keeps audio output inside its service-owned Media3 player. The DSP equalizer is a separate in-process PCM processor. This document describes the additional Android audio-session lifecycle used to let compatible system or third-party effect controllers recognize the active playback session.

## Session lifecycle

The AudioEffectSessionPolicy coordinates the platform session identifier and playback-active state. It emits a small sequence of OPEN and CLOSE actions:

- A session is opened only after both a positive audio-session ID and active playback are known.
- Pausing closes the published session; resuming opens it again.
- Replacing the session closes the old ID before opening the new one.
- A missing/non-positive ID never produces an open action.
- Service teardown closes any still-published session and is idempotent.

PlaybackService translates these actions to Android's AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION and ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION broadcasts. Both broadcasts include the application package and session ID. The open action also identifies the content as music. The same service keeps the latest positive session ID in its playback-statistics response, and the diagnostics panel displays it beside the connected output and mixer information.

This is a handoff to compatible external effect-control applications; it does not create or configure a vendor equalizer itself. Devices without a compatible effect controller may simply have no receiver for the broadcasts. REA's own ten-band PCM equalizer remains independent.

## Ownership and constraints

- PlaybackService owns the policy for exactly the lifetime of its Media3 player.
- The service responds to Media3 audio-session-ID and isPlaying callbacks.
- Broadcast delivery is best-effort and must never interrupt playback.
- The service closes the active session before releasing the player.
- Do not assume that a positive audio-session ID proves a specific hardware route or output format.
- Physical-device validation is required to confirm whether a particular ROM or vendor effect app responds.

## Research relationship

The analyzed APK contains a native AudioEffectsListener that tracks output session IDs and sends the same Android open/close control-session broadcasts when playback becomes active or paused. Its AudioTrackAdapterImpl exposes the platform session ID and routed device, and its alternate Oboe renderer maintains its own session/route state. REA independently uses Media3 and only adopts the public Android effect-session contract, not the APK's proprietary playback implementation.
