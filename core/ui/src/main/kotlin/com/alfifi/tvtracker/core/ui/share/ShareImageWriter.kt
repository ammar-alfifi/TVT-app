package com.alfifi.tvtracker.core.ui.share

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume

/**
 * Writes a rendered share card into the app cache and exposes it through the app's FileProvider,
 * which is what lets `ACTION_SEND` hand a real PNG to any other app.
 */
object ShareImageWriter {

    /**
     * Persists [bitmap] and returns a readable content URI, or `null` when the write fails.
     *
     * The PNG encode and the file write are disk work: they run on [Dispatchers.IO] so the dialog
     * that triggered the share does not freeze for the duration of a lossless encode.
     */
    suspend fun write(
        context: Context,
        bitmap: Bitmap,
        fileName: String = DEFAULT_FILE_NAME,
    ): WrittenShareImage? = withContext(Dispatchers.IO) {
        // A caller-supplied name never escapes the share dir, and each write gets its
        // own file so two rapid shares cannot overwrite each other's image mid-send.
        val directory = pickShareDirectory(context).apply { mkdirs() }
        val safeName = safeFileName(fileName)
        val file = File(directory, "${System.nanoTime()}-$safeName")
        // A failed encode or provider lookup must not leave its partial file behind:
        // Series Graph deletes the snapshot temp on the same failure path.
        val encoded = runCatching {
            FileOutputStream(file).use { output ->
                bitmap.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, output)
            }
        }.getOrDefault(false)
        if (!encoded) {
            deleteShareTempFile(shareDirectories(context), file)
            return@withContext null
        }
        val uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}$AUTHORITY_SUFFIX", file)
        }.getOrNull()
        if (uri == null) {
            deleteShareTempFile(shareDirectories(context), file)
            return@withContext null
        }
        WrittenShareImage(uri = uri, file = file)
    }

    /**
     * Deletes a written card's temp file, but only from directly inside a share
     * directory (see [deleteShareTempFile]) — a moved or forged path is never touched.
     */
    internal fun discardTemp(context: Context, written: WrittenShareImage) {
        deleteShareTempFile(shareDirectories(context), written.file)
    }

    /** Every directory a share temp may live in: internal cache and external cache. */
    private fun shareDirectories(context: Context): List<File> = listOfNotNull(
        File(context.cacheDir, SHARE_DIRECTORY),
        context.externalCacheDir?.let { File(it, SHARE_DIRECTORY) },
    )

    /**
     * Series Graph's `createTempFile` rule: the external cache when it has more free
     * space than the internal one, otherwise the internal cache. Free space is read
     * on the cache roots, which exist; a not-yet-created `share/` reports zero.
     */
    private fun pickShareDirectory(context: Context): File {
        val externalCache = context.externalCacheDir ?: return File(context.cacheDir, SHARE_DIRECTORY)
        return if (externalCache.freeSpace > context.cacheDir.freeSpace) {
            File(externalCache, SHARE_DIRECTORY)
        } else {
            File(context.cacheDir, SHARE_DIRECTORY)
        }
    }

    /**
     * Saves [bitmap] as a PNG under `Pictures/TVTracker` so a share card can outlive the
     * share sheet. The row is published pending-first on API 29+ and deleted again when
     * the encode fails — never an invisible broken entry in the gallery. Callers on
     * API 28 and below hold the storage permission before calling (the manifest only
     * declares it up to that version).
     */
    @Suppress("TooGenericExceptionCaught")
    suspend fun saveToGallery(
        context: Context,
        bitmap: Bitmap,
        fileName: String,
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val safeName = safeFileName(fileName)
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, safeName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(
                        MediaStore.Images.Media.RELATIVE_PATH,
                        "${Environment.DIRECTORY_PICTURES}/$GALLERY_ALBUM",
                    )
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                } else {
                    @Suppress("DEPRECATION")
                    val directory = File(
                        Environment.getExternalStoragePublicDirectory(
                            Environment.DIRECTORY_PICTURES,
                        ),
                        GALLERY_ALBUM,
                    ).apply { mkdirs() }
                    @Suppress("DEPRECATION")
                    put(MediaStore.Images.Media.DATA, File(directory, safeName).absolutePath)
                }
            }
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            if (uri == null) {
                false
            } else {
                val written = resolver.openOutputStream(uri)?.use { output ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, output)
                } == true
                if (!written) {
                    runCatching { resolver.delete(uri, null, null) }
                    false
                } else {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        resolver.update(
                            uri,
                            ContentValues().apply {
                                put(MediaStore.Images.Media.IS_PENDING, 0)
                            },
                            null,
                            null,
                        )
                    }
                    true
                }
            }
        }.getOrDefault(false)
    }

    /** The file name a caller may use: its final path segment, or the default when blank. */
    private fun safeFileName(fileName: String): String =
        File(fileName).name.takeIf { it.isNotBlank() } ?: DEFAULT_FILE_NAME

    private const val SHARE_DIRECTORY = "share"
    private const val GALLERY_ALBUM = "TVTracker"
    private const val DEFAULT_FILE_NAME = "profile-card.png"
    private const val AUTHORITY_SUFFIX = ".fileprovider"
    private const val PNG_QUALITY = 100
}

/**
 * A written share card: [uri] is the public FileProvider address intents carry,
 * [file] the private temp file behind it, kept only so it can be discarded safely.
 */
