package dev.spotifyrea.app

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.ScrollView
import android.widget.TextView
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

    private lateinit var artworkView: ImageView
    private lateinit var selectedAudioText: TextView
    private lateinit var trackDetailsText: TextView
    private lateinit var statusText: TextView
    private lateinit var playPauseButton: Button
    private lateinit var stopButton: Button
    private lateinit var previousButton: Button
    private lateinit var nextButton: Button
    private lateinit var addQueueButton: Button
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
    private val mainExecutor = Executor { command -> runOnUiThread(command) }
    private val metadataExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "track-metadata").apply { isDaemon = true }
    }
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

        override fun onPlayerError(error: PlaybackException) {
            playbackErrorMessage = error.message ?: "Unknown error"
            mediaController?.let(::renderPlayerState)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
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
        metadataExecutor.shutdownNow()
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
            gravity = Gravity.CENTER_VERTICAL
            setPadding(spacing, spacing, spacing, spacing)
        }
        root.addView(content)

        val title = TextView(this).apply {
            text = "Spotify REA"
            textSize = 30f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
        }

        val subtitle = TextView(this).apply {
            text = "Your independent music player"
            textSize = 16f
            setTextColor(Color.rgb(190, 190, 190))
            setPadding(0, spacing / 3, 0, spacing)
        }

        artworkView = ImageView(this).apply {
            contentDescription = "Album artwork"
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.rgb(32, 32, 32))
            setPadding(dp(24), dp(24), dp(24), dp(24))
            setImageResource(android.R.drawable.ic_media_play)
        }

        selectedAudioText = TextView(this).apply {
            text = "No audio selected"
            textSize = 20f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, spacing / 2, 0, dp(4))
        }

        trackDetailsText = TextView(this).apply {
            text = "Choose an audio file to see its details"
            textSize = 14f
            setTextColor(Color.rgb(175, 175, 175))
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, 0, 0, spacing / 2)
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
            textSize = 14f
            setTextColor(Color.rgb(30, 215, 96))
            setPadding(0, spacing / 2, 0, spacing)
        }

        val chooseButton = Button(this).apply {
            text = "Play selected audio files"
            setOnClickListener { openAudioPicker(append = false) }
        }

        addQueueButton = Button(this).apply {
            text = "Add files to queue"
            setOnClickListener { openAudioPicker(append = true) }
        }

        playPauseButton = Button(this).apply {
            text = "Play"
            isEnabled = false
            setOnClickListener { togglePlayback() }
        }

        previousButton = Button(this).apply {
            text = "Previous"
            isEnabled = false
            contentDescription = "Previous track"
            setOnClickListener { mediaController?.seekToPreviousMediaItem() }
        }

        nextButton = Button(this).apply {
            text = "Next"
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
            text = "Shuffle off"
            isEnabled = false
            setOnClickListener {
                val controller = mediaController ?: return@setOnClickListener
                controller.shuffleModeEnabled = !controller.shuffleModeEnabled
                renderPlayerState(controller)
            }
        }

        repeatButton = Button(this).apply {
            text = "Repeat off"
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
        }

        val note = TextView(this).apply {
            text = "Choose one or more audio files. Add more files without interrupting the current track. Playback can continue when this screen is closed."
            textSize = 13f
            setTextColor(Color.rgb(165, 165, 165))
            setPadding(0, spacing, 0, 0)
        }

        content.addView(title)
        content.addView(subtitle)
        content.addView(
            artworkView,
            LinearLayout.LayoutParams(dp(208), dp(208)).apply {
                gravity = Gravity.CENTER
                bottomMargin = dp(12)
            }
        )
        content.addView(selectedAudioText)
        content.addView(trackDetailsText)
        content.addView(queueText)
        content.addView(queueToggleButton, buttonLayout())
        content.addView(queuePanel, buttonLayout())
        content.addView(progressSeekBar)
        content.addView(timeRow)
        content.addView(statusText)
        content.addView(chooseButton, buttonLayout())
        content.addView(addQueueButton, buttonLayout())
        content.addView(skipRow, buttonLayout())
        content.addView(modesRow, buttonLayout())
        content.addView(stopButton, buttonLayout())
        content.addView(note)

        setContentView(root)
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
                    renderPlayerState(connectedController)
                    loadTrackPresentation(connectedController.currentMediaItem)
                }
            } catch (error: Exception) {
                statusText.text =
                    "Could not connect to playback service: ${error.cause?.message ?: error.message}"
            }
        }, mainExecutor)
    }

    private fun openAudioPicker(append: Boolean) {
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
        startActivityForResult(
            intent,
            if (append) REQUEST_ADD_TO_QUEUE else REQUEST_OPEN_AUDIO
        )
    }

    @Deprecated("Using the platform document picker keeps the initial scaffold dependency-light.")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)

        if (
            requestCode != REQUEST_OPEN_AUDIO &&
            requestCode != REQUEST_ADD_TO_QUEUE
        ) return
        if (resultCode != RESULT_OK) return
        val append = requestCode == REQUEST_ADD_TO_QUEUE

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

        val mediaItems = uris.map { uri ->
            val metadata = MediaMetadata.Builder()
                .setTitle(displayName(uri))
                .setArtist("Local audio")
                .build()

            MediaItem.Builder()
                .setMediaId(uri.toString())
                .setUri(uri)
                .setMediaMetadata(metadata)
                .build()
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

        queueText.text = QueueSummary(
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

    private data class TrackPresentation(
        val title: String? = null,
        val artist: String? = null,
        val album: String? = null,
        val artwork: Bitmap? = null
    )

    /**
     * Read tags and embedded cover art off the main thread. The player remains
     * authoritative; this is presentation-only metadata for the active item.
     */
    private fun loadTrackPresentation(mediaItem: MediaItem?) {
        val uri = mediaItem?.localConfiguration?.uri
        if (mediaItem == null || uri == null) {
            metadataRequestId++
            selectedAudioText.text = "No audio selected"
            trackDetailsText.text = "Choose an audio file to see its details"
            artworkView.setImageResource(android.R.drawable.ic_media_play)
            return
        }

        val requestId = ++metadataRequestId
        val mediaId = mediaItem.mediaId
        val fallbackTitle = mediaItem.mediaMetadata.title?.toString()
            ?.takeIf { it.isNotBlank() } ?: displayName(uri)

        selectedAudioText.text = fallbackTitle
        trackDetailsText.text = "Reading track details…"
        artworkView.setImageResource(android.R.drawable.ic_media_play)

        metadataExecutor.execute {
            val presentation = readTrackPresentation(uri)
            runOnUiThread {
                if (
                    isFinishing ||
                    isDestroyed ||
                    requestId != metadataRequestId ||
                    mediaController?.currentMediaItem?.mediaId != mediaId
                ) {
                    return@runOnUiThread
                }

                selectedAudioText.text = presentation.title ?: fallbackTitle
                trackDetailsText.text = listOfNotNull(
                    presentation.artist,
                    presentation.album
                ).joinToString(" • ").ifBlank { "Local audio" }

                if (presentation.artwork != null) {
                    artworkView.setImageBitmap(presentation.artwork)
                } else {
                    artworkView.setImageResource(android.R.drawable.ic_media_play)
                }
            }
        }
    }

    private fun readTrackPresentation(uri: Uri): TrackPresentation {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(applicationContext, uri)
            val title = readMetadataValue(retriever, MediaMetadataRetriever.METADATA_KEY_TITLE)
            val artist = readMetadataValue(retriever, MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?: readMetadataValue(
                    retriever,
                    MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST
                )
            val album = readMetadataValue(retriever, MediaMetadataRetriever.METADATA_KEY_ALBUM)
            val artworkBytes = runCatching { retriever.embeddedPicture }
                .getOrNull()
                ?.takeIf { it.isNotEmpty() && it.size <= MAX_ARTWORK_BYTES }
            TrackPresentation(
                title = title,
                artist = artist,
                album = album,
                artwork = artworkBytes?.let(::decodeArtwork)
            )
        } catch (_: Exception) {
            TrackPresentation()
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun readMetadataValue(
        retriever: MediaMetadataRetriever,
        key: Int
    ): String? = runCatching {
        retriever.extractMetadata(key)
            ?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals("<unknown>", ignoreCase = true) }
    }.getOrNull()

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
        const val MAX_ARTWORK_BYTES = 8 * 1024 * 1024
        const val MAX_ARTWORK_DIMENSION = 512
    }
}
