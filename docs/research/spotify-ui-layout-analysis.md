# Spotify 9.2.8.2987 — compiled UI layout analysis

**Status:** structural research record; not a visual recreation specification or final TXT report.  
**Input:** `Spotify_UI_Resources.zip`, previously supplied by the project owner.  
**Scope:** compiled Android XML layout files under `package/files/res/layout*/`, inspected as binary AXML.

## 1. Extraction and evidence limits

The archive contains 4,623 entries, including 1,835 XML layout paths across default and qualifier-specific resource directories. The count includes variants such as `layout-v33`, `layout-v31`, `layout-land`, and width/height-qualified layouts; it is not a count of unique screens.

The XML files are Android binary XML, not plain text. The selected-layout pass decoded their element/attribute records and consulted `resources.arsc` to resolve primary IDs plus most referenced layout, dimension, and style names. That targeted resolution is not a full resolution of every ID across all 1,650 layout basenames: some theme/value references, runtime-inflated children, and Compose trees remain unresolved. The supplied archive is a resource bundle rather than a complete screen-capture set, so it does not by itself establish pixel-accurate screen appearance or runtime visibility.

### 1.1 Archive-wide resource census

A second pass over the complete supplied UI-resource ZIP counted logical resource names separately from configuration variants:
- The ZIP contains 4,623 entries in total (4,558 non-directory files). The binary resource table is included in the archive.
- There are 1,835 compiled layout XML paths but 1,650 distinct layout resource basenames. A layout basename is not a screen count: the set includes generated `Glance`/`Box` composition templates, reusable rows/columns, AndroidX/Material widgets, and app-specific screen/row layouts.
- The 1,835 layout variants span 14 resource directories: default `layout` (1,330), `layout-v33` (319), `layout-v31` (150), `layout-land` (11), and ten narrower width/height/API/watch-qualified directories (25 paths total). The presence of width-qualified and landscape layouts is evidence that adaptive resources exist, but does not reveal their runtime selection conditions.
- The layout basename families include 299 `glance_*` templates, 201 `box_*` templates, 88 `radio_*` resources, 81 `row_*`, 74 `column_*`, 34 `fragment_*`, and 27 `activity_*`. These numbers are resource-name families, not feature or screen totals.

Other non-layout resource groups in the ZIP include 2,144 drawable paths, 242 color resources, 98 raw resources, 116 animation XML files (including qualified variants), 26 animator XML files, 17 interpolators, 29 font resources, 27 mipmap resources, and 27 `res/xml` resources. The raw-resource group contains 61 JSON files, 14 GLSL shader files, 12 Lottie animations, 10 CSV files, and one certificate file. The XML group includes the `now_playing_bar_scene` MotionScene, a header/content MotionScene, automotive app descriptor, shortcut declarations, widget metadata, file-provider paths, locale configuration, network-security configuration, and backup rules.

No `res/menu` or `res/navigation` paths were present in this particular resource ZIP. That does not prove that menus or navigation are absent at runtime: the extracted material is a UI-resource subset, and code-built, Compose, SDK-provided, or dynamically generated UI may not be represented as those XML resource types.

A filename scan of the supplied resource archive also found no `res/layout*` basename containing `crossfade` or `automix`. The only timer-named layout is `sleep_timer_nudge_bottom_sheet.xml`, accompanied by the sleep-timer-nudge drawable family. This is a statement about resource filenames, not feature absence: the crossfade/Automix controls may be composed from generic settings components or Compose, and the full sleep-timer picker may be code-built or outside this resource subset.

This census broadens the resource map; it does not reconstruct complete visual screens. Exact runtime text, colors, typography, asset-to-view assignment, component visibility, Compose trees, and screen transitions still require resolved resource references plus runtime screenshots/state capture. Spotify resources remain evidence only and are not assets to transplant into REA.

### 1.3 Smart Shuffle button and recommendations card

