# Background playback and media session

**Status:** service/session, local multi-item queue, append, shuffle, repeat, queue editing, Activity-side Now Playing presentation, and service-owned MediaSession metadata/artwork enrichment implemented; CI and physical-device validation status are tracked separately.

## Ownership model

Spotify REA uses one playback engine owned by the Android `PlaybackService`.

- `PlaybackService` extends Media3 `MediaSessionService`.
- The service creates `Media3PlaybackEngine` and builds a `MediaSession` around the engine's `Player` interface.
- `MainActivity` is a client. It connects to the service with a `SessionToken` and `MediaController`.
- The activity sends commands through the controller; it does not create or release the player.
- On activity stop, the activity releases its controller connection. If playback is ongoing, the service can remain alive and continue playback.
- When the service is destroyed, it releases the player engine and media session.

This follows the Media3 service/session ownership model. See the official [background playback guide](https://developer.android.com/media/media3/session/background-playback) and [MediaController API reference](https://developer.android.com/reference/androidx/media3/session/MediaController).

## Current app interaction

The first screen supports:
- Opening an audio document from device storage using the Android document picker.
- Loading the selected content URI into the media controller.
- Opening one or multiple audio documents in a single selection.
- A Media3 playlist containing the selected items in the order returned by the document picker.
- Play/pause, stop, previous, next, shuffle, and repeat actions through the session player.
- Appending selected audio files to the current queue without replacing or restarting the current item. If the current queue had already ended, the newly appended range is explicitly selected and started.
- A queue-position label that reflects the active media-item index.
- A Now Playing presentation that renders the current MediaItem's title, artist, album, and cover art.
- A service-owned metadata resolver that reads embedded tags/artwork off the main thread and updates the active MediaItem. This keeps the MediaSession's current metadata accurate even when the Activity is backgrounded.
- Embedded artwork is downsampled and JPEG-compressed to a maximum 512 KiB payload before it is attached to session metadata.

The app attempts to persist read permission for document URIs when the provider supports it. It does not scan the user's library or request broad storage permissions.

A private on-device library stores imported document references and display names in app-private preferences; it does not copy or upload audio files. Saved playlists contain ordered URI references to library items. Users can play a playlist, append it to the active queue, add the current queue to a playlist, and delete playlists without deleting source audio.

## Audio focus and route changes

The ExoPlayer builder is configured with:
- Media usage and music content type audio attributes.
- Built-in audio-focus handling enabled.
- Automatic pause when audio is rerouted from a headset to the device speaker.

The implementation relies on Media3's supported player behavior rather than adding a second competing Android audio-focus manager.

The service updates metadata on the active MediaItem rather than constructing a separate notification. Media3's default session notification consumes current-item metadata; on Android 13 and later, System UI media notifications are populated from the MediaSession. See the [Media3 background playback guide](https://developer.android.com/media/media3/session/background-playback) and [Player.replaceMediaItem reference](https://developer.android.com/reference/androidx/media3/common/Player#replaceMediaItem(int,androidx.media3.common.MediaItem)).

## Manifest requirements

The app declares:
- `FOREGROUND_SERVICE`
- `FOREGROUND_SERVICE_MEDIA_PLAYBACK`
- A service with `foregroundServiceType="mediaPlayback"`
- The Media3 `MediaSessionService` intent action

The service is exported to allow system/external media controllers to connect. The session currently uses Media3's default controller connection behavior; any future custom commands or stricter controller policy must be designed without blocking legitimate system media controls.

## Lifecycle rules

1. The service creates the player before creating the session.
2. The session receives the same player instance owned by the playback engine.
3. The activity connects/disconnects only a controller, never the player itself.
4. Service destruction closes the playback engine and releases the session.
5. A source change is sent through the controller to the service-owned player.
6. The service resolves embedded tags for the active local item off the main thread, then updates its MediaItem metadata with `Player.replaceMediaItem` when the item is still current.
7. The player handles audio focus and noisy-route pause behavior.

## Not yet implemented or verified

- Device-tested playback while the app is in the background.
- Lock-screen and notification presentation on multiple Android versions.
- Playback resumption after the service is killed.
- Automatic discovery of all device audio files; library contents are limited to files the user explicitly imports or plays through the document picker.
- Database-backed metadata indexing/sorting and automatic artist/album grouping. Search currently covers saved display names and playlist names; playlist content can be edited and reordered.
- Physical-device confirmation that Android's notification and lock-screen controls display the enriched title, artist, and artwork on supported Android versions.
- Audio-focus edge-case tests and headset unplug instrumentation tests.

The implementation is committed but should not be called device-verified until tested on a physical Android device or emulator with an audio file.

## Queue editing in the Activity

The queue panel reads each row from the connected `MediaController`, so playlist changes and current-item transitions are reflected by the player listener rather than a local mirrored queue. Selecting a row uses the player command for seeking to a media item. Move and remove actions are enabled only when `COMMAND_CHANGE_MEDIA_ITEMS` is available. Since the panel displays underlying playlist order, move controls are disabled while shuffle mode is enabled; this avoids presenting playlist indices as the active shuffled traversal order. Device testing must still verify behavior for removal of the currently playing item and for service/controller reconnection.


## Persisted queue and service resumption

The service periodically stores the local URI queue, current queue index and position, shuffle/repeat modes, and previous play intent in app-private preferences. Audio files are not copied. When an Activity reconnects to a newly created service with an empty player, it can rebuild the queue and restore the previous position and play/pause state.

A Media3 `MediaSession.Callback.onPlaybackResumption` implementation and `MediaButtonReceiver` support explicit Bluetooth/media-button resumption after service recreation. Android's dedicated System UI playback-resumption notification requires a MediaLibraryService; the app currently uses MediaSessionService and does not claim that particular notification surface. Resumption depends on the original document URI grants remaining valid.

The snapshot is updated on player events, every five seconds, and during service destruction. The service distinguishes its initial empty state from an empty transition after a queue has been loaded, so service startup does not erase the last snapshot while an intentional queue clear does.


## Smart Shuffle cycle

The in-app Smart Shuffle command is handled by the playback service, not by a second Activity-owned queue. The service installs a randomized Media3 `ShuffleOrder` whose first index is the currently playing item and whose remaining indices form a complete permutation. The current item continues uninterrupted; every other queue entry is visited once before the traversal wraps. Repeat Off ends after one pass; Repeat All repeats the traversal.

The service snapshot stores the full shuffle index order in playback snapshot v2, not merely the enabled flag. On service resumption, the saved order and current index are remapped to the restored queue and reapplied before playback continues. Legacy v1 snapshots have no saved permutation, so the engine creates a new cycle anchored at the restored current item. Activity-side queue restoration passes its saved order to the same service command.

If queue membership or underlying queue order changes while shuffle is active, the engine deliberately starts a new complete cycle from the current item; this prevents stale queue indexes from being applied after a drag, insert, or remove. Media3 continues to own queue insertion, removal, traversal, and repeat behavior. Full-cycle and edit semantics still require physical-device validation.
