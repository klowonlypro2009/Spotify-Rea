# Device playback validation

**Status:** checklist prepared; no physical-device or emulator test has been recorded yet.

Use this checklist after installing the `spotify-rea-debug` APK artifact from a successful GitHub Actions run.

## Test device record

Record the following before testing:

- Device model:
- Android version / API level:
- Spotify REA app version:
- Build / Git commit:
- Audio file format:
- Result and notes:

## Home feed visual density

- [ ] Confirm empty album, playlist, and recently-added shelves use compact horizontal action rows rather than tall explanatory cards.
- [ ] Confirm each empty-state action opens the correct destination or picker and the full row has an accessible label.
- [ ] Confirm long empty-state subtitles wrap without clipping on a narrow portrait screen.

## Search Browse all artwork

- [ ] Confirm all six category cards show distinct geometric artwork and no Unicode placeholder glyphs.
- [ ] Confirm art stays inside each rounded card on narrow portrait screens and does not cover the category label.
- [ ] Confirm Recently added, Music, Artists, Albums, Playlists and Local files open their correct local-library destinations.
- [ ] Confirm card focus, TalkBack labels and full-card taps remain usable.

## Now Playing screen

- [ ] Confirm the compact artwork size and tighter Now Playing layout on a narrow portrait device; empty-state art must not dominate the screen.
- [ ] Confirm disabled transport controls remain readable without looking active when the queue is empty.

- [ ] Confirm the Now Playing card fits without horizontal clipping on the smallest supported portrait screen.
- [ ] Rotate to landscape and confirm the card and controls remain reachable by scrolling.
- [ ] Confirm embedded cover art fills the rounded artwork area without distortion or stale images during rapid track changes.
- [ ] Confirm missing/invalid artwork displays the centered placeholder without clipping.
- [ ] Confirm title, artist, and album remain centered, readable, and truncated safely for long metadata.
- [ ] Confirm seek progress, elapsed/total time, and Playing/Buffering/Ready status remain legible while playback changes.
- [ ] Confirm Play/Pause, Previous, Next, Shuffle, Repeat, and Stop controls have visible pressed/focus feedback and correct behavior.
- [ ] Import a UTF-8 `.lrc` file for the selected local track and confirm the lyrics persist after Activity recreation and app restart.
- [ ] Confirm tapping a displayed lyric line seeks to its adjusted timestamp and the highlighted line follows playback.
- [ ] Open fullscreen lyrics and confirm the complete LRC line list appears without freezing for a large file.
- [ ] Confirm the fullscreen list highlights the current line and scrolls only when the active line changes.
- [ ] Tap a line in fullscreen and confirm playback seeks to the adjusted timestamp while preserving paused/playing state.
- [ ] Close fullscreen lyrics and confirm Now Playing still shows the same track and offset; switch tracks while fullscreen is open and confirm the stale lyric view closes.
- [ ] Rotate or recreate the Activity while fullscreen lyrics is open; confirm it dismisses safely without a crash.
- [ ] Use the −250 ms and +250 ms lyric sync controls; confirm the displayed active line moves earlier/later relative to playback.
- [ ] Use Reset and confirm the original LRC timing is restored.
- [ ] Set different timing offsets for two tracks, switch between them, and confirm each offset is restored independently after app restart.
- [ ] Test BOM, metadata tags, positive/negative offsets, out-of-order timestamps, repeated timestamps on one line, and Unicode lyrics.
- [ ] Confirm malformed or over-limit files show an error without crashing; confirm another track's lyrics are never overwritten when playback changes during an import.

- [ ] Confirm the queue and library panels appear below Now Playing and remain usable after scrolling.
- [ ] Use TalkBack to verify the artwork description, seek control, and all transport controls have meaningful accessible labels.

## Local file playback

- [ ] Launch Spotify REA without a crash.
- [ ] Choose an audio file through the system document picker.
- [ ] Confirm a file with embedded tags displays its embedded title, artist, and album.
- [ ] Confirm a file with embedded cover art displays the artwork.
- [ ] Confirm files without tags/artwork fall back to the filename and placeholder artwork without a crash.
- [ ] Confirm rapid track skipping does not display stale metadata or cover art from the previous track.
- [ ] Confirm the player reaches Ready/Playing.
- [ ] Confirm elapsed time advances.
- [ ] Confirm total duration is shown for a finite local file.
- [ ] Drag the seek bar to an earlier position and confirm playback seeks.
- [ ] Drag the seek bar near the end and confirm playback continues from that point.
- [ ] Pause, wait several seconds, and confirm elapsed time stops.
- [ ] Resume and confirm elapsed time advances again.
- [ ] Stop and confirm the selected item and progress are cleared.
- [ ] Select a second file and confirm the first item is replaced.
- [ ] Select multiple audio files in one picker session and confirm all are queued.
- [ ] Confirm the queue label shows the current track position (for example, Track 2 of 3).
- [ ] Use Next and Previous to move through the selected tracks.
- [ ] Confirm playback automatically advances to the next selected item when a track ends.
- [ ] Confirm Next is disabled at the end of the queue and Previous is disabled at its beginning.
- [ ] Start one file, then use Add files to queue to append another; confirm the current track continues uninterrupted.
- [ ] Let a queue finish, append another file, and confirm playback starts at the first newly appended item.
- [ ] Toggle Shuffle and confirm playback order follows the shuffled queue.
- [ ] Cycle Repeat off, Repeat all, and Repeat one, confirming the expected end-of-queue behavior.