data class WrittenShareImage(val uri: Uri, val file: File)

/**
 * Deletes [file] only when it is a regular file directly inside one of
 * [shareDirectories]. Anything else — a parent hop, a nested file, the directory
 * itself, a path that canonicalizes elsewhere — is refused untouched. Returns
 * whether a deletion happened.
 */
internal fun deleteShareTempFile(shareDirectories: Collection<File>, file: File): Boolean {
    val directories = shareDirectories.map { it.canonicalFile }
    val candidate = file.canonicalFile
    if (candidate.parentFile !in directories || !candidate.isFile) return false
    return candidate.delete()
}

/**
 * Shares the generated card image, optionally carrying [text] as the message body.
 *
 * Read access is granted twice over: the intent carries
 * `FLAG_GRANT_READ_URI_PERMISSION`, and every activity the chooser resolves to also
 * gets an explicit grant — some OEM choosers drop the flag on the way to the chosen
 * target, and the explicit grant is what still lets it open the PNG.
 *
 * On a [ComponentActivity] the chooser is awaited (`startActivityForResult` semantics
 * via a one-shot registry launcher) and the temp file is discarded only once the
 * sheet has returned — or never opened — so the receiver always reads a live file.
 * Cancellation abandons the wait and deliberately leaves the file in place, exactly
 * like a non-activity context, which cannot observe the sheet at all. A discarded
 * file is one the next cleanup would have lost anyway; a kept one is only cache
 * litter, never a broken share. Returns whether the chooser opened at all.
 */
@Suppress("TooGenericExceptionCaught")
suspend fun shareImage(
    context: Context,
    written: WrittenShareImage,
    text: String,
    dialogTitle: String? = null,
): Boolean {
    val intent = Intent(Intent.ACTION_SEND).apply {
        setTypeAndNormalize(IMAGE_MIME_TYPE)
        putExtra(Intent.EXTRA_STREAM, written.uri)
        if (text.isNotBlank()) putExtra(Intent.EXTRA_TEXT, text)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    // Series Graph passes its `dialogTitle` option through here; null keeps the
    // system default title for callers that have nothing better to say.
    val chooser = Intent.createChooser(intent, dialogTitle)
    grantReadAccess(context, chooser, written.uri)

    val activity = context as? ComponentActivity
    if (activity == null) {
        return try {
            context.startActivity(chooser)
            true
        } catch (e: Exception) {
            false
        }
    }
    val opened = awaitChooserResult(activity, chooser)
    // Reached only on normal completion: the sheet returned, or never opened.
    // Cancellation throws out of the await and skips this on purpose.
    ShareImageWriter.discardTemp(context, written)
    return opened
}

/**
 * Explicit per-target read grants for [uri] on top of the intent flag. Best-effort:
 * a failed query or grant must never stop the chooser from opening.
 */
@Suppress("DEPRECATION")
private fun grantReadAccess(context: Context, chooser: Intent, uri: Uri) {
    runCatching {
        context.packageManager
            .queryIntentActivities(chooser, PackageManager.MATCH_DEFAULT_ONLY)
            .forEach { resolveInfo ->
                context.grantUriPermission(
                    resolveInfo.activityInfo.packageName,
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
    }.getOrNull()
}

/**
 * Launches [chooser] for a result and resumes `true` when the sheet returns,
 * `false` when it could not be launched at all. The launcher unregisters itself
 * on either outcome and on cancellation, so repeated shares leave nothing behind.
 */
@Suppress("TooGenericExceptionCaught")
private suspend fun awaitChooserResult(activity: ComponentActivity, chooser: Intent): Boolean =
    suspendCancellableCoroutine { continuation ->
        // The callback unregisters this launcher, a self-reference its own
        // initializer cannot declare as a val, so it is published through a ref.
        val launcherRef = AtomicReference<ActivityResultLauncher<Intent>>()
        val launcher = activity.activityResultRegistry.register(
            "share_image_${UUID.randomUUID()}",
            ActivityResultContracts.StartActivityForResult(),
        ) { _ ->
            runCatching { launcherRef.get()?.unregister() }
            if (continuation.isActive) continuation.resume(true)
        }
        launcherRef.set(launcher)
        continuation.invokeOnCancellation { runCatching { launcher.unregister() } }
        try {
            launcher.launch(chooser)
        } catch (e: Exception) {
            runCatching { launcher.unregister() }
            if (continuation.isActive) continuation.resume(false)
        }
    }

private const val IMAGE_MIME_TYPE = "image/png"
private const val SHARE_IMAGE_WIDTH_PX = 1080

/** Shares a plain-text payload (a link). */
fun shareText(context: Context, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, null))
}

/**
 * Scales a captured card to the width messaging apps render share images at, whatever the
 * device density made the Compose layout. Aspect is preserved; a tall card stays tall.
 */
fun scaledToShareWidth(bitmap: Bitmap, widthPx: Int = SHARE_IMAGE_WIDTH_PX): Bitmap {
    if (bitmap.width == widthPx) return bitmap
    val height = (bitmap.height * widthPx / bitmap.width).coerceAtLeast(1)
    return Bitmap.createScaledBitmap(bitmap, widthPx, height, true)
}

/** Copies [text] to the system clipboard. */
fun copyToClipboard(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
}