The resource archive contains one specifically named recommendation layout, `smartshuffle_recommendations_card.xml`; there is no separately named play-mode-picker or main Smart Shuffle button layout in the inspected `res/layout*` paths.
- The recommendation card is a `ConstraintLayout` using the `ScrollWidget` style. Two vertical guidelines define the content insets. It contains a bold Encore Body Medium title, a subdued Body Small subtitle, a vertical `RecyclerView` for recommended tracks, and an `EncoreButton` using the secondary-small style for the “view more” action.
- The resolved text resource IDs have default resource-table values `Uhlu lwakho lokudlalayo, luvuselelwe` (title), `Ukuphithanisa okusmathi ixuba izingoma ezifana nalezi ohlwini lwakho lokudlalayo ukuze ulugcine lulusha.` (subtitle), and `Buka okwengeziwe` (button). These extracted values are isiZulu; the locale/configuration actually selected at runtime is not established.
- The drawable archive includes distinct naming families for ordinary shuffle and Smart Shuffle artwork/states, including `encore_icon_shuffle_smart_24`, `ic_eis_smart_shuffle_v3`, `smart_shuffle_icon`, `smartshuffle_spinner_icon`, `smartshuffle_progress_spinner`, `cal_play_smart_shuffle`, and `cal_pause_smart_shuffle`. Names establish that separate visual assets are packaged, not their exact animation sequence or state selection.
- The code-built `SmartShuffleButtonView` extends `StateListAnimatorImageButton`, applies a center-crop image scale type, holds layered drawable resources, lazily creates a loading drawable and loading animator, and binds a click listener through its observer interface. Its state-binding method swaps imagery/animation and sets a content description from resources. This explains why the primary mode button does not need its own static XML layout in the supplied archive.

The resource layout is a recommendations card, not a complete picker or full recommendations page. The picker/recommendations routes and custom button class are separately evidenced in Smali; runtime screenshots, card data, active animation state, and route reachability remain unverified.

### 1.2 Sleep-timer nudge bottom-sheet structure

The binary layout `sleep_timer_nudge_bottom_sheet.xml` was decoded and its primary resource references resolved through `resources.arsc`:
- Root: centered vertical `LinearLayout`, full-width/wrap-content, 16dp horizontal and 8dp vertical padding, 8dp elevation, with a dedicated sleep-timer nudge background.
- First child: handle `ImageView` (`@id/handle`) initially `gone`; second child: sleep-timer nudge icon `ImageView`.
- Title: `EncoreTextView` using `TextAppearance.Encore.TitleSmall`, text resource `sleep_timer_nudge_bottom_sheet_title`.
- Description: centered `EncoreTextView` using `TextAppearance.Encore.BodySmall`, with 32dp start/end margins and 16dp top/bottom spacing.
- Action: `EncoreButton` with ID `btn_set_timer`, styled `Encore.Button.Primary.Medium`, using `sleep_timer_nudge_bottom_sheet_button_text`.

The extracted default resource-table values for those text IDs are `Isibali-sikhathi sokulala`, `Lawula lapho uyeka ukudlala ukuze ungalahlekelwa indawo ogcine kuyo.`, and `Setha isibali-sikhathi` (respectively title, description, and button). These literal values are isiZulu; the qualifier selected by the original running APK and whether this is the locale shown to the user were not verified. This is a nudge surface only, not the complete sleep-timer picker.

## 2. Selected screen structures directly observed

