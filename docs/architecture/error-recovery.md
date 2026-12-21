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
