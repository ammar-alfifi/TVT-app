package com.alfifi.tvtracker.core.data.notification

import com.alfifi.tvtracker.core.data.util.mapParallel
import com.alfifi.tvtracker.core.database.dao.FavoritePersonDao
import com.alfifi.tvtracker.core.domain.format.AirTimeFormatter
import com.alfifi.tvtracker.core.domain.notification.DetectionResult
import com.alfifi.tvtracker.core.domain.notification.EventKey
import com.alfifi.tvtracker.core.domain.notification.EventPayload
import com.alfifi.tvtracker.core.domain.notification.EventTarget
import com.alfifi.tvtracker.core.domain.notification.NotificationCandidate
import com.alfifi.tvtracker.core.domain.notification.NotificationKind
import com.alfifi.tvtracker.core.domain.notification.NotificationPriority
import com.alfifi.tvtracker.core.domain.notification.SourceCursor
import kotlinx.serialization.json.Json
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Credits of followed people. The first successful check records a baseline even when the credit
 * list is empty; only later credits inside the -30…+90 day window are announced.
 */
@Singleton
class PeopleDetector @Inject constructor(
    private val source: PersonCreditsSource,
    private val favoritePersonDao: FavoritePersonDao,
    private val clock: Clock,
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun detect(cursors: Map<String, SourceCursor>): DetectionResult {
        val people = favoritePersonDao.all()
        if (people.isEmpty()) return DetectionResult()
        val results = people.mapParallel(PARALLEL_LIMIT) { person ->
            runCatching { source.credits(person.personId) }.getOrNull() to person
        }
        val candidates = mutableListOf<NotificationCandidate>()
        val advanced = mutableListOf<SourceCursor>()
        var failures = 0

        results.forEach { (works, person) ->
            if (works == null) {
                failures++
                return@forEach
            }
            val key = cursorKey(person.personId)
            val stored = cursors[key]
            val previous = stored?.value?.let {
                runCatching { json.decodeFromString<List<Long>>(it) }.getOrDefault(emptyList())
            }.orEmpty()
            val ids = works.map { it.id }.distinct()
            if (stored == null || !stored.primed) {
                val encoded = json.encodeToString(ids)
                advanced += SourceCursor(key, encoded, clock.millis())
                advanced += SourceCursor(webKey(person.personId), encoded, clock.millis())
                return@forEach
            }
            val now = clock.millis()
            val fresh = works.filterNot { it.id in previous }
                .filter { withinWindow(it.releaseDate, now) }
                .take(MAX_NEW_WORKS)
            fresh.forEach { work ->
                candidates += NotificationCandidate(
                    key = EventKey.reading("person_work_${person.personId}_${work.id}"),
                    kind = NotificationKind.FAVORITE_WORK,
                    target = EventTarget.Person(person.personId),
                    payload = EventPayload.PersonWork(
                        workId = work.id,
                        mediaType = work.mediaType,
                        title = work.title,
                        releaseAt = work.releaseDate?.let { AirTimeFormatter.parseAirdate(it, clock.zone) },
                        personName = person.name,
                        artPath = work.artPath,
                    ),
                    occurredAt = now,
                    priority = NotificationPriority.LOW,
                )
            }
            val merged = (previous + ids).distinct().takeLast(MAX_STORED_IDS)
            val encoded = json.encodeToString(merged)
            advanced += SourceCursor(key, encoded, now)
            advanced += SourceCursor(webKey(person.personId), encoded, now)
        }
        return DetectionResult(candidates, advanced, failures > 0)
    }

    private fun withinWindow(date: String?, now: Long): Boolean {
        val release = date?.let { AirTimeFormatter.parseAirdate(it, clock.zone) } ?: return false
        val days = (release - now).toDouble() / DAY_MILLIS
        return days >= PAST_DAYS && days <= FUTURE_DAYS
    }

    private fun cursorKey(personId: Long): String = "person:$personId"

    private fun webKey(personId: Long): String = "person-web:$personId"

    private companion object {
        const val PARALLEL_LIMIT = 2
        const val MAX_NEW_WORKS = 3
        const val MAX_STORED_IDS = 200
        const val PAST_DAYS = -30.0
        const val FUTURE_DAYS = 90.0
        const val DAY_MILLIS = 24 * 60 * 60 * 1000.0
    }
}
