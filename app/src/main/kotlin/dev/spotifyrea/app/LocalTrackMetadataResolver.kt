package dev.spotifyrea.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.media3.common.MediaMetadata
import java.io.ByteArrayOutputStream

internal data class ResolvedLocalTrackMetadata(
    val title: String, val artist: String?, val album: String?, val artworkData: ByteArray?
) {
    fun toMediaMetadata(): MediaMetadata = MediaMetadata.Builder().setTitle(title).apply {
        artist?.let(::setArtist)
        album?.let(::setAlbumTitle)
        artworkData?.let { setArtworkData(it, MediaMetadata.PICTURE_TYPE_FRONT_COVER) }
    }.build()
}

internal class LocalTrackMetadataResolver(context: Context) {
    private val appContext = context.applicationContext
    fun resolve(uri: Uri, fallbackTitle: String) = resolveTrack(uri, fallbackTitle).toMediaMetadata()

    fun resolveTrack(uri: Uri, fallbackTitle: String): ResolvedLocalTrackMetadata {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(appContext, uri)
            val title = readValue(retriever, MediaMetadataRetriever.METADATA_KEY_TITLE) ?: fallbackTitle
            val artist = readValue(retriever, MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?: readValue(retriever, MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
            val album = readValue(retriever, MediaMetadataRetriever.METADATA_KEY_ALBUM)
            val cover = runCatching { retriever.embeddedPicture }.getOrNull()
                ?.takeIf { it.isNotEmpty() && it.size <= MAX_EMBEDDED_ARTWORK_BYTES }
            ResolvedLocalTrackMetadata(title, artist, album, cover?.let(::compressArtwork))
        } catch (_: Exception) {
            ResolvedLocalTrackMetadata(fallbackTitle, null, null, null)
        } finally { runCatching { retriever.release() } }
    }

    private fun readValue(retriever: MediaMetadataRetriever, key: Int): String? = runCatching {
        retriever.extractMetadata(key)?.trim()?.takeIf {
            it.isNotEmpty() && !it.equals("<unknown>", ignoreCase = true)
        }
    }.getOrNull()

    private fun compressArtwork(bytes: ByteArray): ByteArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sampleSize = 1
        while (bounds.outWidth / sampleSize > MAX_DIMENSION || bounds.outHeight / sampleSize > MAX_DIMENSION) sampleSize *= 2
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
            inSampleSize = sampleSize; inPreferredConfig = Bitmap.Config.RGB_565
        }) ?: return null
        return try {
            var quality = 82
            while (quality >= 58) {
                val output = ByteArrayOutputStream()
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output)) return null
                val encoded = output.toByteArray()
                if (encoded.size <= MAX_ARTWORK_BYTES) return encoded
                quality -= 12
            }
            null
        } finally { bitmap.recycle() }
    }

    private companion object {
        const val MAX_EMBEDDED_ARTWORK_BYTES = 8 * 1024 * 1024
        const val MAX_ARTWORK_BYTES = 512 * 1024
        const val MAX_DIMENSION = 384
    }
}