## Activity and background lifecycle

- [ ] Start playback and press Home. Confirm audio continues.
- [ ] Return to the app. Confirm the current item and position are reflected.
- [ ] Lock the device while playing. Confirm audio continues.
- [ ] Confirm Android's media controls show the embedded track title, artist, and album where supported.
- [ ] Confirm Android's media controls show embedded cover art where supported.
- [ ] Background the Activity immediately after starting a track and confirm the service still enriches the system media metadata.
- [ ] Pause and resume from the system media controls.
- [ ] Use Bluetooth headset/car media buttons for Play/Pause, Next, and Previous; record behavior on A2DP and, where supported, LE Audio devices.
- [ ] Connect and disconnect Bluetooth audio while playing; confirm Android/Media3 selects the expected route without REA forcing an output device.

- [ ] Use the system media controls to skip to the next and previous queued items.
- [ ] Swipe the activity away from Recents while playing. Record whether audio continues as expected.
- [ ] Reopen the app and confirm it reconnects to the existing session.

Do not use Force Stop for the ordinary background-playback check; Android intentionally terminates app services after Force Stop.

## Audio route and focus

- [ ] Start playback through wired headphones or a headset.
- [ ] Disconnect the headset. Confirm playback pauses instead of unexpectedly continuing through the speaker.
- [ ] Reconnect headphones and resume.
- [ ] Start another app that requests audio focus. Record whether Spotify REA pauses or ducks as expected.
- [ ] Return audio focus and resume playback if appropriate.

## Error and edge cases

- [ ] Select a supported audio file with a long duration and verify the time display uses hours when needed.
- [ ] Select an unsupported or unreadable file and confirm the app reports an error without crashing.
- [ ] Try a provider that does not allow persistable URI permission; confirm playback still works for the available grant lifetime.
- [ ] Rotate the device during playback if auto-rotation is enabled.
- [ ] Leave the app idle, then return and confirm the service connection is healthy.

## Report a failure

For reproducible issues, record:
- Exact steps and expected result.
- Actual result.
- Device model and Android version.
- App version or commit SHA.
- Relevant Logcat excerpt with private file paths and identifiers removed.

Do not upload private audio files, account tokens, or personally identifying media metadata to the public repository.

## Queue panel and editing

- [ ] Open the queue panel and confirm every queued track appears in playlist order.
- [ ] Confirm the current track is visibly highlighted and the highlight follows track transitions.
- [ ] Tap a different queue row and confirm playback switches to that track.
- [ ] Move a middle item up and down; confirm playback continues and the row order updates.
- [ ] Confirm the first item cannot move up and the last item cannot move down.
- [ ] Use **Play Next** on tracks before and after the current item; confirm the chosen track becomes the immediate next item and current playback is not interrupted.
- [ ] Confirm Play Next and manual reorder controls are disabled while shuffle is active.
- [ ] While the queue changes from another controller or a second app surface, tap a row or finish a drag; confirm the live track identity is used and no unrelated item is played, moved, or removed.

- [ ] Remove an upcoming item and confirm the remaining queue order is correct.
- [ ] Remove the current item and confirm Media3 advances or clears the queue consistently.
- [ ] Remove the final item and confirm the queue panel shows the empty state.
- [ ] Enable shuffle and confirm manual reorder controls are disabled while play/remove remain usable.
- [ ] Disable shuffle and confirm manual reorder controls become available again.

## Local library and saved playlists

- [ ] Import multiple files into the library without starting playback.
- [ ] Confirm files selected for playback are also remembered in the library.
- [ ] Close and reopen the app; confirm imported tracks remain listed.
- [ ] Create a playlist and confirm its name remains after restarting the app.
- [ ] Save the current queue to a playlist and confirm track order is retained.
- [ ] Play a saved playlist and confirm all items load in order.
- [ ] Append a saved playlist to an active queue without interrupting the current track.
- [ ] Delete a playlist and confirm the library audio entries remain.
- [ ] Test a provider whose persisted URI permission has been revoked and confirm a clear playback error rather than an app crash.

## Library search and playlist editing

