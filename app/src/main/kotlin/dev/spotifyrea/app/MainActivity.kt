package dev.spotifyrea.app

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.Editable
import android.text.TextWatcher
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import dev.spotifyrea.core.playback.QueueEditPolicy
import dev.spotifyrea.core.playback.QueueSummary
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

    private var userSeeking = false
    private var metadataRequestId = 0L
    private lateinit var libraryStore: LocalLibraryStore
    private val mainExecutor = Executor { command -> runOnUiThread(command) }
    private val artworkExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "track-metadata").apply { isDaemon = true }
    }
    private val metadataIndexExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "library-metadata-index").apply { isDaemon = true }
    }
    private val metadataResolver by lazy { LocalTrackMetadataResolver(applicationContext) }
    private val progressHandler = Handler(Looper.getMainLooper())

    private val progressUpdater = object : Runnable {
        override fun run() {
            mediaController?.let(::updateProgress)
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

    override fun onDestroy() {
        metadataRequestId++
        metadataIndexExecutor.shutdownNow()
        artworkExecutor.shutdownNow()
        pendingMetadataUris.clear()
        super.onDestroy()
    }

    private fun buildScreen() {
        val spacing = (24 * resources.displayMetrics.density).toInt()

        val root = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(Color.rgb(15, 15, 15))
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            setPadding(spacing, spacing, spacing, spacing)
        }
        root.addView(content)

        val title = TextView(this).apply {
            text = "Spotify REA"
            textSize = 28f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
        }

        val subtitle = TextView(this).apply {
            text = "Your independent music player"
            textSize = 15f
            setTextColor(Color.rgb(170, 170, 170))
            setPadding(0, spacing / 3, 0, spacing)
        }

        artworkView = ImageView(this).apply {
            contentDescription = "Album artwork"
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = GradientDrawable().apply {
                setColor(Color.rgb(38, 38, 38))
                cornerRadius = dp(16).toFloat()
            }
            clipToOutline = true
            setImageResource(android.R.drawable.ic_menu_gallery)
        }

        selectedAudioText = TextView(this).apply {
            text = "No audio selected"
            textSize = 19f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(dp(8), spacing / 3, dp(8), dp(4))
        }

        trackDetailsText = TextView(this).apply {
            text = "Choose an audio file to see its details"
            textSize = 13f
            setTextColor(Color.rgb(175, 175, 175))
            gravity = Gravity.CENTER
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(dp(8), 0, dp(8), spacing / 2)
        }

        queueText = TextView(this).apply {
            text = "Queue empty"
            textSize = 13f
            setTextColor(Color.rgb(165, 165, 165))
            setPadding(0, 0, 0, spacing / 3)
        }

        queueToggleButton = Button(this).apply {
            text = "View queue"
            setOnClickListener {
                queuePanel.visibility =
                    if (queuePanel.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                mediaController?.let(::updateQueueToggleLabel)
            }
        }

        queuePanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(
                (8 * resources.displayMetrics.density).toInt(),
                (4 * resources.displayMetrics.density).toInt(),
                (8 * resources.displayMetrics.density).toInt(),
                (8 * resources.displayMetrics.density).toInt()
            )
            setBackgroundColor(Color.rgb(25, 25, 25))
        }

        queueHintText = TextView(this).apply {
            text = "Tap a track to play. Use the arrows to reorder."
            textSize = 12f
            setTextColor(Color.rgb(175, 175, 175))
            setPadding(0, 0, 0, (6 * resources.displayMetrics.density).toInt())
        }

        queueRows = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val queueScrollView = ScrollView(this).apply {
            isFillViewport = false
            isNestedScrollingEnabled = false
            addView(queueRows)
        }

        queuePanel.addView(queueHintText)
        queuePanel.addView(
            queueScrollView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (220 * resources.displayMetrics.density).toInt()
            )
        )

        progressSeekBar = SeekBar(this).apply {
            max = 1000
            isEnabled = false
            contentDescription = "Playback position"
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onStartTrackingTouch(seekBar: SeekBar?) {
                    userSeeking = true
                }

                override fun onProgressChanged(
                    seekBar: SeekBar?,
                    progress: Int,
                    fromUser: Boolean
                ) {
                    if (!fromUser) return
                    val duration = mediaController?.duration ?: return
                    if (duration > 0L) {
                        val targetMs = duration.toDouble() *
                            progress.toDouble() /
                            (seekBar?.max?.coerceAtLeast(1) ?: 1000).toDouble()
                        currentTimeText.text = formatTime(targetMs.toLong())
                    }
                }

                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    val controller = mediaController
                    val duration = controller?.duration ?: 0L
                    if (controller != null && duration > 0L) {
                        val maxProgress = seekBar?.max?.coerceAtLeast(1) ?: 1000
                        val targetMs = duration.toDouble() *
                            (seekBar?.progress ?: 0).toDouble() /
                            maxProgress.toDouble()
                        controller.seekTo(targetMs.toLong().coerceIn(0L, duration))
                    }
                    userSeeking = false
                    controller?.let(::updateProgress)
                }
            })
        }

        currentTimeText = TextView(this).apply {
            text = "0:00"
            textSize = 12f
            setTextColor(Color.rgb(205, 205, 205))
        }

        durationTimeText = TextView(this).apply {
            text = "--:--"
            textSize = 12f
            gravity = Gravity.END
            setTextColor(Color.rgb(205, 205, 205))
        }

        val timeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(
                currentTimeText,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
            addView(
                durationTimeText,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }

        statusText = TextView(this).apply {
            text = "Connecting to playback service…"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(30, 215, 96))
            setPadding(0, dp(5), 0, dp(5))
        }

        val chooseButton = Button(this).apply {
            text = "Play selected audio files"
            setOnClickListener { openAudioPicker(REQUEST_OPEN_AUDIO) }
        }

        addQueueButton = Button(this).apply {
            text = "Add files to queue"
            setOnClickListener { openAudioPicker(REQUEST_ADD_TO_QUEUE) }
        }

        importLibraryButton = Button(this).apply {
            text = "Import files to library"
            setOnClickListener { openAudioPicker(REQUEST_IMPORT_LIBRARY) }
        }

        libraryToggleButton = Button(this).apply {
            text = "Open music library"
            setOnClickListener {
                libraryPanel.visibility =
                    if (libraryPanel.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                renderLibrary()
            }
        }

        librarySummaryText = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.rgb(180, 180, 180))
            setPadding(0, 0, 0, dp(8))
        }

        librarySearchInput = EditText(this).apply {
            hint = "Search tracks, artists, albums and playlists"
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    renderLibrary()
                }
                override fun afterTextChanged(s: Editable?) = Unit
            })
        }

        libraryRows = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val libraryScrollView = ScrollView(this).apply {
            isFillViewport = false
            isNestedScrollingEnabled = false
            addView(libraryRows)
        }

        libraryPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setBackgroundColor(Color.rgb(25, 25, 25))
        }

        val createPlaylistButton = Button(this).apply {
            text = "Create playlist"
            setOnClickListener { showCreatePlaylistDialog() }
        }

        val saveQueueButton = Button(this).apply {
            text = "Save current queue to playlist"
            setOnClickListener { saveCurrentQueueToPlaylist() }
        }

        val libraryActions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(
                createPlaylistButton,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
            addView(
                saveQueueButton,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
        }

        libraryPanel.addView(librarySummaryText)
        libraryPanel.addView(librarySearchInput)
        libraryPanel.addView(libraryActions)
        libraryPanel.addView(
            libraryScrollView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(280)
            )
        )

        playPauseButton = Button(this).apply {
            text = "▶"
            isEnabled = false
            contentDescription = "Play"
            setOnClickListener { togglePlayback() }
        }

        previousButton = Button(this).apply {
            text = "⏮"
            isEnabled = false
            contentDescription = "Previous track"
            setOnClickListener { mediaController?.seekToPreviousMediaItem() }
        }

        nextButton = Button(this).apply {
            text = "⏭"
            isEnabled = false
            contentDescription = "Next track"
            setOnClickListener { mediaController?.seekToNextMediaItem() }
        }

        stopButton = Button(this).apply {
            text = "Stop"
            isEnabled = false
            setOnClickListener { stopPlayback() }
        }

        val skipRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(
                previousButton,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
            addView(
                playPauseButton,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
            addView(
                nextButton,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
        }

        shuffleButton = Button(this).apply {
            text = "Shuffle"
            isEnabled = false
            setOnClickListener {
                val controller = mediaController ?: return@setOnClickListener
                controller.shuffleModeEnabled = !controller.shuffleModeEnabled
                renderPlayerState(controller)
            }
        }

        repeatButton = Button(this).apply {
            text = "Repeat"
            isEnabled = false
            setOnClickListener {
                val controller = mediaController ?: return@setOnClickListener
                controller.repeatMode = when (controller.repeatMode) {
                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                    else -> Player.REPEAT_MODE_OFF
                }
                renderPlayerState(controller)
            }
        }

        val modesRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(
                shuffleButton,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
            addView(
                repeatButton,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
            addView(
                stopButton,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
        }

        listOf(
            playPauseButton, previousButton, nextButton, shuffleButton,
            repeatButton, stopButton, queueToggleButton, libraryToggleButton,
            chooseButton, addQueueButton, importLibraryButton
        ).forEach { button ->
            styleControlButton(button, primary = button === playPauseButton)
        }

        val nowPlayingHeading = TextView(this).apply {
            text = "NOW PLAYING"
            textSize = 10f
            letterSpacing = 0.16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(30, 215, 96))
            gravity = Gravity.CENTER
        }
        val artworkSize = minOf(
            dp(208),
            (resources.displayMetrics.widthPixels - spacing * 2 - dp(32)).coerceAtLeast(dp(160))
        )
        val nowPlayingPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply {
                setColor(Color.rgb(25, 25, 25))
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), Color.rgb(48, 48, 48))
            }
            elevation = dp(3).toFloat()
            addView(nowPlayingHeading, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ))
            addView(artworkView, LinearLayout.LayoutParams(artworkSize, artworkSize).apply {
                topMargin = dp(10)
                bottomMargin = dp(8)
                gravity = Gravity.CENTER
            })
            addView(selectedAudioText, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ))
            addView(trackDetailsText, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ))
            addView(progressSeekBar, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) })
            addView(timeRow, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ))
            addView(statusText, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ))
            addView(skipRow, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4) })
            addView(modesRow, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(2) })
        }

        val note = TextView(this).apply {
            text = "Choose one or more audio files. Add more files without interrupting the current track. Playback can continue when this screen is closed."
            textSize = 13f
            setTextColor(Color.rgb(165, 165, 165))
            setPadding(0, spacing, 0, 0)
        }

        content.addView(title)
        content.addView(subtitle)
        content.addView(nowPlayingPanel, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(14) })
        content.addView(queueText)
        content.addView(queueToggleButton, buttonLayout())
        content.addView(queuePanel, buttonLayout())
        content.addView(libraryToggleButton, buttonLayout())
        content.addView(libraryPanel, buttonLayout())
        content.addView(chooseButton, buttonLayout())
        content.addView(addQueueButton, buttonLayout())
        content.addView(importLibraryButton, buttonLayout())
        content.addView(note)

        setContentView(root)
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
        val items = saved.queueUris.mapNotNull { uriText ->
            val uri = runCatching { Uri.parse(uriText) }.getOrNull() ?: return@mapNotNull null
            val track = tracks[uriText] ?: LocalLibraryTrack(uriText, uri.lastPathSegment ?: "Selected audio")
            LocalMediaItemFactory.create(uri, track)
        }
        if (items.isEmpty()) return
        controller.setMediaItems(items, saved.currentIndex.coerceIn(0, items.lastIndex), saved.positionMs)
        controller.shuffleModeEnabled = saved.shuffleEnabled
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

    @Deprecated("Using the platform document picker keeps the initial scaffold dependency-light.")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)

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
        libraryRows.removeAllViews()
        val allItems = libraryStore.snapshot()
        val query = librarySearchInput.text?.toString().orEmpty()
        val snapshot = LocalLibraryFilter.filter(allItems, query, selectedArtistFilter, selectedAlbumFilter)
        librarySummaryText.text = allItems.tracks.size.toString() + " saved tracks • " +
            allItems.playlists.size + " playlists"
        libraryToggleButton.text = if (libraryPanel.visibility == View.VISIBLE) {
            "Close music library"
        } else "Open music library (" + allItems.tracks.size + ")"

        if (selectedArtistFilter != null || selectedAlbumFilter != null) {
            val selected = selectedArtistFilter ?: selectedAlbumFilter.orEmpty()
            libraryRows.addView(Button(this).apply {
                text = "← All tracks • " + selected
                isAllCaps = false
                setOnClickListener {
                    selectedArtistFilter = null
                    selectedAlbumFilter = null
                    renderLibrary()
                }
            })
        } else {
            addLibrarySectionHeading("Browse artists")
            val artists = LocalLibraryFilter.groupByArtist(snapshot.tracks)
            if (artists.isEmpty()) addLibraryEmptyMessage("Artist browsing appears as embedded tags are indexed.")
            else artists.forEach { addLibraryGroupRow(it, true) }
            addLibrarySectionHeading("Browse albums")
            val albums = LocalLibraryFilter.groupByAlbum(snapshot.tracks)
            if (albums.isEmpty()) addLibraryEmptyMessage("Album browsing appears as embedded tags are indexed.")
            else albums.forEach { addLibraryGroupRow(it, false) }
        }

        addLibrarySectionHeading("Your tracks")
        if (snapshot.tracks.isEmpty()) {
            addLibraryEmptyMessage(if (query.isBlank()) {
                "No saved tracks yet. Import audio files to build your library."
            } else "No tracks match “" + query + "”.")
        } else snapshot.tracks.forEach(::addLibraryTrackRow)

        addLibrarySectionHeading("Your playlists")
        if (snapshot.playlists.isEmpty()) {
            addLibraryEmptyMessage(if (query.isBlank()) {
                "Create a playlist, then save your current queue into it."
            } else "No playlists match “" + query + "”.")
        } else snapshot.playlists.forEach(::addLibraryPlaylistRow)
    }

    private fun addLibraryGroupRow(group: LibraryGroup, isArtist: Boolean) {
        libraryRows.addView(Button(this).apply {
            text = group.name + "  •  " + group.tracks.size + " tracks"
            isAllCaps = false
            textSize = 13f
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            setOnClickListener {
                selectedArtistFilter = if (isArtist) group.name else null
                selectedAlbumFilter = if (isArtist) null else group.name
                renderLibrary()
            }
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))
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
                    runOnUiThread { if (!isFinishing && !isDestroyed) renderLibrary() }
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
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(3), dp(4), dp(3))
        }
        val artwork = ImageView(this).apply {
            contentDescription = "Artwork for " + track.displayTitle
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(Color.rgb(38, 38, 38))
        }
        row.addView(artwork, LinearLayout.LayoutParams(dp(48), dp(48)))
        loadLibraryArtwork(track, artwork)
        val details = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), 0, dp(4), 0)
        }
        details.addView(TextView(this).apply {
            text = track.displayTitle
            textSize = 13f
            setTextColor(Color.WHITE)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        val subtitle = listOfNotNull(
            track.artist?.takeIf(String::isNotBlank),
            track.album?.takeIf(String::isNotBlank)
        ).joinToString(" • ").ifBlank { track.displayName }
        details.addView(TextView(this).apply {
            text = subtitle
            textSize = 11f
            setTextColor(Color.rgb(165, 165, 165))
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        row.addView(details, LinearLayout.LayoutParams(0, dp(54), 1f))
        row.addView(createQueueActionButton("Play", "Play " + track.displayTitle, true) {
            startQueue(listOf(Uri.parse(track.uri)))
        }, LinearLayout.LayoutParams(dp(58), LinearLayout.LayoutParams.WRAP_CONTENT))
        row.addView(createQueueActionButton("+Q", "Add " + track.displayTitle + " to queue", true) {
            startQueue(listOf(Uri.parse(track.uri)), append = true)
        }, LinearLayout.LayoutParams(dp(48), LinearLayout.LayoutParams.WRAP_CONTENT))
        libraryRows.addView(row)
    }


    private fun addLibraryPlaylistRow(playlist: SavedPlaylist) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(2), dp(4), dp(2))
        }
        row.addView(
            TextView(this).apply {
                text = "${playlist.name}\n${playlist.trackUris.size} tracks"
                textSize = 13f
                setTextColor(Color.WHITE)
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
                gravity = Gravity.CENTER_VERTICAL
            },
            LinearLayout.LayoutParams(0, dp(54), 1f)
        )
        val hasTracks = playlist.trackUris.isNotEmpty()
        row.addView(
            createQueueActionButton("Play", "Play playlist ${playlist.name}", hasTracks) {
                startQueue(playlist.trackUris.map(Uri::parse))
            },
            LinearLayout.LayoutParams(dp(58), LinearLayout.LayoutParams.WRAP_CONTENT)
        )
        row.addView(
            createQueueActionButton("+Q", "Add playlist ${playlist.name} to queue", hasTracks) {
                startQueue(playlist.trackUris.map(Uri::parse), append = true)
            },
            LinearLayout.LayoutParams(dp(48), LinearLayout.LayoutParams.WRAP_CONTENT)
        )
        row.addView(
            createQueueActionButton("Edit", "Edit playlist ${playlist.name}", true) {
                showEditPlaylistDialog(playlist.id)
            },
            LinearLayout.LayoutParams(dp(48), LinearLayout.LayoutParams.WRAP_CONTENT)
        )
        row.addView(
            createQueueActionButton("Rename", "Rename playlist ${playlist.name}", true) {
                showRenamePlaylistDialog(playlist)
            },
            LinearLayout.LayoutParams(dp(64), LinearLayout.LayoutParams.WRAP_CONTENT)
        )
        row.addView(
            createQueueActionButton("×", "Delete playlist ${playlist.name}", true) {
                AlertDialog.Builder(this)
                    .setTitle("Delete playlist?")
                    .setMessage("Delete ${playlist.name}? The audio files in your library will not be deleted.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Delete") { _, _ ->
                        libraryStore.deletePlaylist(playlist.id)
                        renderLibrary()
                    }
                    .show()
            },
            LinearLayout.LayoutParams(dp(44), LinearLayout.LayoutParams.WRAP_CONTENT)
        )
        libraryRows.addView(row)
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
        shuffleButton.isEnabled = hasMedia
        repeatButton.isEnabled = hasMedia
        shuffleButton.text = if (player.shuffleModeEnabled) "Shuffle on" else "Shuffle off"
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

        playPauseButton.text =
            if (player.playWhenReady && player.playbackState != Player.STATE_ENDED) {
                "Pause"
            } else {
                "Play"
            }
        updateProgress(player)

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

    /**
     * The playback service enriches the active MediaItem with embedded tags and
     * bounded artwork bytes. The Activity only renders that session metadata.
     */
    private fun loadTrackPresentation(mediaItem: MediaItem?) {
        val uri = mediaItem?.localConfiguration?.uri
        if (mediaItem == null || uri == null) {
            metadataRequestId++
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
        artworkView.contentDescription = "Album artwork for $title"
        trackDetailsText.text = listOfNotNull(artist, album)
            .joinToString(" • ")
            .ifBlank { "Local audio" }

        if (artworkBytes == null) {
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
                } else {
                    artworkView.scaleType = ImageView.ScaleType.CENTER_INSIDE
                    artworkView.setImageResource(android.R.drawable.ic_media_play)
                }
            }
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
            "Shuffle is on. Turn it off to reorder the playlist; play and remove still work."
        } else {
            "Tap a track to play. Use the arrows to reorder, or remove a track."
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
                        active.isCommandAvailable(Player.COMMAND_SEEK_TO_MEDIA_ITEM) &&
                        index in 0 until active.mediaItemCount
                    ) {
                        active.seekTo(index, 0L)
                        active.play()
                    }
                }
            }
            itemRow.addView(
                titleView,
                LinearLayout.LayoutParams(0, dp(50), 1f)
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
                        index in 1 until active.mediaItemCount
                    ) {
                        active.moveMediaItem(index, index - 1)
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
                        index >= 0 &&
                        index + 1 < active.mediaItemCount
                    ) {
                        active.moveMediaItem(index, index + 1)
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
                        index in 0 until active.mediaItemCount
                    ) {
                        active.removeMediaItem(index)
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
        const val MAX_ARTWORK_BYTES = 512 * 1024
        const val MAX_ARTWORK_DIMENSION = 512
    }
}
