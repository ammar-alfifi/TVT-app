package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.data.notification.FakeNotificationText
import com.alfifi.tvtracker.core.database.dao.NotificationInboxDao
import com.alfifi.tvtracker.core.database.dao.NotificationKindCount
import com.alfifi.tvtracker.core.database.dao.NotificationSubscriptionDao
import com.alfifi.tvtracker.core.database.entity.NotificationInboxEntity
import com.alfifi.tvtracker.core.database.entity.NotificationSubscriptionEntity
import com.alfifi.tvtracker.core.domain.notification.NotificationCategory
import com.alfifi.tvtracker.core.domain.notification.NotificationKind
import com.alfifi.tvtracker.core.domain.notification.NotificationPreferences
import com.alfifi.tvtracker.core.domain.notification.NotificationPriority
import com.alfifi.tvtracker.core.domain.notification.NotificationUnreadCounts
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/**
 * The inbox query surface the redesigned centre reads: per-category counts, search, the read
 * toggle and the subscription switches.
 *
 * The fakes behave like Room: every read is derived from the stored rows after each write, and
 * [QueryInboxDao.search] runs the same `LIKE :pattern ESCAPE '\'` the DAO declares, so a wildcard
 * that escapes wrongly matches everything here too.
 */
class NotificationInboxQueriesTest {

    private val now: Long = Instant.parse("2026-06-01T12:00:00Z").toEpochMilli()

    private val inbox = QueryInboxDao()
    private val subscriptions = QuerySubscriptionDao()

    private val repository = NotificationRepositoryImpl(
        inboxDao = inbox,
        subscriptionDao = subscriptions,
        // The engine test's collaborator fakes double as this contract's unused dependencies.
        checkpointDao = EngineCheckpointDao(),
        favoritePersonDao = EnginePersonDao(emptyList()),
        badgeDao = EngineBadgeDao(emptyList()),
        episodeDao = EngineEpisodeDao(emptyList()),
        userMediaDao = EngineUserMediaDao(emptyList()),
        tmdbApi = EngineTmdbApi(mutableMapOf(), mutableMapOf()),
        preferencesStore = FixedPreferences(),
        text = FakeNotificationText,
        clock = Clock.fixed(Instant.ofEpochMilli(now), ZoneOffset.UTC),
        transactionRunner = TransactionRunner { block -> block() },
    )

    @Test
    fun `unread counts aggregate by category and skip read or snoozed rows`() = runTest {
        inbox.seed(
            notification(1L, NotificationKind.NEW_EPISODE),
            notification(2L, NotificationKind.SEASON_PREMIERE),
            notification(3L, NotificationKind.ACHIEVEMENT),
            notification(4L, NotificationKind.NEW_EPISODE, readAt = now - 1_000L),
            notification(5L, NotificationKind.BACKLOG, snoozedUntil = now + HOUR),
            notification(6L, NotificationKind.BACKLOG, snoozedUntil = now - HOUR),
        )

        val counts = repository.observeUnreadCounts().first()

        assertThat(counts[NotificationCategory.EPISODES]).isEqualTo(2)
        assertThat(counts[NotificationCategory.MILESTONES]).isEqualTo(1)
        // The expired snooze is visible again, the one still running is not.
        assertThat(counts[NotificationCategory.REMINDERS]).isEqualTo(1)
        assertThat(counts[NotificationCategory.PEOPLE]).isEqualTo(0)
        assertThat(counts.total).isEqualTo(4)
        assertThat(repository.observeUnreadCount().first()).isEqualTo(4)
    }

    @Test
    fun `search matches title and body, newest first, and hides snoozed rows`() = runTest {
        inbox.seed(
            notification(1L, NotificationKind.NEW_EPISODE, title = "Midnight Sun", createdAt = 10L),
            notification(2L, NotificationKind.NEW_EPISODE, body = "a midnight rerun", createdAt = 20L),
            notification(
                3L,
                NotificationKind.NEW_EPISODE,
                title = "Midnight Sun returns",
                createdAt = 30L,
                snoozedUntil = now + HOUR,
            ),
        )

        val hits = repository.searchInbox("midnight").first()

        assertThat(hits.map { it.id }).containsExactly(2L, 1L).inOrder()
        assertThat(repository.searchInbox("midnight", limit = 1).first().map { it.id })
            .containsExactly(2L)
        assertThat(repository.searchInbox("   ").first()).isEmpty()
    }

