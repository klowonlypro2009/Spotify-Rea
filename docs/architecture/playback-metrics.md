# Playback metrics

**Status:** research baseline; exact field semantics should be validated against implementation tests.

## 1. Metrics exposed by the analyzed engine

The analyzed metrics value object reports these fields:

| Field | Meaning supported by current analysis |
|---|---|
| `totalBytes` | Total bytes counted by the custom loader. |
| `firstBytesLatencyMs` | Time to the first qualifying non-preload response, as tracked by the loader. |
| `initialBufferingMs` | Startup-related initial buffering duration. |
| `stalls` | Count of rebuffer/stall events. |
| `stalledMs` | Accumulated rebuffer duration. |
| `maxStalledMs` | Longest recorded rebuffer interval. |
| `seekRebufferingMs` | Seek-related accumulated timing. The observed timing starts at seek request and ends at seek completion; it may include more than buffering. |
| `bandwidthAvgBps` | Average throughput derived from loader byte and transfer-time counters. |
| `segmentsFetched` | Count of qualifying fetched segments/ranges. |

The metrics object exposes these names in its string representation. The table describes only what the current analysis supports; do not assume these match a third-party analytics provider's definitions.

## 2. Average bandwidth calculation

The analyzed calculation is:

```text
averageBps = totalBytes * 8000 / accumulatedFetchTimeMs
```

This converts bytes transferred over milliseconds into bits per second.

The result is an average over the loader's accumulated qualifying transfer time. It should not be described as a continuous instantaneous network speed measurement.

## 3. Timing distinctions

Keep these measures separate:

- **First qualifying response latency:** a loader/network observation.
- **Initial buffering:** a playback startup measure.
- **Rebuffer duration:** time spent in buffering after playback has begun.
- **Seek request-to-completion:** elapsed wall-clock time between seek initiation and seek completion callback.

In particular, seek request-to-completion time is not proven to be pure network rebuffer duration.

## 4. Counter groups observed

The analyzed engine tracks separate values for:
- startup-related initial buffering;
- active buffering start timestamp;
- rebuffer count;
- accumulated rebuffer duration;
- maximum rebuffer duration; and
- seek-related accumulated timing.

The custom loader separately tracks total bytes, accumulated transfer duration, qualifying segment count, and first qualifying response latency.

## 5. Spotify REA metrics model

Use a typed metrics model with explicit units and lifecycle boundaries. Recommended groups:

- `TransferMetrics`: bytes, request count, successful range count, response latency, transfer duration, endpoint failures.
- `PlaybackMetrics`: startup duration, rebuffer count, total rebuffer duration, maximum rebuffer duration, ended/completed state.
- `SeekMetrics`: seek count and request-to-completion duration; label the measure precisely.
- `SessionMetrics`: session identifier, media identifier, start/end timestamps, and termination reason.

Do not combine preload bytes and playback bytes without retaining a way to distinguish them. Make counter reset boundaries explicit for each media item and playback session.

## 6. Validation tests

- Byte totals across multiple range reads.
- Preload transfer metrics separated from playback reads.
- First-response latency excludes preload responses when that is the intended definition.
- Average throughput handles zero elapsed time safely.
- Startup buffering and rebuffering are counted separately.
- Maximum stall is updated only when a longer stall completes.
- Seek timing is labeled request-to-completion, not network-only.
- New sessions reset only the counters owned by that session.
