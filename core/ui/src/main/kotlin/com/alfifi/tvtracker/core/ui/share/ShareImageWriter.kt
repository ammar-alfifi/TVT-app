package com.alfifi.tvtracker.core.ui.share

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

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
    ): Uri? = withContext(Dispatchers.IO) {
        runCatching {
            val directory = File(context.cacheDir, SHARE_DIRECTORY).apply { mkdirs() }
            // A caller-supplied name never escapes the share dir, and each write gets its
            // own file so two rapid shares cannot overwrite each other's image mid-send.
            val safeName = safeFileName(fileName)
            val file = File(directory, "${System.nanoTime()}-$safeName")
            val encoded = FileOutputStream(file).use { output ->
                bitmap.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, output)
            }
            check(encoded) { "PNG encode failed" }
            FileProvider.getUriForFile(context, "${context.packageName}$AUTHORITY_SUFFIX", file)
        }.getOrNull()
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

/** Shares the generated card image, optionally carrying [text] as the message body. */
fun shareImage(context: Context, uri: Uri, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        if (text.isNotBlank()) putExtra(Intent.EXTRA_TEXT, text)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, null))
}

/** Shares a plain-text payload (a link). */
fun shareText(context: Context, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, null))
}

/** Copies [text] to the system clipboard. */
fun copyToClipboard(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
}