    @Test
    fun `search treats percent and underscore as literal characters`() = runTest {
        inbox.seed(
            notification(1L, NotificationKind.NEW_EPISODE, title = "Season 1_Episode 2"),
            notification(2L, NotificationKind.NEW_EPISODE, title = "Season 1XEpisode 2"),
            notification(3L, NotificationKind.NEW_EPISODE, title = "50% off"),
            notification(4L, NotificationKind.NEW_EPISODE, title = "Nothing to see"),
        )

        // `_` matches exactly one character in LIKE; the user typed it, so it must be literal.
        assertThat(repository.searchInbox("1_E").first().map { it.id }).containsExactly(1L)
        // `%` would match every row if it were passed through unescaped.
        assertThat(repository.searchInbox("%").first().map { it.id }).containsExactly(3L)
        assertThat(repository.searchInbox("_").first().map { it.id }).containsExactly(1L)
    }

    @Test
    fun `markUnread puts a read row back into the count flow`() = runTest {
        inbox.seed(notification(1L, NotificationKind.NEW_EPISODE, readAt = now - HOUR))

        val counts = mutableListOf<NotificationUnreadCounts>()
        // Unconfined so the flow reacts to the write as it happens, like an open screen does.
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            repository.observeUnreadCounts().collect { counts += it }
        }

        assertThat(counts.single().total).isEqualTo(0)

        repository.markUnread(1L)
        runCurrent()

        assertThat(inbox.rows.single().readAt).isNull()
        assertThat(counts.last()[NotificationCategory.EPISODES]).isEqualTo(1)
        assertThat(counts.last().total).isEqualTo(1)
    }

    @Test
    fun `disabling a subscription clears its three flags and keeps the row until unfollow`() = runTest {
        subscriptions.seed(subscription(mediaId = 7L))

        repository.setSubscriptionEnabled(7L, TV, false)

        val silenced = subscriptions.rows.single()
        assertThat(silenced.notifyEpisodes).isFalse()
        assertThat(silenced.notifyPremieres).isFalse()
        assertThat(silenced.notifyUpcoming).isFalse()

        repository.setSubscriptionEnabled(7L, TV, true)
        assertThat(subscriptions.rows.single().notifyEpisodes).isTrue()
        assertThat(subscriptions.rows.single().notifyPremieres).isTrue()
        assertThat(subscriptions.rows.single().notifyUpcoming).isTrue()

        repository.unfollow(7L, TV)
        assertThat(subscriptions.rows).isEmpty()
    }

    private companion object {
        const val HOUR = 60L * 60L * 1_000L
        const val TV = "tv"

        fun notification(
            id: Long,
            kind: NotificationKind,
            title: String = "Title $id",
            body: String = "Body $id",
            createdAt: Long = id,
            readAt: Long? = null,
            snoozedUntil: Long? = null,
        ) = NotificationInboxEntity(
            id = id,
            eventKey = "event_$id",
            kind = kind.raw,
            title = title,
            body = body,
            mediaId = null,
            mediaType = null,
            posterPath = null,
            priority = NotificationPriority.NORMAL.raw,
            createdAt = createdAt,
            readAt = readAt,
            snoozedUntil = snoozedUntil,
        )

        fun subscription(mediaId: Long) = NotificationSubscriptionEntity(
            mediaId = mediaId,
            mediaType = TV,
            title = "Show $mediaId",
            posterPath = null,
            createdAt = 0L,
        )
    }
}

private fun queriesUnused(): Nothing = error("not exercised by NotificationInboxQueriesTest")

/** Inbox queries derived from the rows, including the `LIKE ... ESCAPE '\'` the DAO declares. */
private class QueryInboxDao : NotificationInboxDao {

    private val state = MutableStateFlow<List<NotificationInboxEntity>>(emptyList())

    val rows: List<NotificationInboxEntity> get() = state.value

    fun seed(vararg entities: NotificationInboxEntity) {
        state.value += entities.toList()
    }

    override fun observeInbox(now: Long, limit: Int): Flow<List<NotificationInboxEntity>> =
        state.map { rows -> rows.visibleAt(now).sortedByDescending { it.createdAt }.take(limit) }

    override fun observeUnreadCount(now: Long): Flow<Int> =
        state.map { rows -> rows.count { it.readAt == null && it.isVisible(now) } }

    override fun observeUnreadCountsByKind(now: Long): Flow<List<NotificationKindCount>> =
        state.map { rows ->
            rows.filter { it.readAt == null && it.isVisible(now) }
                .groupBy { it.kind }
                .map { (kind, group) -> NotificationKindCount(kind, group.size) }
        }