| Layout resource | Decoded structure | What the structure supports |
|---|---|---|
| `activity_now_playing.xml` | Root `FrameLayout`; theme installer; two full-size `CoordinatorLayout` children; layered full-size `FrameLayout` children; `TooltipContainer`. | The screen is assembled from multiple coordinated/layered containers rather than one simple vertical form. The actual runtime contents of the containers are not resolved here. |
| `activity_now_playing_duo.xml` | Root `ConstraintLayout`; a left `View` and right `FrameLayout` each carry `layout_constraintWidth_percent="0.5"`; the right pane contains multiple overlay `FrameLayout` children. | A separate two-pane resource exists with 50% width constraints. This is structural evidence for a wide/duo presentation variant, not proof of the exact breakpoint that selects it. |
| `now_playing_bar.xml` | Root `MotionLayout`; nested `ConstraintLayout`; artwork `ImageView`; frame placeholder; 16:9 `VideoSurfaceView` initially `gone`; included track-info layout; `CarouselView`; several `ViewStub`/custom view stubs; bottom-constrained `ProgressBar`. | The mini/compact player has motion-layout infrastructure, artwork/video surfaces, a carousel region, deferred control surfaces, and a progress line. Stub contents require further resource/code tracing. |
| `now_playing_container_bottom_sheet.xml` | Custom rounded `ConstraintLayout` using Material `BottomSheetBehavior`; `hideable=true`, `peekHeight=0`, `skipCollapsed=true`. | The full-player container is configured as a hideable bottom sheet with no collapsed peek state in this resource. |
| `search_fragment_layout.xml` | Root `ConstraintLayout`; a `ComposeView`; a `Barrier` referencing `filter_compose`; a `RelativeLayout` constrained below the barrier. | The search surface mixes Compose and classic Views, with results/content positioned relative to a filter region. |
| `funkis_home.xml` | `CoordinatorLayout`; `AppBarLayout`; `CollapsingToolbarLayout`; header `RelativeLayout`; horizontal `LinearLayout` with 48dp minimum height; content `FrameLayout` using a Coordinator behavior. | Home has a coordinated/collapsing header and a distinct content container. |
| `layout_queue_sheet_content.xml` | Custom `QueueInteractionLayout`; vertical `LinearLayout`; header and constrained control area; `RecyclerView` plus `ComposeView` in the scrolling content region. | Queue presentation is a dedicated interaction sheet rather than only an inline list. |
| `layout_queue_controls.xml` | Custom `QueueControlsLayout`; shadow container; session-modifier container; edit-mode bar initially `gone`; anchored floating `FrameLayout`. | Queue controls distinguish normal session modifiers from a separate edit-mode surface. |
| `playlist_root.xml` | Root `FrameLayout` containing another full-size `FrameLayout`. | Playlist content is hosted in a replaceable/container structure; detailed composition is elsewhere. |
| `playlist_header_layout.xml` | `CoordinatorLayout`; full-screen `ConstraintLayout` with a full-size `ComposeView`; anchored floating `FrameLayout`. | Playlist header uses Compose inside a coordinated page and includes an anchored floating surface. |
| `playlist_card.xml` | `FrameLayout` containing custom `ArtworkView`. | Playlist cards use a dedicated artwork component. |
| `track_info_nowplaying_view.xml` | Constraint row with title/subtitle text and queued, enhanced, content-restriction, loading, and speed badge components. | Now Playing track metadata can expose state/restriction badges as well as title and secondary text. |
| `screen_track_list.xml` | `ConstraintLayout` with `ViewFlipper`, track-list view, loading indicator, artwork-like image and expandable `SeeMoreTextView`. | A track-list surface contains loading and alternate child states. |
| `settings_page.xml` | `ConstraintLayout` with `RecyclerView` and a full-size overlay `FrameLayout`. | Settings page is list-based with an overlay host. |
| `fragment_podcast_find.xml` | `ConstraintLayout` with header `FrameLayout`, `RecyclerView`, and initially hidden overlay `FrameLayout`. | Podcast discovery uses a list with a separate overlay/loading/empty-state host. |
| `main_bottom_sheet_layout.xml` | `CoordinatorLayout`; draggable/hideable Material bottom sheet; drag-handle view; content frame; overlay `ComposeView` and anchored coordinator child. | Shared modal surfaces use a coordinated bottom sheet with Compose overlays. |

## 3. Search result and content families

The resource filename inventory includes dedicated row or complex-row layouts for tracks, albums, artists, playlists, profiles, episodes, shows, audiobooks, concerts, and action-bar search. The album complex-row layout, for example, includes an artwork view, play indicator, multiple one-line text slots, optional action-bar search affordance, and locked/content-restriction badges.

There are also artist collection/header/facts/event resources, episode and podcast settings/discovery resources, and profile-edit/login/browser/checkout surfaces. Their presence indicates UI resource support, but does not by itself establish that a screen is reachable or enabled in the supplied modified APK.

No layout filename containing `lyrics` was found under the inspected `res/layout*/` paths. However, the DEX contains a dedicated LyricsFullscreenPageActivity for route lyrics/fullscreen; it constructs a CoordinatorLayout and delegates page content to a lyrics page element factory, so the fullscreen lyrics page is dynamically composed rather than represented by a same-named layout XML. Separate transcript NPV/list layouts are also present, but transcript/read-along models are not the same as music-lyrics models.

The filename token `radio` appears in 71 layout paths, but this set includes generic Android radio-button and generated radio-row/column templates. That count is not evidence of a live music-radio product feature.

### 3.1 Broader screen and media families present in the resource names

