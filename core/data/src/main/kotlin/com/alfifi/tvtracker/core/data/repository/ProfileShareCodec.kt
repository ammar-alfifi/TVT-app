package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.domain.AppLinks
import com.alfifi.tvtracker.core.domain.badges.BadgeLevels
import com.alfifi.tvtracker.core.domain.badges.BadgesCatalog
import com.alfifi.tvtracker.core.domain.model.ProfileShare
import com.alfifi.tvtracker.core.domain.model.ProfileStats
import com.alfifi.tvtracker.core.domain.model.SharePayloadDecoding
import com.alfifi.tvtracker.core.domain.model.SharePayloadLimits
import com.alfifi.tvtracker.core.domain.model.SharedContentItem
import com.alfifi.tvtracker.core.domain.model.parseListItemKey
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Encodes/decodes the self-contained profile share link.
 *
 * A signed-in account shares the web's cloud link instead (see `CloudBackupRepository
 * .publishProfileShare`), which needs no payload at all. This card remains for guests and for an
 * upload that fails: the snapshot is packed into a compact JSON object, URL-safe base64 encoded
 * and carried in `https://shownow.pages.dev/profile?data=…`, which opens `SharedProfileScreen` in
 * the app and the web profile page everywhere else. The payload is deliberately short-keyed to
 * keep the link small enough for a QR code / message body.
 */