    override fun search(pattern: String, now: Long, limit: Int): Flow<List<NotificationInboxEntity>> =
        state.map { rows ->
            rows.visibleAt(now)
                .filter { it.title.matchesLike(pattern) || it.body.matchesLike(pattern) }
                .sortedByDescending { it.createdAt }
                .take(limit)
        }

    override suspend fun markUnread(id: Long) {
        state.value = state.value.map { row -> if (row.id == id) row.copy(readAt = null) else row }
    }

    override suspend fun pendingForDelivery(since: Long, now: Long): List<NotificationInboxEntity> =
        queriesUnused()

    override suspend fun deliveredSince(since: Long): Int = queriesUnused()
    override suspend fun get(id: Long): NotificationInboxEntity? = queriesUnused()
    override suspend fun findByEventKey(eventKey: String): NotificationInboxEntity? = queriesUnused()
    override suspend fun insert(entity: NotificationInboxEntity): Long = queriesUnused()
    override suspend fun markRead(id: Long, at: Long) = queriesUnused()
    override suspend fun markAllRead(at: Long) = queriesUnused()
    override suspend fun snooze(id: Long, until: Long) = queriesUnused()
    override suspend fun markDelivered(ids: List<Long>, at: Long) = queriesUnused()
    override suspend fun delete(id: Long) = queriesUnused()
    override suspend fun deleteAll() = queriesUnused()
    override suspend fun deleteOlderThan(cutoff: Long) = queriesUnused()
}

/** Subscription ledger with the three-flag update and the delete-by-key the centre needs. */
private class QuerySubscriptionDao : NotificationSubscriptionDao {

    private val state = MutableStateFlow<List<NotificationSubscriptionEntity>>(emptyList())

    val rows: List<NotificationSubscriptionEntity> get() = state.value

    fun seed(vararg entities: NotificationSubscriptionEntity) {
        state.value += entities.toList()
    }

    override fun observeAll(): Flow<List<NotificationSubscriptionEntity>> = state

    override suspend fun all(): List<NotificationSubscriptionEntity> = state.value

    override suspend fun get(mediaId: Long, mediaType: String): NotificationSubscriptionEntity? =
        state.value.firstOrNull { it.mediaId == mediaId && it.mediaType == mediaType }

    override fun observeForMedia(
        mediaId: Long,
        mediaType: String,
    ): Flow<NotificationSubscriptionEntity?> =
        state.map { rows -> rows.firstOrNull { it.mediaId == mediaId && it.mediaType == mediaType } }

    override fun observeCount(): Flow<Int> = state.map { rows -> rows.size }

    override suspend fun upsert(entity: NotificationSubscriptionEntity) {
        state.value = state.value.filterNot {
            it.mediaId == entity.mediaId && it.mediaType == entity.mediaType
        } + entity
    }

    override suspend fun setSubscriptionEnabled(mediaId: Long, mediaType: String, enabled: Boolean) {
        state.value = state.value.map { row ->
            if (row.mediaId == mediaId && row.mediaType == mediaType) {
                row.copy(
                    notifyEpisodes = enabled,
                    notifyPremieres = enabled,
                    notifyUpcoming = enabled,
                )
            } else {
                row
            }
        }
    }

    override suspend fun remove(mediaId: Long, mediaType: String) {
        state.value = state.value.filterNot {
            it.mediaId == mediaId && it.mediaType == mediaType
        }
    }
}

private class FixedPreferences : NotificationPreferencesStore {
    override val preferences: Flow<NotificationPreferences> = MutableStateFlow(NotificationPreferences())

    override suspend fun update(preferences: NotificationPreferences) = Unit
}

private fun NotificationInboxEntity.isVisible(now: Long): Boolean {
    val snooze = snoozedUntil
    return snooze == null || snooze <= now
}

private fun List<NotificationInboxEntity>.visibleAt(now: Long): List<NotificationInboxEntity> =
    filter { it.isVisible(now) }

/** The DAO's `title LIKE :pattern ESCAPE '\'`: `%` and `_` are wildcards only when unescaped. */
private fun String.matchesLike(pattern: String): Boolean {
    val regex = StringBuilder("^")
    var index = 0
    while (index < pattern.length) {
        val char = pattern[index]
        when {
            char == '\\' && index + 1 < pattern.length -> {
                index++
                regex.append(Regex.escape(pattern[index].toString()))
            }
            char == '%' -> regex.append(".*")
            char == '_' -> regex.append('.')
            else -> regex.append(Regex.escape(char.toString()))
        }
        index++
    }
    regex.append('$')
    return Regex(regex.toString(), RegexOption.IGNORE_CASE).matches(this)
}
