package com.alfifi.tvtracker.feature.details

import android.content.Context
import android.net.Uri
import com.alfifi.tvtracker.core.domain.model.customPosterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Owns the custom-poster files.
 *
 * A picker URI is a temporary grant, so the picked bytes are copied under `filesDir/custom-posters`
 * before the sheet closes. File names are unique per write, which keeps Coil's path-based cache from
 * serving the previous artwork after a replacement; the old file is deleted by [delete].
 */
interface PosterFileStore {
    /** Copies [uri] into the app store, returning its `file://` URL or null when it cannot be kept. */
    suspend fun store(mediaType: String, mediaId: Long, uri: Uri): String?

    /** Deletes a file this store wrote; anything outside its directory is left alone. */
    fun delete(url: String?)
}

@Singleton
class MediaPosterFiles @Inject constructor(
    @ApplicationContext context: Context,
) : PosterFileStore {
    private val directory = File(context.filesDir, DIRECTORY)
    private val contentResolver = context.contentResolver

    override suspend fun store(mediaType: String, mediaId: Long, uri: Uri): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                if (!directory.exists() && !directory.mkdirs()) return@runCatching null
                val target = File(
                    directory,
                    "${customPosterKey(mediaType, mediaId)}_${System.currentTimeMillis()}${
                        extension(uri)
                    }",
                )
                val source = contentResolver.openInputStream(uri) ?: return@runCatching null
                val copied = source.use { input ->
                    target.outputStream().use { output -> copyWithinLimit(input, output) }
                }
                if (!copied) {
                    target.delete()
                    null
                } else {
                    Uri.fromFile(target).toString()
                }
            }.getOrNull()
        }

    override fun delete(url: String?) {
        val local = url?.takeIf { it.startsWith("file://") } ?: return
        Uri.parse(local).path?.let { path ->
            val prefix = runCatching { directory.canonicalPath + File.separator }.getOrNull()
            val inside = prefix != null && runCatching {
                File(path).canonicalPath.startsWith(prefix)
            }.getOrDefault(false)
            if (inside) File(path).delete()
        }
    }

    private fun extension(uri: Uri): String = when (contentResolver.getType(uri)) {
        "image/png" -> ".png"
        "image/webp" -> ".webp"
        "image/gif" -> ".gif"
        "image/heic", "image/heif" -> ".heic"
        else -> ".jpg"
    }

    private fun copyWithinLimit(input: InputStream, output: OutputStream): Boolean {
        val buffer = ByteArray(BUFFER_BYTES)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) return true
            total += read
            if (total > MAX_BYTES) return false
            output.write(buffer, 0, read)
        }
    }

    private companion object {
        const val DIRECTORY = "custom-posters"
        const val MAX_BYTES = 12L * 1024 * 1024
        const val BUFFER_BYTES = 64 * 1024
    }
}
