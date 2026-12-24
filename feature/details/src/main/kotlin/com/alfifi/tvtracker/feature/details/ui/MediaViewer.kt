@file:Suppress("TooManyFunctions") // one cohesive viewer: carousel, pager, zoom, video and download.

package com.alfifi.tvtracker.feature.details.ui

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.alfifi.tvtracker.core.domain.model.ImageItem
import com.alfifi.tvtracker.core.domain.model.VideoItem
import com.alfifi.tvtracker.core.ui.component.TvRemoteImage
import com.alfifi.tvtracker.core.ui.image.TmdbImages
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.details.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL

/**
 * Merged "الوسائط" section: trailers/teasers and gallery images in one carousel, opening the
 * in-app viewer (MODIFICATIONS §4.2).
 */
@Composable
fun MediaSection(
    videos: List<VideoItem>,
    images: List<ImageItem>,
    modifier: Modifier = Modifier,
) {
    val available = remember(videos, images) { mediaFilters(videos, images) }
    var filter by rememberSaveable { mutableStateOf(MediaFilter.All) }
    val entries = remember(videos, images, filter) {
        val videoEntries = videos
            .filter { filter.matches(it) }
            .map(MediaEntry::Video)
        val imageEntries = if (filter.showsImages) images.map(MediaEntry::Image) else emptyList()
        videoEntries + imageEntries
    }
    var viewerIndex by rememberSaveable { mutableStateOf<Int?>(null) }

    Column(modifier = modifier.fillMaxWidth()) {
        SectionTitle(text = stringResource(R.string.details_media))
        if (available.size > 1) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = TvSpacing.md),
                horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
            ) {
                itemsIndexed(items = available, key = { _, value -> value }) { _, value ->
                    FilterChip(
                        selected = filter == value,
                        onClick = {
                            filter = value
                            viewerIndex = null
                        },
                        label = { Text(text = stringResource(value.labelRes)) },
                    )
                }
            }
        }
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = TvSpacing.md),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            itemsIndexed(items = entries, key = { _, entry -> entry.key() }) { index, entry ->
                MediaThumb(entry = entry, onClick = { viewerIndex = index })
            }
        }
    }

    viewerIndex?.let { index ->
        MediaViewer(
            entries = entries,
            initialIndex = index,
            onDismiss = { viewerIndex = null },
        )
    }
}

/** Extras filter: the video types present in this title plus the gallery. */
internal enum class MediaFilter(val labelRes: Int) {
    All(R.string.details_media_all),
    Trailers(R.string.details_media_trailers),
    Teasers(R.string.details_media_teasers),
    Clips(R.string.details_media_clips),
    Featurettes(R.string.details_media_featurettes),
    Images(R.string.details_media_images),
    ;

    val showsImages: Boolean get() = this == All || this == Images

    fun matches(video: VideoItem): Boolean = when (this) {
        All -> true
        Trailers -> video.type.equals("Trailer", ignoreCase = true)
        Teasers -> video.type.equals("Teaser", ignoreCase = true)
        Clips -> video.type.equals("Clip", ignoreCase = true)
        Featurettes -> video.type.equals("Featurette", ignoreCase = true)
        Images -> false
    }
}

private fun mediaFilters(videos: List<VideoItem>, images: List<ImageItem>): List<MediaFilter> = buildList {
    add(MediaFilter.All)
    if (videos.any { it.type.equals("Trailer", ignoreCase = true) }) add(MediaFilter.Trailers)
    if (videos.any { it.type.equals("Teaser", ignoreCase = true) }) add(MediaFilter.Teasers)
    if (videos.any { it.type.equals("Clip", ignoreCase = true) }) add(MediaFilter.Clips)
    if (videos.any { it.type.equals("Featurette", ignoreCase = true) }) add(MediaFilter.Featurettes)
    if (images.isNotEmpty()) add(MediaFilter.Images)
}

private fun MediaEntry.key(): String = when (this) {
    is MediaEntry.Video -> "v:${item.key}"
    is MediaEntry.Image -> "i:${item.filePath}"
}