@OptIn(ExperimentalEncodingApi::class)
object ProfileShareCodec {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }

    /**
     * Links are written without padding (cleaner in a query string) but decoded leniently, so a
     * payload produced by another client — e.g. the web or a hand-built test fixture — still works.
     */
    private val encoder = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

    /**
     * Both alphabets, tried in that order: this codec writes URL-safe base64, but the web's own
     * `toBase64Unicode` uses the standard alphabet, whose `+` and `/` a URL-safe decoder rejects.
     */
    private val decoders = listOf(
        Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL),
        Base64.Default.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL),
    )

    /** Builds the shareable link for [share], in its canonical form (see [normalized]). */
    fun encode(share: ProfileShare): String =
        AppLinks.profile(
            encoder.encode(json.encodeToString(share.normalized().toPayload()).encodeToByteArray()),
        )

    /** Accepts either a full link or a bare payload; returns `null` on anything malformed. */
    @Suppress("ReturnCount") // size guard, empty guard, then the decode attempt.
    fun decode(data: String): ProfileShare? {
        // The codec guards itself, not only its callers: a share payload is base64 of a snapshot
        // a few hundred bytes long, so anything near the router's ceiling is not ours to decode.
        if (data.length > SharePayloadLimits.MAX_CHARS) return null
        val raw = data.substringAfter("data=", data).substringBefore('&').trim()
        if (raw.isEmpty()) return null
        // `+`/`/`/`=` inside a query string arrive percent-encoded from another client; the link
        // builders in this app already write them that way (AppLinks.list), so both forms are read.
        return listOf(raw, SharePayloadDecoding.percentDecoded(raw)).distinct().firstNotNullOfOrNull { candidate ->
            decoders.firstNotNullOfOrNull { decoder ->
                runCatching {
                    json.decodeFromString<ProfileSharePayload>(decoder.decode(candidate).decodeToString())
                        .toDomain()
                        .normalized()
                }.getOrNull()
            }
        }
    }

    /**
     * Compact wire form of [ProfileShare]. Version 2 adds [t] — when the snapshot was taken —
     * because a frozen card must name its age; version 1 links already handed out decode with
     * `t` at its zero default and stay readable. [a] and [i] ride along without a version
     * bump: older readers ignore unknown keys and simply show the older, plainer card.
     */
    @Serializable
    private data class ProfileSharePayload(
        val n: String,
        val p: Int,
        val l: String,
        val w: Int = 0,
        val r: Int = 0,
        val q: Int = 0,
        val k: Int = 0,
        val s: Int = 0,
        val e: Int = 0,
        val g: Int = 0,
        val b: List<String> = emptyList(),
        val v: Int = 1,
        val t: Long = 0L,
        val a: String? = null,
        val i: List<SharedItemPayload> = emptyList(),
    )

    /**
     * One highlight title on the wire: key plus the snapshot the wide row draws. The display
     * fields past [r] arrived with the wide row; older links simply omit them and decode with
     * the same defaults, so a pre-wide-row link still renders its titles, plainer.
     */
    @Serializable
    private data class SharedItemPayload(
        val k: String,
        val t: String? = null,
        val p: String? = null,
        val y: Int? = null,
        val r: Double? = null,
        val bk: String? = null,
        val ir: Double? = null,
        val gi: List<Int> = emptyList(),
        val ag: String? = null,
        val rt: Int? = null,
        val wt: String? = null,
        val rv: String? = null,
        val sp: String? = null,
        val lk: Boolean = false,
    )

    private fun ProfileShare.toPayload() = ProfileSharePayload(
        n = name,
        p = points,
        l = level,
        w = stats.watched,
        r = stats.rated,
        q = stats.watchlist,
        k = stats.liked,
        s = stats.lists,
        e = stats.episodes,
        g = stats.badges,
        b = badgeIds,
        v = SNAPSHOT_VERSION,
        t = createdAtMillis,
        a = imageUrl,
        i = highlights.map { item ->
            SharedItemPayload(
                k = item.key,
                t = item.title,
                p = item.posterPath,
                y = item.year,
                r = item.rating,
                bk = item.backdropPath,
                ir = item.imdbRating,
                gi = item.genreIds,
                ag = item.ageRating,
                rt = item.runtimeMinutes,
                wt = item.workTitle,
                rv = item.review,
                sp = item.secondaryPosterPath,
                lk = item.isLiked,
            )
        },
    )

    /**
     * The one canonical form of a snapshot, applied at both codec boundaries. Points and level
     * are derived from the badge list — never trusted from the wire (`p`/`l` are still written
     * for readers that expect them, but a payload that inflated them, duplicated its badge ids
     * or carried negative counters decodes to the same numbers its own badges earn, clamped to
     * what this catalog can award) — and the badge counter is the sanitized list's size, so the
     * hero, the stats row and the badge grid can never disagree on a decoded card.
     */
    private fun ProfileShare.normalized(): ProfileShare {
        val badgeIds = BadgesCatalog.knownIdsOf(badgeIds)
        val points = BadgesCatalog.pointsOf(badgeIds)
        return copy(
            points = points,
            level = BadgeLevels.levelFor(points).id,
            stats = ProfileStats(
                watched = stats.watched.coerceAtLeast(0),
                movies = stats.movies.coerceAtLeast(0),
                series = stats.series.coerceAtLeast(0),
                rated = stats.rated.coerceAtLeast(0),
                ratedEpisodes = stats.ratedEpisodes.coerceAtLeast(0),
                watchlist = stats.watchlist.coerceAtLeast(0),
                liked = stats.liked.coerceAtLeast(0),
                lists = stats.lists.coerceAtLeast(0),
                episodes = stats.episodes.coerceAtLeast(0),
                badges = badgeIds.size,
            ),
            badgeIds = badgeIds.toList(),
            createdAtMillis = createdAtMillis.coerceAtLeast(0),
            imageUrl = sanitizedShareAvatar(imageUrl),
            highlights = normalizedHighlights(highlights),
        )
    }

    /**
     * Highlight titles the recipient may open, held to the same grammar the importer uses:
     * a key that names no known work is dropped, duplicates keep the first, the list is
     * capped so a crafted payload cannot turn the card into an endless grid, and a poster
     * that is not a TMDB path becomes no poster — opening the card must never fetch from a
     * sender-chosen host.
     */
    private fun normalizedHighlights(items: List<SharedContentItem>): List<SharedContentItem> =
        items.asSequence()
            .filter { item -> parseListItemKey(item.key) != null }
            .distinctBy { item -> item.key }
            .take(MAX_HIGHLIGHTS)
            .map { item ->
                item.copy(
                    title = item.title?.takeIf { it.isNotBlank() },
                    posterPath = sanitizedShareImage(item.posterPath),
                    year = item.year?.takeIf { year -> year > 0 },
                    rating = item.rating?.takeIf { rating -> rating in 0.0..10.0 },
                    backdropPath = sanitizedShareImage(item.backdropPath),
                    imdbRating = item.imdbRating?.takeIf { score -> score in 0.0..10.0 },
                    genreIds = item.genreIds.filter { id -> id > 0 }.take(MAX_GENRE_IDS),
                    ageRating = item.ageRating?.takeIf { it.isNotBlank() }?.take(MAX_AGE_RATING_CHARS),
                    runtimeMinutes = item.runtimeMinutes?.takeIf { minutes -> minutes > 0 },
                    workTitle = item.workTitle?.takeIf { it.isNotBlank() }?.take(MAX_WORK_TITLE_CHARS),
                    review = item.review?.takeIf { it.isNotBlank() }?.take(MAX_REVIEW_CHARS),
                    secondaryPosterPath = sanitizedShareImage(item.secondaryPosterPath),
                )
            }
            .toList()

    private fun ProfileSharePayload.toDomain() = ProfileShare(
        name = n,
        points = p,
        level = l,
        stats = ProfileStats(
            watched = w,
            rated = r,
            watchlist = q,
            liked = k,
            lists = s,
            episodes = e,
            badges = g,
        ),
        badgeIds = b,
        createdAtMillis = t,
        imageUrl = a,
        highlights = i.map { item ->
            SharedContentItem(
                key = item.k,
                title = item.t,
                posterPath = item.p,
                year = item.y,
                rating = item.r,
                backdropPath = item.bk,
                imdbRating = item.ir,
                genreIds = item.gi,
                ageRating = item.ag,
                runtimeMinutes = item.rt,
                workTitle = item.wt,
                review = item.rv,
                secondaryPosterPath = item.sp,
                isLiked = item.lk,
            )
        },
    )

    private const val SNAPSHOT_VERSION = 2
    private const val MAX_HIGHLIGHTS = 24
    private const val MAX_WORK_TITLE_CHARS = 300
    private const val MAX_REVIEW_CHARS = 500
    private const val MAX_GENRE_IDS = 3
    private const val MAX_AGE_RATING_CHARS = 8
}

