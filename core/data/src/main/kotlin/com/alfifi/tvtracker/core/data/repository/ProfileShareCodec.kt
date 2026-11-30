package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.domain.AppLinks
import com.alfifi.tvtracker.core.domain.model.ProfileShare
import com.alfifi.tvtracker.core.domain.model.ProfileStats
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

    /** Builds the shareable link for [share]. */
    fun encode(share: ProfileShare): String =
        AppLinks.profile(encoder.encode(json.encodeToString(share.toPayload()).encodeToByteArray()))

    /** Accepts either a full link or a bare payload; returns `null` on anything malformed. */
    fun decode(data: String): ProfileShare? {
        val raw = data.substringAfter("data=", data).substringBefore('&').trim()
        if (raw.isEmpty()) return null
        // `+`/`/`/`=` inside a query string arrive percent-encoded from another client; the link
        // builders in this app already write them that way (AppLinks.list), so both forms are read.
        return listOf(raw, raw.percentDecoded()).distinct().firstNotNullOfOrNull { candidate ->
            decoders.firstNotNullOfOrNull { decoder ->
                runCatching {
                    json.decodeFromString<ProfileSharePayload>(decoder.decode(candidate).decodeToString())
                        .toDomain()
                }.getOrNull()
            }
        }
    }

    /** `%2B`/`%2F`/`%3D` are the three characters base64 needs back before decoding. */
    private fun String.percentDecoded(): String = this
        .replace("%2B", "+")
        .replace("%2F", "/")
        .replace("%3D", "=")
        .replace("%2b", "+")
        .replace("%2f", "/")
        .replace("%3d", "=")

    /** Compact wire form of [ProfileShare]. */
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
    )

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
    )
}