- [ ] Search by part of a track filename and confirm only matching tracks are shown.
- [ ] Search by part of a playlist name and confirm the playlist appears.
- [ ] Search by a track name contained in a playlist and confirm that playlist appears too.
- [ ] Open a playlist editor, move tracks up/down, and confirm the order survives app restart.
- [ ] Remove a track from a playlist and confirm it remains in the main library.
- [ ] Rename a playlist and confirm the new name survives app restart.
- [ ] Try removing the first and last tracks and confirm the playlist remains valid.


## Metadata indexing and playback recovery

- [ ] Import files with embedded title, artist, album, and cover art; verify indexing does not block the interface.
- [ ] Confirm files without tags remain searchable by filename.
- [ ] Search by artist and album, then open each browse group.
- [ ] Confirm cached cover art appears in library rows after app restart.
- [ ] Start a multi-track queue, seek into a track, enable shuffle/repeat, then close/reopen; verify queue, item, position, and modes restore.
- [ ] Confirm previous play/pause intent is reflected after Activity reconnection.
- [ ] Terminate service without Force Stop and use a Bluetooth/media-button control to request resumption.
- [ ] Revoke a persisted document URI permission and confirm a playback error rather than an app crash.
- [ ] Verify System UI resumption separately; MediaLibraryService is not implemented.


## Public MusicBrainz catalog search and detail pages

- [ ] Search public catalog for a query returning more than 20 results; confirm the displayed count and Load more control.
- [ ] Load a second page; confirm it appends after existing results without replacing or duplicating the first page.
- [ ] Continue to the last page; confirm no extra empty-page control appears after the result count is reached.
- [ ] Trigger a temporary network failure during page loading; confirm Retry fetches only the failed page and preserves earlier results.
- [ ] Change the query or catalog entity type while a request is in flight; confirm stale results do not overwrite the new search.
- [ ] Open artist and album detail pages; confirm Back returns to search and metadata-only tracks are not offered as playable queue items.
- [ ] Repeat the test on a slow connection and confirm the interface remains responsive while the provider's one-request-per-second throttle is observed.

- [ ] Open a public recording search result; confirm duration and ISRC identifiers appear when supplied.
- [ ] Confirm associated release versions show date/country/status when available and open the correct MusicBrainz release page.
- [ ] Confirm recording details remain informational only and never become playable queue entries.

- [ ] Confirm a recording with no ISRCs or associated releases still displays a clean detail page without blank metadata rows.
- [ ] Confirm a recording with many associated releases displays no more than the provider-linked entity limit and shows the full-record link.

- [ ] On a recording detail page, compare suggested local-file candidates against known correct and incorrect files; confirm ranking and confidence labels are sensible.
- [ ] Confirm title-only metadata does not create a suggested match and unrelated titles are excluded.
- [ ] Tap a suggested file, cancel confirmation, and verify playback does not start.
- [ ] Confirm the explicit Play local file action starts only the chosen URI and leaves the recording metadata non-persistent.
- [ ] Confirm matching suggestions never rewrite embedded tags or local library metadata.

- [ ] Confirm the heuristic scores are presented as estimates, not as exact match probabilities or verified identities.

- [ ] Drag a queued track to an earlier and later position; confirm the displayed order and playback order agree.
- [ ] Try dragging onto itself and outside the list; confirm no item is lost or duplicated.
- [ ] Confirm drag is disabled while shuffle is active and the existing up/down controls remain available when shuffle is off.
- [ ] Reorder multiple queue items, then restart the playback service/app and confirm the saved queue order and current-track position restore exactly.
- [ ] Confirm the active track remains the active track after moving another item around it.

- [ ] Confirm queue drag-and-drop does not interfere with scroll gestures in a long queue and works on both gesture and three-button navigation devices.

- [ ] Confirm playlist rows show 2×2 local artwork collages where cover art exists, with neutral placeholders for missing artwork.
- [ ] Confirm long playlist names remain readable with Play and overflow options on a narrow portrait display.
- [ ] Confirm overflow options still add to queue, edit, rename, and delete (with confirmation) correctly.

- [ ] With at least 50 saved playlists, open the Playlists view and confirm collage rendering remains responsive and does not repeatedly reload the library snapshot.

- [ ] Open and switch between recording details with a large local library; confirm the screen remains responsive and stale match suggestions never appear on the wrong recording.

- [ ] On a short-height phone, confirm the Now Playing cover scales down and play/pause, seek, speed, shuffle and repeat controls remain reachable without being clipped.
- [ ] Repeat in landscape and with increased font/display size; confirm the page scrolls naturally and the queue remains collapsed until opened.

- [ ] Open Settings from Home, Library and Now Playing; confirm the correct source page is restored by the header Back action and system Back.
- [ ] Confirm every playback row opens its existing dialog, and large font scaling keeps Settings rows readable and scrollable.
- [ ] Confirm the mini-player remains visible while Settings is open during playback.
