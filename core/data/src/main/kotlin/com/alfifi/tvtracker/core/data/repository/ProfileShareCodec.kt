package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.domain.AppLinks
import com.alfifi.tvtracker.core.domain.badges.BadgeLevels
import com.alfifi.tvtracker.core.domain.badges.BadgesCatalog
import com.alfifi.tvtracker.core.domain.model.ProfileShare
import com.alfifi.tvtracker.core.domain.model.ProfileStats
import com.alfifi.tvtracker.core.domain.model.SharePayloadDecoding
import com.alfifi.tvtracker.core.domain.model.SharePayloadLimits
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
     * `t` at its zero default and stay readable.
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
        )
    }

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
    )

    private const val SNAPSHOT_VERSION = 2
}
