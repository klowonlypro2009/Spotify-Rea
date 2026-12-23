package dev.spotifyrea.app

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.BitmapFactory
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.Editable
import android.text.TextWatcher
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.Button
import android.widget.BaseAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.SeekBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.speech.RecognizerIntent
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import dev.spotifyrea.core.playback.QueueEditPolicy
import dev.spotifyrea.core.playback.NowPlayingLayoutPolicy
import dev.spotifyrea.core.playback.PlaybackQueueRestorePolicy
import dev.spotifyrea.core.playback.QueueSummary
import dev.spotifyrea.core.playback.PlaybackSpeedPolicy
import dev.spotifyrea.core.playback.EqualizerBands
import dev.spotifyrea.core.playback.EqualizerPreset
import dev.spotifyrea.core.lyrics.LrcParser
import dev.spotifyrea.core.lyrics.LyricTimeline
import dev.spotifyrea.core.lyrics.LyricsOffsetPolicy
import dev.spotifyrea.core.lyrics.ParsedLyrics
import dev.spotifyrea.core.streaming.RadioBrowserStationPolicy
import java.util.Locale
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/**
 * First interactive Spotify REA screen.
 *
 * The Activity is a controller only. Playback is owned by PlaybackService,
 * so this screen may stop while audio continues in the MediaSessionService.
 */
class MainActivity : Activity() {

    private var mediaController: MediaController? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var playbackErrorMessage: String? = null
    private var pendingUris: List<Uri> = emptyList()
    private var pendingAppend = false
    private var selectedArtistFilter: String? = null
    private var selectedAlbumFilter: String? = null
    private val pendingMetadataUris = mutableSetOf<String>()

    private lateinit var artworkView: ImageView
    private lateinit var selectedAudioText: TextView
    private lateinit var trackDetailsText: TextView
    private lateinit var statusText: TextView
    private lateinit var playPauseButton: Button
    private lateinit var stopButton: Button
    private lateinit var previousButton: Button
    private lateinit var nextButton: Button
    private lateinit var addQueueButton: Button
    private lateinit var importLibraryButton: Button
    private lateinit var libraryToggleButton: Button
    private lateinit var libraryPanel: LinearLayout
    private lateinit var librarySummaryText: TextView
    private lateinit var librarySearchInput: EditText
    private lateinit var libraryRows: LinearLayout
    private lateinit var queueToggleButton: Button
    private lateinit var queuePanel: LinearLayout
    private lateinit var queueRows: LinearLayout
    private lateinit var queueHintText: TextView
    private lateinit var shuffleButton: Button
    private lateinit var repeatButton: Button
    private lateinit var queueText: TextView
    private lateinit var progressSeekBar: SeekBar
    private lateinit var currentTimeText: TextView
    private lateinit var durationTimeText: TextView
    private lateinit var pageHost: FrameLayout
    private lateinit var homePage: ScrollView
    private lateinit var searchPage: ScrollView
    private lateinit var catalogDetailPage: ScrollView
    private lateinit var settingsPage: ScrollView
    private var settingsReturnPage: String = "home"
    private lateinit var catalogDetailContent: LinearLayout
    private var catalogDetailRequestId = 0L
    private var catalogDetailReturnPage = "search"
    private lateinit var libraryPage: ScrollView
    private lateinit var playerPage: ScrollView
    private lateinit var searchPageContent: LinearLayout
    private lateinit var searchInput: EditText
    private lateinit var searchResultsRows: LinearLayout
    private lateinit var localSearchFilterRow: LinearLayout
    private var selectedLocalSearchFilter: LocalSearchFilter = LocalSearchFilter.ALL
    private lateinit var browseGridPanel: LinearLayout
    private lateinit var catalogSearchPanel: LinearLayout
    private lateinit var catalogSearchRows: LinearLayout
    private lateinit var radioSearchPanel: LinearLayout
    private lateinit var radioSearchButton: Button
    private lateinit var radioSearchRows: LinearLayout
    private var radioRequestId = 0L
    private var radioCollectionMode: String = "Search"
    private val radioStationStore by lazy { RadioBrowserStationStore(applicationContext) }
    private lateinit var catalogTypeButton: TextView
    private lateinit var catalogSearchButton: Button
    private lateinit var appleCatalogSearchButton: Button
    private var selectedCatalogType: MusicBrainzEntityType = MusicBrainzEntityType.RECORDING
    private var catalogRequestId = 0L
    private var catalogSearchQuery: String? = null
    private var catalogSearchType: MusicBrainzEntityType = MusicBrainzEntityType.RECORDING
    private var catalogNextOffset = 0
    private var catalogTotalCount = 0
    private var catalogPageRequestInFlight = false
    private var catalogLoadMoreView: View? = null
    private var catalogPageStatusView: TextView? = null
    private lateinit var libraryFilterRow: LinearLayout
    private lateinit var librarySortLabel: TextView
    private lateinit var libraryGridToggle: TextView
    private var libraryMode: String = "Playlists"
    private var libraryGridMode: Boolean = false
    private var librarySortMode: String = "Custom order"
    private lateinit var libraryPageContent: LinearLayout
    private lateinit var playerContent: LinearLayout
    private lateinit var homeContent: LinearLayout
    private lateinit var homeRows: LinearLayout
    private lateinit var miniPlayer: LinearLayout
    private lateinit var miniArtworkView: ImageView
    private lateinit var miniTitleText: TextView
    private lateinit var miniSubtitleText: TextView
    private lateinit var miniPlayButton: Button
    private lateinit var bottomNavigation: LinearLayout
    private lateinit var nowPlayingPanel: LinearLayout
    private var currentPage: String = "home"

