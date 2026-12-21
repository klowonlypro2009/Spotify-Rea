package dev.spotifyrea.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.media3.common.MediaMetadata
import java.io.ByteArrayOutputStream

/**
 * Reads tags and creates a small, Binder-friendly artwork payload for the
 * MediaSession. The caller must execute [resolve] off the main thread.
 */
internal class LocalTrackMetadataResolver(context: Context) {

    private val appContext = context.applicationContext

    fun resolve(uri: Uri, fallbackTitle: String): MediaMetadata {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(appContext, uri)

            val title = readMetadataValue(
                retriever,
                MediaMetadataRetriever.METADATA_KEY_TITLE
            ) ?: fallbackTitle
            val artist = readMetadataValue(
                retriever,
                MediaMetadataRetriever.METADATA_KEY_ARTIST
            ) ?: readMetadataValue(
                retriever,
                MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST
            ) ?: "Local audio"
            val album = readMetadataValue(
                retriever,
                MediaMetadataRetriever.METADATA_KEY_ALBUM
            )
            val embeddedArtwork = runCatching { retriever.embeddedPicture }
                .getOrNull()
                ?.takeIf {
                    it.isNotEmpty() && it.size <= MAX_EMBEDDED_ARTWORK_BYTES
                }
            val sessionArtwork = embeddedArtwork?.let(::compressArtworkForSession)

            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .apply {
                    album?.let(::setAlbumTitle)
                    sessionArtwork?.let {
                        setArtworkData(it, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                    }
                }
                .build()
        } catch (_: Exception) {
            MediaMetadata.Builder()
                .setTitle(fallbackTitle)
                .setArtist("Local audio")
                .build()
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

    private fun compressArtworkForSession(bytes: ByteArray): ByteArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sampleSize = 1
        while (
            bounds.outWidth / sampleSize > MAX_ARTWORK_DIMENSION ||
            bounds.outHeight / sampleSize > MAX_ARTWORK_DIMENSION
        ) {
            sampleSize *= 2
        }

        val bitmap = BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size,
            BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.RGB_565
            }
        ) ?: return null

        return try {
            var quality = 82
            while (quality >= 58) {
                val output = ByteArrayOutputStream()
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output)) {
                    return null
                }
                val encoded = output.toByteArray()
                if (encoded.size <= MAX_SESSION_ARTWORK_BYTES) return encoded
                quality -= 12
            }
            null
        } finally {
            bitmap.recycle()
        }
    }

    private companion object {
        const val MAX_EMBEDDED_ARTWORK_BYTES = 8 * 1024 * 1024
        const val MAX_SESSION_ARTWORK_BYTES = 512 * 1024
        const val MAX_ARTWORK_DIMENSION = 384
    }
}
