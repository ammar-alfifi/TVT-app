package com.alfifi.tvtracker.core.data.webimport

import com.alfifi.tvtracker.core.data.repository.ProfileShareCodec
import com.alfifi.tvtracker.core.domain.model.parseListItemKey
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Test
import kotlin.random.Random

/**
 * A deterministic fuzz over the payload surface.
 *
 * Every entry point here reads text another client wrote (a web backup, a share link, a cloud
 * document). None of them may throw: the cloud path has no handler around the reader, so one
 * unreadable field would crash sign-in. The generator is seeded, so a failure is reproducible.
 */
class WebPayloadFuzzTest {

    private val random = Random(20260101)

    @Test
    fun `random json never throws out of the reader, planner or encoder`() {
        repeat(500) {
            val payload = randomJson().toString()
            // No runCatching here any more: wrapping every call and discarding the result
            // made this test pass even if a parser threw — the exact failure it exists to
            // catch. A throw now fails the test with the seeded payload reproducible.
            val backup = WebBackupReader.readBackupObject(payload)
            if (backup != null) {
                WebImportPlanner.plan(backup)
                WebBackupEncoder.encode(backup)
                WebPayloadSupport.merge(payload, backup.raw)
                WebPayloadSupport.carryOver(payload, payload)
                WebPayloadSupport.isUploadable(payload)
            }
            WebPayloadSupport.rawOf(payload)
            WebPayloadSupport.cloudProfile(payload)
        }
    }

    @Test
    fun `random text never throws out of the string parsers`() {
        repeat(2_000) {
            val text = randomText()
            WebBackupReader.read(text)
            WebIndexCodec.decode(text)
            WebIndexCodec.decodeOrNull(text)
            ProfileShareCodec.decode(text)
            parseListItemKey(text)
            WebDates.parseDay(text)
            WebDates.parseInstant(text)
            WebPasswordHasher.verify(text, text)
        }
    }

    private fun randomJson(depth: Int = 0): JsonElement = when (random.nextInt(if (depth > 2) 4 else 6)) {
        0 -> JsonPrimitive(randomText())
        1 -> JsonPrimitive(random.nextInt(-1_000_000, 1_000_000))
        2 -> JsonPrimitive(random.nextBoolean())
        3 -> JsonNull
        4 -> JsonArray(List(random.nextInt(0, 4)) { randomJson(depth + 1) })
        else -> JsonObject(
            List(random.nextInt(0, 4)) {
                randomKey() to randomJson(depth + 1)
            }.toMap(),
        )
    }

    private fun randomKey(): String = randomFrom(
        "customTabs",
        "customTabItems_l1",
        "personalRating_l1_movie:603",
        "personalRating_movie:603",
        "moviePoster_603",
        "listPoster_l1_movie:603",
        "notification_subscriptions",
        "favorite_people",
        "episodeProgress",
        "mlate",
        "tvlate",
        "personalRatingScale",
        "_profile",
        "watched_tv_1396",
        "watched_date_tv_1396",
        "rating_603",
        "review_tv_1396",
        randomText(),
    )

    private fun randomText(): String = randomFrom(
        "",
        " ",
        "null",
        "NaN",
        "Infinity",
        "-1",
        "0",
        "1e999",
        "[]",
        "{}",
        "nope",
        "data=",
        "data=AAAA",
        "https://shownow.pages.dev/list?data=AAAA",
        "tv:1396:s2:e5",
        "movie:603",
        "character:1:2:movie",
        "pbkdf2-sha256\$1\$a\$b",
        "a".repeat(random.nextInt(0, 300)),
        "🎬".repeat(random.nextInt(0, 20)),
        buildString { repeat(random.nextInt(0, 40)) { append(random.nextInt(0, 0xFFFF).toChar()) } },
    )

    private fun <T> randomFrom(vararg values: T): T = values[random.nextInt(values.size)]
}
