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

## Important unresolved questions

- Exact Media3 LoadErrorPolicy and retry configuration.
- Retry counts and delays after the custom loader exhausts its CDN endpoints.
- Whether another application-level consumer reloads a source after a terminal player error.
- Exact event-suppression counter semantics under overlapping operations.
- Exact reset boundaries for all metrics.

These are unresolved, not confirmed absent. Do not guess. A targeted code inspection is required before closing them.

## Repository state at foundation stage

The initial documentation and folder placeholders have been committed. The repository currently has the research/documentation foundation only. The Android Gradle application, Kotlin source, Media3 dependency setup, and CI workflow are still to be created.

## Directory plan

```text
app/src/
core/playback/
core/streaming/
core/audio/
data/
tests/
docs/architecture/
docs/research/
```

## Continuity and safety rules

- Never commit APK files, proprietary decompiled Smali dumps, private playback URLs, credentials, access tokens, signing keys, or secrets.
- Do not implement DRM circumvention. Use legitimate provider licensing and supported Android media interfaces.
- Keep class names from the analyzed APK in research notes only where useful for evidence traceability; do not mechanically port obfuscated structures into Kotlin.
- Keep the public-facing project independent and do not imply affiliation with Spotify.