@Composable
private fun MediaThumb(entry: MediaEntry, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .width(THUMB_WIDTH)
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
    ) {
        when (entry) {
            is MediaEntry.Video -> {
                TvRemoteImage(
                    url = youtubeThumbnail(entry.item.key),
                    contentDescription = entry.item.name,
                    modifier = Modifier.fillMaxSize(),
                )
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = stringResource(R.string.details_media_play),
                    tint = Color.White,
                    modifier = Modifier.align(Alignment.Center).size(40.dp),
                )
                entry.item.name?.takeIf { it.isNotBlank() }?.let { name ->
                    Surface(
                        color = Color.Black.copy(alpha = 0.5f),
                        contentColor = Color.White,
                        modifier = Modifier.align(Alignment.BottomStart),
                    ) {
                        Text(
                            text = name,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }

            is MediaEntry.Image -> TvRemoteImage(
                url = TmdbImages.backdrop(entry.item.filePath),
                contentDescription = stringResource(R.string.details_media_images),
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** Plays one known trailer in the existing in-app viewer (used by the hero's overflow). */
@Composable
fun VideoViewerDialog(videoKey: String, onDismiss: () -> Unit) {
    val video = VideoItem(
        key = videoKey,
        name = null,
        site = "YouTube",
        type = "Trailer",
        official = true,
    )
    MediaViewer(
        entries = listOf(MediaEntry.Video(video)),
        initialIndex = 0,
        onDismiss = onDismiss,
    )
}

/** Full-screen in-app viewer: pager over all media, pinch-zoom on images, YouTube embed for videos. */
@Composable
private fun MediaViewer(
    entries: List<MediaEntry>,
    initialIndex: Int,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val pagerState = rememberPagerState(initialPage = initialIndex) { entries.size }
        val current = entries.getOrNull(pagerState.currentPage)
        val download = rememberImageDownloader()

        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
                when (val entry = entries[page]) {
                    is MediaEntry.Image -> ZoomableImage(item = entry.item)
                    is MediaEntry.Video -> VideoPlayer(
                        item = entry.item,
                        isCurrentPage = pagerState.currentPage == page,
                    )
                }
            }

            ViewerTopBar(
                page = pagerState.currentPage,
                pageCount = entries.size,
                image = (current as? MediaEntry.Image)?.item,
                onDownload = { item ->
                    download(
                        TmdbImages.backdrop(item.filePath, "original").orEmpty(),
                        "tvt_${item.filePath.trimStart('/')}",
                    )
                },
                onDismiss = onDismiss,
                modifier = Modifier.align(Alignment.TopEnd),
            )

            if (current is MediaEntry.Video) {
                val context = LocalContext.current
                TextButton(
                    onClick = { openYouTube(context, current.item.key) },
                    modifier = Modifier.align(Alignment.BottomCenter).padding(TvSpacing.md),
                ) {
                    Text(
                        text = stringResource(R.string.details_open_youtube),
                        color = Color.White,
                    )
                }
            }
        }
    }
}

/** Counter, download and close actions floating over the viewer. */
@Composable
private fun ViewerTopBar(
    page: Int,
    pageCount: Int,
    image: ImageItem?,
    onDownload: (ImageItem) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(TvSpacing.xs),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(
                R.string.details_media_counter,
                (page + 1).toString(),
                pageCount.toString(),
            ),
            color = Color.White,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(end = TvSpacing.xs),
        )
        if (image != null) {
            IconButton(onClick = { onDownload(image) }) {
                Icon(
                    imageVector = Icons.Filled.Download,
                    contentDescription = stringResource(R.string.details_download),
                    tint = Color.White,
                )
            }
        }
        IconButton(onClick = onDismiss) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = stringResource(R.string.details_viewer_close),
                tint = Color.White,
            )
        }
    }
}

