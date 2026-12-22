# Local synced lyrics

Spotify REA supports optional, user-imported LRC lyrics for local audio tracks.

## Behavior

- The Now Playing screen offers an **Import synced lyrics (.lrc)** action when a local track is selected.
- The selected file is parsed on a worker thread and copied into the app's private files directory.
- The storage key is a SHA-256 digest of the local media URI; the original URI is not used as a filename.
- Playback position is matched to the last LRC line timestamp at or before the current player position. The UI refreshes with the playback progress loop and displays a small surrounding window of lines.
- Lyrics are local-only. No provider lookup, network request, upload, or external lyrics service is implemented.

## Input and resource limits

- UTF-8 LRC text, with an optional UTF-8 BOM.
- Maximum file size: 256 KiB.
- Maximum parser source length: 256,000 characters.
- Maximum line count: 10,000.
- Timestamps are normalized to milliseconds; malformed or overflowing values are rejected.
- The parser understands standard line timestamps, repeated timestamps on one line, common metadata tags, and a bounded `[offset:]` adjustment.
- Word-level enhanced LRC karaoke tags are not interpreted; text after the line timestamp is displayed as plain line text.

## Validation boundaries

Parser and timeline behavior are covered by JVM unit tests. Storage and UI still require device testing across document providers, URI permission behavior, orientation changes, and seek/track transitions.
