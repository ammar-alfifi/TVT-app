package com.alfifi.tvtracker.core.data.webimport

import android.content.Context
import android.net.Uri
import com.alfifi.tvtracker.core.data.webimport.WebImageStore.StoreResult
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Keeps the web's posters as real local files, and keeps the web's original value next to them.
 *
 * This is the user's own decision (transition plan §10, decision 1): the picture is downloaded so
 * the app works offline, while the raw `data:` URI / URL stays in the database so the data can
 * travel back to the web with the user's cloud backup.
 *
 * The file name is the SHA-256 of the source, so re-importing the same payload reuses the same file
 * instead of piling up copies.
 */
@Singleton
class WebImageStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    /** The local copy (a `file://` URI the image loader understands) plus what it came from. */
    data class StoreResult(
        val localUri: String?,
        val source: String,
        val dataUri: String? = null,
    )

    private val directory: File
        get() = File(context.filesDir, DIRECTORY).apply { if (!exists()) mkdirs() }

    /** Stores [source]; returns `null` when the bytes could not be obtained. */
    suspend fun store(source: String): StoreResult? = storeInternal(source, portable = false)

    /**
     * Stores [source] like [store] and also returns the bounded `data:` form. Profile avatars
     * use this so a remote link is downloaded once and then travels as bytes inside the
     * encrypted backup and public snapshots instead of remaining a link that can expire.
     */
    suspend fun storePortable(source: String): StoreResult? {
        val trimmed = source.trim()
        if (trimmed.startsWith(FILE_PREFIX)) {
            return withContext(Dispatchers.IO) {
                val file = ownedLocalFile(trimmed) ?: return@withContext null
                val bytes = runCatching {
                    file.inputStream().use { it.readWithinLimit(MAX_BYTES) }
                }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return@withContext null
                StoreResult(
                    localUri = Uri.fromFile(file).toString(),
                    source = trimmed,
                    dataUri = encodeDataUri(bytes),
                )
            }
        }
        return storeInternal(source, portable = true)
    }

    private fun ownedLocalFile(uri: String): File? =
        Uri.parse(uri).path?.let { path ->
            val root = runCatching { context.filesDir.canonicalFile }.getOrNull()
            val file = runCatching { File(path).canonicalFile }.getOrNull()
            file?.takeIf { candidate ->
                root != null &&
                    candidate.path.startsWith(root.path + File.separator) &&
                    candidate.isFile
            }
        }

    private suspend fun storeInternal(source: String, portable: Boolean): StoreResult? =
        withContext(Dispatchers.IO) {
            val trimmed = source.trim()
            if (trimmed.isEmpty()) return@withContext null
            runCatching {
                val bytes = when {
                    trimmed.startsWith(DATA_PREFIX) -> decodeDataUri(trimmed)
                    // BUG-11: TLS only. The address comes from an imported payload, so plain http
                    // would also let that payload make the device contact any host.
                    trimmed.startsWith(HTTPS_PREFIX) -> download(trimmed)
                    else -> null
                } ?: return@withContext null
                if (bytes.isEmpty() || bytes.size > MAX_BYTES) return@withContext null
                val file = File(directory, fileName(trimmed, bytes))
                if (!file.exists()) file.writeBytes(bytes)
                StoreResult(
                    localUri = Uri.fromFile(file).toString(),
                    source = trimmed,
                    dataUri = if (portable) encodeDataUri(bytes) else null,
                )
            }.onFailure { Timber.w(it, "تعذّر تخزين صورة الويب") }
                .getOrNull()
        }

    /** `data:[<mime>][;base64],<payload>` → bytes (the web writes both base64 and URL-encoded). */
    @OptIn(ExperimentalEncodingApi::class)
    @Suppress("ReturnCount") // malformed prefix, oversized payload, undecodable payload.
    internal fun decodeDataUri(uri: String): ByteArray? {
        val comma = uri.indexOf(',')
        if (comma < 0) return null
        val meta = uri.substring(0, comma)
        val payload = uri.substring(comma + 1)
        // BUG-10: the encoded text is refused by length before anything is allocated; the cap
        // used to run on the decoded array, after a malicious payload had already been expanded.
        if (payload.length > MAX_ENCODED_CHARS) return null
        return if (meta.contains(BASE64_FLAG)) {
            val compact = payload.filterNot(Char::isWhitespace)
            // Padding is optional: the web's `btoa` always pads, but a hand-built or third-party
            // data URI may not, and the old `android.util.Base64.DEFAULT` accepted both.
            runCatching { BASE64_DECODER.decode(compact) }.getOrNull()
        } else {
            runCatching { Uri.decode(payload).toByteArray(Charsets.ISO_8859_1) }.getOrNull()
        }
    }

    /**
     * Fetches [url] through [open], always releasing the connection.
     *
     * The opener is a parameter so the disconnect guarantee can be unit-tested with a fake
     * connection: a non-local `return null` inside the guard used to skip `disconnect()`.
     *
     * Redirects are followed by hand, not by the connection: `instanceFollowRedirects` follows an
     * `https → http` hop, which would defeat the TLS-only rule the caller enforces on the first
     * URL. Every hop is re-checked against [HTTPS_PREFIX] and the chain is bounded.
     */
    internal fun download(
        url: String,
        open: (String) -> HttpURLConnection = ::openConnection,
    ): ByteArray? {
        var connection: HttpURLConnection? = null
        return runCatching {
            var currentUrl = url
            repeat(MAX_REDIRECTS + 1) {
                val current = open(currentUrl).apply {
                    connectTimeout = TIMEOUT_MS
                    readTimeout = TIMEOUT_MS
                    instanceFollowRedirects = false
                    requestMethod = "GET"
                }
                connection = current
                val code = current.responseCode
                if (code !in REDIRECT_CODES) {
                    if (code !in 200..299) return@runCatching null
                    return@runCatching current.inputStream.use { stream ->
                        stream.readWithinLimit(MAX_BYTES)
                    }
                }
                val location = current.getHeaderField("Location") ?: return@runCatching null
                current.disconnect()
                val next = runCatching { URL(URL(currentUrl), location).toString() }
                    .getOrNull()
                    ?: return@runCatching null
                if (!next.startsWith(HTTPS_PREFIX)) return@runCatching null
                currentUrl = next
            }
            null
        }.onFailure { Timber.w(it, "تعذّر تنزيل صورة") }
            .getOrNull()
            .also { connection?.disconnect() }
    }

    private fun openConnection(url: String): HttpURLConnection =
        URL(url).openConnection() as HttpURLConnection

    /**
     * Reads at most [limit] bytes and returns null the moment the body exceeds it.
     *
     * The source is a URL an imported list chose, so the cap has to apply while reading: reading
     * the whole body first and checking its size afterwards lets that list drive the app out of
     * memory before the guard is reached.
     */
    private fun InputStream.readWithinLimit(limit: Int): ByteArray? {
        val buffer = ByteArrayOutputStream()
        val chunk = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0
        while (true) {
            val read = read(chunk)
            if (read < 0) break
            total += read
            if (total > limit) return null
            buffer.write(chunk, 0, read)
        }
        return buffer.toByteArray()
    }

    /** Encodes stored image bytes as a bounded data URI with the detected mime type. */
    @OptIn(ExperimentalEncodingApi::class)
    internal fun encodeDataUri(bytes: ByteArray): String {
        val mime = when {
            bytes.size > 4 && bytes[0] == 0x89.toByte() -> "image/png"
            bytes.size > 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() -> "image/jpeg"
            bytes.size > 12 && String(bytes, 0, 4) == "RIFF" -> "image/webp"
            bytes.size > 6 && String(bytes, 0, 3) == "GIF" -> "image/gif"
            else -> "image/jpeg"
        }
        return "data:$mime;base64," + Base64.Default.encode(bytes)
    }

    private fun fileName(source: String, bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(source.toByteArray())
            .joinToString("") { "%02x".format(it) }
        val extension = when {
            bytes.size > 8 && bytes[0] == 0x89.toByte() -> "png"
            bytes.size > 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() -> "jpg"
            bytes.size > 12 && String(bytes, 0, 4) == "RIFF" -> "webp"
            else -> "jpg"
        }
        return "$digest.$extension"
    }

    private companion object {
        const val DIRECTORY = "list_images"
        const val DATA_PREFIX = "data:"
        const val FILE_PREFIX = "file://"
        const val HTTPS_PREFIX = "https://"
        const val BASE64_FLAG = ";base64"
        const val TIMEOUT_MS = 15_000
        const val MAX_BYTES = 2 * 1024 * 1024

        /** 301, 302, 303, 307, 308 — the codes that carry a `Location` to follow. */
        val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)

        /** A poster URL that needs more hops than this is not a poster URL. */
        const val MAX_REDIRECTS = 3

        /** Base64's 4-for-3 expansion plus one quantum, so an over-cap payload never decodes. */
        const val MAX_ENCODED_CHARS = (MAX_BYTES / 3) * 4 + 8

        /** Standard alphabet, padding optional (see [decodeDataUri]). */
        val BASE64_DECODER = Base64.Default.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL)
    }
}
