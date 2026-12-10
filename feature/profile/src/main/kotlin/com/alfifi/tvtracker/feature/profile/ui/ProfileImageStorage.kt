package com.alfifi.tvtracker.feature.profile.ui

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.UUID
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/** A picked avatar: the file the UI draws and the portable value the cloud document carries. */
internal data class StoredProfileImage(val localUri: String, val cloudDataUri: String)

internal sealed interface ProfileImageStoreResult {
    data class Ok(val image: StoredProfileImage) : ProfileImageStoreResult
    data object Failed : ProfileImageStoreResult
    data object TooLarge : ProfileImageStoreResult
}

/**
 * Copies one picked image into app storage and creates the `data:` value used by the web backup.
 * Reading, writing and encoding all happen off the main thread; the cap matches the web image store.
 */
@OptIn(ExperimentalEncodingApi::class)
internal suspend fun storeProfileImage(
    filesDir: File,
    input: InputStream,
    mimeType: String?,
): ProfileImageStoreResult = withContext(Dispatchers.IO) {
    val bytes = input.readWithinLimit(MAX_IMAGE_BYTES) ?: return@withContext ProfileImageStoreResult.TooLarge
    if (bytes.isEmpty()) return@withContext ProfileImageStoreResult.Failed
    val mime = imageMime(bytes, mimeType)
    val directory = File(filesDir, IMAGE_DIRECTORY).apply { if (!exists()) mkdirs() }
    val target = File(directory, UUID.randomUUID().toString() + extensionOf(mime))
    runCatching { target.writeBytes(bytes) }.fold(
        onSuccess = {
            ProfileImageStoreResult.Ok(
                StoredProfileImage(
                    localUri = "file://${target.absolutePath}",
                    cloudDataUri = "data:$mime;base64," + Base64.encode(bytes),
                ),
            )
        },
        // A write that throws midway used to leave its half-written file orphaned.
        onFailure = {
            target.delete()
            ProfileImageStoreResult.Failed
        },
    )
}

/** Re-encodes a restored local avatar when composition recreation lost the in-memory data URI. */
@OptIn(ExperimentalEncodingApi::class)
internal suspend fun cloudDataUri(filesDir: File, localUri: String?): String? = withContext(Dispatchers.IO) {
    val file = ownedImageFile(filesDir, localUri) ?: return@withContext null
    runCatching {
        val bytes = file.inputStream().use { it.readWithinLimit(MAX_IMAGE_BYTES) }
            ?: return@withContext null
        if (bytes.isEmpty()) return@withContext null
        "data:${imageMime(bytes, null)};base64," + Base64.encode(bytes)
    }.getOrNull()
}

/** Deletes a prior local avatar only when it belongs to this app's profile image directory. */
internal fun deleteProfileImage(filesDir: File, path: String?) {
    ownedImageFile(filesDir, path)?.delete()
}

/** What one save tap resolves to after the editor's three fields are reconciled. */
internal sealed interface ProfileSaveOutcome {
    /** The URL field won; a picked local file, if any, has already been deleted. */
    data class Url(val url: String) : ProfileSaveOutcome

    data class Local(val local: String?, val cloud: String?) : ProfileSaveOutcome
    data object Failed : ProfileSaveOutcome
}

/**
 * Resolves the editor's fields into the pair the ViewModel receives. When the URL wins, the
 * file the picker copied is deleted here: nothing references it afterwards, and the dialog cannot
 * clean up a path it no longer remembers once it has closed.
 */
internal suspend fun resolveProfileSave(
    filesDir: File,
    imageUrl: String,
    localImage: String,
    cloudImage: String,
    pickedPath: String?,
): ProfileSaveOutcome {
    val url = imageUrl.trim()
    if (url.isNotEmpty()) {
        deleteProfileImage(filesDir, pickedPath)
        return ProfileSaveOutcome.Url(url)
    }
    val local = localImage.trim().takeIf { it.isNotEmpty() }
    val cloud = if (local?.startsWith("file://") == true) {
        cloudDataUri(filesDir, local)
    } else {
        cloudImage.trim().takeIf { it.isNotEmpty() }
    }
    return if (local != null && cloud == null) {
        ProfileSaveOutcome.Failed
    } else {
        ProfileSaveOutcome.Local(local, cloud)
    }
}

private fun ownedImageFile(filesDir: File, path: String?): File? {
    val local = path?.takeIf { it.startsWith("file://") } ?: return null
    val file = File(local.removePrefix("file://"))
    val directory = File(filesDir, IMAGE_DIRECTORY).canonicalPath + File.separator
    val inside = runCatching { file.canonicalPath.startsWith(directory) }.getOrDefault(false)
    return file.takeIf { inside }
}

private fun InputStream.readWithinLimit(limit: Int): ByteArray? {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(COPY_BUFFER_BYTES)
    var total = 0
    while (true) {
        val read = read(buffer)
        if (read < 0) return output.toByteArray()
        total += read
        if (total > limit) return null
        output.write(buffer, 0, read)
    }
}

private fun imageMime(bytes: ByteArray, fallback: String?): String = when {
    bytes.startsWith(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)) -> "image/png"
    bytes.startsWith(byteArrayOf(0xFF.toByte(), 0xD8.toByte())) -> "image/jpeg"
    bytes.startsWith("GIF87a".toByteArray()) || bytes.startsWith("GIF89a".toByteArray()) -> "image/gif"
    // A short RIFF payload cannot hold the WEBP tag at offset 8; reading it anyway would throw.
    bytes.startsWith("RIFF".toByteArray()) && bytes.size >= WEBP_HEADER_BYTES &&
        bytes.copyOfRange(8, WEBP_HEADER_BYTES).contentEquals("WEBP".toByteArray()) ->
        "image/webp"
    else -> fallback?.takeIf { it in SUPPORTED_MIME_TYPES } ?: "image/jpeg"
}

private fun ByteArray.startsWith(prefix: ByteArray): Boolean =
    size >= prefix.size && copyOfRange(0, prefix.size).contentEquals(prefix)

private fun extensionOf(mime: String): String = when (mime) {
    "image/png" -> ".png"
    "image/webp" -> ".webp"
    "image/gif" -> ".gif"
    "image/heic", "image/heif" -> ".heic"
    else -> ".jpg"
}

private val SUPPORTED_MIME_TYPES = setOf(
    "image/png",
    "image/jpeg",
    "image/webp",
    "image/gif",
    "image/heic",
    "image/heif",
)
private const val IMAGE_DIRECTORY = "profile-images"
private const val MAX_IMAGE_BYTES = 2 * 1024 * 1024
private const val COPY_BUFFER_BYTES = 64 * 1024
private const val WEBP_HEADER_BYTES = 12