/**
 * The image a share may carry: a TMDB-relative path, or a TMDB CDN URL reduced to its path.
 * A picked local picture (`file://`), a data URI (far past the link ceiling) and any other
 * host are dropped — the recipient's device never fetches from a sender-chosen origin, and
 * the card falls back to the owner's initial.
 */
internal fun sanitizedShareImage(raw: String?): String? {
    val value = raw?.trim().orEmpty()
    return when {
        value.isEmpty() -> null
        value.startsWith("/") && !value.startsWith("//") && !value.contains("://") -> value
        value.startsWith(TMDB_CDN_PREFIX) -> value.removePrefix(TMDB_CDN_PREFIX)
            .substringAfter('/', "")
            .takeIf { it.isNotBlank() }
            ?.let { "/$it" }
        else -> null
    }
}

private const val TMDB_CDN_PREFIX = "https://image.tmdb.org/t/p/"

/**
 * The avatar a snapshot may carry, beside the poster rule: a downsized picked picture
 * travels as a bounded data URI (the recipient decodes it locally — Coil cannot fetch
 * one, which is why the header store converts them to files on the owner's device),
 * and an owner-hosted https portrait (the web's ImgBB form) travels as itself. A local
 * file path never travels: it names a file on the sender's device, not the recipient's.
 */
internal fun sanitizedShareAvatar(raw: String?): String? {
    val value = raw?.trim().orEmpty()
    return when {
        value.isEmpty() -> null
        value.startsWith(TMDB_CDN_PREFIX) -> sanitizedShareImage(value)
        value.startsWith("data:image/") -> value.takeIf { it.length <= MAX_SNAPSHOT_AVATAR_CHARS }
        value.startsWith("https://") -> value
        else -> sanitizedShareImage(value)
    }
}

/** A downsized avatar JPEG is a few tens of KB; past this the payload stops being a link. */
internal const val MAX_SNAPSHOT_AVATAR_CHARS = 90_000
