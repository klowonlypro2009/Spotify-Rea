# Local synced lyrics

## Scope

Spotify REA supports user-imported, timestamped LRC files for local tracks. It does not fetch lyrics from Spotify, scrape lyrics websites, or call a provider API. The user supplies the .lrc file and explicitly links it to the currently selected local track.

## Import and storage

- Import is available from the Now Playing panel.
- The picker opens for the current local track; the selected LRC is parsed before it is saved.
- Filename lookup and file reading run on a worker thread. REA uses the picker’s temporary read grant only and does not retain a persistent permission to the source document because its text is copied into private app storage.
- Source size is limited to 256 KiB. The parser caps physical source lines and expanded timed lyric entries at 10,000 each, and rejects files with no timestamped lines.
- The raw LRC text is stored under the app's private files directory. The filename is a SHA-256 hash of the local track URI; the lyric text is not placed in shared storage or uploaded.
- A different local media URI has a different lyrics record. Moving a file or importing the same recording under a different URI does not automatically match existing lyrics.

## LRC model

LrcParser handles line timestamps in mm:ss.xx format with one, two, or three fractional digits; multiple timestamps on a single line; title, artist, album, by, offset, and additional metadata tags; positive/negative offset adjustment clamped to ten minutes; out-of-order source timestamps (stably sorted); and empty/duplicate lyric lines without merging repeated lines. Unrepresentable raw timestamps are rejected; an offset addition that would overflow saturates to Long.MAX_VALUE rather than wrapping into a negative time.

LyricTimeline.currentIndex uses binary search to find the last line whose timestamp is at or before the Media3 current position. MainActivity refreshes on the existing progress update and displays a five-line rolling window, emphasizing the active line. Each line is tappable and seeks the player to its adjusted timestamp. Seeking therefore updates the visible line without a separate timing clock.

The Now Playing panel also exposes per-track manual timing calibration in 250 ms steps. Negative values move displayed/seek timestamps earlier; positive values move them later. Reset returns to the LRC file's own timing. The manual adjustment is bounded to ±10 minutes, combined with the parser-applied LRC offset using saturating arithmetic, and persisted separately from the source lyrics under a hashed track-URI key in private SharedPreferences. A separate track keeps its own calibration. Lyrics are loaded/imported on a background executor, with request IDs preventing stale loads from overwriting the current track.

## Current limits

- This is whole-line highlighting, not word/syllable or per-character karaoke timing.
- No automatic title/artist matching is performed.
- Translation and romanization are not implemented.
- Lyrics are available only for the current media URI after the user imports a matching LRC file.
- Lyrics are available both inline in Now Playing and in a dedicated fullscreen reader. The fullscreen reader uses a recycled ListView for large LRC files, highlights the current line, scrolls when the active line changes, and supports tapping any line to seek.
- Physical-device tests are still needed for timing/scroll behavior in both surfaces, fullscreen large-list responsiveness, font scaling, rotation, and activity/track transitions.

## Relationship to APK research

The supplied APK contains a dedicated fullscreen music-lyrics route and legacy/V3 lyric response models with line timing, segment/character timing fields, language/RTL data, translations and provider metadata. It separately contains podcast/transcript/read-along models. REA adopts only the general user-facing idea of synchronized line display through a clean-room local-file workflow; it does not port the models, endpoints or copyrighted lyric payloads.
