package com.alfifi.tvtracker.feature.library.ui

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLConnection
import java.util.UUID

/**
 * The one place a list poster is copied to and deleted from.
 *
 * The picker's URI is a temporary grant: once it is gone the image is unreachable, and a list that
 * must work offline cannot keep a poster outside the app. Every copy therefore lands in
 * `filesDir/list-images`, under a name the app owns — which is also what makes it safe to delete
 * one later.
 */
internal sealed interface StoredImage {
    data class Ok(val path: String) : StoredImage

    data object Failed : StoredImage

    data object TooLarge : StoredImage
}

/** The file a successful copy wrote, if any. */
internal val StoredImage.path: String? get() = (this as? StoredImage.Ok)?.path

/**
 * Copies the picked picture into the app's own storage and returns the path to keep.
 *
 * The copy runs off the main thread because it is a file write of an unknown size.
 */
internal suspend fun storePickedImage(context: Context, uri: Uri): StoredImage =
    withContext(Dispatchers.IO) {
        runCatching {
            val directory = File(context.filesDir, IMAGE_DIRECTORY).apply { if (!exists()) mkdirs() }
            val target = File(directory, UUID.randomUUID().toString() + imageExtension(context, uri))
            val source = context.contentResolver.openInputStream(uri)
                ?: return@runCatching StoredImage.Failed
            val copied = source.use { input ->
                target.outputStream().use { output -> copyWithinLimit(input, output) }
            }
            if (!copied) {
                target.delete()
                StoredImage.TooLarge
            } else {
                StoredImage.Ok(Uri.fromFile(target).toString())
            }
        }.getOrDefault(StoredImage.Failed)
    }

/**
 * TLS-only gate for remote posters, mirroring `WebImageStore` in core/data (and the details
 * media viewer): the URL comes from picker metadata, so plain http (or a `file:` scheme) must
 * never be fetched.
 */
internal fun isHttpsUrl(url: String): Boolean = url.trim().startsWith(HTTPS_URL_PREFIX)

/**
 * Downloads a remote picture into the same store. The picker's options are URLs; the list keeps a
 * local copy so a later offline scroll never shows a hole.
 */
internal suspend fun storeRemoteImage(context: Context, url: String): StoredImage =
    withContext(Dispatchers.IO) {
        if (!isHttpsUrl(url)) return@withContext StoredImage.Failed
        var connection: URLConnection? = null
        var target: File? = null
        try {
            runCatching {
                val opened = URL(url).openConnection().apply {
                    connectTimeout = REMOTE_TIMEOUT_MILLIS
                    readTimeout = REMOTE_TIMEOUT_MILLIS
                    setRequestProperty("User-Agent", "WatchTracker/1.0")
                }
                connection = opened
                val directory = File(context.filesDir, IMAGE_DIRECTORY).apply { if (!exists()) mkdirs() }
                val extension = remoteExtension(opened.contentType, url)
                val created = File(directory, UUID.randomUUID().toString() + extension)
                target = created
                val copied = opened.getInputStream().use { input ->
                    created.outputStream().use { output -> copyWithinLimit(input, output) }
                }
                if (!copied) {
                    created.delete()
                    StoredImage.TooLarge
                } else {
                    StoredImage.Ok(Uri.fromFile(created).toString())
                }
            }.onFailure {
                // A copy that throws midway used to leave its half-written file orphaned in
                // the image store forever; every failure path now sweeps its target.
                target?.delete()
            }.getOrDefault(StoredImage.Failed)
        } finally {
            // Closing the stream alone does not always return the connection to the pool;
            // disconnect explicitly, as WebImageStore's download path already does.
            (connection as? HttpURLConnection)?.disconnect()
        }
    }

/** The extension of a downloaded image, from its content type or its URL path. */
private fun remoteExtension(contentType: String?, url: String): String = when {
    contentType == "image/png" -> ".png"
    contentType == "image/webp" -> ".webp"
    contentType == "image/gif" -> ".gif"
    contentType == "image/heic" || contentType == "image/heif" -> ".heic"
    url.substringBefore('?').endsWith(".png", ignoreCase = true) -> ".png"
    url.substringBefore('?').endsWith(".webp", ignoreCase = true) -> ".webp"
    url.substringBefore('?').endsWith(".gif", ignoreCase = true) -> ".gif"
    else -> ".jpg"
}

/**
 * Copies [input] to [output] and stops at [MAX_IMAGE_BYTES].
 *
 * A list poster is drawn in a card; a 40 MB source buys nothing but a slow copy and a large heap
 * spike, so an oversized pick is refused instead of stored.
 */
private fun copyWithinLimit(input: InputStream, output: OutputStream): Boolean {
    val buffer = ByteArray(COPY_BUFFER_BYTES)
    var total = 0L
    while (true) {
        val read = input.read(buffer)
        if (read <= 0) return true
        total += read
        if (total > MAX_IMAGE_BYTES) return false
        output.write(buffer, 0, read)
    }
}

/** Deletes a file this app copied into [IMAGE_DIRECTORY], and nothing else. */
internal fun deleteStoredImage(context: Context, path: String?) {
    val file = storedImageFile(context.filesDir, path) ?: return
    file.delete()
}

/**
 * The file a `file://` path names, when it is one of this app's own copies — null otherwise.
 *
 * The guard matters: the same column can hold a web poster that lives under a different directory,
 * and a path that does not belong to the image store is not this screen's to delete.
 */
internal fun storedImageFile(filesDir: File, path: String?): File? {
    val local = path?.takeIf { it.startsWith("file://") } ?: return null
    val file = File(local.removePrefix("file://"))
    val directory = File(filesDir, IMAGE_DIRECTORY).canonicalPath + File.separator
    val inside = runCatching { file.canonicalPath.startsWith(directory) }.getOrDefault(false)
    return file.takeIf { inside }
}

/** The extension the picked file keeps, so a PNG does not end up wearing a .jpg name. */
private fun imageExtension(context: Context, uri: Uri): String =
    when (context.contentResolver.getType(uri)) {
        "image/png" -> ".png"
        "image/webp" -> ".webp"
        "image/gif" -> ".gif"
        "image/heic", "image/heif" -> ".heic"
        else -> ".jpg"
    }

private const val IMAGE_DIRECTORY = "list-images"

private const val HTTPS_URL_PREFIX = "https://"

/** The largest picture a list may keep: a poster, not a master file. */
private const val MAX_IMAGE_BYTES = 12L * 1024 * 1024

private const val COPY_BUFFER_BYTES = 64 * 1024

private const val REMOTE_TIMEOUT_MILLIS = 20_000
