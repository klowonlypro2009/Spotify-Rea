# Playback engine architecture

**Status:** research baseline; implementation design remains open.

This document captures the playback lifecycle and event flow observed during the Orpheon analysis. It is a behavioral reference for an independent implementation, not a source-code port.

## 1. Execution model

The analyzed engine creates a dedicated `engine-player` HandlerThread and a Handler for player work. Tasks are dispatched through a coroutine/task-channel path so playback operations are serialized around the player execution context.

Observed task dispatch includes:
- Play task: sets the engine's play-intent flag.
- Pause task: clears the play-intent flag.
- Stop task: invokes the player stop path and clears the current media items.

The task discriminator values seen in the analyzed task class were 0 for play, 1 for pause, and 2 for stop. These are research identifiers, not API names to carry into this project.

## 2. Stop versus full release

The analysis distinguishes stopping playback from shutting down the engine.

### Stop path

The stop operation:
1. Stops the player.
2. Clears the player media-item range.
3. Clears the active loader reference.
4. Resets playback state.
5. Releases registered resources.
6. Clears the resource registry and URI-to-loader lookup map.

The observed stop path does **not** itself establish that the player instance or its execution thread is destroyed.

### Full engine shutdown

The separate shutdown path:
1. Releases registered resources and clears their registry.
2. Releases the DRM manager.
3. Tears down the player.
4. Safely quits the player thread.
5. Closes the task channel and cancels the coroutine scope.

**Design implication:** the independent player should define separate, testable operations for stopping a session and releasing the playback engine. Resource cleanup should be idempotent and should not depend on UI lifecycle callbacks being called in a particular order.

## 3. Playback state and callbacks

The analyzed listener handles the familiar ExoPlayer playback states:
- `BUFFERING` (state 2)
- `READY` (state 3)
- `ENDED` (state 4)

It also tracks buffering intervals/counts, initial readiness timing, end position, and completion events.

A separate player-error callback extracts error details, removes a scheduled callback, clears a playback-state reference, and emits an error event with the current position. The callback itself did not establish an automatic player-level reload or retry.

Audio-focus loss and becoming-noisy events are also handled. These events clear play intent and report a reason through a callback.

## 4. Event flow

A central dispatcher emits playback events. Error events bypass the ordinary event-suppression counter; other events are delivered only when that counter is zero.

Observed event families include:
- Playing with current position
- Paused with current position
- Buffering
- Position update
- Seek completed
- Playback ended
- Loaded duration
- Playback error

A state-derivation method emits Playing, Paused, or Buffering only when the derived state changes.

While an active resource exists and the player is actually playing, a position ticker reads the current position, emits a position event, and reschedules itself after **250 ms**.

A consumer coroutine maps those events into the application playback state. This separates player callbacks from the application-facing state model.

## 5. Operation suppression and seek timing

The analysis found an in-flight operation counter used to suppress ordinary event delivery while load/play setup work is active. The counter is decremented on both the successful and exceptional paths in the observed worker coroutine.

Seek initiation records a wall-clock timestamp and marks a seek as pending. When the seek-complete callback arrives, the engine adds the elapsed wall-clock time to a seek-related accumulator and emits a seek-completed event containing the current position.

**Caution:** this elapsed time is request-to-completion time. It is not proven to be pure network rebuffering time.

## 6. Independent implementation direction

For Spotify REA, keep the following concepts separate:

- **Playback controller:** play, pause, seek, stop, and release commands.
- **Player adapter:** wraps Media3 and translates callbacks into domain events.
- **Playback state store:** owns the current item, position, duration, and state.
- **Event stream:** delivers state changes, position updates, completion, and errors.
- **Resource/session manager:** owns data sources, active sessions, and cleanup.
- **Audio-focus coordinator:** handles focus changes and noisy-route events.

Do not reproduce the analyzed class names, obfuscated identifiers, or implementation structure mechanically. Use idiomatic Kotlin interfaces and lifecycle-aware components.

## 7. First-party feature lifecycle integration

The playback module now has an explicit, opt-in feature host:

- `PlaybackFeatureResolver` maps stable capability IDs to factories registered by this app. It does not scan classes, inspect bytecode, or hook another process.
- `PlaybackFeatureHost` resolves the enabled capability list, fails fast if an enabled capability is unavailable, and initializes features in configured order.
- The host shuts features down in reverse order. Initialization failure rolls back attempted features; shutdown attempts all feature cleanup callbacks.
- `PlaybackDiagnosticsFeature` is registered by default when no custom host is supplied. It observes app-owned Media3 state changes, item transitions, and player errors; counters are process-local, thread-safe, and retain no track metadata or URIs. Its listener is detached before the player is released.
- `Media3PlaybackEngine` accepts an optional host. It starts the host during engine construction and closes it before releasing ExoPlayer. If feature startup fails, the player is released before the construction failure is rethrown.
- The default engine constructor remains unchanged for callers that do not opt into feature modules.

This is lifecycle plumbing only; it does not imply that any optional capability is implemented or enabled by default. Feature factories and their resources remain first-party Spotify REA code.

The engine also exposes an app-facing queue API backed directly by Media3:

- `setQueue` replaces the queue, validates the requested start index and position, and supports an explicit empty-queue reset.
- `addToQueue` appends items without disturbing the current queue.
- `removeQueueItem` validates the requested index before removal.
- `moveQueueItem` uses `QueueEditPolicy` to reject invalid and no-op moves.
- `queueSummary` returns a display-safe item count and current index through `QueueSummary`.
- `queueSnapshot` returns immutable, ordered `QueueItemSnapshot` values with stable media IDs, display metadata, artwork URI strings, and a current-item flag; it does not expose mutable `MediaItem` instances.
- `moveQueueItemUp` and `moveQueueItemDown` provide boundary-checked one-step reorder controls through `QueueEditPolicy`.
- `PlaybackQueueSnapshot` enforces contiguous indexes and consistent current-item metadata, with a canonical empty snapshot.

Queue edits are applied to the player rather than mirrored in a second mutable list, avoiding divergence between UI state and Media3's timeline.

### MediaSession ownership and UI synchronization

- `PlaybackService` owns the `Media3PlaybackEngine` and supplies its `sessionPlayer` to `MediaSession`; the Activity connects through a `MediaController` and never owns a second player.
- The service's player event listener persists queue URI order, current index, position, repeat mode, play intent, and the Smart Shuffle traversal. Snapshot writes are also performed periodically and during service teardown.
- Playback resumption remaps saved queue indexes after unavailable document URIs are filtered, preserving the current position and valid shuffle traversal when possible.
- The Activity now renders player chrome and queue controls from the consolidated Media3 `onEvents` callback. Track presentation remains tied to item-transition and metadata callbacks, so system media controls and app-side queue edits converge on the same controller state.
- Queue snapshots defensively copy their input and expose an unmodifiable list. This prevents both mutation through the original list and mutation through a cast of the exposed read-only Kotlin list.
- The queue UI continues to use MediaController's live playlist as its source of truth; drag, move, remove, and select operations are issued to that controller and reflected back through Media3 events.


## 8. Open questions

- Exact sequencing and concurrency guarantees for all task types need a targeted re-check before implementation.
- The complete semantics of the event-suppression counter need confirmation under overlapping loads.
- The Media3 load-error policy and retry configuration were not established by the exports reviewed so far.
- DRM configuration and licensing behavior must be designed around supported provider APIs and valid licenses.
