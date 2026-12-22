package dev.spotifyrea.app

import android.content.Context
import android.util.AtomicFile
import dev.spotifyrea.core.lyrics.LyricsOffsetPolicy
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest

/**
 * Stores only user-imported LRC text in the app's private files directory.
 * Lyrics are keyed to the selected local media URI and are never uploaded.
 */
internal class LocalLyricsStore(context: Context) {

    private val directory = File(context.applicationContext.filesDir, DIRECTORY_NAME)
    private val offsetPreferences = context.applicationContext.getSharedPreferences(
        OFFSET_PREFERENCES,
        Context.MODE_PRIVATE
    )

    @Synchronized
    fun save(trackUri: String, source: String): Boolean {
        if (trackUri.isBlank() || source.isBlank()) return false
        val bytes = source.toByteArray(Charsets.UTF_8)
        if (bytes.size > MAX_FILE_BYTES) return false
        if (!directory.exists() && !directory.mkdirs()) return false

        val atomicFile = AtomicFile(fileFor(trackUri))
        var stream: java.io.FileOutputStream? = null
        return try {
            stream = atomicFile.startWrite()
            stream.write(bytes)
            atomicFile.finishWrite(stream)
            stream = null
            true
        } catch (_: Exception) {
            stream?.let(atomicFile::failWrite)
            false
        }
    }

    @Synchronized
    fun read(trackUri: String): String? {
        if (trackUri.isBlank()) return null
        val file = fileFor(trackUri)
        if (!file.exists() || file.length() > MAX_FILE_BYTES) return null

        return runCatching {
            AtomicFile(file).openRead().use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(8_192)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (output.size() + count > MAX_FILE_BYTES) {
                        throw IllegalArgumentException("Stored lyrics file is too large.")
                    }
                    output.write(buffer, 0, count)
                }
                String(output.toByteArray(), Charsets.UTF_8).removePrefix("\uFEFF")
            }
        }.getOrNull()
    }

    /** Per-track calibration is stored separately from the source LRC using a hashed URI key. */
    fun readOffset(trackUri: String): Long {
        if (trackUri.isBlank()) return 0L
        return runCatching { offsetPreferences.getLong(offsetKey(trackUri), 0L) }
            .getOrDefault(0L)
            .let(LyricsOffsetPolicy::clampOffset)
    }

    fun saveOffset(trackUri: String, offsetMs: Long) {
        if (trackUri.isBlank()) return
        offsetPreferences.edit()
            .putLong(offsetKey(trackUri), LyricsOffsetPolicy.clampOffset(offsetMs))
            .apply()
    }

    private fun fileFor(trackUri: String): File =
        File(directory, "${trackDigest(trackUri)}.lrc")

    private fun offsetKey(trackUri: String): String =
        "offset_${trackDigest(trackUri)}"

    private fun trackDigest(trackUri: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(trackUri.toByteArray(Charsets.UTF_8))
            .joinToString("") { byte -> "%02x".format(byte) }

    companion object {
        const val MAX_FILE_BYTES = 256 * 1024
        private const val DIRECTORY_NAME = "local-lyrics"
        private const val OFFSET_PREFERENCES = "local-lyrics-offsets"
    }
}
