# Streaming and CDN behavior

**Status:** observed behavior from the analyzed loader; implementation choices for Spotify REA remain open.

## 1. Loader responsibilities

The analyzed custom loader performs HTTP byte-range requests against a configured list of CDN URLs. A separate data-source layer resolves the custom media URI, tracks the byte position, serves locally buffered data, and requests more range data when the buffer is exhausted.

The media-loading coroutine reuses or creates the loader resource, resolves the custom URI, resets transfer statistics, builds the media source, applies initial position and volume/play intent, and prepares the player.

## 2. CDN selection and failover

The observed CDN behavior is a sticky-success strategy with sequential fallback:

1. Read the configured CDN URL list.
2. Start with the endpoint index that most recently succeeded.
3. Send an HTTP GET with a `Range: bytes=start-end` header.
4. If the request fails or returns an unacceptable status, try another configured endpoint.
5. When an endpoint succeeds, remember its index for the next range request.

This is not evidence of simple round-robin selection. The most recently successful endpoint is preferred for subsequent requests, while failures trigger fallback through the list.

If every configured endpoint fails, the loader throws an `IOException` containing the media identifier and the last failure details. The observed terminal message was of the form “every CDN URL failed”.

## 3. HTTP response handling

The loader accepts:
- `200 OK`
- `206 Partial Content`

A 206 response is the expected partial-content response. When a server returns 200 and has ignored the Range request, the loader extracts the requested byte range locally.

Other response statuses are treated as request failures and cause the loader to try another configured CDN endpoint.

The request operation is wrapped with a **30,000 ms timeout** in the analyzed path. This is an observed operation timeout; it should not be treated as a guarantee about total playback startup or end-to-end stream duration.

## 4. Preloading and cache

The analyzed loader preloads up to two initial range chunks when available. Successfully fetched chunks are held in a concurrent cache. The data-source layer checks this cache before issuing another network request, consumes cached entries, and removes them after use.

Preloading and normal playback share the same loader/resource path.

## 5. Independent implementation direction

For Spotify REA, define an explicit streaming boundary:

- `MediaRequest`: media identifier, URI, requested byte range, and relevant headers.
- `EndpointSelector`: chooses the preferred endpoint and records successful endpoints.
- `RangeDataSource`: reads bytes and exposes normal Media3 DataSource semantics.
- `ChunkCache`: bounded cache with clear ownership and eviction rules.
- `TransferObserver`: records bytes, elapsed transfer time, response status, and endpoint outcome.

Use Media3's supported DataSource interfaces rather than rebuilding the playback engine around reverse-engineered internals. Make timeouts, cache size, fallback policy, and concurrency configurable and covered by tests.

## 6. Test cases to add

- Preferred endpoint succeeds and remains preferred.
- Preferred endpoint fails and the next configured endpoint succeeds.
- All endpoints fail and the final exception preserves useful cause information.
- Server returns 206 with the requested data.
- Server returns 200 and range extraction is correct.
- Unexpected status triggers endpoint fallback.
- Cached initial chunks are consumed once and then removed.
- Concurrent reads do not corrupt range positions or cache ownership.
- Timeout produces a controlled I/O failure.

## 7. Boundaries of the evidence

The exports confirm network-level CDN fallback inside the custom loader. They do **not** establish the full Media3 LoadErrorPolicy, retry count/delay after the custom loader exhausts its endpoints, or application-level automatic reload after a terminal player error. See [Error recovery](error-recovery.md).

## 8. Implemented endpoint-ordering foundation

Spotify REA now has a small, independently implemented policy in `:core:streaming`:

- configured HTTPS endpoints are tried in their declared order until a caller records a successful endpoint;
- the most recently successful endpoint is then preferred, with the remaining endpoints retained as sequential fallbacks;
- failed attempts do not alter preference; only an accepted success does;
- endpoint IDs must be unique and endpoints must be absolute HTTPS URIs.

The policy deliberately does not perform network I/O. The future Media3 data-source adapter must own request timeouts, HTTP status/range validation, cancellation, retry limits, and transfer metrics. Unit tests cover initial order, sticky success, preference replacement, reset, unknown IDs, duplicate IDs, and rejection of non-HTTPS endpoints.

This is a clean-room implementation of a general endpoint-selection pattern observed in the analyzed APK. It does not reuse Spotify code, private endpoints, or proprietary behavior.