@Composable
private fun ZoomableImage(item: ImageItem, modifier: Modifier = Modifier) {
    var scale by remember(item.filePath) { mutableFloatStateOf(1f) }
    var offset by remember(item.filePath) { mutableStateOf(Offset.Zero) }
    val url = TmdbImages.backdrop(item.filePath, "original")

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(item.filePath) {
                detectTransformGestures { _, pan, zoom, _ ->
                    scale = (scale * zoom).coerceIn(MIN_SCALE, MAX_SCALE)
                    // The pan is clamped to what the zoomed image can actually show on
                    // each axis; unclamped, a hard fling stranded the photo off-screen
                    // with no way back but closing the viewer.
                    val maxX = (size.width * (scale - 1f) / 2f).coerceAtLeast(0f)
                    val maxY = (size.height * (scale - 1f) / 2f).coerceAtLeast(0f)
                    val next = if (scale <= 1f) Offset.Zero else offset + pan
                    offset = Offset(
                        x = next.x.coerceIn(-maxX, maxX),
                        y = next.y.coerceIn(-maxY, maxY),
                    )
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        TvRemoteImage(
            url = url,
            contentDescription = stringResource(R.string.details_media_images),
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offset.x,
                    translationY = offset.y,
                ),
        )
    }
}

/**
 * Load gate for a video page's embed: the pager composes ±1 adjacent pages for swipe
 * smoothness, so an off-screen page must neither load its autoplay embed nor start
 * playback until it becomes the current page. A page whose embed already loaded is
 * never reloaded, and a stale loaded key never blocks loading the current item.
 */
internal fun shouldLoadVideoEmbed(
    isCurrentPage: Boolean,
    alreadyLoadedKey: String?,
    itemKey: String,
): Boolean = isCurrentPage && alreadyLoadedKey != itemKey

@Composable
private fun VideoPlayer(item: VideoItem, isCurrentPage: Boolean, modifier: Modifier = Modifier) {
    val webViewHolder = remember { mutableStateOf<WebView?>(null) }
    var loadedKey by remember(item.key) { mutableStateOf<String?>(null) }
    // A WebView is not a view that detaches quietly: left alive it keeps its renderer, its JS timers
    // and the autoplaying audio after the sheet closes, once per trailer opened in the session.
    DisposableEffect(item.key) {
        onDispose {
            webViewHolder.value?.run {
                stopLoading()
                loadUrl("about:blank")
                destroy()
            }
            webViewHolder.value = null
        }
    }
    fun loadIfCurrent(webView: WebView) {
        if (shouldLoadVideoEmbed(isCurrentPage, loadedKey, item.key)) {
            loadedKey = item.key
            loadVideoEmbed(webView, item.key)
        }
    }
    LaunchedEffect(item.key, isCurrentPage) {
        webViewHolder.value?.let { loadIfCurrent(it) }
    }
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { context ->
                WebView(context).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.loadWithOverviewMode = true
                    settings.useWideViewPort = true
                    // The page is a fixed embed built from a validated id; it never needs the file
                    // system or arbitrary content providers.
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    // Explicit at targetSdk 37 (already the platform default): the embed page
                    // is https-only and Safe Browsing stays on. The setter needs API 26.
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        settings.safeBrowsingEnabled = true
                    }
                    webChromeClient = WebChromeClient()
                    webViewClient = WebViewClient()
                    webViewHolder.value = this
                    // No load here: this factory also runs for composed-but-adjacent pages,
                    // and the embed autoplays — loading now would play unseen video/audio.
                    // The load is gated on the current page in `update` below.
                }
            },
            update = { webView ->
                webViewHolder.value = webView
                loadIfCurrent(webView)
            },
            modifier = Modifier.fillMaxSize().aspectRatio(16f / 9f),
        )
    }
}

private fun loadVideoEmbed(webView: WebView, key: String) {
    // YouTube's embed player identifies its embedder by the page origin: no origin
    // → Error 153, origin claiming youtube.com → Error 152. Loading the iframe
    // from the app-id base document below gives it the identity YouTube wants.
    webView.loadDataWithBaseURL(YOUTUBE_BASE_URL, youtubeEmbedHtml(key), "text/html", "utf-8", null)
}

/** Minimal page whose only content is the YouTube embed — hosted on [YOUTUBE_BASE_URL]'s origin. */
private fun youtubeEmbedHtml(key: String): String =
    """
    <!DOCTYPE html>
    <html>
    <head>
        <meta name="viewport" content="width=device-width, initial-scale=1.0" />
        <style>
            html, body { margin: 0; padding: 0; background: #000; height: 100%; }
            iframe { border: 0; width: 100%; height: 100%; }
        </style>
    </head>
    <body>
        <iframe
            src="$YOUTUBE_EMBED$key$YOUTUBE_EMBED_PARAMS"
            allow="autoplay; encrypted-media; picture-in-picture"
            allowfullscreen
        ></iframe>
    </body>
    </html>
    """.trimIndent()

