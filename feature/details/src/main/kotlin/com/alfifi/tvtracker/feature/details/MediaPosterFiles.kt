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
            var target: File? = null
            runCatching {
                if (!directory.exists() && !directory.mkdirs()) return@runCatching null
                val created = File(
                    directory,
                    "${customPosterKey(mediaType, mediaId)}_${System.currentTimeMillis()}${
                        extension(uri)
                    }",
                )
                target = created
                val source = contentResolver.openInputStream(uri) ?: return@runCatching null
                val copied = source.use { input ->
                    created.outputStream().use { output -> copyWithinLimit(input, output) }
                }
                if (!copied) {
                    created.delete()
                    null
                } else {
                    Uri.fromFile(created).toString()
                }
            }.onFailure {
                // A copy that throws midway used to leave its half-written file orphaned
                // in custom-posters/ forever; every failure path now sweeps its target.
                target?.delete()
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
        var zeroReads = 0
        var refused = false
        var atEnd = false
        while (!refused && !atEnd) {
            val read = input.read(buffer)
            // Only -1 is EOF. A 0-byte read is not a successful end (it silently kept a
            // truncated poster as «copied»); tolerate a few from odd streams, then refuse.
            when {
                read < 0 -> atEnd = true
                read == 0 -> {
                    zeroReads++
                    refused = zeroReads > MAX_ZERO_READS
                }
                else -> {
                    total += read
                    if (total > MAX_BYTES) {
                        refused = true
                    } else {
                        output.write(buffer, 0, read)
                    }
                }
            }
        }
        return !refused
    }

    private companion object {
        const val DIRECTORY = "custom-posters"
        const val MAX_BYTES = 12L * 1024 * 1024
        const val BUFFER_BYTES = 64 * 1024
        const val MAX_ZERO_READS = 100
    }
}
