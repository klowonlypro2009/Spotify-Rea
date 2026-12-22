# Orpheon UI and visual analysis

**Status:** screenshot-based visual analysis for an independent clean-room UI implementation. This is separate from the playback-engine findings in [the research index](findings-index.md).

## Evidence and boundaries

The UI notes below are based on the Orpheon screenshots supplied in the project conversation and the current Spotify REA device screenshots. They describe visible layout, hierarchy, color, and interaction affordances. They do **not** claim that Orpheon's source code, layout resources, or exact dimensions have been recovered.

The playback-engine observations in the architecture documents remain a separate evidence stream. UI decisions are design interpretations for Spotify REA, not claims about Orpheon's internal implementation.

## Visual anatomy observed in the Orpheon references

### Home

- A compact, horizontal top strip combines the round profile/avatar affordance with category filters. The visible filters include All, Music, and additional catalog categories.
- A short-cut row follows, with image-led tiles such as Liked Songs.
- The main feed is composed of horizontal, image-first shelves rather than long explanatory text blocks.
- Visible shelf types include Popular albums and singles, Featured Charts, and Popular radio.
- Shelf cards use large square artwork, restrained title/subtitle lines, and horizontal scrolling.
- The bottom navigation remains anchored at the bottom of the screen. Its dark/translucent backing is visually separate from the scrollable feed.

### Search

- A distinct Search page title anchors the screen.
- The search input is a wide rounded dark field; a separate circular microphone affordance sits beside it.
- Browse all is presented as a two-column grid of bold, colorful category cards.
- Cards use short labels, large corner radii, and secondary illustrative artwork in the lower/right area.
- Search browsing occupies the content viewport between the system bars and fixed app navigation.

### Your Library

- The page title and compact add/search/profile-or-more actions share a single top row.
- Filter chips are horizontally scrollable and include Playlists, By me, Artists, and Albums in the local REA adaptation.
- A compact sort row follows, with the current sort mode on the left and a grid/list toggle on the right.
- Library items are image-led rows/tiles, including prominent Liked Songs and Local Files entries.
- Collection content scrolls independently of the persistent bottom navigation.

## Design system inferred from the screenshots

These are visual interpretations, not recovered source constants:

- Near-black page background with slightly lighter charcoal cards.
- White primary text, muted grey secondary text, and green selected/primary states.
- Large rounded category chips and browse cards, with consistent horizontal gutters.
- Artwork should carry the visual weight; avoid replacing empty shelves with tall paragraphs.
- Keep section titles prominent but reduce vertical gaps between title, shelf and following section.
- Status and navigation system bars must have safe insets. No app logo, title, or control should render behind the clock, notification icons, or gesture handle.

## Comparison with the current Spotify REA device capture

The latest Home screenshot exposed a concrete layout defect: the round Spotify REA mark begins behind the status-bar clock/icons. The application targets API 36 and the root content did not apply the edge-to-edge system-bar insets. This is a real layout/insets defect, not merely a padding preference.

Other remaining visual differences:

1. The Home brand/actions row and category chips are split into two rows, while the Orpheon reference groups the avatar and category filters into one compact horizontal strip.
2. Empty album, playlist, and recent shelves still use explanatory copy cards. The reference prioritizes artwork cards and short labels; empty-state messaging should be compact and action-oriented.
3. Search keeps the reference's two-column colored Browse all cards and now uses category-specific geometric artwork for recently added music, music, artists, albums, playlists and local files. Real-device screenshot review is still needed for scale and clipping.
4. Library's top actions, filters, sort, and grid/list hierarchy now broadly follow the reference; further comparison should focus on row density, artwork sizing, and top safe spacing.
5. Spotify REA is a local-file player. It must not invent streaming charts, podcast catalogs, or remote album releases. Use local library data for shelves and clearly label any future online-provider feature as separate.

## Implementation order