@Composable
private fun rememberImageDownloader(): (String, String) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<Pair<String, String>?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val target = pending
        pending = null
        if (granted && target != null) {
            scope.launch { downloadToGallery(context, target.first, target.second) }
        } else if (!granted) {
            Toast.makeText(context, R.string.details_download_denied, Toast.LENGTH_SHORT).show()
        }
    }
    return remember(context) {
        { url, name ->
            val needsPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE,
                ) != PackageManager.PERMISSION_GRANTED
            if (needsPermission) {
                pending = url to name
                launcher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            } else {
                scope.launch { downloadToGallery(context, url, name) }
            }
        }
    }
}

private suspend fun downloadToGallery(context: Context, url: String, fileName: String) {
    if (url.isBlank()) return
    val ok = withContext(Dispatchers.IO) {
        runCatching { saveToMediaStore(context, url, fileName) }.getOrDefault(false)
    }
    Toast.makeText(
        context,
        if (ok) R.string.details_download_done else R.string.details_download_failed,
        Toast.LENGTH_SHORT,
    ).show()
}

/**
 * TLS-only gate for gallery downloads, mirroring `WebImageStore` in core/data: the URL comes
 * from media metadata, so plain http (or a `file:`/`content:` scheme) must never be fetched.
 */
internal fun isHttpsUrl(url: String): Boolean = url.trim().startsWith(HTTPS_URL_PREFIX)

@Suppress("ReturnCount") // insert/copy/publish are the three honest exits
private fun saveToMediaStore(context: Context, url: String, fileName: String): Boolean {
    if (!isHttpsUrl(url)) return false
    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            put(MediaStore.Images.Media.RELATIVE_PATH, "$PICTURES_DIR/$ALBUM")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        } else {
            @Suppress("DEPRECATION")
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                ALBUM,
            ).apply { mkdirs() }
            @Suppress("DEPRECATION")
            put(MediaStore.Images.Media.DATA, File(dir, fileName).absolutePath)
        }
    }
    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
    val copied = try {
        resolver.openOutputStream(uri)?.use { output ->
            URL(url).openStream().use { input -> input.copyTo(output) }
        } != null
    } catch (_: Exception) {
        false
    }
    if (!copied) {
        // No orphaned IS_PENDING row: an invisible broken entry per failed save.
        runCatching { resolver.delete(uri, null, null) }
        return false
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
    }
    return true
}

private fun openYouTube(context: Context, key: String) {
    // Best-effort: the embed plays in-app; the external link is the documented fallback.
    runCatching {
        context.startActivity(
            android.content.Intent(
                android.content.Intent.ACTION_VIEW,
                Uri.parse("$YOUTUBE_WATCH$key"),
            ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

private fun youtubeThumbnail(key: String): String = "https://img.youtube.com/vi/$key/mqdefault.jpg"

private const val YOUTUBE_EMBED = "https://www.youtube-nocookie.com/embed/"
private const val YOUTUBE_EMBED_PARAMS = "?autoplay=1&rel=0&playsinline=1&origin=https%3A%2F%2Fcom.alfifi.tvtracker"
private const val YOUTUBE_WATCH = "https://www.youtube.com/watch?v="

/**
 * Base origin for the embed document, in YouTube's documented `https://<app-id>` form. The player
 * requires a real page origin (none → Error 153) and rejects a page that claims to be
 * youtube.com itself (Error 152) — the app-id origin is the identity YouTube asks for.
 */
private const val YOUTUBE_BASE_URL = "https://com.alfifi.tvtracker"
private const val HTTPS_URL_PREFIX = "https://"
private const val PICTURES_DIR = "Pictures"
private const val ALBUM = "WatchTracker"
private const val MIN_SCALE = 1f
private const val MAX_SCALE = 5f
private val THUMB_WIDTH = 220.dp