    private var userSeeking = false
    private var metadataRequestId = 0L
    private lateinit var libraryStore: LocalLibraryStore
    private val localLyricsStore by lazy { LocalLyricsStore(applicationContext) }
    private lateinit var lyricsImportButton: Button
    private lateinit var lyricsStatusText: TextView
    private lateinit var lyricsOffsetRow: LinearLayout
    private lateinit var lyricsOffsetText: TextView
    private lateinit var lyricsOffsetMinusButton: Button
    private lateinit var lyricsOffsetPlusButton: Button
    private lateinit var lyricsOffsetResetButton: Button
    private lateinit var lyricsFullscreenButton: Button
    private lateinit var lyricsLinesContainer: LinearLayout
    private var lyricsFullscreenDialog: AlertDialog? = null
    private var lyricsFullscreenListView: ListView? = null
    private var lyricsFullscreenAdapter: BaseAdapter? = null
    private var currentLyricsSource: ParsedLyrics? = null
    private var currentLyrics: ParsedLyrics? = null
    private var currentLyricsManualOffsetMs: Long = 0L
    private var currentLyricsTrackUri: String? = null
    private var renderedLyricsIndex: Int = Int.MIN_VALUE
    private var lyricsRequestId: Long = 0L
    private var pendingLyricsTrackUri: String? = null
    private val lyricsExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "local-lyrics").apply { isDaemon = true }
    }
    private val mainExecutor = Executor { command -> runOnUiThread(command) }
    private val artworkExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "track-metadata").apply { isDaemon = true }
    }
    private val metadataIndexExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "library-metadata-index").apply { isDaemon = true }
    }
    private val catalogExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "music-catalog-search").apply { isDaemon = true }
    }
    private val catalogMatchExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "catalog-local-match").apply { isDaemon = true }
    }
    private val musicBrainzCatalog by lazy { MusicBrainzCatalog() }
    private val appleMusicCatalog by lazy { AppleMusicCatalog() }
    private val radioBrowserClient by lazy { RadioBrowserStationClient() }
    private val metadataResolver by lazy { LocalTrackMetadataResolver(applicationContext) }
    private val progressHandler = Handler(Looper.getMainLooper())

    private val progressUpdater = object : Runnable {
        override fun run() {
            mediaController?.let { player ->
                updateProgress(player)
                updateLyricsPosition(player)
            }
            progressHandler.postDelayed(this, 1000L)
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            mediaController?.let(::renderPlayerState)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            mediaController?.let(::renderPlayerState)
        }

        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            mediaController?.let(::renderPlayerState)
        }

        override fun onAvailableCommandsChanged(availableCommands: Player.Commands) {
            mediaController?.let(::renderPlayerState)
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            loadTrackPresentation(mediaItem)
            mediaController?.let(::renderPlayerState)
        }

        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
            mediaController?.currentMediaItem?.let(::loadTrackPresentation)
            mediaController?.let(::renderPlayerState)
        }

        override fun onPlayerError(error: PlaybackException) {
            playbackErrorMessage = error.message ?: "Unknown error"
            mediaController?.let(::renderPlayerState)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        libraryStore = LocalLibraryStore(applicationContext)
        libraryStore.ensureLikedSongsPlaylist()
        window.statusBarColor = Color.rgb(12, 12, 12)
        window.navigationBarColor = Color.rgb(7, 7, 7)
        window.decorView.systemUiVisibility = 0
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        buildScreen()
        renderLibrary()
        indexUnresolvedLibraryTracks()
    }

    override fun onStart() {
        super.onStart()
        connectToPlaybackService()
        progressHandler.removeCallbacks(progressUpdater)
        progressHandler.post(progressUpdater)
    }

    override fun onStop() {
        progressHandler.removeCallbacks(progressUpdater)
        mediaController?.removeListener(playerListener)
        mediaController = null

        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null

        super.onStop()
    }

    @Deprecated("Use system predictive back dispatch")
    override fun onBackPressed() {
        when (currentPage) {
            "catalogDetail" -> {
                catalogDetailRequestId++
                showPage(catalogDetailReturnPage)
            }
            "settings" -> closeSettings()
            else -> super.onBackPressed()
        }
    }

    override fun onDestroy() {
        metadataRequestId++
        catalogRequestId++
        catalogDetailRequestId++
        catalogExecutor.shutdownNow()
        catalogMatchExecutor.shutdownNow()
        metadataIndexExecutor.shutdownNow()
        artworkExecutor.shutdownNow()
        lyricsExecutor.shutdownNow()
        lyricsFullscreenDialog?.dismiss()
        lyricsFullscreenDialog = null
        lyricsFullscreenListView = null
        lyricsFullscreenAdapter = null
        pendingMetadataUris.clear()
        super.onDestroy()
    }

    private fun buildScreen() {
        val pagePadding = dp(18)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(12, 12, 12))
        }

        pageHost = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }
        root.addView(pageHost)

        // Home — a catalog-style landing page, not a giant player card.
        homeContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pagePadding, dp(10), pagePadding, dp(14))
        }
        homePage = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(homeContent)
        }

        // Orpheon-inspired compact top strip: app mark, category filters and one overflow action.
        val homeTopScroller = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        val homeTopStrip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(8))
        }
        val brandMark = TextView(this).apply {
            text = "♫"
            textSize = 21f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(30, 215, 96), Color.rgb(8, 100, 66))
            ).apply { shape = GradientDrawable.OVAL }
            contentDescription = "Spotify REA"
        }
        homeTopStrip.addView(brandMark, LinearLayout.LayoutParams(dp(40), dp(40)))
        homeTopStrip.addView(View(this).apply {
            setBackgroundColor(Color.rgb(75, 75, 75))
        }, LinearLayout.LayoutParams(dp(1), dp(22)).apply {
            marginStart = dp(8)
            marginEnd = dp(8)
        })

        var selectedHomeCategory = "All"
        val homeCategoryChips = mutableListOf<TextView>()
        fun addHomeCategoryChip(label: String, action: () -> Unit) {
            val chip = TextView(this).apply {
                text = label
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(8), dp(12), dp(8))
                setOnClickListener {
                    selectedHomeCategory = label
                    homeCategoryChips.forEach { item ->
                        val selected = item.text == selectedHomeCategory
                        item.setTextColor(if (selected) Color.BLACK else Color.WHITE)
                        item.background = roundedBackground(
                            if (selected) Color.rgb(30, 215, 96) else Color.rgb(42, 42, 42),
                            dp(22)
                        )
                    }
                    action()
                }
            }
            homeCategoryChips.add(chip)
            val selected = label == selectedHomeCategory
            chip.setTextColor(if (selected) Color.BLACK else Color.WHITE)
            chip.background = roundedBackground(
                if (selected) Color.rgb(30, 215, 96) else Color.rgb(42, 42, 42),
                dp(22)
            )
            homeTopStrip.addView(chip, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(36)
            ).apply { marginEnd = dp(6) })
        }
        addHomeCategoryChip("All") { showPage("home") }
        addHomeCategoryChip("Music") { openLibraryMode("By me") }
        addHomeCategoryChip("Playlists") { openLibraryMode("Playlists") }

        val homeOverflow = TextView(this).apply {
            text = "⋮"
            textSize = 23f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            contentDescription = "Home options"
            setOnClickListener {
                AlertDialog.Builder(this@MainActivity)
                    .setItems(arrayOf(
                        "Add to queue",
                        "Play stream URL",
                        "Import to library",
                        "Create playlist",
                        "Save current queue",
                        "Sleep timer",
                        "Playback speed",
                        "Skip silence",
                        "Equalizer",
                        "Stats for nerds",
                        "Settings"
                    )) { _, which ->
                        when (which) {
                            0 -> openAudioPicker(REQUEST_OPEN_AUDIO)
                            1 -> showRemoteStreamDialog()
                            2 -> openAudioPicker(REQUEST_IMPORT_LIBRARY)
                            3 -> showCreatePlaylistDialog()
                            4 -> saveCurrentQueueToPlaylist()
                            5 -> showSleepTimerDialog()
                            6 -> showPlaybackSpeedDialog()
                            7 -> showSkipSilenceDialog()
                            8 -> showEqualizerDialog()
                            9 -> showPlaybackStatsDialog()
                            10 -> openSettings()
                        }
                    }.show()
            }
        }
        homeTopStrip.addView(homeOverflow, LinearLayout.LayoutParams(dp(32), dp(40)))
        homeTopScroller.addView(homeTopStrip)
        homeContent.addView(homeTopScroller)


        homeRows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        homeContent.addView(homeRows)

        // Search and Library share the same live library list/filter model.
        searchPageContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pagePadding, dp(10), pagePadding, dp(12))
        }
        searchPageContent.addView(TextView(this).apply {
            text = "Search"
            textSize = 28f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, dp(12))
        })
        val searchBarRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val searchBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), 0, dp(10), 0)
            background = roundedBackground(Color.rgb(43, 43, 43), dp(9))
        }
        searchBar.addView(TextView(this).apply {
            text = "⌕"
            textSize = 25f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
        }, LinearLayout.LayoutParams(dp(30), dp(52)))
        searchInput = EditText(this).apply {
            hint = "What do you want to listen to?"
            textSize = 14f
            isSingleLine = true
            setTextColor(Color.WHITE)
            setHintTextColor(Color.rgb(185, 185, 185))
            inputType = InputType.TYPE_CLASS_TEXT
            background = null
            setPadding(dp(5), 0, dp(3), 0)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    catalogRequestId++
                    radioRequestId++
                    resetCatalogPaginationState()
                    catalogSearchRows.removeAllViews()
                    catalogSearchButton.isEnabled = true
                    catalogSearchButton.text = "Search public catalog"
                    appleCatalogSearchButton.isEnabled = true
                    appleCatalogSearchButton.text = "Search Apple Music catalog"
                    radioSearchRows.removeAllViews()
                    radioSearchButton.isEnabled = true
                    radioSearchButton.text = "Search radio stations"
                    renderSearchResults()
                }
                override fun afterTextChanged(s: Editable?) = Unit
            })
        }
        searchBar.addView(searchInput, LinearLayout.LayoutParams(0, dp(52), 1f))
        searchBarRow.addView(searchBar, LinearLayout.LayoutParams(0, dp(52), 1f))
        val voiceButton = TextView(this).apply {
            text = "🎙"
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = roundedBackground(Color.rgb(43, 43, 43), dp(28))
            contentDescription = "Search by voice"
            setOnClickListener { startVoiceSearch() }
        }
        searchBarRow.addView(voiceButton, LinearLayout.LayoutParams(dp(52), dp(52)).apply {
            marginStart = dp(10)
        })
        searchPageContent.addView(searchBarRow)

        searchPageContent.addView(sectionHeading("Browse all").apply {
            textSize = 21f
            setPadding(0, dp(18), 0, dp(10))
        })
        browseGridPanel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val browseRows = listOf(
            listOf(
                createBrowseCard("Recently added", Color.rgb(235, 18, 98), BrowseCardArtwork.RECENT, "By me"),
                createBrowseCard("Music", Color.rgb(194, 14, 128), BrowseCardArtwork.MUSIC, "By me")
            ),
            listOf(
                createBrowseCard("Artists", Color.rgb(0, 104, 80), BrowseCardArtwork.ARTISTS, "Artists"),
                createBrowseCard("Albums", Color.rgb(42, 69, 164), BrowseCardArtwork.ALBUMS, "Albums")
            ),
            listOf(
                createBrowseCard("Playlists", Color.rgb(31, 49, 93), BrowseCardArtwork.PLAYLISTS, "Playlists"),
                createBrowseCard("Local files", Color.rgb(140, 91, 70), BrowseCardArtwork.LOCAL_FILES, "By me")
            )
        )
        browseRows.forEach { cards ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            cards.forEachIndexed { index, card ->
                row.addView(card, LinearLayout.LayoutParams(0, dp(96), 1f).apply {
                    if (index == 0) marginEnd = dp(6) else marginStart = dp(6)
                })
            }
            browseGridPanel.addView(row, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(96)
            ).apply { bottomMargin = dp(8) })
        }
        searchPageContent.addView(browseGridPanel)
        localSearchFilterRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(0, dp(12), 0, dp(2))
        }
        searchPageContent.addView(localSearchFilterRow)
        searchResultsRows = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        searchPageContent.addView(searchResultsRows)
        catalogSearchPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(0, dp(12), 0, dp(8))
        }
        val catalogActions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        catalogTypeButton = TextView(this).apply {
            text = "Songs  ▾"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = roundedBackground(Color.rgb(43, 43, 43), dp(18))
            setPadding(dp(14), dp(9), dp(14), dp(9))
            setOnClickListener { showCatalogTypeMenu() }
        }
        catalogActions.addView(catalogTypeButton)
        catalogSearchButton = Button(this).apply {
            text = "Search public catalog"
            textSize = 12f
            isAllCaps = false
            setTextColor(Color.BLACK)
            background = roundedBackground(Color.rgb(30, 215, 96), dp(20))
            setOnClickListener { searchPublicCatalog() }
        }
        catalogActions.addView(catalogSearchButton, LinearLayout.LayoutParams(0, dp(42), 1f).apply {
            marginStart = dp(8)
        })
        catalogSearchPanel.addView(catalogActions)
        appleCatalogSearchButton = Button(this).apply {
            text = "Search Apple Music catalog"
            textSize = 12f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = roundedBackground(Color.rgb(48, 48, 48), dp(20))
            setOnClickListener { searchAppleCatalog() }
        }
        catalogSearchPanel.addView(appleCatalogSearchButton, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(42)
        ).apply { topMargin = dp(6) })
        catalogSearchPanel.addView(TextView(this).apply {
            text = "MusicBrainz and Apple Music provide metadata only. Apple results open their store page; catalog results are not playable audio."
            textSize = 11f
            setTextColor(Color.rgb(145, 145, 145))
            setPadding(0, dp(7), 0, dp(4))
        })
        catalogSearchRows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        catalogSearchPanel.addView(catalogSearchRows)
        searchPageContent.addView(catalogSearchPanel)

        radioSearchPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(0, dp(12), 0, dp(12))
        }
        radioSearchPanel.addView(sectionHeading("Radio stations").apply {
            textSize = 19f
            setPadding(0, dp(4), 0, dp(6))
        })
        radioSearchPanel.addView(TextView(this).apply {
            text = "Search public Radio Browser listings. Only HTTPS stream links are accepted; station availability depends on the provider."
            textSize = 11f
            setTextColor(Color.rgb(145, 145, 145))
            setPadding(0, 0, 0, dp(6))
        })
        radioSearchButton = Button(this).apply {
            text = "Search radio stations"
            textSize = 12f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = roundedBackground(Color.rgb(48, 48, 48), dp(20))
            setOnClickListener { searchRadioBrowser() }
        }
        radioSearchPanel.addView(radioSearchButton, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(42)
        ))
        val radioCollectionTabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, dp(4))
        }
        listOf("Search", "Favorites", "Recent", "Queue").forEach { mode ->
            val tab = Button(this).apply {
                text = mode
                textSize = 11f
                isAllCaps = false
                setTextColor(Color.WHITE)
                background = roundedBackground(
                    if (radioCollectionMode == mode) Color.rgb(30, 110, 70) else Color.rgb(48, 48, 48),
                    dp(18)
                )
                setOnClickListener {
                    radioCollectionMode = mode
                    radioCollectionTabs.childrenSequence().forEach { child ->
                        (child as? Button)?.let {
                            val selected = it.text.toString() == mode
                            it.background = roundedBackground(
                                if (selected) Color.rgb(30, 110, 70) else Color.rgb(48, 48, 48),
                                dp(18)
                            )
                        }
                    }
                    if (mode == "Search") {
                        radioSearchRows.removeAllViews()
                        addRadioSearchStatus("Search for a station to browse Radio Browser.")
                    } else if (mode == "Queue") {
                        renderRadioQueue()
                    } else {
                        renderSavedRadioStations(mode)
                    }
                }
            }
            radioCollectionTabs.addView(tab, LinearLayout.LayoutParams(0, dp(38), 1f).apply {
                marginEnd = dp(5)
            })
        }
        radioSearchPanel.addView(radioCollectionTabs)
        radioSearchRows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        radioSearchPanel.addView(radioSearchRows)
        searchPageContent.addView(radioSearchPanel)

        searchPage = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(searchPageContent)
        }

        catalogDetailContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pagePadding, dp(8), pagePadding, dp(20))
        }
        catalogDetailPage = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(catalogDetailContent)
        }

        val settingsContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pagePadding, dp(14), pagePadding, dp(28))
        }
        settingsContent.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(smallIconButton("‹", "Back") { closeSettings() })
            addView(TextView(this@MainActivity).apply {
                text = "Settings"
                textSize = 25f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                setPadding(dp(10), 0, 0, 0)
            })
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(52)
        ).apply { bottomMargin = dp(10) })

        settingsContent.addView(sectionHeading("Playback").apply {
            textSize = 20f
            setPadding(dp(2), dp(8), dp(2), dp(9))
        })
        addSettingsRow(settingsContent, "Sleep timer",
            "Pause after a set time or at the end of the current track.") {
            showSleepTimerDialog()
        }
        addSettingsRow(settingsContent, "Playback speed",
            "Choose playback speed from 0.5× to 2×.") {
            showPlaybackSpeedDialog()
        }
        addSettingsRow(settingsContent, "Skip silence",
            "Skip silent passages during local audio playback.") {
            showSkipSilenceDialog()
        }
        addSettingsRow(settingsContent, "Preload next track",
            "Prepare the next queue item to reduce start delay. This is not crossfade.") {
            showNextItemPreloadingDialog()
        }
        addSettingsRow(settingsContent, "Crossfade",
            "Blend the end of one track into the beginning of the next.") {
            showCrossfadeDialog()
        }
        addSettingsRow(settingsContent, "Equalizer",
            "Adjust ten frequency bands, preamp and sound presets.") {
            showEqualizerDialog()
        }
        addSettingsRow(settingsContent, "Stats for nerds",
            "Inspect decoder format, buffering and reported audio output.") {
            showPlaybackStatsDialog()
        }

        settingsContent.addView(sectionHeading("About").apply {
            textSize = 20f
            setPadding(dp(2), dp(18), dp(2), dp(9))
        })
        settingsContent.addView(TextView(this).apply {
            text = "Spotify REA"
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setPadding(dp(4), dp(4), dp(4), dp(3))
        })
        settingsContent.addView(TextView(this).apply {
            text = "A local audio player. Playback is managed by the Android media service and can continue when this screen is closed."
            textSize = 12f
            setTextColor(Color.rgb(160, 160, 160))
            setPadding(dp(4), 0, dp(4), dp(18))
        })
        settingsPage = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(settingsContent)
        }

        libraryPageContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pagePadding, dp(18), pagePadding, dp(24))
        }
        val libraryHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(8))
        }
        libraryHeader.addView(TextView(this).apply {
            text = "Your Library"
            textSize = 24f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER_VERTICAL
        }, LinearLayout.LayoutParams(0, dp(48), 1f))
        libraryHeader.addView(smallIconButton("+", "Add to library") {
            AlertDialog.Builder(this@MainActivity)
                .setItems(arrayOf("Import local music", "Create playlist", "Save current queue")) { _, which ->
                    when (which) {
                        0 -> openAudioPicker(REQUEST_IMPORT_LIBRARY)
                        1 -> showCreatePlaylistDialog()
                        2 -> saveCurrentQueueToPlaylist()
                    }
                }.show()
        })
        libraryHeader.addView(smallIconButton("⚙", "Settings") { openSettings() })
        libraryHeader.addView(smallIconButton("⌕", "Search music") { showPage("search") })
        libraryHeader.addView(smallIconButton("⋮", "Library options") {
            AlertDialog.Builder(this@MainActivity)
                .setItems(arrayOf("Import local music", "Create playlist", "Save current queue")) { _, which ->
                    when (which) {
                        0 -> openAudioPicker(REQUEST_IMPORT_LIBRARY)
                        1 -> showCreatePlaylistDialog()
                        2 -> saveCurrentQueueToPlaylist()
                    }
                }.show()
        })
        libraryPageContent.addView(libraryHeader)

        libraryFilterRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val libraryFilterScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(libraryFilterRow)
        }
        libraryPageContent.addView(libraryFilterScroll)
        val librarySortRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(5))
        }
        librarySortLabel = TextView(this).apply {
            text = "↕  Custom order"
            textSize = 13f
            setTextColor(Color.WHITE)
            setOnClickListener { showLibrarySortMenu() }
        }
        librarySortRow.addView(librarySortLabel, LinearLayout.LayoutParams(0,
            LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        libraryGridToggle = TextView(this).apply {
            text = "▦"
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            contentDescription = "Switch list or grid"
            setOnClickListener {
                libraryGridMode = !libraryGridMode
                updateLibraryGridToggle()
                renderLibrary()
            }
        }
        librarySortRow.addView(libraryGridToggle, LinearLayout.LayoutParams(dp(42), dp(36)))
        libraryPageContent.addView(librarySortRow)
        libraryPage = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(libraryPageContent)
        }

        librarySummaryText = TextView(this).apply {
            textSize = 11f
            setTextColor(Color.rgb(155, 155, 155))
            visibility = View.GONE
        }
        librarySearchInput = EditText(this).apply { visibility = View.GONE }
        libraryRows = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        libraryPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(2), 0, dp(12))
            addView(libraryRows)
        }
        libraryToggleButton = Button(this).apply {
            text = "Your Library"
            isAllCaps = false
            visibility = View.GONE
        }
        addQueueButton = Button(this).apply {
            text = "Add files to queue"
            isAllCaps = false
            setOnClickListener { openAudioPicker(REQUEST_ADD_TO_QUEUE) }
        }

        // Full-screen Classic player.
        playerContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pagePadding, dp(8), pagePadding, dp(26))
        }
        val playerHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(2), 0, dp(12))
        }
        val backButton = TextView(this).apply {
            text = "⌄"
            textSize = 30f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            contentDescription = "Collapse player"
            setOnClickListener { showPage("home") }
        }
        playerHeader.addView(backButton, LinearLayout.LayoutParams(dp(44), dp(44)))
        val playerHeaderTitle = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        playerHeaderTitle.addView(TextView(this).apply {
            text = "NOW PLAYING"
            textSize = 10f
            letterSpacing = 0.16f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(205, 205, 205))
        })
        playerHeaderTitle.addView(TextView(this).apply {
            text = "From your music library"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(165, 165, 165))
        })
        playerHeader.addView(playerHeaderTitle, LinearLayout.LayoutParams(0,
            LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val playerMore = TextView(this).apply {
            text = "⋮"
            textSize = 25f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setOnClickListener {
                AlertDialog.Builder(this@MainActivity)
                    .setItems(arrayOf("View queue", "Save queue to playlist", "Sleep timer", "Playback speed", "Skip silence", "Equalizer", "Stats for nerds", "Stop playback", "Settings")) { _, which ->
                        when (which) {
                            0 -> { queuePanel.visibility = View.VISIBLE; showPage("player") }
                            1 -> saveCurrentQueueToPlaylist()
                            2 -> showSleepTimerDialog()
                            3 -> showPlaybackSpeedDialog()
                            4 -> showSkipSilenceDialog()
                            5 -> showEqualizerDialog()
                            6 -> showPlaybackStatsDialog()
                            7 -> stopPlayback()
                            8 -> openSettings()
                        }
                    }.show()
            }
        }
        playerHeader.addView(playerMore, LinearLayout.LayoutParams(dp(44), dp(44)))
        playerContent.addView(playerHeader)

        artworkView = ImageView(this).apply {
            contentDescription = "Album artwork"
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = roundedBackground(Color.rgb(38, 38, 38), dp(5))
            clipToOutline = true
            setImageResource(android.R.drawable.ic_menu_gallery)
        }
        selectedAudioText = TextView(this).apply {
            text = "No audio selected"
            textSize = 22f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.START
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, dp(14), 0, dp(2))
        }
        trackDetailsText = TextView(this).apply {
            text = "Choose music from your library"
            textSize = 14f
            setTextColor(Color.rgb(190, 190, 190))
            gravity = Gravity.START
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        queueText = TextView(this).apply {
            text = "Queue empty"
            textSize = 12f
            setTextColor(Color.rgb(180, 180, 180))
            setPadding(0, dp(7), 0, 0)
        }

        progressSeekBar = SeekBar(this).apply {
            max = 1000
            isEnabled = false
            contentDescription = "Playback position"
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onStartTrackingTouch(seekBar: SeekBar?) { userSeeking = true }
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    val duration = mediaController?.duration ?: return
                    if (duration > 0L) {
                        val target = duration.toDouble() * progress /
                            (seekBar?.max?.coerceAtLeast(1) ?: 1000).toDouble()
                        currentTimeText.text = formatTime(target.toLong())
                    }
                }
                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    val controller = mediaController
                    val duration = controller?.duration ?: 0L
                    if (controller != null && duration > 0L) {
                        val max = seekBar?.max?.coerceAtLeast(1) ?: 1000
                        val target = duration.toDouble() * (seekBar?.progress ?: 0) / max.toDouble()
                        controller.seekTo(target.toLong().coerceIn(0L, duration))
                    }
                    userSeeking = false
                    controller?.let(::updateProgress)
                }
            })
        }
        currentTimeText = TextView(this).apply {
            text = "0:00"
            textSize = 11f
            setTextColor(Color.rgb(190, 190, 190))
        }
        durationTimeText = TextView(this).apply {
            text = "--:--"
            textSize = 11f
            gravity = Gravity.END
            setTextColor(Color.rgb(190, 190, 190))
        }
        val timeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(currentTimeText, LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(durationTimeText)
        }
        statusText = TextView(this).apply {
            text = "Connecting to playback service…"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(30, 215, 96))
            setPadding(0, dp(5), 0, dp(5))
        }

        playPauseButton = Button(this).apply {
            text = "Ⅱ"
            isEnabled = false
            contentDescription = "Play or pause"
            setOnClickListener { togglePlayback() }
        }
        previousButton = Button(this).apply {
            text = "◀"
            isEnabled = false
            contentDescription = "Previous track"
            setOnClickListener { mediaController?.seekToPreviousMediaItem() }
        }
        nextButton = Button(this).apply {
            text = "▶|"
            isEnabled = false
            contentDescription = "Next track"
            setOnClickListener { mediaController?.seekToNextMediaItem() }
        }
        stopButton = Button(this).apply {
            text = "Stop"
            isEnabled = false
            setOnClickListener { stopPlayback() }
        }
        shuffleButton = Button(this).apply {
            text = "Shuffle off"
            isEnabled = false
            setOnClickListener {
                val player = mediaController ?: return@setOnClickListener
                requestSmartShuffle(player, !player.shuffleModeEnabled)
            }
        }
        repeatButton = Button(this).apply {
            text = "Repeat off"
            isEnabled = false
            setOnClickListener {
                val player = mediaController ?: return@setOnClickListener
                player.repeatMode = when (player.repeatMode) {
                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                    else -> Player.REPEAT_MODE_OFF
                }
                renderPlayerState(player)
            }
        }
        listOf(playPauseButton, previousButton, nextButton, shuffleButton, repeatButton, stopButton).forEach {
            styleControlButton(it, primary = it === playPauseButton)
        }

        val skipRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(previousButton, LinearLayout.LayoutParams(0, dp(62), 1f))
            addView(playPauseButton, LinearLayout.LayoutParams(dp(76), dp(62)))
            addView(nextButton, LinearLayout.LayoutParams(0, dp(62), 1f))
        }
        val modesRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(shuffleButton, LinearLayout.LayoutParams(0, dp(42), 1f).apply {
                marginEnd = dp(6)
            })
            addView(repeatButton, LinearLayout.LayoutParams(0, dp(42), 1f).apply {
                marginStart = dp(6)
            })
        }
        lyricsImportButton = Button(this).apply {
            text = "Import synced lyrics (.lrc)"
            isAllCaps = false
            isEnabled = false
            setOnClickListener { openLyricsPicker() }
        }
        lyricsStatusText = TextView(this).apply {
            text = "Import an .lrc file to show lyrics in time with playback."
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(165, 165, 165))
            setPadding(dp(8), dp(8), dp(8), dp(5))
        }
        lyricsOffsetText = TextView(this).apply {
            text = "Offset: 0 ms"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(190, 190, 190))
            contentDescription = "Manual lyric timing offset"
        }
        lyricsOffsetMinusButton = Button(this).apply {
            text = "−250 ms"
            textSize = 11f
            isAllCaps = false
            isEnabled = false
            setOnClickListener {
                adjustLyricsOffset(-LyricsOffsetPolicy.STEP_MS)
            }
        }
        lyricsOffsetPlusButton = Button(this).apply {
            text = "+250 ms"
            textSize = 11f
            isAllCaps = false
            isEnabled = false
            setOnClickListener {
                adjustLyricsOffset(LyricsOffsetPolicy.STEP_MS)
            }
        }
        lyricsOffsetResetButton = Button(this).apply {
            text = "Reset"
            textSize = 11f
            isAllCaps = false
            isEnabled = false
            setOnClickListener { setLyricsOffset(0L) }
        }
        lyricsOffsetRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            addView(lyricsOffsetMinusButton, LinearLayout.LayoutParams(0, dp(42), 1f))
            addView(lyricsOffsetText, LinearLayout.LayoutParams(0, dp(42), 1.5f))
            addView(lyricsOffsetPlusButton, LinearLayout.LayoutParams(0, dp(42), 1f))
            addView(lyricsOffsetResetButton, LinearLayout.LayoutParams(0, dp(42), 0.8f))
        }
        lyricsFullscreenButton = Button(this).apply {
            text = "Open fullscreen lyrics"
            isAllCaps = false
            isEnabled = false
            visibility = View.GONE
            setOnClickListener { openLyricsFullscreen() }
        }
        lyricsLinesContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(8), dp(4), dp(8), dp(8))
        }

        nowPlayingPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.rgb(30, 74, 54), Color.rgb(18, 35, 29), Color.rgb(12, 12, 12))
            )
            setPadding(dp(16), dp(8), dp(16), dp(12))
            val displayMetrics = resources.displayMetrics
            val density = displayMetrics.density.coerceAtLeast(0.1f)
            val availableWidthDp = (
                (displayMetrics.widthPixels - pagePadding * 2 - dp(32)) / density
            ).toInt().coerceAtLeast(1)
            val displayHeightDp = (displayMetrics.heightPixels / density).toInt().coerceAtLeast(1)
            val artworkSize = dp(
                NowPlayingLayoutPolicy.artworkSizeDp(availableWidthDp, displayHeightDp)
            )
            addView(artworkView, LinearLayout.LayoutParams(artworkSize, artworkSize).apply {
                gravity = Gravity.CENTER
                topMargin = dp(NowPlayingLayoutPolicy.artworkTopMarginDp(displayHeightDp))
                bottomMargin = dp(10)
            })
            addView(selectedAudioText, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(trackDetailsText, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(progressSeekBar, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) })
            addView(timeRow)
            addView(skipRow, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) })
            addView(modesRow, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) })
            addView(statusText, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(5) })
            addView(lyricsImportButton, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(46)
            ).apply { topMargin = dp(8) })
            addView(lyricsStatusText, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ))
            addView(lyricsOffsetRow, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(46)
            ).apply { topMargin = dp(2) })
            addView(lyricsFullscreenButton, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(42)
            ).apply { topMargin = dp(2) })
            addView(lyricsLinesContainer, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ))
        }

        val queueHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(this@MainActivity).apply {
                text = "Up next"
                textSize = 18f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
            }, LinearLayout.LayoutParams(0, dp(48), 1f))
            queueToggleButton = Button(this@MainActivity).apply {
                text = "View queue"
                isAllCaps = false
                setOnClickListener {
                    queuePanel.visibility = if (queuePanel.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                    mediaController?.let(::updateQueueToggleLabel)
                }
            }
            addView(queueToggleButton)
        }
        queuePanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(8), dp(6), dp(8), dp(8))
            background = roundedBackground(Color.rgb(27, 27, 27), dp(10))
        }
        queueHintText = TextView(this).apply {
            text = "Tap a track to play. Use the arrows to reorder."
            textSize = 11f
            setTextColor(Color.rgb(165, 165, 165))
            setPadding(dp(4), 0, dp(4), dp(7))
        }
        queueRows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val queueScroll = ScrollView(this).apply {
            isNestedScrollingEnabled = false
            addView(queueRows)
        }
        queuePanel.addView(queueHintText)
        queuePanel.addView(queueScroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(220)
        ))

        playerContent.addView(nowPlayingPanel)
        playerContent.addView(queueHeader)
        playerContent.addView(queuePanel)
        playerPage = ScrollView(this).apply {
            isFillViewport = true
            addView(playerContent)
        }

        // Persistent mini-player, shown above the bottom navigation while a track is queued.
        miniPlayer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(9), dp(7), dp(10), dp(7))
            background = roundedBackground(Color.rgb(28, 111, 78), dp(9))
            visibility = View.GONE
        }
        miniArtworkView = ImageView(this).apply {
            contentDescription = "Current track artwork"
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(Color.rgb(65, 65, 65))
            setImageResource(android.R.drawable.ic_menu_gallery)
        }
        miniTitleText = TextView(this).apply {
            text = "Choose a track"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        miniSubtitleText = TextView(this).apply {
            text = "Spotify REA"
            textSize = 10f
            setTextColor(Color.rgb(180, 180, 180))
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        val miniDetails = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(9), 0, dp(4), 0)
            addView(miniTitleText)
            addView(miniSubtitleText)
            setOnClickListener { showPage("player") }
        }
        miniPlayButton = Button(this).apply {
            text = "▶"
            isAllCaps = false
            minWidth = 0
            minimumWidth = 0
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.TRANSPARENT)
            contentDescription = "Play or pause"
            setOnClickListener { togglePlayback() }
        }
        val miniQueueButton = Button(this).apply {
            text = "≡"
            isAllCaps = false
            minWidth = 0
            minimumWidth = 0
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.TRANSPARENT)
            contentDescription = "Open queue"
            setOnClickListener { queuePanel.visibility = View.VISIBLE; showPage("player") }
        }
        miniPlayer.addView(miniArtworkView, LinearLayout.LayoutParams(dp(42), dp(42)))
        miniPlayer.addView(miniDetails, LinearLayout.LayoutParams(0, dp(44), 1f))
        miniPlayer.addView(miniPlayButton, LinearLayout.LayoutParams(dp(48), dp(44)))
        miniPlayer.addView(miniQueueButton, LinearLayout.LayoutParams(dp(42), dp(44)))

        bottomNavigation = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(3), dp(8), dp(3))
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.rgb(13, 13, 13), Color.rgb(7, 7, 7))
            )
        }
        fun navItem(icon: String, label: String, page: String): LinearLayout {
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(0, dp(4), 0, dp(3))
                contentDescription = label
                setOnClickListener { showPage(page) }
            }
            item.addView(TextView(this).apply {
                text = icon
                textSize = 20f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
            })
            item.addView(TextView(this).apply {
                text = label
                textSize = 10f
                gravity = Gravity.CENTER
                setTextColor(Color.rgb(185, 185, 185))
            })
            return item
        }
        bottomNavigation.addView(navItem("⌂", "Home", "home"),
            LinearLayout.LayoutParams(0, dp(48), 1f))
        bottomNavigation.addView(navItem("⌕", "Search", "search"),
            LinearLayout.LayoutParams(0, dp(52), 1f))
        bottomNavigation.addView(navItem("♫", "Your Library", "library"),
            LinearLayout.LayoutParams(0, dp(52), 1f))

        root.addView(miniPlayer, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(52)
        ).apply { leftMargin = dp(8); rightMargin = dp(8); topMargin = dp(5); bottomMargin = dp(5) })
        root.addView(bottomNavigation)
        setContentView(root)
        applySystemBarInsets(root)
        renderLibraryFilterChips()
        updateLibraryGridToggle()
        renderHomeFeed()
        showPage("home")
    }

    /**
     * Android 15+ enforces edge-to-edge for apps targeting API 35+.
     * Keep the app's content (especially the Home toolbar and bottom navigation)
     * inside the safe system-bar area rather than drawing underneath status icons
     * or the gesture-navigation handle.
     */
    private fun applySystemBarInsets(content: View) {
        content.setOnApplyWindowInsetsListener { view, insets ->
            val left: Int
            val top: Int
            val right: Int
            val bottom: Int

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val safe = insets.getInsets(
                    android.view.WindowInsets.Type.systemBars() or
                        android.view.WindowInsets.Type.displayCutout()
                )
                left = safe.left
                top = safe.top
                right = safe.right
                bottom = safe.bottom
            } else {
                @Suppress("DEPRECATION")
                run {
                    left = insets.systemWindowInsetLeft
                    top = insets.systemWindowInsetTop
                    right = insets.systemWindowInsetRight
                    bottom = insets.systemWindowInsetBottom
                }
            }

            if (view.paddingLeft != left || view.paddingTop != top ||
                view.paddingRight != right || view.paddingBottom != bottom
            ) {
                view.setPadding(left, top, right, bottom)
            }
            insets
        }
        content.requestApplyInsets()
    }

    private fun roundedBackground(color: Int, radius: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius.toFloat()
        }

    private fun smallIconButton(
        symbol: String,
        description: String,
        onClick: () -> Unit
    ): TextView = TextView(this).apply {
        text = symbol
        textSize = 24f
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        contentDescription = description
        minWidth = dp(42)
        minHeight = dp(42)
        setPadding(dp(4), 0, dp(4), 0)
        background = roundedBackground(Color.TRANSPARENT, dp(24))
        setOnClickListener { onClick() }
    }

    private fun openSettings() {
        settingsReturnPage = when (currentPage) {
            "player" -> "player"
            "library" -> "library"
            else -> "home"
        }
        showPage("settings")
    }

    private fun closeSettings() {
        showPage(settingsReturnPage)
    }

    private fun addSettingsRow(
        target: LinearLayout,
        title: String,
        description: String,
        action: () -> Unit
    ) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedBackground(Color.rgb(30, 30, 30), dp(9))
            setPadding(dp(14), dp(12), dp(12), dp(12))
            isClickable = true
            isFocusable = true
            contentDescription = "$title. $description"
            setOnClickListener { action() }
        }
        val copy = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
        }
        copy.addView(TextView(this).apply {
            text = title
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            maxLines = 1
        })
        copy.addView(TextView(this).apply {
            text = description
            textSize = 11f
            setTextColor(Color.rgb(165, 165, 165))
            setPadding(0, dp(3), 0, 0)
        })
        row.addView(copy, LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
        ))
        row.addView(TextView(this).apply {
            text = "›"
            textSize = 24f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(145, 145, 145))
            setPadding(dp(8), 0, 0, 0)
            contentDescription = "Open $title"
        }, LinearLayout.LayoutParams(dp(28), dp(42)))
        target.addView(row, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(8) })
    }

    private fun sectionHeading(label: String): TextView = TextView(this).apply {
        text = label
        textSize = 20f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(Color.WHITE)
    }

    private enum class BrowseCardArtwork {
        RECENT, MUSIC, ARTISTS, ALBUMS, PLAYLISTS, LOCAL_FILES
    }

    private inner class BrowseCardArtworkView(
        private val artwork: BrowseCardArtwork
    ) : View(this@MainActivity) {
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.4f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val scale = minOf(width / 78f, height / 72f)
            if (scale <= 0f) return
            val checkpoint = canvas.save()
            canvas.translate(width * 0.5f, height * 0.5f)
            canvas.scale(scale, scale)

            when (artwork) {
                BrowseCardArtwork.RECENT -> {
                    val rotated = canvas.save()
                    canvas.rotate(-18f)
                    canvas.drawCircle(0f, 0f, 29f, fill(150))
                    canvas.drawCircle(0f, 0f, 21f, stroke(205))
                    canvas.drawCircle(0f, 0f, 11f, stroke(205))
                    canvas.drawCircle(0f, 0f, 4f, fill(230))
                    canvas.restoreToCount(rotated)
                    canvas.drawRoundRect(RectF(-28f, 18f, 25f, 23f), 2.5f, 2.5f, fill(120))
                }

                BrowseCardArtwork.MUSIC -> {
                    canvas.drawCircle(0f, 0f, 30f, fill(42))
                    val heights = floatArrayOf(17f, 27f, 39f, 24f, 34f, 43f, 25f, 16f)
                    heights.forEachIndexed { index, barHeight ->
                        val x = -27f + index * 7.5f
                        canvas.drawRoundRect(
                            RectF(x, -barHeight / 2f, x + 4f, barHeight / 2f),
                            2f, 2f, fill(if (index % 2 == 0) 205 else 150)
                        )
                    }
                }

                BrowseCardArtwork.ARTISTS -> {
                    canvas.drawCircle(-12f, -15f, 9f, fill(215))
                    canvas.drawRoundRect(RectF(-26f, -3f, 2f, 25f), 12f, 12f, fill(175))
                    canvas.drawCircle(13f, -12f, 8f, fill(175))
                    canvas.drawRoundRect(RectF(1f, 0f, 26f, 23f), 11f, 11f, fill(125))
                    canvas.drawRoundRect(RectF(-4f, 11f, 22f, 27f), 8f, 8f, fill(205))
                }

                BrowseCardArtwork.ALBUMS -> {
                    val back = canvas.save()
                    canvas.rotate(-18f)
                    canvas.drawRoundRect(RectF(-26f, -27f, 15f, 24f), 4f, 4f, fill(115))
                    canvas.drawCircle(-5f, -3f, 10f, stroke(200))
                    canvas.restoreToCount(back)
                    val front = canvas.save()
                    canvas.rotate(13f)
                    canvas.drawRoundRect(RectF(-10f, -23f, 29f, 28f), 4f, 4f, fill(205))
                    canvas.drawCircle(9f, 1f, 11f, stroke(225))
                    canvas.drawCircle(9f, 1f, 3f, fill(230))
                    canvas.restoreToCount(front)
                }

                BrowseCardArtwork.PLAYLISTS -> {
                    val back = canvas.save()
                    canvas.rotate(-13f)
                    canvas.drawRoundRect(RectF(-25f, -27f, 13f, 25f), 4f, 4f, fill(115))
                    canvas.drawLine(-16f, -12f, 3f, -12f, stroke(205))
                    canvas.drawLine(-16f, -2f, 4f, -2f, stroke(205))
                    canvas.restoreToCount(back)
                    val front = canvas.save()
                    canvas.rotate(10f)
                    canvas.drawRoundRect(RectF(-8f, -22f, 28f, 28f), 4f, 4f, fill(190))
                    canvas.drawCircle(2f, -5f, 3f, fill(235))
                    canvas.drawLine(12f, -12f, 12f, 12f, stroke(230))
                    canvas.drawLine(19f, -9f, 19f, 12f, stroke(230))
                    canvas.restoreToCount(front)
                }

                BrowseCardArtwork.LOCAL_FILES -> {
                    val folder = Path().apply {
                        moveTo(-29f, -15f)
                        lineTo(-9f, -15f)
                        lineTo(-2f, -8f)
                        lineTo(28f, -8f)
                        lineTo(25f, 24f)
                        lineTo(-27f, 24f)
                        close()
                    }
                    canvas.drawPath(folder, fill(180))
                    canvas.drawRoundRect(RectF(-22f, -3f, 22f, 18f), 3f, 3f, stroke(225))
                    canvas.drawLine(2f, -9f, 2f, -28f, stroke(235))
                    canvas.drawLine(2f, -28f, 15f, -24f, stroke(235))
                    canvas.drawCircle(0f, -8f, 4f, fill(235))
                }
            }

            canvas.restoreToCount(checkpoint)
        }

        private fun fill(alpha: Int): Paint = fillPaint.apply {
            style = Paint.Style.FILL
            color = Color.argb(alpha, 255, 255, 255)
        }

        private fun stroke(alpha: Int): Paint = strokePaint.apply {
            color = Color.argb(alpha, 255, 255, 255)
        }
    }

    private fun createBrowseCard(
        label: String,
        color: Int,
        artwork: BrowseCardArtwork,
        mode: String
    ): View = FrameLayout(this).apply {
        background = roundedBackground(color, dp(9))
        clipToOutline = true
        setPadding(dp(12), dp(10), dp(10), dp(8))
        isClickable = true
        isFocusable = true
        contentDescription = "$label. Open $mode."
        setOnClickListener { openLibraryMode(mode) }
        addView(TextView(this@MainActivity).apply {
            text = label
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT
        ))
        addView(BrowseCardArtworkView(artwork), FrameLayout.LayoutParams(
            dp(78), dp(70), Gravity.BOTTOM or Gravity.END
        ).apply {
            rightMargin = dp(2)
            bottomMargin = dp(1)
        })
    }

    private fun startVoiceSearch() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Search your music library")
        }
        try {
            startActivityForResult(intent, REQUEST_VOICE_SEARCH)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "Voice search is not available on this device", Toast.LENGTH_SHORT).show()
        }
    }

    private fun renderSearchResults() {
        if (!::searchInput.isInitialized || !::searchResultsRows.isInitialized) return
        searchResultsRows.removeAllViews()
        val query = searchInput.text?.toString()?.trim().orEmpty()
        browseGridPanel.visibility = if (query.isBlank()) View.VISIBLE else View.GONE
        searchResultsRows.visibility = if (query.isBlank()) View.GONE else View.VISIBLE
        catalogSearchPanel.visibility = if (query.isBlank()) View.GONE else View.VISIBLE
        radioSearchPanel.visibility = if (query.isBlank()) View.GONE else View.VISIBLE
        if (query.isBlank()) {
            selectedLocalSearchFilter = LocalSearchFilter.ALL
            localSearchFilterRow.visibility = View.GONE
            localSearchFilterRow.removeAllViews()
            catalogRequestId++
            radioRequestId++
            catalogSearchRows.removeAllViews()
            radioSearchRows.removeAllViews()
            return
        }

        localSearchFilterRow.visibility = View.VISIBLE
        renderLocalSearchFilterRow()

        val matchingLibrary = LocalLibraryFilter.filter(libraryStore.snapshot(), query)
        val results = LocalSearchFilterPolicy.apply(matchingLibrary, selectedLocalSearchFilter)
        val userPlaylists = results.playlists.filter { it.id != LIKED_SONGS_PLAYLIST_ID }
        if (results.tracks.isEmpty() && userPlaylists.isEmpty()) {
            val emptyMessage = when (selectedLocalSearchFilter) {
                LocalSearchFilter.ALL -> "No local music found for \"$query\""
                LocalSearchFilter.SONGS -> "No local songs found for \"$query\""
                LocalSearchFilter.PLAYLISTS -> "No matching playlists found for \"$query\""
            }
            searchResultsRows.addView(TextView(this).apply {
                text = emptyMessage
                textSize = 13f
                setTextColor(Color.rgb(170, 170, 170))
                setPadding(0, dp(14), 0, dp(8))
            })
        }
        if (results.tracks.isNotEmpty()) {
            searchResultsRows.addView(sectionHeading("Your songs").apply {
                textSize = 18f
                setPadding(0, dp(12), 0, dp(6))
            })
            results.tracks.forEach { addTrackRowTo(searchResultsRows, it) }
        }
        if (userPlaylists.isNotEmpty()) {
            searchResultsRows.addView(sectionHeading("Your playlists").apply {
                textSize = 18f
                setPadding(0, dp(12), 0, dp(6))
            })
            userPlaylists.forEach { playlist ->
                searchResultsRows.addView(TextView(this).apply {
                    text = "☷   " + playlist.name + "   •   " + playlist.trackUris.size + " tracks"
                    textSize = 14f
                    setTextColor(Color.WHITE)
                    setPadding(0, dp(12), 0, dp(12))
                    setOnClickListener { startQueue(playlist.trackUris.map(Uri::parse)) }
                })
            }
        }
    }

    private fun renderLocalSearchFilterRow() {
        if (!::localSearchFilterRow.isInitialized) return
        localSearchFilterRow.removeAllViews()
        LocalSearchFilter.entries.forEach { filter ->
            val selected = filter == selectedLocalSearchFilter
            val chip = TextView(this).apply {
                text = filter.label
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(if (selected) Color.BLACK else Color.WHITE)
                background = roundedBackground(
                    if (selected) Color.rgb(30, 215, 96) else Color.rgb(43, 43, 43),
                    dp(18)
                )
                setPadding(dp(14), dp(8), dp(14), dp(8))
                isClickable = true
                isFocusable = true
                isSelected = selected
                contentDescription = "${filter.label} local search results" +
                    if (selected) ", selected" else ""
                setOnClickListener {
                    if (selectedLocalSearchFilter != filter) {
                        selectedLocalSearchFilter = filter
                        renderSearchResults()
                    }
                }
            }
            localSearchFilterRow.addView(chip, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(48)
            ).apply {
                marginEnd = dp(8)
            })
        }
    }

    private fun showCatalogTypeMenu() {
        val types = MusicBrainzEntityType.entries
        AlertDialog.Builder(this)
            .setTitle("Search catalog for")
            .setItems(types.map { it.label }.toTypedArray()) { _, which ->
                selectedCatalogType = types[which]
                catalogTypeButton.text = types[which].label + "  ▾"
                catalogRequestId++
                resetCatalogPaginationState()
                catalogSearchRows.removeAllViews()
                catalogSearchButton.isEnabled = true
                catalogSearchButton.text = "Search public catalog"
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun searchPublicCatalog() {
        val query = MusicBrainzQueryPolicy.normalize(searchInput.text?.toString().orEmpty())
        if (query == null) {
            Toast.makeText(this, "Enter at least 2 characters (maximum 120)", Toast.LENGTH_SHORT).show()
            return
        }
        catalogSearchQuery = query
        catalogSearchType = selectedCatalogType
        catalogNextOffset = 0
        catalogTotalCount = 0
        loadCatalogPage(offset = 0, clearResults = true)
    }

    private fun searchAppleCatalog() {
        val query = AppleMusicQueryPolicy.normalize(searchInput.text?.toString().orEmpty())
        if (query == null) {
            Toast.makeText(this, "Enter at least 2 characters (maximum 120)", Toast.LENGTH_SHORT).show()
            return
        }
        val type = when (selectedCatalogType) {
            MusicBrainzEntityType.RECORDING -> AppleMusicEntityType.SONG
            MusicBrainzEntityType.RELEASE_GROUP -> AppleMusicEntityType.ALBUM
            MusicBrainzEntityType.ARTIST -> AppleMusicEntityType.ARTIST
        }
        val requestId = ++catalogRequestId
        catalogPageRequestInFlight = true
        catalogSearchButton.isEnabled = false
        appleCatalogSearchButton.isEnabled = false
        appleCatalogSearchButton.text = "Searching Apple Music…"
        catalogSearchRows.removeAllViews()

        catalogExecutor.execute {
            val result = runCatching { appleMusicCatalog.search(query, type) }
            mainExecutor.execute {
                if (isFinishing || isDestroyed || requestId != catalogRequestId) return@execute
                catalogPageRequestInFlight = false
                catalogSearchButton.isEnabled = true
                appleCatalogSearchButton.isEnabled = true
                appleCatalogSearchButton.text = "Search Apple Music catalog"
                catalogSearchRows.removeAllViews()
                result.onSuccess { page ->
                    if (page.results.isEmpty()) {
                        addCatalogPageStatus("No Apple Music matches found.", Color.rgb(160, 160, 160))
                    } else {
                        addCatalogPageStatus(
                            "Showing ${page.results.size} of ${page.totalCount} Apple Music matches",
                            Color.rgb(145, 145, 145)
                        )
                        page.results.forEach(::addAppleCatalogResultRow)
                    }
                }.onFailure { error ->
                    addCatalogPageStatus(
                        error.message ?: "Apple Music catalog search failed. Try again.",
                        Color.rgb(220, 145, 145)
                    )
                    addAppleCatalogRetryButton()
                }
            }
        }
    }

    private fun searchRadioBrowser() {
        val query = runCatching {
            RadioBrowserStationPolicy.normalizeQuery(searchInput.text?.toString().orEmpty())
        }.getOrElse {
            Toast.makeText(this, "Enter at least 2 characters (maximum 80)", Toast.LENGTH_SHORT).show()
            return
        }
        radioCollectionMode = "Search"
        val requestId = ++radioRequestId
        radioSearchButton.isEnabled = false
        radioSearchButton.text = "Searching stations…"
        radioSearchRows.removeAllViews()
        catalogExecutor.execute {
            val result = runCatching { radioBrowserClient.search(query) }
            mainExecutor.execute {
                if (isFinishing || isDestroyed || requestId != radioRequestId) return@execute
                radioSearchButton.isEnabled = true
                radioSearchButton.text = "Search radio stations"
                radioSearchRows.removeAllViews()
                result.onSuccess { stations ->
                    if (stations.isEmpty()) {
                        addRadioSearchStatus("No HTTPS stations found. Try another search.")
                    } else {
                        addRadioSearchStatus("Found ${stations.size} stations")
                        stations.forEach(::addRadioStationRow)
                    }
                }.onFailure { error ->
                    addRadioSearchStatus(error.message ?: "Radio station search failed.")
                    val retry = Button(this@MainActivity).apply {
                        text = "Retry radio search"
                        isAllCaps = false
                        setOnClickListener { searchRadioBrowser() }
                    }
                    radioSearchRows.addView(retry)
                }
            }
        }
    }

    private fun renderSavedRadioStations(mode: String) {
        if (!::radioSearchRows.isInitialized) return
        radioSearchRows.removeAllViews()
        val stations = if (mode == "Favorites") {
            radioStationStore.favoriteStations()
        } else {
            radioStationStore.recentStations()
        }
        if (stations.isEmpty()) {
            addRadioSearchStatus(
                if (mode == "Favorites") "No favorite stations yet. Tap ☆ on a station to save it."
                else "No recently played radio stations yet."
            )
            return
        }
        addRadioSearchStatus(if (mode == "Favorites") "Saved favorites" else "Recently played")
        stations.forEach { addRadioStationRow(it) }
    }

    private fun renderRadioQueue() {
        if (!::radioSearchRows.isInitialized) return
        radioSearchRows.removeAllViews()
        val stations = radioStationStore.radioQueueStations()
        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val playAll = Button(this).apply {
            text = "Play radio queue"
            isAllCaps = false
            isEnabled = stations.isNotEmpty()
            setOnClickListener { playRadioQueue() }
        }
        actions.addView(playAll, LinearLayout.LayoutParams(0, dp(42), 1f))
        val clear = Button(this).apply {
            text = "Clear"
            isAllCaps = false
            isEnabled = stations.isNotEmpty()
            setOnClickListener {
                radioStationStore.clearRadioQueue()
                renderRadioQueue()
            }
        }
        actions.addView(clear, LinearLayout.LayoutParams(dp(78), dp(42)).apply {
            marginStart = dp(6)
        })
        radioSearchRows.addView(actions)
        if (stations.isEmpty()) {
            addRadioSearchStatus("Your radio queue is empty. Add stations from Search or Favorites.")
            return
        }
        addRadioSearchStatus("${stations.size} stations queued · maximum 50")
        stations.forEach(::addRadioStationRow)
    }

    private fun LinearLayout.childrenSequence(): Sequence<View> =
        (0 until childCount).asSequence().map(::getChildAt)

    private fun addRadioSearchStatus(message: String) {
        radioSearchRows.addView(TextView(this).apply {
            text = message
            textSize = 12f
            setTextColor(Color.rgb(155, 155, 155))
            setPadding(0, dp(8), 0, dp(6))
        })
    }

    private fun addRadioStationRow(station: RadioBrowserStation, queueIndex: Int? = null) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(9), 0, dp(9))
        }
        val details = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        details.addView(TextView(this).apply {
            text = station.name
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            maxLines = 2
        })
        val metadata = listOfNotNull(
            station.country,
            station.codec,
            station.bitrateKbps?.let { "$it kbps" }
        ).joinToString(" · ").ifBlank { station.tags.orEmpty() }
        details.addView(TextView(this).apply {
            text = metadata.ifBlank { "Radio Browser station" }
            textSize = 11f
            setTextColor(Color.rgb(150, 150, 150))
            maxLines = 2
        })
        row.addView(details, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val favorite = Button(this).apply {
            text = if (radioStationStore.isFavorite(station.id)) "★" else "☆"
            textSize = 17f
            isAllCaps = false
            minWidth = dp(40)
            setOnClickListener {
                val saved = radioStationStore.toggleFavorite(station)
                text = if (saved) "★" else "☆"
                Toast.makeText(
                    this@MainActivity,
                    if (saved) "Added to radio favorites" else "Removed from radio favorites",
                    Toast.LENGTH_SHORT
                ).show()
                if (radioCollectionMode == "Favorites") renderSavedRadioStations("Favorites")
            }
        }
        row.addView(favorite, LinearLayout.LayoutParams(dp(42), dp(40)).apply {
            marginStart = dp(4)
        })
        val queue = Button(this).apply {
            text = "+"
            textSize = 17f
            isAllCaps = false
            contentDescription = "Add ${station.name} to radio queue"
            setOnClickListener {
                val added = radioStationStore.addToRadioQueue(station)
                Toast.makeText(
                    this@MainActivity,
                    if (added) "Added to radio queue" else "Already queued or queue is full",
                    Toast.LENGTH_SHORT
                ).show()
                if (radioCollectionMode == "Queue") renderRadioQueue()
            }
        }
        row.addView(queue, LinearLayout.LayoutParams(dp(40), dp(40)).apply {
            marginStart = dp(3)
        })
        if (radioCollectionMode == "Queue") {
            val up = Button(this).apply {
                text = "↑"
                isAllCaps = false
                isEnabled = (queueIndex ?: 0) > 0
                contentDescription = "Move ${station.name} up in radio queue"
                setOnClickListener {
                    val index = radioStationStore.radioQueueStations().indexOfFirst { it.id == station.id }
                    if (radioStationStore.moveRadioQueueStation(index, index - 1)) renderRadioQueue()
                }
            }
            row.addView(up, LinearLayout.LayoutParams(dp(36), dp(40)).apply {
                marginStart = dp(3)
            })
            val down = Button(this).apply {
                text = "↓"
                isAllCaps = false
                isEnabled = (queueIndex ?: Int.MAX_VALUE) < radioStationStore.radioQueueStations().lastIndex
                contentDescription = "Move ${station.name} down in radio queue"
                setOnClickListener {
                    val index = radioStationStore.radioQueueStations().indexOfFirst { it.id == station.id }
                    if (radioStationStore.moveRadioQueueStation(index, index + 1)) renderRadioQueue()
                }
            }
            row.addView(down, LinearLayout.LayoutParams(dp(36), dp(40)).apply {
                marginStart = dp(2)
            })
            val remove = Button(this).apply {
                text = "×"
                isAllCaps = false
                contentDescription = "Remove ${station.name} from radio queue"
                setOnClickListener {
                    radioStationStore.removeFromRadioQueue(station.id)
                    renderRadioQueue()
                }
            }
            row.addView(remove, LinearLayout.LayoutParams(dp(40), dp(40)).apply {
                marginStart = dp(3)
            })
        }
        val play = Button(this).apply {
            text = "Play"
            textSize = 11f
            isAllCaps = false
            setOnClickListener { playRadioStation(station) }
        }
        row.addView(play, LinearLayout.LayoutParams(dp(68), dp(40)).apply {
            marginStart = dp(4)
        })
        radioSearchRows.addView(row)
        radioSearchRows.addView(View(this).apply {
            setBackgroundColor(Color.rgb(42, 42, 42))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)))
    }

    private fun showRemoteStreamDialog() {
        val input = EditText(this).apply {
            hint = "https://your-server.example/music/track.mp3"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine(true)
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(input, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(52)
            ))
            addView(TextView(this@MainActivity).apply {
                text = "Enter a direct HTTPS audio URL from a server or music source you are authorized to use."
                textSize = 12f
                setTextColor(Color.LTGRAY)
            })
        }
        AlertDialog.Builder(this)
            .setTitle("Play from server")
            .setView(container)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Play") { _, _ ->
                val raw = input.text.toString().trim()
                val uri = runCatching { Uri.parse(raw) }.getOrNull()
                val valid = uri != null &&
                    uri.scheme.equals("https", ignoreCase = true) &&
                    !uri.host.isNullOrBlank() &&
                    uri.userInfo == null &&
                    (uri.port == -1 || uri.port == 443) &&
                    uri.fragment == null
                if (!valid) {
                    Toast.makeText(this, "Use a valid HTTPS audio URL without embedded credentials.", Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                val controller = mediaController
                if (controller == null) {
                    Toast.makeText(this, "Playback service is connecting. Try again shortly.", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val title = uri.lastPathSegment?.substringAfterLast('/')?.takeIf(String::isNotBlank)
                    ?: "Server audio"
                val item = MediaItem.Builder()
                    .setMediaId("remote:${uri}")
                    .setUri(uri)
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle(title)
                            .setArtist("Remote server")
                            .build()
                    )
                    .build()
                controller.setMediaItem(item)
                controller.prepare()
                controller.play()
                statusText.text = "Connecting to remote audio…"
                showPage("home")
            }
            .show()
    }

    private fun radioMediaItem(station: RadioBrowserStation): MediaItem =
        MediaItem.Builder()
            .setMediaId("radio:${station.id}")
            .setUri(Uri.parse(station.streamUrl))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(station.name)
                    .setArtist("Radio Browser")
                    .build()
            )
            .build()

    private fun playRadioStation(station: RadioBrowserStation) {
        val controller = mediaController
        if (controller == null) {
            Toast.makeText(this, "Playback service is connecting. Try again shortly.", Toast.LENGTH_SHORT).show()
            return
        }
        radioStationStore.recordRecent(station)
        controller.setMediaItem(radioMediaItem(station))
        controller.prepare()
        controller.play()
        statusText.text = "Connecting to ${station.name}…"
        showPage("home")
    }

    private fun playRadioQueue() {
        val controller = mediaController
        if (controller == null) {
            Toast.makeText(this, "Playback service is connecting. Try again shortly.", Toast.LENGTH_SHORT).show()
            return
        }
        val stations = radioStationStore.radioQueueStations()
        if (stations.isEmpty()) {
            Toast.makeText(this, "Your radio queue is empty.", Toast.LENGTH_SHORT).show()
            return
        }
        stations.forEach(radioStationStore::recordRecent)
        controller.setMediaItems(stations.map(::radioMediaItem), 0, 0L)
        controller.prepare()
        controller.play()
        statusText.text = "Playing radio queue · ${stations.size} stations"
        showPage("home")
    }

    private fun addAppleCatalogRetryButton() {
        val button = Button(this).apply {
            text = "Retry Apple Music search"
            textSize = 12f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = roundedBackground(Color.rgb(48, 48, 48), dp(20))
            setOnClickListener { searchAppleCatalog() }
        }
        catalogSearchRows.addView(button, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(44)
        ).apply { topMargin = dp(6) })
    }

    private fun addAppleCatalogResultRow(result: AppleMusicResult) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(8))
            contentDescription = "View Apple Music details for ${result.title}"
            setOnClickListener { showAppleCatalogDetails(result) }
        }
        row.addView(TextView(this).apply {
            text = when (result.type) {
                AppleMusicEntityType.SONG -> "♫"
                AppleMusicEntityType.ALBUM -> "▣"
                AppleMusicEntityType.ARTIST -> "♙"
            }
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(30, 215, 96))
        }, LinearLayout.LayoutParams(dp(42), dp(48)))
        val details = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
        }
        details.addView(TextView(this).apply {
            text = result.title
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        val subtitle = listOfNotNull(
            result.artist,
            result.album?.takeIf { result.type == AppleMusicEntityType.SONG }
        ).distinct().joinToString(" · ")
        if (subtitle.isNotBlank()) {
            details.addView(TextView(this).apply {
                text = subtitle
                textSize = 11f
                setTextColor(Color.rgb(175, 175, 175))
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
        }
        val duration = result.durationMs?.let(::formatTime)
        if (duration != null) {
            details.addView(TextView(this).apply {
                text = duration
                textSize = 10f
                setTextColor(Color.rgb(140, 140, 140))
            })
        }
        if (result.type == AppleMusicEntityType.SONG) {
            details.addView(TextView(this).apply {
                text = "Find possible local match"
                textSize = 11f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.rgb(80, 220, 130))
                setPadding(0, dp(5), 0, 0)
                isClickable = true
                isFocusable = true
                setOnClickListener { showAppleLocalMatches(result) }
            })
        }
        row.addView(details, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(TextView(this).apply {
            text = "↗"
            textSize = 18f
            setTextColor(Color.rgb(150, 150, 150))
            contentDescription = "Open store page"
        }, LinearLayout.LayoutParams(dp(30), dp(40)))
        catalogSearchRows.addView(row)
        catalogSearchRows.addView(View(this).apply {
            setBackgroundColor(Color.rgb(40, 40, 40))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)))
    }

    private fun showAppleCatalogDetails(result: AppleMusicResult) {
        val kind = when (result.type) {
            AppleMusicEntityType.SONG -> "Song"
            AppleMusicEntityType.ALBUM -> "Album"
            AppleMusicEntityType.ARTIST -> "Artist"
        }
        val metadata = buildList {
            add(kind)
            result.artist?.let { add("Artist: $it") }
            result.album?.takeIf { result.type == AppleMusicEntityType.SONG }?.let { add("Album: $it") }
            result.durationMs?.let { add("Duration: ${formatTime(it)}") }
            add("Apple catalog ID: ${result.id}")
            add("")
            add("Catalog information only. Audio is not streamed or downloaded by this result.")
        }.joinToString("\n")
        val dialog = AlertDialog.Builder(this)
            .setTitle(result.title)
            .setMessage(metadata)
            .setPositiveButton("Open Apple Music") { _, _ ->
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(result.storeUrl)))
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(
                        this,
                        "No browser or store app can open this Apple Music link.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            .setNegativeButton("Close", null)
            .apply {
                if (result.type == AppleMusicEntityType.ALBUM) {
                    setNeutralButton("Load tracklist", null)
                }
            }
            .create()
        dialog.setOnShowListener {
            if (result.type == AppleMusicEntityType.ALBUM) {
                val tracklistButton = dialog.getButton(AlertDialog.BUTTON_NEUTRAL)
                    ?: return@setOnShowListener
                tracklistButton.setOnClickListener {
                    tracklistButton.isEnabled = false
                    tracklistButton.text = "Loading…"
                    val requestId = ++catalogDetailRequestId
                    catalogExecutor.execute {
                        val loaded = runCatching {
                            appleMusicCatalog.lookupAlbumTracks(result.id)
                        }
                        mainExecutor.execute {
                            if (isFinishing || isDestroyed || requestId != catalogDetailRequestId ||
                                !dialog.isShowing
                            ) return@execute
                            loaded.onSuccess { tracks ->
                                val trackText = if (tracks.isEmpty()) {
                                    "No track listing was returned by Apple."
                                } else {
                                    val visibleTracks = tracks.take(MAX_APPLE_ALBUM_TRACKS_IN_DETAILS)
                                    buildString {
                                        append("Tracklist (")
                                        append(tracks.size)
                                        append(" tracks):\n")
                                        visibleTracks.forEachIndexed { index, track ->
                                            append(index + 1)
                                            append(". ")
                                            append(track.title)
                                            track.durationMs?.let {
                                                append("  ·  ")
                                                append(formatTime(it))
                                            }
                                            append('\n')
                                        }
                                        if (tracks.size > visibleTracks.size) {
                                            append("…and ")
                                            append(tracks.size - visibleTracks.size)
                                            append(" more")
                                        }
                                    }.trimEnd()
                                }
                                dialog.setMessage(metadata + "\n\n" + trackText)
                            }.onFailure { error ->
                                dialog.setMessage(
                                    metadata + "\n\n" +
                                        (error.message ?: "Could not load the album tracklist.")
                                )
                            }
                            tracklistButton.isEnabled = true
                            tracklistButton.text = "Reload tracklist"
                        }
                    }
                }
            }
        }
        dialog.show()
    }

    private fun showAppleLocalMatches(result: AppleMusicResult) {
        val matchRows = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        val scroll = ScrollView(this).apply { addView(matchRows) }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Possible local matches")
            .setView(scroll)
            .setNegativeButton("Close", null)
            .create()
        matchRows.addView(TextView(this).apply {
            text = "Comparing title, artist and album. Suggestions are estimates and never modify your files."
            textSize = 12f
            setTextColor(Color.rgb(160, 160, 160))
            setPadding(0, 0, 0, dp(10))
        })
        val progress = TextView(this).apply {
            text = "Checking your local library…"
            textSize = 12f
            setTextColor(Color.rgb(180, 180, 180))
        }
        matchRows.addView(progress)
        dialog.show()

        catalogMatchExecutor.execute {
            val loaded = runCatching {
                val tracks = libraryStore.snapshot().tracks
                tracks to AppleMusicLocalMatchPolicy.rank(tracks, result)
            }
            mainExecutor.execute {
                if (isFinishing || isDestroyed || !dialog.isShowing) return@execute
                matchRows.removeAllViews()
                loaded.onSuccess { (tracks, matches) ->
                    when {
                        tracks.isEmpty() -> addCatalogLocalMatchMessage(
                            matchRows,
                            "Import local audio to see possible matches here."
                        )
                        matches.isEmpty() -> addCatalogLocalMatchMessage(
                            matchRows,
                            "No likely local matches were found. Your files have not been changed."
                        )
                        else -> matches.forEach { match ->
                            val item = LinearLayout(this).apply {
                                orientation = LinearLayout.VERTICAL
                                setPadding(dp(4), dp(9), dp(4), dp(9))
                                isClickable = true
                                isFocusable = true
                                contentDescription = "Possible match: ${match.track.displayTitle}, estimated score ${match.score} percent"
                                setOnClickListener {
                                    AlertDialog.Builder(this@MainActivity)
                                        .setTitle(match.track.displayTitle)
                                        .setMessage(
                                            "Estimated match: ${match.score}/100 · ${match.confidence.label}. " +
                                                "This is only a suggestion and does not change the file."
                                        )
                                        .setPositiveButton("Play local file") { _, _ ->
                                            startQueue(listOf(Uri.parse(match.track.uri)))
                                        }
                                        .setNegativeButton("Cancel", null)
                                        .show()
                                }
                            }
                            item.addView(TextView(this).apply {
                                text = match.track.displayTitle
                                textSize = 13f
                                typeface = Typeface.DEFAULT_BOLD
                                setTextColor(Color.WHITE)
                            })
                            item.addView(TextView(this).apply {
                                text = "${match.score}/100 · ${match.confidence.label}"
                                textSize = 11f
                                setTextColor(Color.rgb(80, 220, 130))
                            })
                            matchRows.addView(item)
                            matchRows.addView(View(this).apply {
                                setBackgroundColor(Color.rgb(42, 42, 42))
                            }, LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT, dp(1)
                            ))
                        }
                    }
                }.onFailure {
                    addCatalogLocalMatchMessage(
                        matchRows,
                        "Local files could not be checked. Your library has not been changed.",
                        Color.rgb(215, 145, 145)
                    )
                }
            }
        }
    }

    private fun resetCatalogPaginationState() {
        catalogSearchQuery = null
        catalogNextOffset = 0
        catalogTotalCount = 0
        catalogPageRequestInFlight = false
        catalogLoadMoreView = null
        catalogPageStatusView = null
    }

    private fun loadCatalogPage(offset: Int, clearResults: Boolean) {
        val query = catalogSearchQuery ?: return
        if (catalogPageRequestInFlight || offset < 0) return
        val type = catalogSearchType
        val requestId = ++catalogRequestId
        catalogPageRequestInFlight = true

        if (clearResults) {
            catalogSearchButton.isEnabled = false
            catalogSearchButton.text = "Searching…"
            catalogSearchRows.removeAllViews()
        } else {
            removeCatalogPaginationFooter()
            addCatalogPageStatus("Loading more matches…", Color.rgb(160, 160, 160))
        }

        catalogExecutor.execute {
            val result = runCatching { musicBrainzCatalog.search(query, type, offset) }
            mainExecutor.execute {
                if (isFinishing || isDestroyed || requestId != catalogRequestId) return@execute
                catalogPageRequestInFlight = false
                if (clearResults) {
                    catalogSearchButton.isEnabled = true
                    catalogSearchButton.text = "Search public catalog"
                }
                removeCatalogPaginationFooter()

                result.onSuccess { page ->
                    if (clearResults) catalogSearchRows.removeAllViews()
                    if (page.results.isEmpty()) {
                        addCatalogPageStatus(
                            if (offset == 0) "No catalog matches found." else "No more matches were returned.",
                            Color.rgb(160, 160, 160)
                        )
                        catalogNextOffset = page.nextOffset
                        catalogTotalCount = page.totalCount
                    } else {
                        page.results.forEach(::addCatalogResultRow)
                        catalogNextOffset = page.nextOffset
                        catalogTotalCount = page.totalCount.coerceAtLeast(catalogNextOffset)
                        addCatalogPageStatus(
                            "Showing ${catalogNextOffset} of ${catalogTotalCount} matches",
                            Color.rgb(145, 145, 145)
                        )
                        if (page.hasMore) addCatalogLoadMoreButton()
                    }
                }.onFailure { error ->
                    addCatalogPageStatus(
                        error.message ?: "Catalog search failed. Try again.",
                        Color.rgb(220, 145, 145)
                    )
                    addCatalogRetryButton(offset, clearResults)
                }
            }
        }
    }

    private fun removeCatalogPaginationFooter() {
        catalogLoadMoreView?.let { (it.parent as? ViewGroup)?.removeView(it) }
        catalogPageStatusView?.let { (it.parent as? ViewGroup)?.removeView(it) }
        catalogLoadMoreView = null
        catalogPageStatusView = null
    }

    private fun addCatalogPageStatus(message: String, color: Int) {
        val status = TextView(this).apply {
            text = message
            textSize = 11f
            setTextColor(color)
            setPadding(dp(4), dp(10), dp(4), dp(8))
        }
        catalogSearchRows.addView(status)
        catalogPageStatusView = status
    }

    private fun addCatalogLoadMoreButton() {
        val button = Button(this).apply {
            text = "Load more results"
            textSize = 12f
            isAllCaps = false
            setTextColor(Color.BLACK)
            background = roundedBackground(Color.rgb(30, 215, 96), dp(20))
            setOnClickListener {
                if (!catalogPageRequestInFlight) loadCatalogPage(catalogNextOffset, clearResults = false)
            }
        }
        catalogSearchRows.addView(button, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(44)
        ).apply { topMargin = dp(6) })
        catalogLoadMoreView = button
    }

    private fun addCatalogRetryButton(offset: Int, clearResults: Boolean) {
        val button = Button(this).apply {
            text = "Retry"
            textSize = 12f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = roundedBackground(Color.rgb(48, 48, 48), dp(20))
            setOnClickListener {
                if (!catalogPageRequestInFlight) loadCatalogPage(offset, clearResults)
            }
        }
        catalogSearchRows.addView(button, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(44)
        ).apply { topMargin = dp(6) })
        catalogLoadMoreView = button
    }

    private fun addCatalogResultRow(
        result: MusicBrainzResult,
        target: LinearLayout = catalogSearchRows
    ) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(8))
            setOnClickListener { showCatalogResultDetails(result) }
        }
        row.addView(TextView(this).apply {
            text = when (result.type) {
                MusicBrainzEntityType.RECORDING -> "♫"
                MusicBrainzEntityType.RELEASE_GROUP -> "▣"
                MusicBrainzEntityType.ARTIST -> "♙"
            }
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(30, 215, 96))
        }, LinearLayout.LayoutParams(dp(42), dp(48)))
        val details = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
        }
        details.addView(TextView(this).apply {
            text = result.title
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        result.subtitle?.let { subtitle ->
            details.addView(TextView(this).apply {
                text = subtitle
                textSize = 11f
                setTextColor(Color.rgb(175, 175, 175))
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
        }
        result.detail?.let { detail ->
            details.addView(TextView(this).apply {
                text = detail
                textSize = 10f
                setTextColor(Color.rgb(140, 140, 140))
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
        }
        row.addView(details, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(TextView(this).apply {
            text = "›"
            textSize = 22f
            setTextColor(Color.rgb(150, 150, 150))
        }, LinearLayout.LayoutParams(dp(24), dp(40)))
        target.addView(row)
        target.addView(View(this).apply {
            setBackgroundColor(Color.rgb(40, 40, 40))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)))
    }

    private fun showCatalogResultDetails(result: MusicBrainzResult) {
        openCatalogDetail(result)
    }

    private fun openCatalogDetail(result: MusicBrainzResult) {
        catalogDetailReturnPage = if (currentPage == "catalogDetail") catalogDetailReturnPage else currentPage
        val requestId = ++catalogDetailRequestId
        showPage("catalogDetail")
        renderCatalogDetailLoading(result)
        catalogExecutor.execute {
            val loaded = runCatching {
                when (result.type) {
                    MusicBrainzEntityType.ARTIST -> musicBrainzCatalog.lookupArtist(result.id)
                    MusicBrainzEntityType.RELEASE_GROUP -> musicBrainzCatalog.lookupReleaseGroup(result.id)
                    MusicBrainzEntityType.RECORDING -> musicBrainzCatalog.lookupRecording(result.id)
                }
            }
            mainExecutor.execute {
                if (!isFinishing && !isDestroyed && requestId == catalogDetailRequestId &&
                    currentPage == "catalogDetail"
                ) {
                    loaded.onSuccess(::renderCatalogDetail)
                        .onFailure { renderCatalogDetailError(result.title, it.message ?: "Could not load catalog details.") }
                }
            }
        }
    }

    private fun renderCatalogDetailLoading(result: MusicBrainzResult) {
        catalogDetailContent.removeAllViews()
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(smallIconButton("‹", "Back to search") {
            catalogDetailRequestId++
            showPage(catalogDetailReturnPage)
        })
        header.addView(TextView(this).apply {
            text = result.type.label
            textSize = 12f
            setTextColor(Color.rgb(170, 170, 170))
            setPadding(dp(8), 0, 0, 0)
        })
        catalogDetailContent.addView(header)
        catalogDetailContent.addView(TextView(this).apply {
            text = result.title
            textSize = 25f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setPadding(0, dp(18), 0, dp(10))
        })
        catalogDetailContent.addView(TextView(this).apply {
            text = "Loading catalog details…"
            textSize = 13f
            setTextColor(Color.rgb(160, 160, 160))
        })
    }

    private fun renderCatalogDetailError(title: String, message: String) {
        catalogDetailContent.removeAllViews()
        catalogDetailContent.addView(smallIconButton("‹", "Back to search") {
            catalogDetailRequestId++
            showPage(catalogDetailReturnPage)
        })
        catalogDetailContent.addView(TextView(this).apply {
            text = title
            textSize = 24f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setPadding(0, dp(16), 0, dp(8))
        })
        catalogDetailContent.addView(TextView(this).apply {
            text = message
            textSize = 13f
            setTextColor(Color.rgb(215, 145, 145))
        })
    }

    private fun renderCatalogDetail(detail: MusicBrainzDetail) {
        catalogDetailContent.removeAllViews()
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(smallIconButton("‹", "Back to search") {
            catalogDetailRequestId++
            showPage(catalogDetailReturnPage)
        })
        header.addView(TextView(this).apply {
            text = detail.type.label
            textSize = 12f
            setTextColor(Color.rgb(170, 170, 170))
            setPadding(dp(8), 0, 0, 0)
        })
        catalogDetailContent.addView(header)

        catalogDetailContent.addView(TextView(this).apply {
            text = detail.title
            textSize = 26f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setPadding(0, dp(16), 0, dp(4))
        })
        detail.subtitle?.let { subtitle ->
            catalogDetailContent.addView(TextView(this).apply {
                text = subtitle
                textSize = 15f
                setTextColor(Color.rgb(205, 205, 205))
                setPadding(0, 0, 0, dp(4))
            })
        }
        detail.detail?.let { summary ->
            catalogDetailContent.addView(TextView(this).apply {
                text = summary
                textSize = 12f
                setTextColor(Color.rgb(155, 155, 155))
                setPadding(0, 0, 0, dp(12))
            })
        }
        detail.durationMs?.let { duration ->
            catalogDetailContent.addView(TextView(this).apply {
                text = "Duration · " + formatTime(duration)
                textSize = 12f
                setTextColor(Color.rgb(185, 185, 185))
                setPadding(0, 0, 0, dp(6))
            })
        }
        if (detail.isrcs.isNotEmpty()) {
            catalogDetailContent.addView(TextView(this).apply {
                text = "ISRC · " + detail.isrcs.joinToString(" · ")
                textSize = 11f
                setTextColor(Color.rgb(145, 145, 145))
                setPadding(0, 0, 0, dp(12))
            })
        }
        catalogDetailContent.addView(TextView(this).apply {
            text = "Catalog metadata · MusicBrainz"
            textSize = 11f
            setTextColor(Color.rgb(30, 215, 96))
            setPadding(0, 0, 0, dp(12))
        })

        when (detail.type) {
            MusicBrainzEntityType.ARTIST -> {
                catalogDetailContent.addView(sectionHeading("Albums and releases").apply {
                    textSize = 18f
                    setPadding(0, dp(10), 0, dp(6))
                })
                if (detail.albums.isEmpty()) {
                    addCatalogDetailEmpty("No release groups were returned for this artist.")
                } else {
                    detail.albums.forEach { album -> addCatalogResultRow(album, catalogDetailContent) }
                }
            }
            MusicBrainzEntityType.RELEASE_GROUP -> {
                catalogDetailContent.addView(sectionHeading("Tracklist").apply {
                    textSize = 18f
                    setPadding(0, dp(10), 0, dp(6))
                })
                if (detail.tracks.isEmpty()) {
                    addCatalogDetailEmpty("No tracklist was returned for this release group.")
                } else detail.tracks.forEach(::addCatalogTrackRow)
            }
            MusicBrainzEntityType.RECORDING -> {
                addCatalogRecordingLocalMatches(detail)
                catalogDetailContent.addView(sectionHeading("Associated releases").apply {
                    textSize = 18f
                    setPadding(0, dp(10), 0, dp(6))
                })
                if (detail.releases.isEmpty()) {
                    addCatalogDetailEmpty("No associated releases were returned for this recording.")
                } else {
                    detail.releases.forEach(::addCatalogReleaseRow)
                    if (detail.releases.size >= 25) {
                        addCatalogDetailEmpty("Up to 25 linked releases are shown. Open MusicBrainz for the full recording record.")
                    }
                }
            }
        }
        catalogDetailContent.addView(TextView(this).apply {
            text = "This page contains public metadata only. Tracks are not playable unless a separate authorized audio source provides them."
            textSize = 11f
            setTextColor(Color.rgb(145, 145, 145))
            setPadding(0, dp(16), 0, dp(12))
        })
        catalogDetailContent.addView(TextView(this).apply {
            text = "Open MusicBrainz ↗"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(30, 215, 96))
            setPadding(0, dp(4), 0, dp(12))
            setOnClickListener {
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(detail.webUrl))) }
                    .onFailure { Toast.makeText(this@MainActivity, "No browser is available", Toast.LENGTH_SHORT).show() }
            }
        })
    }

    private fun addCatalogDetailEmpty(message: String) {
        catalogDetailContent.addView(TextView(this).apply {
            text = message
            textSize = 12f
            setTextColor(Color.rgb(155, 155, 155))
            setPadding(0, dp(8), 0, dp(12))
        })
    }

    private fun addCatalogTrackRow(track: MusicBrainzTrack) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(8))
        }
        row.addView(TextView(this).apply {
            text = track.position
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(145, 145, 145))
        }, LinearLayout.LayoutParams(dp(38), dp(42)))
        val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        info.addView(TextView(this).apply {
            text = track.title
            textSize = 13f
            setTextColor(Color.WHITE)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        track.artist?.let { artist ->
            info.addView(TextView(this).apply {
                text = artist
                textSize = 10f
                setTextColor(Color.rgb(155, 155, 155))
            })
        }
        row.addView(info, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        track.durationMs?.let { duration ->
            row.addView(TextView(this).apply {
                text = formatTime(duration)
                textSize = 10f
                setTextColor(Color.rgb(150, 150, 150))
            })
        }
        catalogDetailContent.addView(row)
        catalogDetailContent.addView(View(this).apply {
            setBackgroundColor(Color.rgb(38, 38, 38))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)))
    }

    private fun addCatalogRecordingLocalMatches(detail: MusicBrainzDetail) {
        val matchRows = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        catalogDetailContent.addView(sectionHeading("Possible matches in your library").apply {
            textSize = 18f
            setPadding(0, dp(14), 0, dp(4))
        })
        catalogDetailContent.addView(TextView(this).apply {
            text = "Suggestions use title, artist and album similarity. Scores are estimates, not verified matches."
            textSize = 11f
            setTextColor(Color.rgb(145, 145, 145))
            setPadding(0, 0, 0, dp(8))
        })
        val progress = TextView(this).apply {
            text = "Checking your local library…"
            textSize = 12f
            setTextColor(Color.rgb(160, 160, 160))
            setPadding(0, dp(4), 0, dp(10))
        }
        matchRows.addView(progress)
        catalogDetailContent.addView(matchRows)

        val requestId = catalogDetailRequestId
        catalogMatchExecutor.execute {
            val loaded = runCatching {
                val tracks = libraryStore.snapshot().tracks
                tracks to MusicBrainzLocalMatchPolicy.rank(tracks, detail)
            }
            mainExecutor.execute {
                if (
                    isFinishing || isDestroyed ||
                    requestId != catalogDetailRequestId ||
                    currentPage != "catalogDetail"
                ) return@execute

                matchRows.removeAllViews()
                loaded.onSuccess { (tracks, matches) ->
                    when {
                        tracks.isEmpty() -> addCatalogLocalMatchMessage(
                            matchRows,
                            "Import local audio to see possible matches here."
                        )
                        matches.isEmpty() -> addCatalogLocalMatchMessage(
                            matchRows,
                            "No likely local matches were found. Your files have not been changed."
                        )
                        else -> matches.forEach { match ->
                            addCatalogLocalMatchRow(matchRows, match)
                        }
                    }
                }.onFailure {
                    addCatalogLocalMatchMessage(
                        matchRows,
                        "Local files could not be checked. Your library has not been changed.",
                        Color.rgb(215, 145, 145)
                    )
                }
            }
        }
    }

    private fun addCatalogLocalMatchMessage(
        target: LinearLayout,
        message: String,
        color: Int = Color.rgb(160, 160, 160)
    ) {
        target.addView(TextView(this).apply {
            text = message
            textSize = 12f
            setTextColor(color)
            setPadding(0, dp(4), 0, dp(10))
        })
    }

    private fun addCatalogLocalMatchRow(
        target: LinearLayout,
        match: MusicBrainzLocalMatch
    ) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(8))
            isClickable = true
            isFocusable = true
            contentDescription = "Possible match: ${match.track.displayTitle}, estimated score ${match.score} percent"
            setOnClickListener {
                AlertDialog.Builder(this@MainActivity)
                    .setTitle(match.track.displayTitle)
                    .setMessage(
                        "Estimated match score: ${match.score}/100 · ${match.confidence.label}\n\n" +
                            "This is only a suggestion. It does not change the file's tags or link it permanently. " +
                            "Choose Play local file to listen to this file."
                    )
                    .setPositiveButton("Play local file") { _, _ ->
                        startQueue(listOf(Uri.parse(match.track.uri)))
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
        }
        val details = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        details.addView(TextView(this).apply {
            text = match.track.displayTitle
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        val secondary = listOfNotNull(
            match.track.artist?.takeIf(String::isNotBlank),
            match.track.album?.takeIf(String::isNotBlank)
        ).joinToString(" · ")
        if (secondary.isNotBlank()) {
            details.addView(TextView(this).apply {
                text = secondary
                textSize = 10f
                setTextColor(Color.rgb(150, 150, 150))
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
        }
        row.addView(details, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(TextView(this).apply {
            text = "${match.score}%"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(
                when (match.confidence) {
                    MusicBrainzMatchConfidence.HIGH -> Color.rgb(30, 215, 96)
                    MusicBrainzMatchConfidence.MEDIUM -> Color.rgb(225, 190, 85)
                    MusicBrainzMatchConfidence.LOW -> Color.rgb(175, 175, 175)
                }
            )
            setPadding(dp(8), 0, dp(4), 0)
        })
        target.addView(row)
        target.addView(View(this).apply {
            setBackgroundColor(Color.rgb(38, 38, 38))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)))
    }

    private fun addCatalogReleaseRow(release: MusicBrainzRecordingRelease) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(8))
            isClickable = true
            isFocusable = true
            setOnClickListener { openCatalogExternalUrl(release.webUrl) }
        }
        val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        info.addView(TextView(this).apply {
            text = release.title
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        val metadata = listOfNotNull(release.date, release.country, release.status)
        if (metadata.isNotEmpty()) {
            info.addView(TextView(this).apply {
                text = metadata.joinToString(" · ")
                textSize = 10f
                setTextColor(Color.rgb(150, 150, 150))
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
        }
        row.addView(info, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(TextView(this).apply {
            text = "↗"
            textSize = 16f
            setTextColor(Color.rgb(30, 215, 96))
            setPadding(dp(8), 0, dp(4), 0)
        })
        catalogDetailContent.addView(row)
        catalogDetailContent.addView(View(this).apply {
            setBackgroundColor(Color.rgb(38, 38, 38))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)))
    }

    private fun openCatalogExternalUrl(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure {
                Toast.makeText(this, "No browser is available", Toast.LENGTH_SHORT).show()
            }
    }

    private fun addTrackRowTo(target: LinearLayout, track: LocalLibraryTrack) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), dp(5), dp(2), dp(5))
            setOnClickListener { startQueue(listOf(Uri.parse(track.uri))) }
        }
        val art = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(Color.rgb(42, 42, 42))
            setImageResource(android.R.drawable.ic_menu_gallery)
            contentDescription = "Artwork for " + track.displayTitle
        }
        row.addView(art, LinearLayout.LayoutParams(dp(48), dp(48)))
        loadLibraryArtwork(track, art)
        val details = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), 0, dp(4), 0)
        }
        details.addView(TextView(this).apply {
            text = track.displayTitle
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        details.addView(TextView(this).apply {
            text = listOfNotNull(track.artist, track.album).joinToString(" • ").ifBlank { track.displayName }
            textSize = 11f
            setTextColor(Color.rgb(165, 165, 165))
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        row.addView(details, LinearLayout.LayoutParams(0, dp(50), 1f))
        row.addView(TextView(this).apply {
            text = if (track.uri in libraryStore.likedTrackUris()) "♥" else "♡"
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(if (track.uri in libraryStore.likedTrackUris()) Color.rgb(30, 215, 96) else Color.LTGRAY)
            contentDescription = if (track.uri in libraryStore.likedTrackUris()) "Unlike " + track.displayTitle else "Like " + track.displayTitle
            setOnClickListener {
                libraryStore.toggleLikedTrack(track.uri)
                renderHomeFeed()
                renderLibrary()
                renderSearchResults()
            }
        }, LinearLayout.LayoutParams(dp(38), dp(48)))
        row.addView(TextView(this).apply {
            text = "▶"
            textSize = 15f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(30, 215, 96))
            contentDescription = "Play " + track.displayTitle
        }, LinearLayout.LayoutParams(dp(38), dp(48)))
        target.addView(row)
        target.addView(View(this).apply {
            setBackgroundColor(Color.rgb(38, 38, 38))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)))
    }

    private fun openLibraryMode(mode: String) {
        libraryMode = mode
        selectedArtistFilter = null
        selectedAlbumFilter = null
        renderLibraryFilterChips()
        renderLibrary()
        showPage("library")
    }

    private fun addLibraryFilter(label: String) {
        val active = libraryMode == label
        val chip = TextView(this).apply {
            text = label
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = roundedBackground(
                if (active) Color.rgb(58, 58, 58) else Color.rgb(31, 31, 31),
                dp(21)
            )
            setPadding(dp(15), dp(9), dp(15), dp(9))
            setOnClickListener {
                libraryMode = label
                selectedArtistFilter = null
                selectedAlbumFilter = null
                renderLibraryFilterChips()
                renderLibrary()
            }
        }
        libraryFilterRow.addView(chip, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, dp(38)
        ).apply { marginEnd = dp(8) })
    }

    private fun renderLibraryFilterChips() {
        if (!::libraryFilterRow.isInitialized) return
        libraryFilterRow.removeAllViews()
        listOf("Playlists", "By me", "Artists", "Albums").forEach(::addLibraryFilter)
    }

    private fun updateLibraryGridToggle() {
        if (!::libraryGridToggle.isInitialized) return
        libraryGridToggle.text = if (libraryGridMode) "☰" else "▦"
        libraryGridToggle.contentDescription = if (libraryGridMode) "Switch to list" else "Switch to grid"
    }

    private fun showLibrarySortMenu() {
        val options = arrayOf("Custom order", "Recently added", "A–Z")
        AlertDialog.Builder(this)
            .setTitle("Sort library")
            .setSingleChoiceItems(options, options.indexOf(librarySortMode).coerceAtLeast(0)) { dialog, which ->
                librarySortMode = options[which]
                librarySortLabel.text = "↕  " + librarySortMode
                dialog.dismiss()
                renderLibrary()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showPage(page: String) {
        currentPage = page
        pageHost.removeAllViews()
        when (page) {
            "search" -> pageHost.addView(searchPage)
            "catalogDetail" -> pageHost.addView(catalogDetailPage)
            "settings" -> pageHost.addView(settingsPage)
            "library" -> {
                (libraryPanel.parent as? ViewGroup)?.removeView(libraryPanel)
                libraryPageContent.addView(libraryPanel)
                pageHost.addView(libraryPage)
            }
            "player" -> pageHost.addView(playerPage)
            else -> pageHost.addView(homePage)
        }
        val isPlayer = page == "player"
        bottomNavigation.visibility = if (isPlayer) View.GONE else View.VISIBLE
        miniPlayer.visibility = if (isPlayer || mediaController?.mediaItemCount.orZero() == 0) {
            View.GONE
        } else View.VISIBLE
        updateNavigationSelection()
        if (page == "player") mediaController?.let(::renderPlayerState)
        if (page == "home") renderHomeFeed()
    }

    private fun updateNavigationSelection() {
        if (!::bottomNavigation.isInitialized) return
        val selected = when (currentPage) {
            "search", "catalogDetail" -> "Search"
            "library" -> "Your Library"
            "settings" -> ""
            else -> "Home"
        }
        for (index in 0 until bottomNavigation.childCount) {
            val item = bottomNavigation.getChildAt(index) as? LinearLayout ?: continue
            val icon = item.getChildAt(0) as? TextView ?: continue
            val label = item.getChildAt(1) as? TextView ?: continue
            val active = label.text.toString() == selected
            val tint = if (active) Color.rgb(30, 215, 96) else Color.rgb(175, 175, 175)
            icon.setTextColor(tint)
            label.setTextColor(tint)
        }
    }

    private fun Int?.orZero(): Int = this ?: 0

    private fun renderHomeFeed() {
        if (!::homeRows.isInitialized) return
        homeRows.removeAllViews()
        val snapshot = libraryStore.snapshot()
        val albums = LocalLibraryFilter.groupByAlbum(snapshot.tracks)
        val artists = LocalLibraryFilter.groupByArtist(snapshot.tracks)

        val shortcutScroller = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
        }
        val shortcutRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        fun addHomeShortcut(title: String, symbol: String, colors: IntArray, action: () -> Unit) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = roundedBackground(Color.rgb(42, 42, 42), dp(6))
                setOnClickListener { action() }
            }
            card.addView(TextView(this).apply {
                text = symbol
                textSize = 24f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                background = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR, colors
                ).apply { cornerRadius = dp(6).toFloat() }
            }, LinearLayout.LayoutParams(dp(58), dp(58)))
            card.addView(TextView(this).apply {
                text = title
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                setPadding(dp(10), 0, dp(14), 0)
            })
            shortcutRow.addView(card, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(58)
            ).apply { marginEnd = dp(8) })
        }
        addHomeShortcut(
            "Liked Songs", "♥",
            intArrayOf(Color.rgb(105, 37, 203), Color.rgb(52, 161, 186))
        ) { openLibraryMode("Liked Songs") }
        addHomeShortcut(
            "Local Files", "♫",
            intArrayOf(Color.rgb(21, 135, 85), Color.rgb(16, 92, 67))
        ) { openLibraryMode("By me") }
        shortcutScroller.addView(shortcutRow)
        homeRows.addView(shortcutScroller, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(62)
        ).apply { topMargin = dp(15) })

        fun addShelfHeading(title: String, actionLabel: String, action: () -> Unit) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(17), 0, dp(7))
            }
            row.addView(sectionHeading(title).apply { textSize = 19f },
                LinearLayout.LayoutParams(0, dp(34), 1f))
            row.addView(TextView(this).apply {
                text = actionLabel
                textSize = 12f
                setTextColor(Color.rgb(190, 190, 190))
                setOnClickListener { action() }
            })
            homeRows.addView(row)
        }

        fun addCompactEmptyShelf(
            symbol: String,
            title: String,
            subtitle: String,
            actionLabel: String,
            action: () -> Unit
        ) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(9), dp(10), dp(9))
                background = roundedBackground(Color.rgb(29, 29, 29), dp(9))
                isClickable = true
                isFocusable = true
                contentDescription = "$title. $subtitle. $actionLabel"
                setOnClickListener { action() }
            }
            row.addView(TextView(this).apply {
                text = symbol
                textSize = 21f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                background = roundedBackground(Color.rgb(48, 48, 48), dp(7))
            }, LinearLayout.LayoutParams(dp(42), dp(42)))

            val details = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), 0, dp(8), 0)
            }
            details.addView(TextView(this).apply {
                text = title
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            details.addView(TextView(this).apply {
                text = subtitle
                textSize = 10f
                setTextColor(Color.rgb(165, 165, 165))
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            row.addView(details, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(TextView(this).apply {
                text = actionLabel + "  ›"
                textSize = 11f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.rgb(30, 215, 96))
                gravity = Gravity.CENTER
            })
            homeRows.addView(row, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ))
        }

        addShelfHeading("Popular albums and singles", "See all") { openLibraryMode("Albums") }
        if (albums.isEmpty()) {
            addCompactEmptyShelf(
                symbol = "▣",
                title = "No album tags yet",
                subtitle = "Albums appear when your local tracks include album metadata.",
                actionLabel = "Browse"
            ) { openLibraryMode("Albums") }
        } else {
            val scroller = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
            val shelf = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            albums.take(12).forEach { group ->
                val representative = group.tracks.first()
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(0, 0, dp(11), 0)
                    setOnClickListener {
                        selectedAlbumFilter = group.name
                        selectedArtistFilter = null
                        libraryMode = "Albums"
                        renderLibraryFilterChips()
                        renderLibrary()
                        showPage("library")
                    }
                }
                val art = ImageView(this).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    setBackgroundColor(Color.rgb(42, 42, 42))
                    setImageResource(android.R.drawable.ic_menu_gallery)
                    contentDescription = "Album artwork for " + group.name
                }
                card.addView(art, LinearLayout.LayoutParams(dp(132), dp(132)))
                loadLibraryArtwork(representative, art)
                card.addView(TextView(this).apply {
                    text = group.name
                    textSize = 12f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(Color.WHITE)
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setPadding(0, dp(7), 0, dp(2))
                }, LinearLayout.LayoutParams(dp(132), LinearLayout.LayoutParams.WRAP_CONTENT))
                card.addView(TextView(this).apply {
                    text = representative.artist ?: (group.tracks.size.toString() + " tracks")
                    textSize = 10f
                    setTextColor(Color.rgb(165, 165, 165))
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                }, LinearLayout.LayoutParams(dp(142), LinearLayout.LayoutParams.WRAP_CONTENT))
                shelf.addView(card)
            }
            scroller.addView(shelf)
            homeRows.addView(scroller)
        }

        addShelfHeading("Featured playlists", "See all") { openLibraryMode("Playlists") }
        val userPlaylists = snapshot.playlists.filter { it.id != LIKED_SONGS_PLAYLIST_ID }
        if (userPlaylists.isEmpty()) {
            addCompactEmptyShelf(
                symbol = "♫",
                title = "No playlists yet",
                subtitle = "Create a playlist from your local tracks.",
                actionLabel = "Create"
            ) { showCreatePlaylistDialog() }
        } else {
            val scroller = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
            val shelf = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            userPlaylists.take(10).forEach { playlist ->
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(0, 0, dp(11), 0)
                    setOnClickListener { startQueue(playlist.trackUris.map(Uri::parse)) }
                }
                card.addView(TextView(this).apply {
                    text = "♫"
                    textSize = 35f
                    gravity = Gravity.CENTER
                    setTextColor(Color.WHITE)
                    background = GradientDrawable(
                        GradientDrawable.Orientation.TL_BR,
                        intArrayOf(Color.rgb(75, 44, 142), Color.rgb(28, 100, 104))
                    ).apply { cornerRadius = dp(7).toFloat() }
                }, LinearLayout.LayoutParams(dp(142), dp(142)))
                card.addView(TextView(this).apply {
                    text = playlist.name
                    textSize = 12f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(Color.WHITE)
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setPadding(0, dp(7), 0, dp(2))
                }, LinearLayout.LayoutParams(dp(142), LinearLayout.LayoutParams.WRAP_CONTENT))
                card.addView(TextView(this).apply {
                    text = playlist.trackUris.size.toString() + " tracks"
                    textSize = 10f
                    setTextColor(Color.rgb(165, 165, 165))
                })
                shelf.addView(card)
            }
            scroller.addView(shelf)
            homeRows.addView(scroller)
        }

        addShelfHeading("Recently added", "See all") { openLibraryMode("By me") }
        if (snapshot.tracks.isEmpty()) {
            addCompactEmptyShelf(
                symbol = "＋",
                title = "No local music yet",
                subtitle = "Add audio from your device to start your library.",
                actionLabel = "Add music"
            ) { openAudioPicker(REQUEST_IMPORT_LIBRARY) }
        } else snapshot.tracks.asReversed().take(8).forEach { track ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(5), 0, dp(5))
                setOnClickListener { startQueue(listOf(Uri.parse(track.uri))) }
            }
            val art = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setBackgroundColor(Color.rgb(42, 42, 42))
                setImageResource(android.R.drawable.ic_menu_gallery)
                contentDescription = "Artwork for " + track.displayTitle
            }
            row.addView(art, LinearLayout.LayoutParams(dp(48), dp(48)))
            loadLibraryArtwork(track, art)
            val details = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), 0, dp(5), 0)
            }
            details.addView(TextView(this).apply {
                text = track.displayTitle
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            details.addView(TextView(this).apply {
                text = listOfNotNull(track.artist, track.album).joinToString(" • ").ifBlank { track.displayName }
                textSize = 11f
                setTextColor(Color.rgb(165, 165, 165))
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            row.addView(details, LinearLayout.LayoutParams(0, dp(48), 1f))
            row.addView(TextView(this).apply {
                text = "▶"
                textSize = 15f
                gravity = Gravity.CENTER
                setTextColor(Color.rgb(30, 215, 96))
            }, LinearLayout.LayoutParams(dp(38), dp(48)))
            homeRows.addView(row)
            homeRows.addView(View(this).apply {
                setBackgroundColor(Color.rgb(38, 38, 38))
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)))
        }

        if (artists.isNotEmpty()) {
            addShelfHeading("Artists", "See all") { openLibraryMode("Artists") }
            artists.take(5).forEach { group ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(6), 0, dp(6))
                    setOnClickListener {
                        selectedArtistFilter = group.name
                        selectedAlbumFilter = null
                        libraryMode = "Artists"
                        renderLibraryFilterChips()
                        renderLibrary()
                        showPage("library")
                    }
                }
                val art = ImageView(this).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    setBackgroundColor(Color.rgb(43, 43, 43))
                    setImageResource(android.R.drawable.ic_menu_gallery)
                    contentDescription = group.name
                }
                group.tracks.firstOrNull()?.let { loadLibraryArtwork(it, art) }
                row.addView(art, LinearLayout.LayoutParams(dp(44), dp(44)))
                row.addView(TextView(this).apply {
                    text = group.name + "  •  " + group.tracks.size + " tracks"
                    textSize = 13f
                    setTextColor(Color.WHITE)
                    setPadding(dp(10), 0, 0, 0)
                })
                homeRows.addView(row)
            }
        }
    }

    private fun addHomeEmptyMessage(message: String) {
        homeRows.addView(TextView(this).apply {
            text = message
            textSize = 12f
            setTextColor(Color.rgb(170, 170, 170))
            setPadding(0, dp(4), 0, dp(12))
        })
    }

    private fun styleControlButton(button: Button, primary: Boolean = false) {
        button.isAllCaps = false
        button.textSize = 14f
        button.minHeight = dp(42)
        button.minimumHeight = dp(42)
        button.setPadding(dp(10), dp(8), dp(10), dp(8))
        val enabledText = if (primary) Color.rgb(8, 22, 13) else Color.WHITE
        button.setTextColor(ColorStateList(
            arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
            intArrayOf(Color.rgb(165, 165, 165), enabledText)
        ))
        button.backgroundTintList = null
        fun shape(color: Int, focused: Boolean = false) = GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(12).toFloat()
            if (focused) setStroke(dp(2), Color.rgb(30, 215, 96))
        }
        val enabledColor = if (primary) Color.rgb(30, 215, 96) else Color.rgb(48, 48, 48)
        val disabledColor = Color.rgb(43, 43, 43)
        val states = StateListDrawable().apply {
            addState(intArrayOf(-android.R.attr.state_enabled), shape(disabledColor))
            addState(intArrayOf(android.R.attr.state_focused), shape(enabledColor, focused = true))
            addState(intArrayOf(), shape(enabledColor))
        }
        val mask = GradientDrawable().apply {
            setColor(Color.WHITE)
            cornerRadius = dp(12).toFloat()
        }
        val rippleColor = if (primary) {
            Color.argb(48, 0, 0, 0)
        } else {
            Color.argb(64, 255, 255, 255)
        }
        button.background = RippleDrawable(
            ColorStateList.valueOf(rippleColor),
            states,
            mask
        )
    }

    private fun buttonLayout(): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            bottomMargin = (8 * resources.displayMetrics.density).toInt()
        }

    private fun connectToPlaybackService() {
        val sessionToken = SessionToken(
            this,
            ComponentName(this, PlaybackService::class.java)
        )
        val future = MediaController.Builder(this, sessionToken).buildAsync()
        controllerFuture = future

        future.addListener({
            if (controllerFuture !== future) {
                return@addListener
            }

            try {
                val connectedController = future.get()
                mediaController = connectedController
                connectedController.addListener(playerListener)

                if (pendingUris.isNotEmpty()) {
                    startQueue(pendingUris, append = pendingAppend)
                } else {
                    restorePlaybackIfNeeded(connectedController)
                    renderPlayerState(connectedController)
                    loadTrackPresentation(connectedController.currentMediaItem)
                }
            } catch (error: Exception) {
                statusText.text =
                    "Could not connect to playback service: ${error.cause?.message ?: error.message}"
            }
        }, mainExecutor)
    }

    private fun restorePlaybackIfNeeded(controller: MediaController) {
        if (controller.mediaItemCount > 0) return
        val saved = PlaybackSnapshotStore(applicationContext).snapshot() ?: return
        val tracks = libraryStore.snapshot().tracks.associateBy { it.uri }
        val indexedItems = saved.queueUris.mapIndexedNotNull { oldIndex, uriText ->
            val uri = runCatching { Uri.parse(uriText) }.getOrNull() ?: return@mapIndexedNotNull null
            val track = tracks[uriText] ?: LocalLibraryTrack(uriText, uri.lastPathSegment ?: "Selected audio")
            oldIndex to LocalMediaItemFactory.create(uri, track)
        }
        val items = indexedItems.map { it.second }
        if (items.isEmpty()) return
        val restorePlan = PlaybackQueueRestorePolicy.create(
            originalQueueSize = saved.queueUris.size,
            restoredOriginalIndexes = indexedItems.map { it.first },
            savedCurrentIndex = saved.currentIndex,
            savedPositionMs = saved.positionMs,
            shuffleEnabled = saved.shuffleEnabled,
            savedShuffleOrder = saved.shuffleOrder
        ) ?: return
        controller.setMediaItems(items, restorePlan.currentIndex, restorePlan.positionMs)
        if (saved.shuffleEnabled) {
            requestSmartShuffle(controller, enabled = true, showFailure = false, shuffleOrder = restorePlan.shuffleOrder)
        } else {
            controller.shuffleModeEnabled = false
        }
        controller.repeatMode = saved.repeatMode
        controller.prepare()
        if (saved.wasPlaying) controller.play()
        statusText.text = "Restored your previous queue"
    }


    private fun openAudioPicker(requestCode: Int) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, requestCode)
    }

    private fun openLyricsPicker() {
        val trackUri = mediaController?.currentMediaItem?.localConfiguration?.uri?.toString()
        if (trackUri.isNullOrBlank()) {
            Toast.makeText(this, "Choose a local track first", Toast.LENGTH_SHORT).show()
            return
        }
        pendingLyricsTrackUri = trackUri
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, REQUEST_IMPORT_LYRICS)
    }

    private fun importLyrics(uri: Uri) {
        val trackUri = pendingLyricsTrackUri
        pendingLyricsTrackUri = null
        if (trackUri.isNullOrBlank()) {
            Toast.makeText(this, "The selected track is no longer available", Toast.LENGTH_SHORT).show()
            return
        }
        val requestId = ++lyricsRequestId
        lyricsStatusText.text = "Importing synced lyrics…"
        lyricsExecutor.execute {
            val result = runCatching {
                val fileName = runCatching { displayName(uri) }
                    .getOrDefault(uri.lastPathSegment.orEmpty())
                require(fileName.endsWith(".lrc", ignoreCase = true)) {
                    "Choose an .lrc lyrics file."
                }
                val source = contentResolver.openInputStream(uri)?.use { input ->
                    val output = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8_192)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        require(output.size() + count <= LocalLyricsStore.MAX_FILE_BYTES) {
                            "The lyrics file is larger than 256 KB."
                        }
                        output.write(buffer, 0, count)
                    }
                    String(output.toByteArray(), Charsets.UTF_8).removePrefix("\uFEFF")
                } ?: throw IllegalArgumentException("Could not open the selected lyrics file.")
                val parsed = LrcParser.parse(source)
                check(localLyricsStore.save(trackUri, source)) {
                    "Could not save lyrics in the app's private storage."
                }
                parsed to localLyricsStore.readOffset(trackUri)
            }
            runOnUiThread {
                if (isFinishing || isDestroyed || lyricsRequestId != requestId ||
                    mediaController?.currentMediaItem?.localConfiguration?.uri?.toString() != trackUri
                ) return@runOnUiThread

                result.onSuccess { (sourceLyrics, manualOffsetMs) ->
                    currentLyricsTrackUri = trackUri
                    currentLyricsSource = sourceLyrics
                    currentLyricsManualOffsetMs = manualOffsetMs
                    currentLyrics = LyricsOffsetPolicy.applyManualOffset(
                        sourceLyrics,
                        manualOffsetMs
                    )
                    renderedLyricsIndex = Int.MIN_VALUE
                    lyricsOffsetRow.visibility = View.VISIBLE
                    updateLyricsOffsetControls()
                    lyricsStatusText.text = "Synced lyrics • ${sourceLyrics.lines.size} lines • tap a line to seek"
                    mediaController?.let(::updateLyricsPosition)
                    Toast.makeText(this, "Lyrics saved for this track", Toast.LENGTH_SHORT).show()
                }.onFailure { error ->
                    lyricsStatusText.text = "Could not import this lyrics file."
                    Toast.makeText(
                        this,
                        error.message ?: "Could not import lyrics",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    @Deprecated("Using the platform document picker keeps the initial scaffold dependency-light.")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode == REQUEST_VOICE_SEARCH) {
            if (resultCode == RESULT_OK) {
                val spoken = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
                if (!spoken.isNullOrBlank()) {
                    searchInput.setText(spoken)
                    searchInput.setSelection(searchInput.text.length)
                }
            }
            return
        }
        if (requestCode == REQUEST_IMPORT_LYRICS) {
            if (resultCode == RESULT_OK) {
                val uri = data?.data
                if (uri != null) importLyrics(uri)
                else pendingLyricsTrackUri = null
            } else {
                pendingLyricsTrackUri = null
            }
            return
        }
        if (
            requestCode != REQUEST_OPEN_AUDIO &&
            requestCode != REQUEST_ADD_TO_QUEUE &&
            requestCode != REQUEST_IMPORT_LIBRARY
        ) return
        if (resultCode != RESULT_OK) return
        val append = requestCode == REQUEST_ADD_TO_QUEUE
        val importOnly = requestCode == REQUEST_IMPORT_LIBRARY

        val clipData = data?.clipData
        val selectedUris = buildList {
            if (clipData != null) {
                for (index in 0 until clipData.itemCount) {
                    add(clipData.getItemAt(index).uri)
                }
            } else {
                data?.data?.let { add(it) }
            }
        }.distinctBy { it.toString() }

        if (selectedUris.isEmpty()) return

        selectedUris.forEach { uri ->
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: SecurityException) {
                // Some document providers grant temporary access only.
            }
        }

        val importedTracks = selectedUris.map { uri ->
            LocalLibraryTrack(uri = uri.toString(), displayName = displayName(uri))
        }
        libraryStore.addTracks(importedTracks)
        indexLibraryTracks(importedTracks)
        renderLibrary()

        if (importOnly) {
            statusText.text = "Imported ${selectedUris.size} track${if (selectedUris.size == 1) "" else "s"} into your library"
            Toast.makeText(this, "Added to your music library", Toast.LENGTH_SHORT).show()
            return
        }

        pendingUris = selectedUris
        pendingAppend = append
        selectedAudioText.text = displayName(selectedUris.first())
        queueText.text = "${selectedUris.size} track${if (selectedUris.size == 1) "" else "s"} selected"

        if (mediaController != null) {
            startQueue(selectedUris, append = append)
        } else {
            statusText.text = "Waiting for playback service…"
        }
    }

    private fun startQueue(uris: List<Uri>, append: Boolean = false) {
        val controller = mediaController
        if (controller == null) {
            pendingUris = uris
            pendingAppend = append
            statusText.text = "Waiting for playback service…"
            return
        }

        if (uris.isEmpty()) return

        val addedTracks = uris.map { uri ->
            LocalLibraryTrack(uri = uri.toString(), displayName = displayName(uri))
        }
        libraryStore.addTracks(addedTracks)
        indexLibraryTracks(addedTracks)
        renderLibrary()
        renderSearchResults()
        val savedTracks = libraryStore.snapshot().tracks.associateBy { it.uri }
        val mediaItems = uris.map { uri ->
            LocalMediaItemFactory.create(uri, savedTracks[uri.toString()])
        }

        pendingUris = emptyList()
        pendingAppend = false
        playbackErrorMessage = null

        if (append && controller.mediaItemCount > 0) {
            val firstAppendedIndex = controller.mediaItemCount
            val playbackHadEnded = controller.playbackState == Player.STATE_ENDED

            controller.addMediaItems(mediaItems)
            if (playbackHadEnded) {
                controller.seekTo(firstAppendedIndex, 0L)
                controller.prepare()
                controller.play()
                statusText.text = "Starting added tracks…"
            } else {
                statusText.text = "Added ${uris.size} track${if (uris.size == 1) "" else "s"} to queue"
            }
        } else {
            controller.setMediaItems(mediaItems, 0, 0L)
            controller.prepare()
            controller.play()
            statusText.text = "Preparing queue…"
        }

        selectedAudioText.text = controller.mediaMetadata.title
            ?: displayName(uris.first())
        loadTrackPresentation(controller.currentMediaItem)
        renderPlayerState(controller)
    }

    private fun renderLibrary() {
        if (!::libraryRows.isInitialized) return
        libraryRows.removeAllViews()
        val snapshot = libraryStore.snapshot()
        librarySummaryText.text = snapshot.tracks.size.toString() + " songs • " +
            snapshot.playlists.size + " playlists"

        if (selectedArtistFilter != null || selectedAlbumFilter != null) {
            val selected = selectedArtistFilter ?: selectedAlbumFilter.orEmpty()
            libraryRows.addView(TextView(this).apply {
                text = "‹  All " + (if (selectedArtistFilter != null) "artists" else "albums") + "   /   " + selected
                textSize = 13f
                setTextColor(Color.rgb(30, 215, 96))
                setPadding(0, dp(10), 0, dp(12))
                setOnClickListener {
                    selectedArtistFilter = null
                    selectedAlbumFilter = null
                    renderLibrary()
                }
            })
            val matching = LocalLibraryFilter.filter(snapshot, "", selectedArtistFilter, selectedAlbumFilter).tracks
            if (matching.isEmpty()) addLibraryEmptyMessage("No local tracks in this collection.")
            else addTracksToLibrary(matching)
            return
        }

        when (libraryMode) {
            "Playlists" -> {
                val likedTracks = snapshot.tracks.filter { it.uri in libraryStore.likedTrackUris() }
                showLibraryEntry(
                    "Liked Songs",
                    likedTracks.size.toString() + " liked songs",
                    "♥",
                    Color.rgb(104, 48, 184)
                ) { openLibraryMode("Liked Songs") }
                showLibraryEntry(
                    "Local Files",
                    snapshot.tracks.size.toString() + " songs on this device",
                    "♫",
                    Color.rgb(35, 126, 83)
                ) { openLibraryMode("By me") }
                addLibrarySectionHeading("Your playlists")
                val userPlaylists = snapshot.playlists.filter { it.id != LIKED_SONGS_PLAYLIST_ID }
                val playlists = when (librarySortMode) {
                    "A–Z" -> userPlaylists.sortedBy { it.name.lowercase() }
                    "Recently added" -> userPlaylists.asReversed()
                    else -> userPlaylists
                }
                if (playlists.isEmpty()) {
                    addLibraryEmptyMessage("Your playlists will appear here. Tap + to create one.")
                } else {
                    val tracksByUri = snapshot.tracks.associateBy { it.uri }
                    playlists.forEach { playlist ->
                        addLibraryPlaylistRow(playlist, tracksByUri)
                    }
                }
            }
            "Liked Songs" -> {
                addLibrarySectionHeading("Liked Songs")
                val liked = snapshot.tracks.filter { it.uri in libraryStore.likedTrackUris() }
                if (liked.isEmpty()) {
                    addLibraryEmptyMessage("Songs you like will appear here. Tap the heart beside a track to save it.")
                } else addTracksToLibrary(liked)
            }
            "By me" -> {
                addLibrarySectionHeading("Local Files")
                val tracks = when (librarySortMode) {
                    "A–Z" -> snapshot.tracks.sortedBy { it.displayTitle.lowercase() }
                    "Recently added" -> snapshot.tracks.asReversed()
                    else -> snapshot.tracks
                }
                if (tracks.isEmpty()) {
                    addLibraryEmptyMessage("No local tracks yet. Import music from your phone to get started.")
                } else addTracksToLibrary(tracks)
            }
            "Artists" -> {
                addLibrarySectionHeading("Artists")
                val groups = LocalLibraryFilter.groupByArtist(snapshot.tracks)
                if (groups.isEmpty()) {
                    addLibraryEmptyMessage("Artists appear when your local audio files contain artist tags.")
                } else groups.forEach { addLibraryGroupRow(it, true) }
            }
            "Albums" -> {
                addLibrarySectionHeading("Albums")
                val groups = LocalLibraryFilter.groupByAlbum(snapshot.tracks)
                if (groups.isEmpty()) {
                    addLibraryEmptyMessage("Albums appear when your local audio files contain album tags.")
                } else groups.forEach { addLibraryGroupRow(it, false) }
            }
        }
        renderHomeFeed()
    }

    private fun addTracksToLibrary(tracks: List<LocalLibraryTrack>) {
        if (!libraryGridMode) {
            tracks.forEach(::addLibraryTrackRow)
            return
        }
        tracks.chunked(2).forEach { pair ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.TOP
            }
            pair.forEach { track ->
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(0, dp(4), dp(8), dp(10))
                    setOnClickListener { startQueue(listOf(Uri.parse(track.uri))) }
                }
                val art = ImageView(this).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    setBackgroundColor(Color.rgb(43, 43, 43))
                    setImageResource(android.R.drawable.ic_menu_gallery)
                    contentDescription = "Artwork for " + track.displayTitle
                }
                card.addView(art, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(145)
                ))
                loadLibraryArtwork(track, art)
                card.addView(TextView(this).apply {
                    text = track.displayTitle
                    textSize = 12f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(Color.WHITE)
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setPadding(0, dp(6), 0, dp(2))
                })
                card.addView(TextView(this).apply {
                    text = listOfNotNull(track.artist, track.album).joinToString(" • ").ifBlank { track.displayName }
                    textSize = 10f
                    setTextColor(Color.rgb(160, 160, 160))
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                })
                row.addView(card, LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            }
            if (pair.size == 1) row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
            libraryRows.addView(row)
        }
    }

    private fun showLibraryEntry(title: String, subtitle: String, symbol: String, color: Int, action: () -> Unit) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(7), 0, dp(7))
            setOnClickListener { action() }
        }
        row.addView(TextView(this).apply {
            text = symbol
            textSize = 25f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = roundedBackground(color, dp(7))
        }, LinearLayout.LayoutParams(dp(60), dp(60)))
        val details = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        details.addView(TextView(this).apply {
            text = title
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        })
        details.addView(TextView(this).apply {
            text = subtitle
            textSize = 11f
            setTextColor(Color.rgb(165, 165, 165))
        })
        row.addView(details)
        libraryRows.addView(row)
    }

    private fun addLibraryGroupRow(group: LibraryGroup, isArtist: Boolean) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(6), dp(4), dp(6))
            setOnClickListener {
                selectedArtistFilter = if (isArtist) group.name else null
                selectedAlbumFilter = if (isArtist) null else group.name
                renderLibrary()
            }
        }
        val cover = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(Color.rgb(40, 40, 40))
            setImageResource(android.R.drawable.ic_menu_gallery)
            contentDescription = group.name
        }
        group.tracks.firstOrNull()?.let { loadLibraryArtwork(it, cover) }
        row.addView(cover, LinearLayout.LayoutParams(dp(54), dp(54)))
        val details = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(11), 0, 0, 0)
        }
        details.addView(TextView(this).apply {
            text = group.name
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        })
        details.addView(TextView(this).apply {
            text = group.tracks.size.toString() + " tracks"
            textSize = 11f
            setTextColor(Color.rgb(165, 165, 165))
        })
        row.addView(details)
        libraryRows.addView(row)
    }

    private fun indexUnresolvedLibraryTracks() {
        indexLibraryTracks(libraryStore.snapshot().tracks.filterNot { it.metadataIndexed })
    }

    private fun indexLibraryTracks(tracks: List<LocalLibraryTrack>) {
        val candidates = synchronized(pendingMetadataUris) {
            tracks.filter { !it.metadataIndexed && pendingMetadataUris.add(it.uri) }
        }
        if (candidates.isEmpty()) return
        metadataIndexExecutor.execute {
            candidates.forEach { track ->
                try {
                    val resolved = metadataResolver.resolveTrack(Uri.parse(track.uri), track.displayName)
                    val artworkKey = resolved.artworkData?.let { libraryStore.saveArtwork(track.uri, it) }
                    libraryStore.updateTrackMetadata(
                        track.uri, resolved.title, resolved.artist, resolved.album, artworkKey
                    )
                } catch (_: Exception) {
                    libraryStore.updateTrackMetadata(track.uri, track.displayName, null, null, null)
                } finally {
                    synchronized(pendingMetadataUris) { pendingMetadataUris.remove(track.uri) }
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed) {
                            renderLibrary()
                            renderSearchResults()
                        }
                    }
                }
            }
        }
    }

    private fun loadLibraryArtwork(track: LocalLibraryTrack, view: ImageView) {
        val key = track.artworkKey
        view.tag = key
        view.setImageResource(android.R.drawable.ic_media_play)
        if (key == null) return
        artworkExecutor.execute {
            val bitmap = libraryStore.artworkFile(key)?.let { BitmapFactory.decodeFile(it.absolutePath) }
            runOnUiThread {
                if (isDestroyed || view.tag != key) {
                    bitmap?.takeUnless { it.isRecycled }?.recycle()
                    return@runOnUiThread
                }
                if (bitmap != null) view.setImageBitmap(bitmap)
            }
        }
    }


    private fun addLibrarySectionHeading(label: String) {
        libraryRows.addView(TextView(this).apply {
            text = label
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(30, 215, 96))
            setPadding(0, dp(10), 0, dp(4))
        })
    }

    private fun addLibraryEmptyMessage(message: String) {
        libraryRows.addView(TextView(this).apply {
            text = message
            textSize = 13f
            setTextColor(Color.rgb(165, 165, 165))
            setPadding(dp(4), dp(6), dp(4), dp(8))
        })
    }

    private fun addLibraryTrackRow(track: LocalLibraryTrack) {
        addTrackRowTo(libraryRows, track)
    }


    private fun createPlaylistArtwork(
        playlist: SavedPlaylist,
        tracksByUri: Map<String, LocalLibraryTrack>
    ): View {
        val palette = intArrayOf(
            Color.rgb(92, 47, 150),
            Color.rgb(40, 105, 91),
            Color.rgb(65, 79, 130),
            Color.rgb(133, 83, 54)
        )
        val positions = intArrayOf(
            Gravity.TOP or Gravity.START,
            Gravity.TOP or Gravity.END,
            Gravity.BOTTOM or Gravity.START,
            Gravity.BOTTOM or Gravity.END
        )
        return FrameLayout(this).apply {
            background = roundedBackground(Color.rgb(35, 35, 35), dp(6))
            clipToOutline = true
            playlist.trackUris.take(4).forEachIndexed { index, uri ->
                val track = tracksByUri[uri]
                val tile = ImageView(this@MainActivity).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    background = roundedBackground(palette[index], dp(2))
                    clipToOutline = true
                    contentDescription = track?.let { "Artwork for ${it.displayTitle}" }
                        ?: "Playlist artwork tile"
                }
                if (track != null) loadLibraryArtwork(track, tile)
                addView(tile, FrameLayout.LayoutParams(dp(23), dp(23), positions[index]).apply {
                    setMargins(dp(1), dp(1), dp(1), dp(1))
                })
            }
            if (playlist.trackUris.isEmpty()) {
                addView(TextView(this@MainActivity).apply {
                    text = "♫"
                    textSize = 25f
                    gravity = Gravity.CENTER
                    setTextColor(Color.WHITE)
                }, FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                ))
            }
        }
    }

    private fun showLibraryPlaylistOptions(playlist: SavedPlaylist) {
        val options = arrayOf("Add to queue", "Edit tracks", "Rename", "Delete")
        AlertDialog.Builder(this)
            .setTitle(playlist.name)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        if (playlist.trackUris.isEmpty()) {
                            Toast.makeText(this, "This playlist is empty", Toast.LENGTH_SHORT).show()
                        } else {
                            startQueue(playlist.trackUris.map(Uri::parse), append = true)
                        }
                    }
                    1 -> showEditPlaylistDialog(playlist.id)
                    2 -> showRenamePlaylistDialog(playlist)
                    3 -> AlertDialog.Builder(this)
                        .setTitle("Delete playlist?")
                        .setMessage("Delete ${playlist.name}? The audio files in your library will not be deleted.")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Delete") { _, _ ->
                            libraryStore.deletePlaylist(playlist.id)
                            renderLibrary()
                        }
                        .show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun addLibraryPlaylistRow(
        playlist: SavedPlaylist,
        tracksByUri: Map<String, LocalLibraryTrack>
    ) {
        val hasTracks = playlist.trackUris.isNotEmpty()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(5), dp(4), dp(5))
            isClickable = true
            isFocusable = true
            contentDescription = "${playlist.name}, ${playlist.trackUris.size} tracks"
            setOnClickListener {
                if (hasTracks) startQueue(playlist.trackUris.map(Uri::parse))
            }
        }
        row.addView(createPlaylistArtwork(playlist, tracksByUri), LinearLayout.LayoutParams(dp(50), dp(50)).apply {
            marginEnd = dp(10)
        })

        val details = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
        }
        details.addView(TextView(this).apply {
            text = playlist.name
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        details.addView(TextView(this).apply {
            text = "${playlist.trackUris.size} tracks"
            textSize = 11f
            setTextColor(Color.rgb(165, 165, 165))
            maxLines = 1
        })
        row.addView(details, LinearLayout.LayoutParams(0, dp(50), 1f))
        row.addView(
            createQueueActionButton("Play", "Play playlist ${playlist.name}", hasTracks) {
                startQueue(playlist.trackUris.map(Uri::parse))
            },
            LinearLayout.LayoutParams(dp(54), LinearLayout.LayoutParams.WRAP_CONTENT)
        )
        row.addView(
            createQueueActionButton("⋮", "Options for playlist ${playlist.name}", true) {
                showLibraryPlaylistOptions(playlist)
            },
            LinearLayout.LayoutParams(dp(42), LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(4)
            }
        )
        libraryRows.addView(row, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))
    }

    private fun showPlaybackStatsDialog() {
        val controller = mediaController
        if (controller == null) {
            Toast.makeText(this, "Playback service is not connected yet", Toast.LENGTH_SHORT).show()
            return
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(12))
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = false
            isVerticalScrollBarEnabled = true
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (resources.displayMetrics.heightPixels * 0.62f).toInt()
            )
            setPadding(dp(10), dp(2), dp(10), dp(2))
            addView(content)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Stats for nerds")
            .setView(scroll)
            .setPositiveButton("Close", null)
            .create()
        val handler = Handler(Looper.getMainLooper())

        fun addSection(title: String, rows: List<Pair<String, String>>) {
            if (rows.isEmpty()) return
            content.addView(TextView(this).apply {
                text = title
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.rgb(30, 215, 96))
                setPadding(0, dp(12), 0, dp(4))
            })
            rows.forEach { (label, value) ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(3), 0, dp(3))
                }
                row.addView(TextView(this).apply {
                    text = label
                    textSize = 12f
                    setTextColor(Color.rgb(160, 160, 160))
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.42f))
                row.addView(TextView(this).apply {
                    text = value
                    textSize = 12f
                    setTextColor(Color.WHITE)
                    maxLines = 3
                    ellipsize = android.text.TextUtils.TruncateAt.END
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.58f))
                content.addView(row)
            }
        }

        fun formatBitrate(value: Int): String =
            if (value >= 1_000) String.format(Locale.US, "%.0f kbps", value / 1_000f) else "$value bps"

        fun formatRate(value: Int): String =
            if (value % 1_000 == 0) "${value / 1_000} kHz"
            else String.format(Locale.US, "%.1f kHz", value / 1_000f)

        fun render(bundle: Bundle?) {
            content.removeAllViews()
            if (bundle == null || !bundle.getBoolean("stats_available", false)) {
                addSection("Playback", listOf("Status" to "No active playback service"))
                return
            }
            val sourceRows = mutableListOf<Pair<String, String>>()
            bundle.getString("stats_source")?.let { sourceRows += "Source" to it }
            bundle.getString("stats_player_state")?.let { sourceRows += "Player state" to it }
            sourceRows += "Seekable" to if (bundle.getBoolean("stats_seekable")) "Yes" else "No"
            if (bundle.getBoolean("stats_live")) sourceRows += "Stream type" to "Live"
            addSection("Playback", sourceRows)

            val formatRows = mutableListOf<Pair<String, String>>()
            bundle.getString("stats_mime")?.let { formatRows += "Decoder format" to it }
            bundle.getString("stats_codecs")?.let { formatRows += "Codec profile" to it }
            bundle.getString("stats_container")?.let { formatRows += "Container" to it }
            if (bundle.containsKey("stats_sample_rate_hz")) formatRows += "Sample rate" to formatRate(bundle.getInt("stats_sample_rate_hz"))
            if (bundle.containsKey("stats_channel_count")) formatRows += "Channels" to bundle.getInt("stats_channel_count").toString()
            if (bundle.containsKey("stats_pcm_encoding")) formatRows += "PCM encoding" to pcmEncodingLabel(bundle.getInt("stats_pcm_encoding"))
            val bitrate = when {
                bundle.containsKey("stats_bitrate_bps") -> bundle.getInt("stats_bitrate_bps")
                bundle.containsKey("stats_average_bitrate_bps") -> bundle.getInt("stats_average_bitrate_bps")
                else -> null
            }
            if (bitrate != null) formatRows += "Bitrate" to formatBitrate(bitrate)
            if (bundle.containsKey("stats_peak_bitrate_bps")) formatRows += "Peak bitrate" to formatBitrate(bundle.getInt("stats_peak_bitrate_bps"))
            if (formatRows.isEmpty()) formatRows += "Decoded format" to "Not reported yet"
            addSection("Audio format (decoder reported)", formatRows)

            addSection("Processing", listOf(
                "Buffered ahead" to String.format(Locale.US, "%.1f s", bundle.getLong("stats_buffered_ahead_ms", 0L) / 1_000.0),
                "Playback speed" to String.format(Locale.US, "%.2f×", bundle.getFloat("stats_speed", 1f)),
                "Skip silence" to if (bundle.getBoolean("stats_skip_silence")) "On" else "Off",
                "Equalizer" to if (bundle.getBoolean("stats_equalizer_enabled")) "On" else "Off"
            ))

            val outputHealthRows = mutableListOf<Pair<String, String>>()
            if (bundle.containsKey("stats_audio_underrun_count")) {
                outputHealthRows += "Underrun events" to bundle.getLong("stats_audio_underrun_count").toString()
            }
            if (bundle.containsKey("stats_audio_underrun_buffer_bytes")) {
                outputHealthRows += "Last output buffer" to bundle.getInt("stats_audio_underrun_buffer_bytes").toString() + " bytes"
            }
            if (bundle.containsKey("stats_audio_underrun_buffer_ms")) {
                outputHealthRows += "Last buffer duration" to bundle.getLong("stats_audio_underrun_buffer_ms").toString() + " ms"
            }
            if (bundle.containsKey("stats_audio_underrun_since_feed_ms")) {
                outputHealthRows += "Last time since feed" to bundle.getLong("stats_audio_underrun_since_feed_ms").toString() + " ms"
            }
            addSection("Audio output health", outputHealthRows)

            val outputRows = mutableListOf<Pair<String, String>>()
            if (bundle.containsKey("stats_audio_session_id")) {
                outputRows += "Audio session ID" to bundle.getInt("stats_audio_session_id").toString()
            }
            bundle.getString("stats_connected_outputs")?.let { outputRows += "Connected outputs*" to it }
            if (bundle.containsKey("stats_mixer_sample_rate_hz")) outputRows += "Android mixer rate" to formatRate(bundle.getInt("stats_mixer_sample_rate_hz"))
            addSection("Android audio system", outputRows)
            content.addView(TextView(this).apply {
                text = "*Connected devices are not guaranteed to be the active route. Android does not expose the negotiated Bluetooth codec to ordinary apps."
                textSize = 11f
                setTextColor(Color.rgb(145, 145, 145))
                setPadding(0, dp(8), 0, 0)
            })
        }

        val refresh = object : Runnable {
            override fun run() {
                if (!dialog.isShowing) return
                val future = controller.sendCustomCommand(
                    SessionCommand(PlaybackService.ACTION_GET_PLAYBACK_STATS, Bundle.EMPTY),
                    Bundle.EMPTY
                )
                future.addListener({
                    val extras = runCatching {
                        val result = future.get()
                        if (result.resultCode == androidx.media3.session.SessionResult.RESULT_SUCCESS) result.extras else null
                    }.getOrNull()
                    runOnUiThread {
                        if (dialog.isShowing) {
                            render(extras)
                            handler.postDelayed(this, STATS_REFRESH_INTERVAL_MS)
                        }
                    }
                }, Executor { runnable -> runnable.run() })
            }
        }
        dialog.setOnShowListener { refresh.run() }
        dialog.setOnDismissListener { handler.removeCallbacks(refresh) }
        dialog.show()
    }

    private fun pcmEncodingLabel(encoding: Int): String = when (encoding) {
        androidx.media3.common.C.ENCODING_PCM_8BIT -> "8-bit integer"
        androidx.media3.common.C.ENCODING_PCM_16BIT -> "16-bit integer"
        androidx.media3.common.C.ENCODING_PCM_FLOAT -> "32-bit float"
        androidx.media3.common.C.ENCODING_PCM_24BIT -> "24-bit integer"
        androidx.media3.common.C.ENCODING_PCM_32BIT -> "32-bit integer"
        else -> "Platform encoding $encoding"
    }

    private fun showEqualizerDialog() {
        EqualizerSettingsStore.apply(applicationContext)
        var snapshot = EqualizerSettingsStore.snapshot(applicationContext)

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(10))
        }
        val scroller = ScrollView(this).apply {
            isFillViewport = false
            isVerticalScrollBarEnabled = true
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (resources.displayMetrics.heightPixels * 0.62f).toInt()
            )
            setPadding(dp(10), dp(2), dp(10), dp(2))
            addView(panel)
        }
        val enable = CheckBox(this).apply {
            text = "Enable equalizer"
            textSize = 15f
            setTextColor(Color.WHITE)
            buttonTintList = ColorStateList.valueOf(Color.rgb(30, 215, 96))
            isChecked = snapshot.enabled
        }
        panel.addView(enable)

        val presetButton = Button(this).apply {
            text = "Preset: " + equalizerPresetLabel(snapshot.preset)
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = roundedBackground(Color.rgb(45, 45, 45), dp(10))
        }
        panel.addView(presetButton, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(44)
        ).apply { topMargin = dp(8); bottomMargin = dp(8) })

        val sliderRows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        panel.addView(sliderRows)
        val sliderControls = mutableListOf<Pair<SeekBar, TextView>>()

        fun updateSliderControls() {
            sliderControls.forEachIndexed { index, control ->
                val (seek, valueText) = control
                val value = if (index < EqualizerBands.COUNT) {
                    snapshot.tuning.gainsDb[index]
                } else {
                    snapshot.tuning.preampDb
                }
                seek.progress = ((value + 12f) * 2f).toInt().coerceIn(0, 48)
                seek.isEnabled = snapshot.enabled
                valueText.text = formatEqualizerDb(value)
            }
            presetButton.text = "Preset: " + equalizerPresetLabel(snapshot.preset)
        }

        fun setSliderControlsEnabled(enabled: Boolean) {
            sliderControls.forEach { (seek, _) -> seek.isEnabled = enabled }
        }

        fun addEqualizerSlider(
            label: String,
            initialDb: Float,
            update: (Float) -> Unit
        ) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(5), 0, dp(3))
            }
            val title = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            title.addView(TextView(this).apply {
                text = label
                textSize = 12f
                setTextColor(Color.WHITE)
            }, LinearLayout.LayoutParams(0, dp(22), 1f))
            val valueText = TextView(this).apply {
                text = formatEqualizerDb(initialDb)
                textSize = 12f
                setTextColor(Color.rgb(180, 180, 180))
                gravity = Gravity.CENTER
            }
            title.addView(valueText, LinearLayout.LayoutParams(dp(60), dp(22)))
            row.addView(title)
            val seek = SeekBar(this).apply {
                max = 48
                progress = ((initialDb + 12f) * 2f).toInt().coerceIn(0, 48)
                progressTintList = ColorStateList.valueOf(Color.rgb(30, 215, 96))
                thumbTintList = ColorStateList.valueOf(Color.rgb(30, 215, 96))
                isEnabled = snapshot.enabled
            }
            seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    val db = progress / 2f - 12f
                    valueText.text = formatEqualizerDb(db)
                    update(db)
                    presetButton.text = "Preset: Custom"
                }
                override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                override fun onStopTrackingTouch(bar: SeekBar?) = Unit
            })
            row.addView(seek)
            sliderRows.addView(row)
            sliderControls += seek to valueText
        }

        EqualizerBands.FREQUENCIES_HZ.forEachIndexed { index, frequency ->
            addEqualizerSlider(equalizerFrequencyLabel(frequency), snapshot.tuning.gainsDb[index]) { db ->
                snapshot = EqualizerSettingsStore.setBand(applicationContext, index, db)
            }
        }

        panel.addView(TextView(this).apply {
            text = "Preamp"
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setPadding(0, dp(12), 0, dp(4))
        })
        addEqualizerSlider("Output level", snapshot.tuning.preampDb) { db ->
            snapshot = EqualizerSettingsStore.setPreamp(applicationContext, db)
        }

        enable.setOnCheckedChangeListener { _, checked ->
            snapshot = EqualizerSettingsStore.setEnabled(applicationContext, checked)
            setSliderControlsEnabled(checked)
        }

        presetButton.setOnClickListener {
            val presets = EqualizerPreset.entries
            AlertDialog.Builder(this)
                .setTitle("Equalizer preset")
                .setItems(presets.map(::equalizerPresetLabel).toTypedArray()) { _, which ->
                    snapshot = EqualizerSettingsStore.setPreset(applicationContext, presets[which])
                    updateSliderControls()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        AlertDialog.Builder(this)
            .setTitle("10-band equalizer")
            .setView(scroller)
            .setPositiveButton("Done", null)
            .setNeutralButton("Flat", null)
            .setNegativeButton("Close", null)
            .create()
            .also { dialog ->
                dialog.setOnShowListener {
                    dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                        snapshot = EqualizerSettingsStore.setPreset(applicationContext, EqualizerPreset.FLAT)
                        updateSliderControls()
                    }
                }
            }
            .show()
    }

    private fun equalizerPresetLabel(preset: EqualizerPreset): String = when (preset) {
        EqualizerPreset.FLAT -> "Flat"
        EqualizerPreset.BASS_BOOST -> "Bass boost"
        EqualizerPreset.BASS_CUT -> "Bass cut"
        EqualizerPreset.TREBLE_BOOST -> "Treble boost"
        EqualizerPreset.TREBLE_CUT -> "Treble cut"
        EqualizerPreset.VOCAL -> "Vocal"
        EqualizerPreset.ROCK -> "Rock"
        EqualizerPreset.POP -> "Pop"
        EqualizerPreset.JAZZ -> "Jazz"
        EqualizerPreset.CLASSICAL -> "Classical"
        EqualizerPreset.ELECTRONIC -> "Electronic"
        EqualizerPreset.HIP_HOP -> "Hip-hop"
        EqualizerPreset.ACOUSTIC -> "Acoustic"
        EqualizerPreset.SPOKEN_WORD -> "Spoken word"
        EqualizerPreset.CUSTOM -> "Custom"
    }

    private fun equalizerFrequencyLabel(frequencyHz: Float): String = when {
        frequencyHz >= 1_000f -> (frequencyHz / 1_000f).let {
            (if (it % 1f == 0f) it.toInt().toString() else it.toString()) + " kHz"
        }
        else -> frequencyHz.toInt().toString() + " Hz"
    }

    private fun formatEqualizerDb(value: Float): String =
        (if (value > 0f) "+" else "") + String.format(Locale.US, "%.1f dB", value)

    private fun showSkipSilenceDialog() {
        val controller = mediaController
        if (controller == null) {
            Toast.makeText(this, "Playback service is not connected yet", Toast.LENGTH_SHORT).show()
            return
        }

        val preferences = getSharedPreferences("playback_preferences", MODE_PRIVATE)
        val isEnabled = preferences.getBoolean("skip_silence_enabled", false)
        val options = arrayOf("Off", "On")
        AlertDialog.Builder(this)
            .setTitle("Skip silence")
            .setSingleChoiceItems(options, if (isEnabled) 1 else 0) { dialog, which ->
                val enabled = which == 1
                val command = SessionCommand(PlaybackService.ACTION_SET_SKIP_SILENCE, Bundle.EMPTY)
                val args = Bundle().apply {
                    putBoolean(PlaybackService.EXTRA_SKIP_SILENCE_ENABLED, enabled)
                }
                val future = controller.sendCustomCommand(command, args)
                future.addListener({
                    val success = runCatching {
                        future.get().resultCode == androidx.media3.session.SessionResult.RESULT_SUCCESS
                    }.getOrDefault(false)
                    runOnUiThread {
                        val message = when {
                            !success -> "Could not change skip silence"
                            enabled -> "Skip silence enabled"
                            else -> "Skip silence disabled"
                        }
                        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
                    }
                }, Executor { runnable -> runnable.run() })
                dialog.dismiss()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showNextItemPreloadingDialog() {
        val controller = mediaController
        if (controller == null) {
            Toast.makeText(this, "Playback service is not connected yet", Toast.LENGTH_SHORT).show()
            return
        }

        val preferences = getSharedPreferences("playback_preferences", MODE_PRIVATE)
        val isEnabled = preferences.getBoolean("next_item_preloading_enabled", false)
        val options = arrayOf("Off", "On — preload up to 3 seconds")
        AlertDialog.Builder(this)
            .setTitle("Preload next track")
            .setMessage("Prepares the next item in the current queue traversal when the player has spare loading capacity. It can reduce the start delay after a skip, but it does not overlap tracks.")
            .setSingleChoiceItems(options, if (isEnabled) 1 else 0) { dialog, which ->
                val enabled = which == 1
                val command = SessionCommand(
                    PlaybackService.ACTION_SET_NEXT_ITEM_PRELOADING,
                    Bundle.EMPTY
                )
                val args = Bundle().apply {
                    putBoolean(PlaybackService.EXTRA_NEXT_ITEM_PRELOADING_ENABLED, enabled)
                }
                val future = controller.sendCustomCommand(command, args)
                future.addListener({
                    val success = runCatching {
                        future.get().resultCode == androidx.media3.session.SessionResult.RESULT_SUCCESS
                    }.getOrDefault(false)
                    runOnUiThread {
                        val message = when {
                            !success -> "Could not change next-track preloading"
                            enabled -> "Next-track preloading enabled"
                            else -> "Next-track preloading disabled"
                        }
                        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
                    }
                }, Executor { runnable -> runnable.run() })
                dialog.dismiss()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showCrossfadeDialog() {
        val controller = mediaController
        if (controller == null) {
            Toast.makeText(this, "Playback service is not connected yet", Toast.LENGTH_SHORT).show()
            return
        }

        val preferences = getSharedPreferences("playback_preferences", MODE_PRIVATE)
        val enabled = preferences.getBoolean("crossfade_enabled", false)
        val durationMs = preferences.getLong("crossfade_duration_ms", 5_000L)
        val options = arrayOf("Off", "3 seconds", "5 seconds", "8 seconds", "10 seconds")
        val durations = longArrayOf(0L, 3_000L, 5_000L, 8_000L, 10_000L)
        val selected = if (!enabled) 0 else durations.indices.minByOrNull {
            kotlin.math.abs(durations[it] - durationMs)
        } ?: 2

        AlertDialog.Builder(this)
            .setTitle("Crossfade")
            .setMessage("Overlaps consecutive local tracks with a smooth volume transition. It is skipped when track duration or queue traversal cannot be verified.")
            .setSingleChoiceItems(options, selected) { dialog, which ->
                val nextDuration = durations[which].takeIf { it > 0L } ?: 5_000L
                val nextEnabled = which != 0
                val command = SessionCommand(PlaybackService.ACTION_SET_CROSSFADE, Bundle.EMPTY)
                val args = Bundle().apply {
                    putBoolean(PlaybackService.EXTRA_CROSSFADE_ENABLED, nextEnabled)
                    putLong(PlaybackService.EXTRA_CROSSFADE_DURATION_MS, nextDuration)
                }
                val future = controller.sendCustomCommand(command, args)
                future.addListener({
                    val success = runCatching {
                        future.get().resultCode == androidx.media3.session.SessionResult.RESULT_SUCCESS
                    }.getOrDefault(false)
                    runOnUiThread {
                        val message = when {
                            !success -> "Could not change crossfade"
                            !nextEnabled -> "Crossfade disabled"
                            else -> "Crossfade enabled — ${nextDuration / 1_000L}s"
                        }
                        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
                    }
                }, Executor { runnable -> runnable.run() })
                dialog.dismiss()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showPlaybackSpeedDialog() {
        val controller = mediaController
        if (controller == null) {
            Toast.makeText(this, "Playback service is not connected yet", Toast.LENGTH_SHORT).show()
            return
        }
        if (!controller.isCommandAvailable(Player.COMMAND_SET_SPEED_AND_PITCH)) {
            Toast.makeText(this, "Playback speed is unavailable right now", Toast.LENGTH_SHORT).show()
            return
        }

        val speeds = PlaybackSpeedPolicy.PRESETS
        val labels = speeds.map(PlaybackSpeedPolicy::formatLabel).toTypedArray()
        val current = controller.playbackParameters.speed
        val selected = speeds.indices.minByOrNull { index ->
            kotlin.math.abs(speeds[index] - current)
        } ?: PlaybackSpeedPolicy.DEFAULT_INDEX

        AlertDialog.Builder(this)
            .setTitle("Playback speed")
            .setSingleChoiceItems(labels, selected) { dialog, which ->
                val speed = speeds[which]
                if (controller.isCommandAvailable(Player.COMMAND_SET_SPEED_AND_PITCH)) {
                    controller.setPlaybackSpeed(speed)
                    Toast.makeText(
                        this,
                        "Playback speed: " + PlaybackSpeedPolicy.formatLabel(speed),
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    Toast.makeText(this, "Playback speed is unavailable right now", Toast.LENGTH_SHORT).show()
                }
                dialog.dismiss()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showSleepTimerDialog() {
        val controller = mediaController
        if (controller == null) {
            Toast.makeText(this, "Playback service is not connected yet", Toast.LENGTH_SHORT).show()
            return
        }

        val choices = arrayOf(
            "15 minutes",
            "30 minutes",
            "45 minutes",
            "1 hour",
            "90 minutes",
            "2 hours",
            "At end of current track",
            "Cancel active timer"
        )
        val durationsMs = longArrayOf(
            15L * 60_000L,
            30L * 60_000L,
            45L * 60_000L,
            60L * 60_000L,
            90L * 60_000L,
            120L * 60_000L
        )
        AlertDialog.Builder(this)
            .setTitle("Sleep timer")
            .setItems(choices) { _, which ->
                val action = when (which) {
                    7 -> PlaybackService.ACTION_CANCEL_SLEEP_TIMER
                    6 -> PlaybackService.ACTION_SET_SLEEP_TIMER_END_OF_TRACK
                    else -> PlaybackService.ACTION_SET_SLEEP_TIMER
                }
                val args = Bundle().apply {
                    if (which in durationsMs.indices) {
                        putLong(PlaybackService.EXTRA_SLEEP_TIMER_DURATION_MS, durationsMs[which])
                    }
                }
                val future = controller.sendCustomCommand(SessionCommand(action, Bundle.EMPTY), args)
                future.addListener({
                    val success = runCatching {
                        future.get().resultCode == androidx.media3.session.SessionResult.RESULT_SUCCESS
                    }.getOrDefault(false)
                    runOnUiThread {
                        val message = when {
                            !success && which == 6 -> "Choose a track before setting this timer"
                            !success -> "Could not update the sleep timer"
                            which == 7 -> "Sleep timer cancelled"
                            which == 6 -> "Playback will pause at the end of this track"
                            else -> "Playback will pause in " + choices[which]
                        }
                        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
                    }
                }, Executor { runnable -> runnable.run() })
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showCreatePlaylistDialog(onCreated: ((SavedPlaylist) -> Unit)? = null) {
        val nameInput = EditText(this).apply {
            hint = "Playlist name"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            isSingleLine = true
        }
        AlertDialog.Builder(this)
            .setTitle("Create playlist")
            .setView(nameInput)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Create") { _, _ ->
                val name = nameInput.text.toString().trim()
                if (name.isEmpty()) {
                    Toast.makeText(this, "Enter a playlist name", Toast.LENGTH_SHORT).show()
                } else {
                    val playlist = libraryStore.createPlaylist(name)
                    renderLibrary()
                    onCreated?.invoke(playlist)
                }
            }
            .show()
    }

    private fun showRenamePlaylistDialog(playlist: SavedPlaylist) {
        val nameInput = EditText(this).apply {
            setText(playlist.name)
            selectAll()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            isSingleLine = true
        }
        AlertDialog.Builder(this)
            .setTitle("Rename playlist")
            .setView(nameInput)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save") { _, _ ->
                val updated = libraryStore.renamePlaylist(playlist.id, nameInput.text.toString())
                if (!updated) {
                    Toast.makeText(this, "Playlist name cannot be empty", Toast.LENGTH_SHORT).show()
                }
                renderLibrary()
            }
            .show()
    }

    private fun showEditPlaylistDialog(playlistId: String) {
        val editorRows = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val scrollView = ScrollView(this).apply {
            isFillViewport = false
            addView(editorRows)
        }
        val playlist = libraryStore.snapshot().playlists.firstOrNull { it.id == playlistId }
            ?: return
        val dialog = AlertDialog.Builder(this)
            .setTitle("Edit ${playlist.name}")
            .setView(scrollView)
            .setPositiveButton("Done", null)
            .create()
        renderPlaylistEditor(editorRows, playlistId)
        dialog.show()
    }

    private fun renderPlaylistEditor(editorRows: LinearLayout, playlistId: String) {
        editorRows.removeAllViews()
        val snapshot = libraryStore.snapshot()
        val playlist = snapshot.playlists.firstOrNull { it.id == playlistId } ?: return
        if (playlist.trackUris.isEmpty()) {
            editorRows.addView(TextView(this).apply {
                text = "This playlist is empty."
                setTextColor(Color.LTGRAY)
                setPadding(dp(8), dp(12), dp(8), dp(12))
            })
            return
        }

        playlist.trackUris.forEachIndexed { index, uri ->
            val displayName = snapshot.tracks.firstOrNull { it.uri == uri }?.displayName
                ?: Uri.parse(uri).lastPathSegment
                ?: "Unavailable audio"
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(4), dp(2), dp(4), dp(2))
            }
            row.addView(
                TextView(this).apply {
                    text = "${index + 1}. $displayName"
                    textSize = 13f
                    setTextColor(Color.WHITE)
                    maxLines = 2
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    gravity = Gravity.CENTER_VERTICAL
                },
                LinearLayout.LayoutParams(0, dp(48), 1f)
            )
            row.addView(
                createQueueActionButton("↑", "Move $displayName up", index > 0) {
                    libraryStore.movePlaylistTrack(playlistId, index, index - 1)
                    renderLibrary()
                    renderPlaylistEditor(editorRows, playlistId)
                },
                LinearLayout.LayoutParams(dp(42), LinearLayout.LayoutParams.WRAP_CONTENT)
            )
            row.addView(
                createQueueActionButton(
                    "↓",
                    "Move $displayName down",
                    index < playlist.trackUris.lastIndex
                ) {
                    libraryStore.movePlaylistTrack(playlistId, index, index + 1)
                    renderLibrary()
                    renderPlaylistEditor(editorRows, playlistId)
                },
                LinearLayout.LayoutParams(dp(42), LinearLayout.LayoutParams.WRAP_CONTENT)
            )
            row.addView(
                createQueueActionButton("×", "Remove $displayName from playlist", true) {
                    libraryStore.removeTrackFromPlaylist(playlistId, uri)
                    renderLibrary()
                    renderPlaylistEditor(editorRows, playlistId)
                },
                LinearLayout.LayoutParams(dp(42), LinearLayout.LayoutParams.WRAP_CONTENT)
            )
            editorRows.addView(row)
        }
    }

    private fun saveCurrentQueueToPlaylist() {
        val controller = mediaController
        if (controller == null || controller.mediaItemCount == 0) {
            Toast.makeText(this, "There is no queue to save", Toast.LENGTH_SHORT).show()
            return
        }

        val tracks = buildList {
            for (index in 0 until controller.mediaItemCount) {
                val uri = controller.getMediaItemAt(index).localConfiguration?.uri ?: continue
                add(LocalLibraryTrack(uri.toString(), displayName(uri)))
            }
        }.distinctBy { it.uri }
        if (tracks.isEmpty()) {
            Toast.makeText(this, "The current queue has no local audio files", Toast.LENGTH_SHORT).show()
            return
        }

        libraryStore.addTracks(tracks)
        val playlists = libraryStore.snapshot().playlists
        if (playlists.isEmpty()) {
            showCreatePlaylistDialog { playlist ->
                addTracksToPlaylist(playlist, tracks)
            }
            return
        }

        AlertDialog.Builder(this)
            .setTitle("Save queue to playlist")
            .setItems(playlists.map { "${it.name} (${it.trackUris.size})" }.toTypedArray()) { _, index ->
                playlists.getOrNull(index)?.let { addTracksToPlaylist(it, tracks) }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun addTracksToPlaylist(playlist: SavedPlaylist, tracks: List<LocalLibraryTrack>) {
        libraryStore.addTracks(tracks)
        libraryStore.addTracksToPlaylist(playlist.id, tracks.map { it.uri })
        renderLibrary()
        Toast.makeText(this, "Saved queue to ${playlist.name}", Toast.LENGTH_SHORT).show()
    }

    private fun togglePlayback() {
        val controller = mediaController ?: return

        if (controller.playbackState == Player.STATE_ENDED) {
            controller.seekTo(0L)
            controller.play()
        } else if (controller.playWhenReady) {
            controller.pause()
        } else {
            controller.play()
        }

        renderPlayerState(controller)
        updateMiniPlayer(controller)
    }

    private fun stopPlayback() {
        val controller = mediaController ?: return
        controller.stop()
        controller.clearMediaItems()
        pendingUris = emptyList()
        pendingAppend = false
        playbackErrorMessage = null
        loadTrackPresentation(null)
        queueText.text = "Queue empty"
        statusText.text = "Stopped"
        renderPlayerState(controller)
    }

    private fun renderPlayerState(player: Player) {
        val hasMedia = player.mediaItemCount > 0
        playPauseButton.isEnabled = hasMedia
        stopButton.isEnabled = hasMedia
        previousButton.isEnabled = hasMedia && player.hasPreviousMediaItem()
        nextButton.isEnabled = hasMedia && player.hasNextMediaItem()
        addQueueButton.isEnabled = true
        if (::lyricsImportButton.isInitialized) {
            lyricsImportButton.isEnabled = player.currentMediaItem?.localConfiguration?.uri != null
        }
        shuffleButton.isEnabled = hasMedia
        repeatButton.isEnabled = hasMedia
        shuffleButton.text = if (player.shuffleModeEnabled) "Smart shuffle on" else "Smart shuffle off"
        repeatButton.text = when (player.repeatMode) {
            Player.REPEAT_MODE_ALL -> "Repeat all"
            Player.REPEAT_MODE_ONE -> "Repeat one"
            else -> "Repeat off"
        }

        queueText.text = QueueSummary.fromPlayerState(
            itemCount = player.mediaItemCount,
            currentIndex = player.currentMediaItemIndex
        ).label
        updateQueueToggleLabel(player)
        renderQueue(player)

        val isPlaying = player.playWhenReady && player.playbackState != Player.STATE_ENDED
        playPauseButton.text = if (isPlaying) "Ⅱ" else "▶"
        playPauseButton.contentDescription = if (isPlaying) "Pause playback" else "Play playback"
        updateProgress(player)
        updateMiniPlayer(player)

        playbackErrorMessage?.let {
            statusText.text = "Playback error: $it"
            return
        }

        statusText.text = when (player.playbackState) {
            Player.STATE_BUFFERING -> "Buffering…"
            Player.STATE_READY -> if (player.isPlaying) "Playing" else "Ready"
            Player.STATE_ENDED -> "Playback finished"
            Player.STATE_IDLE -> if (hasMedia) "Ready to play" else "Connected — choose an audio file"
            else -> "Playback state unavailable"
        }

    }

    private fun requestSmartShuffle(
        controller: MediaController,
        enabled: Boolean,
        showFailure: Boolean = true,
        shuffleOrder: IntArray? = null
    ) {
        val command = SessionCommand(PlaybackService.ACTION_SET_SMART_SHUFFLE, Bundle.EMPTY)
        val args = Bundle().apply {
            putBoolean(PlaybackService.EXTRA_SMART_SHUFFLE_ENABLED, enabled)
            shuffleOrder?.let { putIntArray(PlaybackService.EXTRA_SMART_SHUFFLE_ORDER, it) }
        }
        val future = controller.sendCustomCommand(command, args)
        future.addListener({
            val success = runCatching {
                future.get().resultCode == androidx.media3.session.SessionResult.RESULT_SUCCESS
            }.getOrDefault(false)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (!success && showFailure) {
                    Toast.makeText(this, "Could not update Smart Shuffle", Toast.LENGTH_SHORT).show()
                }
                renderPlayerState(controller)
            }
        }, Executor { runnable -> runnable.run() })
    }

    private fun updateMiniPlayer(player: Player) {
        if (!::miniPlayer.isInitialized) return
        val hasTrack = player.mediaItemCount > 0 && player.currentMediaItem != null
        miniPlayer.visibility = if (hasTrack && currentPage != "player") View.VISIBLE else View.GONE
        miniPlayButton.text = if (player.playWhenReady && player.playbackState != Player.STATE_ENDED) "Ⅱ" else "▶"
        miniPlayButton.isEnabled = hasTrack
    }

    /**
     * The playback service enriches the active MediaItem with embedded tags and
     * bounded artwork bytes. The Activity only renders that session metadata.
     */
    private fun loadTrackPresentation(mediaItem: MediaItem?) {
        if (::lyricsLinesContainer.isInitialized &&
            ::lyricsStatusText.isInitialized &&
            ::lyricsImportButton.isInitialized
        ) {
            loadLocalLyrics(mediaItem)
        }
        val uri = mediaItem?.localConfiguration?.uri
        if (mediaItem == null || uri == null) {
            metadataRequestId++
            if (::miniTitleText.isInitialized) {
                miniTitleText.text = "Choose a track"
                miniSubtitleText.text = "Your music library"
                miniArtworkView.setImageResource(android.R.drawable.ic_menu_gallery)
                miniPlayer.visibility = View.GONE
            }
            selectedAudioText.text = "No audio selected"
            trackDetailsText.text = "Choose an audio file to see its details"
            artworkView.scaleType = ImageView.ScaleType.CENTER_INSIDE
            artworkView.contentDescription = "Album artwork"
            artworkView.setImageResource(android.R.drawable.ic_media_play)
            return
        }

        val requestId = ++metadataRequestId
        val mediaId = mediaItem.mediaId
        val metadata = mediaItem.mediaMetadata
        val title = metadata.title?.toString()
            ?.takeIf { it.isNotBlank() } ?: displayName(uri)
        val artist = metadata.artist?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        val album = metadata.albumTitle?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        val artworkBytes = metadata.artworkData
            ?.takeIf { it.isNotEmpty() && it.size <= MAX_ARTWORK_BYTES }

        selectedAudioText.text = title
        miniTitleText.text = title
        miniSubtitleText.text = listOfNotNull(artist, album).joinToString(" • ").ifBlank { "Local audio" }
        artworkView.contentDescription = "Album artwork for $title"
        trackDetailsText.text = listOfNotNull(artist, album)
            .joinToString(" • ")
            .ifBlank { "Local audio" }

        if (artworkBytes == null) {
            miniArtworkView.setImageResource(android.R.drawable.ic_menu_gallery)
            artworkView.scaleType = ImageView.ScaleType.CENTER_INSIDE
            artworkView.setImageResource(android.R.drawable.ic_media_play)
            return
        }

        artworkView.scaleType = ImageView.ScaleType.CENTER_CROP
        artworkView.setImageResource(android.R.drawable.ic_media_play)
        artworkExecutor.execute {
            val bitmap = decodeArtwork(artworkBytes)
            runOnUiThread {
                val isStale = isFinishing ||
                    isDestroyed ||
                    requestId != metadataRequestId ||
                    mediaController?.currentMediaItem?.mediaId != mediaId
                if (isStale) {
                    bitmap?.takeUnless { it.isRecycled }?.recycle()
                    return@runOnUiThread
                }

                if (bitmap != null) {
                    artworkView.setImageBitmap(bitmap)
                    miniArtworkView.setImageBitmap(Bitmap.createBitmap(bitmap))
                } else {
                    artworkView.scaleType = ImageView.ScaleType.CENTER_INSIDE
                    artworkView.setImageResource(android.R.drawable.ic_media_play)
                }
            }
        }
    }

    private fun loadLocalLyrics(mediaItem: MediaItem?) {
        val trackUri = mediaItem?.localConfiguration?.uri?.toString()
        if (currentLyricsTrackUri == trackUri) return

        lyricsFullscreenDialog?.dismiss()
        currentLyricsTrackUri = trackUri
        val requestId = ++lyricsRequestId
        currentLyricsSource = null
        currentLyrics = null
        currentLyricsManualOffsetMs = 0L
        renderedLyricsIndex = Int.MIN_VALUE
        lyricsLinesContainer.removeAllViews()
        lyricsOffsetRow.visibility = View.GONE
        updateLyricsOffsetControls()
        lyricsStatusText.text = if (trackUri == null) {
            "Choose a local track to import synced lyrics."
        } else {
            "Checking for saved lyrics…"
        }
        lyricsImportButton.isEnabled = !trackUri.isNullOrBlank()
        if (trackUri == null) return

        lyricsExecutor.execute {
            val source = localLyricsStore.read(trackUri)
            val parsed = source?.let { text ->
                runCatching { LrcParser.parse(text) }.getOrNull()
            }
            val manualOffsetMs = localLyricsStore.readOffset(trackUri)
            runOnUiThread {
                if (isFinishing || isDestroyed ||
                    lyricsRequestId != requestId ||
                    currentLyricsTrackUri != trackUri
                ) return@runOnUiThread
                if (parsed == null) {
                    lyricsStatusText.text = if (source == null) {
                        "No synced lyrics saved for this track."
                    } else {
                        "Saved lyrics could not be parsed. Import a valid .lrc file."
                    }
                    lyricsLinesContainer.removeAllViews()
                    lyricsOffsetRow.visibility = View.GONE
                    updateLyricsOffsetControls()
                    return@runOnUiThread
                }
                currentLyricsSource = parsed
                currentLyricsManualOffsetMs = manualOffsetMs
                currentLyrics = LyricsOffsetPolicy.applyManualOffset(parsed, manualOffsetMs)
                lyricsOffsetRow.visibility = View.VISIBLE
                updateLyricsOffsetControls()
                lyricsStatusText.text = "Synced lyrics • ${parsed.lines.size} lines • tap a line to seek"
                mediaController?.let(::updateLyricsPosition)
            }
        }
    }

    private fun updateLyricsOffsetControls() {
        if (!::lyricsOffsetRow.isInitialized) return
        val hasLyrics = currentLyricsSource != null && !currentLyricsTrackUri.isNullOrBlank()
        lyricsOffsetRow.visibility = if (hasLyrics) View.VISIBLE else View.GONE
        val offset = currentLyricsManualOffsetMs
        lyricsOffsetText.text = when {
            offset > 0L -> " ${offset} ms later"
            offset < 0L -> " ${-offset} ms earlier"
            else -> "Default timing"
        }
        lyricsOffsetMinusButton.isEnabled = hasLyrics &&
            offset > -LyricsOffsetPolicy.MAX_MANUAL_OFFSET_MS
        lyricsOffsetPlusButton.isEnabled = hasLyrics &&
            offset < LyricsOffsetPolicy.MAX_MANUAL_OFFSET_MS
        lyricsOffsetResetButton.isEnabled = hasLyrics && offset != 0L
        lyricsFullscreenButton.isEnabled = hasLyrics
        lyricsFullscreenButton.visibility = if (hasLyrics) View.VISIBLE else View.GONE
    }

    private fun adjustLyricsOffset(deltaMs: Long) {
        setLyricsOffset(LyricsOffsetPolicy.adjustOffset(currentLyricsManualOffsetMs, deltaMs))
    }

    private fun setLyricsOffset(offsetMs: Long) {
        val trackUri = currentLyricsTrackUri ?: return
        val sourceLyrics = currentLyricsSource ?: return
        val adjustedOffset = LyricsOffsetPolicy.clampOffset(offsetMs)
        currentLyricsManualOffsetMs = adjustedOffset
        localLyricsStore.saveOffset(trackUri, adjustedOffset)
        currentLyrics = LyricsOffsetPolicy.applyManualOffset(sourceLyrics, adjustedOffset)
        renderedLyricsIndex = Int.MIN_VALUE
        updateLyricsOffsetControls()
        mediaController?.let(::updateLyricsPosition)
    }

    private fun updateLyricsPosition(player: Player) {
        val parsed = currentLyrics ?: return
        val index = LyricTimeline.currentIndex(
            parsed.lines,
            player.currentPosition.coerceAtLeast(0L)
        )
        if (index == renderedLyricsIndex) return
        renderedLyricsIndex = index
        renderLyricsWindow(parsed, index)
        lyricsFullscreenAdapter?.notifyDataSetChanged()
        if (index >= 0) {
            lyricsFullscreenListView?.post {
                if (lyricsFullscreenDialog?.isShowing == true) {
                    lyricsFullscreenListView?.smoothScrollToPosition(index)
                }
            }
        }
    }

    private fun renderLyricsWindow(parsed: ParsedLyrics, currentIndex: Int) {
        lyricsLinesContainer.removeAllViews()
        if (parsed.lines.isEmpty()) return

        val center = currentIndex.coerceAtLeast(0)
        val first = (center - 2).coerceAtLeast(0)
        val last = (center + 2).coerceAtMost(parsed.lines.lastIndex)
        for (index in first..last) {
            val line = parsed.lines[index]
            lyricsLinesContainer.addView(TextView(this).apply {
                text = line.text.ifBlank { "♪" }
                textSize = if (index == currentIndex) 17f else 13f
                typeface = if (index == currentIndex) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                gravity = Gravity.CENTER
                setTextColor(
                    if (index == currentIndex) Color.rgb(30, 215, 96)
                    else Color.rgb(170, 170, 170)
                )
                setPadding(dp(8), dp(7), dp(8), dp(7))
                isClickable = true
                isFocusable = true
                contentDescription = "Seek to ${formatTime(line.timestampMs)}: ${line.text}"
                setOnClickListener {
                    val active = mediaController ?: return@setOnClickListener
                    if (active.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)) {
                        active.seekTo(line.timestampMs)
                    }
                }
            }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ))
        }
    }

    private fun openLyricsFullscreen() {
        val parsed = currentLyrics ?: return
        if (parsed.lines.isEmpty()) return

        val metadata = mediaController?.mediaMetadata
        val trackTitle = metadata?.title?.toString()?.takeIf { it.isNotBlank() }
            ?: "Synced lyrics"
        val artist = metadata?.artist?.toString()?.takeIf { it.isNotBlank() }.orEmpty()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(12, 16, 14))
            setPadding(dp(16), dp(14), dp(16), dp(8))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleColumn.addView(TextView(this).apply {
            text = trackTitle
            textSize = 19f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        if (artist.isNotBlank()) {
            titleColumn.addView(TextView(this).apply {
                text = artist
                textSize = 13f
                setTextColor(Color.rgb(175, 185, 179))
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
        }
        val closeButton = Button(this).apply {
            text = "Close"
            isAllCaps = false
            contentDescription = "Close fullscreen lyrics"
        }
        header.addView(titleColumn, LinearLayout.LayoutParams(0, dp(56), 1f))
        header.addView(closeButton, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            dp(48)
        ))
        root.addView(header, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(60)
        ))

        val offsetSummary = TextView(this).apply {
            text = when {
                currentLyricsManualOffsetMs > 0L ->
                    "Timing adjusted ${currentLyricsManualOffsetMs} ms later"
                currentLyricsManualOffsetMs < 0L ->
                    "Timing adjusted ${-currentLyricsManualOffsetMs} ms earlier"
                else -> "Using LRC timing"
            }
            textSize = 12f
            setTextColor(Color.rgb(145, 160, 151))
            setPadding(0, dp(2), 0, dp(8))
        }
        root.addView(offsetSummary)

        val listView = ListView(this).apply {
            dividerHeight = 0
            setBackgroundColor(Color.TRANSPARENT)
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            adapter = FullscreenLyricsAdapter()
            setOnItemClickListener { _, _, position, _ ->
                val line = currentLyrics?.lines?.getOrNull(position) ?: return@setOnItemClickListener
                val active = mediaController ?: return@setOnItemClickListener
                if (active.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)) {
                    active.seekTo(line.timestampMs)
                }
            }
        }
        root.addView(listView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            0,
            1f
        ))

        val dialog = AlertDialog.Builder(
            this,
            android.R.style.Theme_Material_NoActionBar_Fullscreen
        ).setView(root).create()
        closeButton.setOnClickListener { dialog.dismiss() }
        dialog.setOnDismissListener {
            if (lyricsFullscreenDialog === dialog) {
                lyricsFullscreenDialog = null
                lyricsFullscreenListView = null
                lyricsFullscreenAdapter = null
            }
        }
        lyricsFullscreenDialog = dialog
        lyricsFullscreenListView = listView
        lyricsFullscreenAdapter = listView.adapter as? BaseAdapter
        dialog.show()
        dialog.window?.setBackgroundDrawable(
            GradientDrawable().apply { setColor(Color.rgb(12, 16, 14)) }
        )
        dialog.window?.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        val currentIndex = renderedLyricsIndex
        if (currentIndex >= 0) {
            listView.post { listView.setSelection(currentIndex) }
        }
    }

    private inner class FullscreenLyricsAdapter : BaseAdapter() {
        override fun getCount(): Int = currentLyrics?.lines?.size ?: 0

        override fun getItem(position: Int): Any? =
            currentLyrics?.lines?.getOrNull(position)

        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row = (convertView as? TextView) ?: TextView(this@MainActivity)
            val line = currentLyrics?.lines?.getOrNull(position)
            row.text = line?.text?.ifBlank { "♪" }.orEmpty()
            row.textSize = if (position == renderedLyricsIndex) 21f else 17f
            row.typeface = if (position == renderedLyricsIndex) {
                Typeface.DEFAULT_BOLD
            } else {
                Typeface.DEFAULT
            }
            row.gravity = Gravity.CENTER
            row.setTextColor(
                if (position == renderedLyricsIndex) Color.rgb(30, 215, 96)
                else Color.rgb(215, 220, 216)
            )
            row.setPadding(dp(16), dp(18), dp(16), dp(18))
            row.contentDescription = if (position == renderedLyricsIndex) {
                "Current lyric: ${line?.text.orEmpty()}"
            } else {
                "Seek to ${line?.let { formatTime(it.timestampMs) }.orEmpty()}: ${line?.text.orEmpty()}"
            }
            return row
        }
    }

    private fun decodeArtwork(bytes: ByteArray): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

        var sampleSize = 1
        while (
            bounds.outWidth / sampleSize > MAX_ARTWORK_DIMENSION ||
            bounds.outHeight / sampleSize > MAX_ARTWORK_DIMENSION
        ) {
            sampleSize *= 2
        }
        BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size,
            BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.RGB_565
            }
        )
    }.getOrNull()

    private fun updateQueueToggleLabel(player: Player) {
        val count = player.mediaItemCount
        queueToggleButton.text = when {
            queuePanel.visibility == View.VISIBLE -> "Hide queue (" + count + ")"
            count > 0 -> "View queue (" + count + ")"
            else -> "View queue"
        }
    }

    /**
     * Render directly from the MediaController playlist. The Activity never
     * keeps a second mutable copy of the playback queue.
     */
    private fun renderQueue(player: Player) {
        queueRows.removeAllViews()
        val itemCount = player.mediaItemCount
        val canEdit = player.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS)
        val canSelect = player.isCommandAvailable(Player.COMMAND_SEEK_TO_MEDIA_ITEM)

        queueHintText.text = if (player.shuffleModeEnabled) {
            "Smart shuffle is on. Turn it off to reorder the playlist; play and remove still work."
        } else {
            "Tap a track to play. Use ↥ to play next, long-press the grip to drag, or use arrows to reorder."
        }

        if (itemCount == 0) {
            val emptyText = TextView(this).apply {
                text = "No tracks in the queue"
                textSize = 14f
                setTextColor(Color.rgb(180, 180, 180))
                setPadding(0, dp(12), 0, dp(12))
            }
            queueRows.addView(emptyText)
            return
        }

        val canReorder = canEdit && !player.shuffleModeEnabled
        for (index in 0 until itemCount) {
            val mediaItem = player.getMediaItemAt(index)
            val title = mediaItem.mediaMetadata.title?.toString()?.takeIf { it.isNotBlank() }
                ?: mediaItem.localConfiguration?.uri?.let(::displayName)
                ?: ("Track " + (index + 1))
            val isCurrent = index == player.currentMediaItemIndex

            val itemRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(56)
                setPadding(dp(6), dp(3), dp(6), dp(3))
                setBackgroundColor(
                    if (isCurrent) Color.rgb(31, 62, 43) else Color.rgb(38, 38, 38)
                )
            }

            val dragHandle = TextView(this).apply {
                text = "⠿"
                textSize = 20f
                gravity = Gravity.CENTER
                setTextColor(if (canReorder) Color.rgb(175, 175, 175) else Color.rgb(90, 90, 90))
                contentDescription = "Drag to reorder " + title
                isEnabled = canReorder
                setOnLongClickListener {
                    val active = mediaController
                    if (
                        active == null ||
                        !active.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS) ||
                        active.shuffleModeEnabled
                    ) {
                        return@setOnLongClickListener false
                    }
                    val liveQueueIds = (0 until active.mediaItemCount)
                        .map { active.getMediaItemAt(it).mediaId }
                    val liveIndex = QueueEditPolicy.resolveIndex(
                        liveQueueIds,
                        mediaItem.mediaId,
                        index
                    ) ?: return@setOnLongClickListener false
                    val clip = ClipData.newPlainText("spotify-rea-queue-index", liveIndex.toString())
                    clip.addItem(ClipData.Item(mediaItem.mediaId))
                    itemRow.startDragAndDrop(clip, View.DragShadowBuilder(itemRow), null, 0)
                }
            }
            itemRow.addView(dragHandle, LinearLayout.LayoutParams(dp(30), dp(50)))

            itemRow.setOnDragListener { view, event ->
                when (event.action) {
                    android.view.DragEvent.ACTION_DRAG_STARTED -> {
                        canReorder && event.clipDescription?.hasMimeType("text/plain") == true
                    }
                    android.view.DragEvent.ACTION_DRAG_ENTERED -> {
                        view.setBackgroundColor(Color.rgb(58, 72, 62))
                        true
                    }
                    android.view.DragEvent.ACTION_DRAG_EXITED -> {
                        view.setBackgroundColor(
                            if (isCurrent) Color.rgb(31, 62, 43) else Color.rgb(38, 38, 38)
                        )
                        true
                    }
                    android.view.DragEvent.ACTION_DROP -> {
                        val clip = event.clipData
                        val from = clip?.getItemAt(0)?.text?.toString()?.toIntOrNull()
                        val draggedMediaId = clip?.takeIf { it.itemCount > 1 }
                            ?.getItemAt(1)?.text?.toString()
                        val active = mediaController
                        if (
                            from != null &&
                            !draggedMediaId.isNullOrBlank() &&
                            active != null &&
                            active.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS) &&
                            !active.shuffleModeEnabled
                        ) {
                            val liveQueueIds = (0 until active.mediaItemCount)
                                .map { active.getMediaItemAt(it).mediaId }
                            val liveFrom = QueueEditPolicy.resolveIndex(
                                liveQueueIds,
                                draggedMediaId,
                                from
                            )
                            val liveTarget = QueueEditPolicy.resolveIndex(
                                liveQueueIds,
                                mediaItem.mediaId,
                                index
                            )
                            if (liveFrom != null && liveTarget != null) {
                                QueueEditPolicy.dropTarget(
                                    liveFrom,
                                    liveTarget,
                                    active.mediaItemCount
                                )?.let { target ->
                                    active.moveMediaItem(liveFrom, target)
                                }
                            }
                        }
                        true
                    }
                    android.view.DragEvent.ACTION_DRAG_ENDED -> {
                        view.setBackgroundColor(
                            if (isCurrent) Color.rgb(31, 62, 43) else Color.rgb(38, 38, 38)
                        )
                        true
                    }
                    else -> true
                }
            }

            val titleView = TextView(this).apply {
                text = if (isCurrent) "▶  " + title else (index + 1).toString() + ".  " + title
                textSize = 14f
                setTextColor(
                    if (isCurrent) Color.rgb(80, 220, 130) else Color.WHITE
                )
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(6), 0, dp(4), 0)
                isSingleLine = true
                ellipsize = android.text.TextUtils.TruncateAt.END
                isClickable = canSelect
                isFocusable = canSelect
                contentDescription = if (isCurrent) {
                    "Currently playing: " + title + ". Tap to restart this track."
                } else {
                    "Play " + title
                }
                setOnClickListener {
                    val active = mediaController
                    if (
                        active != null &&
                        active.isCommandAvailable(Player.COMMAND_SEEK_TO_MEDIA_ITEM)
                    ) {
                        val liveQueueIds = (0 until active.mediaItemCount)
                            .map { active.getMediaItemAt(it).mediaId }
                        val liveIndex = QueueEditPolicy.resolveIndex(
                            liveQueueIds,
                            mediaItem.mediaId,
                            index
                        )
                        if (liveIndex != null) {
                            active.seekTo(liveIndex, 0L)
                            active.play()
                        }
                    }
                }
            }
            itemRow.addView(
                titleView,
                LinearLayout.LayoutParams(0, dp(50), 1f)
            )

            itemRow.addView(
                createQueueActionButton(
                    label = "↥",
                    description = "Play " + title + " next",
                    enabled = canReorder && QueueEditPolicy.playNextTarget(
                        index = index,
                        currentIndex = player.currentMediaItemIndex,
                        itemCount = itemCount
                    ) != null
                ) {
                    val active = mediaController
                    if (
                        active != null &&
                        active.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS) &&
                        !active.shuffleModeEnabled
                    ) {
                        val liveIndex = QueueEditPolicy.resolveIndex(
                            (0 until active.mediaItemCount).map { active.getMediaItemAt(it).mediaId },
                            mediaItem.mediaId,
                            index
                        )
                        if (liveIndex != null) {
                            val target = QueueEditPolicy.playNextTarget(
                                index = liveIndex,
                                currentIndex = active.currentMediaItemIndex,
                                itemCount = active.mediaItemCount
                            )
                            if (target != null) active.moveMediaItem(liveIndex, target)
                        }
                    }
                },
                queueActionLayout()
            )

            itemRow.addView(
                createQueueActionButton(
                    label = "↑",
                    description = "Move " + title + " up",
                    enabled = canReorder && QueueEditPolicy.canMoveUp(index, itemCount)
                ) {
                    val active = mediaController
                    if (
                        active != null &&
                        active.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS) &&
                        !active.shuffleModeEnabled &&
                        index in 0 until itemCount
                    ) {
                        val liveIndex = QueueEditPolicy.resolveIndex(
                            (0 until active.mediaItemCount).map { active.getMediaItemAt(it).mediaId },
                            mediaItem.mediaId,
                            index
                        )
                        if (liveIndex != null && liveIndex > 0) {
                            active.moveMediaItem(liveIndex, liveIndex - 1)
                        }
                    }
                },
                queueActionLayout()
            )

            itemRow.addView(
                createQueueActionButton(
                    label = "↓",
                    description = "Move " + title + " down",
                    enabled = canReorder && QueueEditPolicy.canMoveDown(index, itemCount)
                ) {
                    val active = mediaController
                    if (
                        active != null &&
                        active.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS) &&
                        !active.shuffleModeEnabled &&
                        index in 0 until itemCount
                    ) {
                        val liveIndex = QueueEditPolicy.resolveIndex(
                            (0 until active.mediaItemCount).map { active.getMediaItemAt(it).mediaId },
                            mediaItem.mediaId,
                            index
                        )
                        if (liveIndex != null && liveIndex < active.mediaItemCount - 1) {
                            active.moveMediaItem(liveIndex, liveIndex + 1)
                        }
                    }
                },
                queueActionLayout()
            )

            itemRow.addView(
                createQueueActionButton(
                    label = "×",
                    description = "Remove " + title + " from queue",
                    enabled = canEdit
                ) {
                    val active = mediaController
                    if (
                        active != null &&
                        active.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS) &&
                        index in 0 until itemCount
                    ) {
                        val liveIndex = QueueEditPolicy.resolveIndex(
                            (0 until active.mediaItemCount).map { active.getMediaItemAt(it).mediaId },
                            mediaItem.mediaId,
                            index
                        )
                        if (liveIndex != null) active.removeMediaItem(liveIndex)
                    }
                },
                queueActionLayout()
            )

            val rowParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(4)
            }
            queueRows.addView(itemRow, rowParams)
        }
    }

    private fun createQueueActionButton(
        label: String,
        description: String,
        enabled: Boolean,
        onClick: () -> Unit
    ): Button = Button(this).apply {
        text = label
        contentDescription = description
        isEnabled = enabled
        isAllCaps = false
        textSize = 13f
        minWidth = 0
        minimumWidth = 0
        setPadding(0, 0, 0, 0)
        setOnClickListener { onClick() }
    }

    private fun queueActionLayout(): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(dp(42), LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(2)
        }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun updateProgress(player: Player) {
        val duration = player.duration
        val hasKnownDuration = duration > 0L
        val position = player.currentPosition.coerceAtLeast(0L)

        progressSeekBar.isEnabled = hasKnownDuration && player.mediaItemCount > 0
        durationTimeText.text = if (hasKnownDuration) formatTime(duration) else "--:--"

        if (!userSeeking) {
            progressSeekBar.progress = if (hasKnownDuration) {
                (
                    position.toDouble() /
                        duration.toDouble() *
                        progressSeekBar.max.toDouble()
                    ).toInt().coerceIn(0, progressSeekBar.max)
            } else {
                0
            }
            currentTimeText.text = formatTime(position)
        }
    }

    private fun formatTime(timeMs: Long): String {
        val totalSeconds = timeMs.coerceAtLeast(0L) / 1000L
        val seconds = totalSeconds % 60L
        val minutes = (totalSeconds / 60L) % 60L
        val hours = totalSeconds / 3600L

        return if (hours > 0L) {
            String.format(Locale.getDefault(), "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.getDefault(), "%d:%02d", totalSeconds / 60L, seconds)
        }
    }

    private fun displayName(uri: Uri): String {
        val projection = arrayOf(OpenableColumns.DISPLAY_NAME)
        contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) {
                    val name = cursor.getString(index)
                    if (!name.isNullOrBlank()) return name
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "Selected audio"
    }

    private companion object {
        const val REQUEST_OPEN_AUDIO = 4101
        const val REQUEST_ADD_TO_QUEUE = 4102
        const val REQUEST_IMPORT_LIBRARY = 4103
        const val REQUEST_VOICE_SEARCH = 4104
        const val REQUEST_IMPORT_LYRICS = 4105
        const val STATS_REFRESH_INTERVAL_MS = 1_000L
        const val MAX_ARTWORK_BYTES = 512 * 1024
        const val MAX_ARTWORK_DIMENSION = 512
        const val MAX_APPLE_ALBUM_TRACKS_IN_DETAILS = 40
    }
}