1. [x] Apply system-bar and display-cutout insets to the root content so Home, Search, Library, and bottom navigation stay inside the usable viewport.
2. [x] Rework Home's top strip so brand/avatar and category filters share one horizontal scroller, with add/import actions in one overflow menu.
3. [x] Keep Home's shelf height and typography compact; replace verbose empty cards with one concise, compact action row per local shelf.
4. Keep Search browse cards and Library controls on their own independently scrollable pages.
5. Validate screenshots on the user's phone in portrait and landscape before claiming pixel-level matching.

## Independence

Use these screenshots as visual references only. Implement original layouts and artwork; do not copy Orpheon proprietary source, resources, or media assets.


## Follow-up implementation record

- Root content now applies status-bar, navigation-bar and display-cutout insets. The Home brand mark should no longer sit under the status clock.
- Home's brand mark and All/Music/Playlists filters now share one compact horizontal strip. The former separate toolbar/action row and category row have been consolidated.
- Add-to-queue, import, create-playlist and save-queue actions remain available from the top-strip overflow menu.
- This layout still needs a physical-device screenshot check, particularly on devices with gesture navigation and nonstandard status-bar heights.


## Compact Home empty states — 2026-12-22

- Replaced the tall, multi-line empty playlist and recently-added cards with compact horizontal action rows.
- Applied the same compact treatment to the empty album shelf so all three local shelves keep a consistent height and visual rhythm.
- Each row keeps a short title, one supporting line, and a direct action; the entire row is keyboard/accessibility focusable and clickable.
- Physical-device screenshot review remains required to confirm the row density, text wrapping, and tap target on the user's phone.


## Search browse-card artwork — 2026-12-22

- Replaced single Unicode glyphs with original programmatic artwork drawn in native Android Views: a record for recently added items, waveform for music, overlapping artist silhouettes, stacked album covers, layered playlist sheets, and a folder/music-note motif for local files.
- The cards remain in the existing two-column grid, retain their original color blocks and local-library destinations, and clip artwork to the rounded card outline.
- Renamed the former "New releases" card to "Recently added" because this build is a local-file player and should not imply a remote release catalog.
- GitHub Actions run #102 (`50983305151`) passed; physical-device screenshot review remains pending.


## Library playlist row refinement — 2026-12-22

- Reworked saved playlist entries into compact, artwork-led rows. Each row uses a four-tile collage made only from the first local track artwork files already present in that playlist; empty or untagged entries fall back to a neutral local placeholder.
- Reduced five persistent actions to a Play action and a single options menu for Add to queue, Edit tracks, Rename and Delete. This prevents the action controls from compressing playlist names on narrow screens.
- The row remains keyboard/accessibility focusable; delete continues to require confirmation. GitHub Actions run #103 (`50983772886`) passed; physical-device width/tap-target checks are pending.


- The collage renderer reuses one URI-to-track index for a whole Library render instead of re-reading the persisted library snapshot once per playlist; local artwork file decoding remains asynchronous. GitHub Actions run #104 (`50984224355`) passed.


- Recording-to-local-file suggestions now compute away from the main thread. The detail page shows a loading state, ignores stale results when navigating between catalog records, and returns results only to the still-visible detail request. GitHub Actions run #105 (`50984599079`) passed.


## Now Playing responsive artwork

- Cover sizing now considers 40% of the display height as well as available width (160dp minimum, 310dp maximum). This reduces vertical pressure on short displays while preserving a large artwork-first experience on taller screens.
- Queue remains collapsed by default; the Now Playing page is still scrollable so controls are not clipped if system bars, fonts or accessibility scaling increase its height.
- GitHub Actions run #106 (`50985037055`) passed; physical-device portrait, landscape, and font-scaling validation remains pending.


## Centralized Settings page — 2026-12-22

- Added a standalone scrollable Settings destination accessible from Home and Now Playing overflow menus.
- The Playback section is an organized entry point to the existing Sleep Timer, Speed, Skip Silence, Equalizer and Stats controls. Rows reuse the current dialogs and service-backed state instead of duplicating preferences.
- Back returns to the page that opened Settings. An About section describes the local-player/service model. Home and Now Playing entry points passed CI run #110; Library shortcut and all three entry points passed CI run #112 (`50987255773`). Device review remains pending.