- **Home and discovery feeds:** `funkis_home`, follow/watch-feed layouts, endless-feed cards and overlays, discovery loading/empty states, and live-event feed headers/cards.
- **Search and browse:** autocomplete, search history, filters/sort sheets, errors/empty states, and dedicated result rows for music and non-music entities. Search resources include track, album, artist, playlist, profile, show, episode, audiobook, and concert result families.
- **Music/library entities:** artist details/biography/gallery/picks/merch/events; album and prerelease pages; track lists, track details, playback badges, playlist headers/cards, collection/artist surfaces, and playlist collaboration states.
- **Podcasts and audiobooks:** podcast discovery/charts, show settings and licensing surfaces, episode rows/cards/descriptions, continue-listening, auto-download settings, subscription dialogs, audiobook checkout and capped-content bottom sheets.
- **Video and Canvas:** Canvas image/video content, music-video cards and labels, video-first page layouts in portrait and landscape, full-screen video scene, video controls overlays, preview surfaces, and generic video containers.
- **Live events:** concert campaign/entity/gallery pages, artist events, live-event feed cards, tour disclosures/cards, venue pages, and ticket-finding surfaces.
- **Social and creator:** Blend editing/invitation/story layouts, profile and avatar-edit surfaces, comments/replies, creator/artist biography and registered-artist layouts, and group/member invitation components.
- **Accounts and commerce:** login and SSO fragments, account linking/switching, age assurance, premium offer/benefit layouts, checkout pages, help/browser webviews, and partner-account error states.
- **Connected-device surfaces:** Connect dialog, device-name label, remote-volume widget transitions, Android Auto app descriptor/icon assets, and device-category illustration resources. These complement the separate Smali evidence for Cast/media-route/Android Auto service components but do not prove a successful remote session.

These are layout/resource families identified by name and structure, not a list of verified live product features on the modified APK. Several families may be SDK templates, generated UI, experiments, hidden flows, or resources inactive in this specimen. For instance, a high count of `radio_*` resources is dominated by radio-button widgets and generated templates; it cannot be used as evidence that music radio is available.



## 4. Spotify REA comparison

Spotify REA's inspected `MainActivity` currently builds its Home, Search, Library, mini-player, full-player, settings, and queue surfaces programmatically with native Android Views. It already has local queue selection, drag reordering, remove, previous/next, playlist management, local-library filtering, MusicBrainz catalog search/details, Now Playing metadata/artwork, and playback controls.

Concrete differences to track:

- **Wide/duo Now Playing:** the APK includes a separate 50/50 width-constrained layout resource. REA's current full player is a single vertical `ScrollView` containing one vertical Now Playing panel followed by queue header and inline queue panel. A responsive two-pane player is a genuine layout gap for sufficiently wide displays; the target breakpoint and device behavior still need validation.
- **Mini-player composition:** the APK's `MotionLayout` mini-player has deferred controls, carousel region, artwork, optional video surface, and progress line. REA currently has a compact row with artwork, title/artist/album, play/pause, and queue entry. Motion transitions and richer carousel/video surfaces are not implemented in REA.
- **Queue surface:** the APK's queue XML describes a dedicated interaction sheet with RecyclerView/Compose content, session modifiers, and a distinct edit-mode bar. REA's queue is a functional inline list inside its full-player ScrollView, with track selection, reorder, and remove. A dedicated sheet/edit mode is a meaningful UI candidate, but no functionality should be marked complete from the XML alone.
- **Search breadth:** APK resources include many media entity row templates (including episodes/shows/audiobooks/events). REA's independent discovery path currently focuses on local music and MusicBrainz music catalog entities. Additional media types require authorized metadata and playable-source providers.
- **Artist/album/playlist layout composition:** APK uses dedicated artwork/facts/Compose structures. REA already has independent artist/album catalog details and playlist pages, but does not replicate Spotify-specific badges, artwork components, or UI styling.

## 5. Clean-room implementation priorities

1. Consider an adaptive two-pane Now Playing layout only when the available window width justifies it; keep the existing narrow-phone layout as the default.
2. Evaluate a dedicated queue bottom sheet/edit mode using AndroidX/Material components already present in the project, preserving the service-owned Media3 queue as the single source of truth.
3. Improve the mini-player's compact/expanded motion and progress affordance independently, without copying Spotify artwork, icons, fonts, or transition resources.
4. Keep music discovery and any future radio/podcast/episode sources behind documented, authorized provider contracts.

Do not copy Spotify's XML, compiled resources, artwork, fonts, icons, brands, private Compose code, or proprietary components. Use this analysis as behavioral and structural evidence only.
