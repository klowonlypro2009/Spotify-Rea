package dev.spotifyrea.app

import android.content.Context
import android.util.AtomicFile
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest

/**
 * Stores only user-imported LRC text in the app's private files directory.
 * Lyrics are keyed to the selected local media URI and are never uploaded.
 */
internal class LocalLyricsStore(context: Context) {

    private val directory = File(context.applicationContext.filesDir, DIRECTORY_NAME)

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

    private fun fileFor(trackUri: String): File {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(trackUri.toByteArray(Charsets.UTF_8))
            .joinToString("") { byte -> "%02x".format(byte) }
        return File(directory, "$digest.lrc")
    }

    companion object {
        const val MAX_FILE_BYTES = 256 * 1024
        private const val DIRECTORY_NAME = "local-lyrics"
    }
}
