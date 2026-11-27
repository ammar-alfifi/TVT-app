package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.data.notification.FakeNotificationText
import com.alfifi.tvtracker.core.database.dao.BadgeDao
import com.alfifi.tvtracker.core.database.dao.EpisodeDao
import com.alfifi.tvtracker.core.database.dao.EpisodeTasteProjection
import com.alfifi.tvtracker.core.database.dao.FavoritePersonDao
import com.alfifi.tvtracker.core.database.dao.NotificationCheckpointDao
import com.alfifi.tvtracker.core.database.dao.NotificationInboxDao
import com.alfifi.tvtracker.core.database.dao.NotificationKindCount
import com.alfifi.tvtracker.core.database.dao.NotificationSubscriptionDao
import com.alfifi.tvtracker.core.database.dao.ProfileCounts
import com.alfifi.tvtracker.core.database.dao.UserMediaDao
import com.alfifi.tvtracker.core.database.entity.BadgeEntity
import com.alfifi.tvtracker.core.database.entity.EpisodeEntity
import com.alfifi.tvtracker.core.database.entity.FavoritePersonEntity
import com.alfifi.tvtracker.core.database.entity.NotificationCheckpointEntity
import com.alfifi.tvtracker.core.database.entity.NotificationInboxEntity
import com.alfifi.tvtracker.core.database.entity.NotificationSubscriptionEntity
import com.alfifi.tvtracker.core.database.entity.UserMediaEntity
import com.alfifi.tvtracker.core.domain.notification.NotificationKind
import com.alfifi.tvtracker.core.domain.notification.NotificationPreferences
import com.alfifi.tvtracker.core.domain.notification.defaultKindToggles
import com.alfifi.tvtracker.core.network.api.TmdbApi
import com.alfifi.tvtracker.core.network.model.TmdbCombinedCredits
import com.alfifi.tvtracker.core.network.model.TmdbDetailsResponse
import com.alfifi.tvtracker.core.network.model.TmdbEpisodeToAirDto
import com.alfifi.tvtracker.core.network.model.TmdbExternalIdsDto
import com.alfifi.tvtracker.core.network.model.TmdbGenreListResponse
import com.alfifi.tvtracker.core.network.model.TmdbImagesDto
import com.alfifi.tvtracker.core.network.model.TmdbMediaDto
import com.alfifi.tvtracker.core.network.model.TmdbPagedResponse
import com.alfifi.tvtracker.core.network.model.TmdbPersonResponse
import com.alfifi.tvtracker.core.network.model.TmdbReviewsDto
import com.alfifi.tvtracker.core.network.model.TmdbSeasonResponse
import com.alfifi.tvtracker.core.network.model.TmdbSeasonSummaryDto
import com.alfifi.tvtracker.core.network.model.TmdbShowResponse
import com.alfifi.tvtracker.core.network.model.TmdbTitleWatchProvidersResponse
import com.alfifi.tvtracker.core.network.model.TmdbWatchProvidersResponse
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 *单元测试 لـ[NotificationEngine]: ما يصل إلى صندوق الوارد هو نتيجة قرارات المحرّك، لا قرارات
 * الجدولة. الـfakes أدناه تتصرّف كـRoom (تُعيد القراءة من بياناتها بعد الكتابة، وتُقسّم
 * الـeventKey عند الإدراج، وتُبثّ القيم المشتقة من الصفوف لا ثوابت)، لذلك تختبر هذه الفئة
 * ما يراه المستخدم فعلاً عند تشغيل المسح مرتين أو تغيّرت بياناته.
 */
class NotificationEngineTest {

    private val now: Long = Instant.parse("2026-06-01T12:00:00Z").toEpochMilli()

    @Test
    fun `كتابات اشتراكات المسح تتم كلها داخل معاملة واحدة`() = runTest {
        val harness = Harness(
            initialSubscriptions = listOf(subscription(1L), subscription(2L)),
            shows = mapOf(
                1L to showSnapshot(1L, lastAired = episodeDto(500L, 1, 3, dateDays(-1))),
                2L to showSnapshot(2L, lastAired = episodeDto(501L, 1, 3, dateDays(-1))),
            ),
        )
        val transactions = FlagTransactionRunner()
        harness.transactions = transactions

        harness.engine(now).scan(NotificationPreferences())

        val writes = harness.subscriptions.writeStates
        assertThat(writes.size).isGreaterThan(1)
        assertThat(writes.map { it.first }.distinct()).containsExactly("upsert")
        assertThat(writes.all { it.second }).isTrue()
        assertThat(transactions.runs).isGreaterThan(0)
    }

    @Test
    fun `كتابات صندوق الإشعارات تتم كلها داخل معاملة واحدة`() = runTest {
        val harness = Harness(
            initialSubscriptions = listOf(subscription(1L), subscription(2L)),
            shows = mapOf(
                1L to showSnapshot(1L, lastAired = episodeDto(500L, 1, 3, dateDays(-1))),
                2L to showSnapshot(2L, lastAired = episodeDto(501L, 1, 3, dateDays(-1))),
            ),
        )
        val transactions = FlagTransactionRunner()
        harness.transactions = transactions

        val summary = harness.engine(now).scan(NotificationPreferences())

        assertThat(summary.discovered).isGreaterThan(1)
        val writes = harness.inbox.writeStates
        assertThat(writes.size).isGreaterThan(1)
        assertThat(writes.map { it.first }.distinct()).containsExactly("insert")
        assertThat(writes.all { it.second }).isTrue()
        assertThat(transactions.runs).isGreaterThan(0)
    }

    @Test
    fun `الحلقة المشاهدة لا تُعلن كحلقة جديدة وغير المشاهدة تُعلن`() = runTest {
        val aired = episodeDto(id = 500L, season = 1, number = 3, airDate = dateDays(-1))
        val harness = Harness(
            initialSubscriptions = listOf(subscription(1L), subscription(2L)),
            initialEpisodes = listOf(
                watchedEpisode(showId = 1L, season = 1, number = 3),
                watchedEpisode(showId = 2L, season = 1, number = 1),
            ),
            shows = mapOf(
                1L to showSnapshot(1L, lastAired = aired),
                2L to showSnapshot(2L, lastAired = aired.copy(id = 501L)),
            ),
        )

        val summary = harness.engine(now).scan(NotificationPreferences())

        assertThat(summary.discovered).isEqualTo(1)
        assertThat(harness.inbox.rows.map { it.eventKey }).containsExactly("episode_2_S1E3")
        // تجاوز الحلقة المشاهدة يمنع إعلانها في المسح التالي أيضًا.
        assertThat(harness.subscriptions.rows.first { it.mediaId == 1L }.lastSeenEpisode).isEqualTo(3)
    }

    @Test
    fun `نافذة الشخص ترفض عملاً قديماً أو بعيداً وتقبل عملاً داخل النافذة`() = runTest {
        val personId = 7L
        val harness = Harness(
            initialFavoritePeople = listOf(favoritePerson(personId, seen = "[999]")),
            people = mapOf(
                personId to personWithCredits(
                    personId,
                    mediaDto(101L, "داخل النافذة", dateDays(10)),
                    mediaDto(102L, "قديم", dateDays(-60)),
                    mediaDto(103L, "بعيد", dateDays(120)),
                ),
            ),
        )

        val summary = harness.engine(now).scan(NotificationPreferences())

        assertThat(summary.discovered).isEqualTo(1)
        assertThat(harness.inbox.rows.map { it.eventKey }).containsExactly("person_work_7_101")
    }

    @Test
    fun `أول ظهور لشخص مفضل يسجّل أساساً بلا تنبيهات ثم يُنبه عند عمل جديد`() = runTest {
        val personId = 9L
        val inside = dateDays(5)
        val harness = Harness(
            initialFavoritePeople = listOf(favoritePerson(personId, seen = "[]")),
            people = mutableMapOf(
                personId to personWithCredits(
                    personId,
                    mediaDto(201L, "أول", inside),
                    mediaDto(202L, "ثانٍ", inside),
                ),
            ),
        )

        assertThat(harness.engine(now).scan(NotificationPreferences()).discovered).isEqualTo(0)
        assertThat(harness.inbox.rows).isEmpty()
        assertThat(harness.favoritePeople.rows.single().lastCheckedWorkIds).isEqualTo("[201,202]")

        harness.people[personId] = personWithCredits(
            personId,
            mediaDto(201L, "أول", inside),
            mediaDto(202L, "ثانٍ", inside),
            mediaDto(203L, "جديد", inside),
        )

        val summary = harness.engine(now + 1_000L).scan(NotificationPreferences())
        assertThat(summary.discovered).isEqualTo(1)
        assertThat(harness.inbox.rows.map { it.eventKey }).containsExactly("person_work_9_203")
    }

    @Test
    fun `شارة جديدة تُنبه مرة واحدة والشارة القديمة لا تُعاد في مسح لاحق`() = runTest {
        val harness = Harness(initialBadges = listOf(badge("first", now - 10_000L)))

        assertThat(harness.engine(now).scan(NotificationPreferences()).discovered).isEqualTo(0)
        assertThat(harness.checkpoints.values["notification.badges.at"]).isEqualTo((now - 10_000L).toString())

        harness.badges.upsert(badge("second", now))
        val second = harness.engine(now + 1_000L).scan(NotificationPreferences())
        assertThat(second.discovered).isEqualTo(1)
        assertThat(harness.inbox.rows.map { it.eventKey }).containsExactly("badge_second")

        val third = harness.engine(now + 2_000L).scan(NotificationPreferences())
        assertThat(third.discovered).isEqualTo(0)
        assertThat(harness.inbox.rows).hasSize(1)
    }

    @Test
    fun `الملخص الأسبوعي لا يُنتج مرتين في اليوم نفسه ولا قبل انقضاء أسبوع`() = runTest {
        val harness = Harness()
        val digestEnabled = NotificationPreferences(
            kinds = defaultKindToggles() + (NotificationKind.WEEKLY_DIGEST to true),
        )

        // أول مسح يسجّل نقطة البداية فقط.
        assertThat(harness.engine(now).scan(digestEnabled).discovered).isEqualTo(0)
        assertThat(harness.checkpoints.values["notification.digest.at"]).isEqualTo(now.toString())

        harness.episodes.upsert(watchedEpisode(1L, 1, 1, watchedAt = now + 1L))
        harness.episodes.upsert(watchedEpisode(1L, 1, 2, watchedAt = now + 1L))
        harness.userMedia.put(watchedMovie(50L, watchedAt = now + 1L))

        // بعد يوم واحد: النشاط موجود لكن الأسبوع لم ينقضِ.
        assertThat(harness.engine(now + DAY).scan(digestEnabled).discovered).isEqualTo(0)

        // بعد ثمانية أيام: ملخص واحد، ثم صمت في المسح التالي نفسه.
        val due = now + 8 * DAY
        assertThat(harness.engine(due).scan(digestEnabled).discovered).isEqualTo(1)
        assertThat(harness.inbox.rows.map { it.eventKey })
            .containsExactly("digest_${Instant.ofEpochMilli(due).atZone(ZoneOffset.UTC).toLocalDate()}")
        assertThat(harness.engine(due + 60_000L).scan(digestEnabled).discovered).isEqualTo(0)
    }

    @Test
    fun `عدد المكتشفات يعكس الصفوف المُدرجة فعلاً لا عدد المسوّدات`() = runTest {
        // حلقة لم تُشاهد بعد peers: تنبيه «قادم» يُنتج في كل مسح، لكن الـeventKey نفسه ممنوع التكرار.
        val harness = Harness(
            initialSubscriptions = listOf(
                subscription(1L, lastSeason = 1, lastEpisode = 3, notifyUpcoming = true),
            ),
            shows = mapOf(
                1L to showSnapshot(
                    1L,
                    lastAired = episodeDto(600L, 1, 3, dateDays(-2)),
                    next = episodeDto(601L, 1, 4, dateDays(0)),
                ),
            ),
        )

        val first = harness.engine(now).scan(NotificationPreferences())
        assertThat(first.discovered).isEqualTo(1)
        assertThat(harness.inbox.rows.map { it.eventKey }).containsExactly("upcoming_1_S1E4")

        val second = harness.engine(now + 1_000L).scan(NotificationPreferences())
        assertThat(second.discovered).isEqualTo(0)
        assertThat(harness.inbox.rows).hasSize(1)
    }

    @Test
    fun `المتبقي من جدول المشاهدة لا من حقل في الكاش يحدد تنبيه المتأخرات`() = runTest {
        val aired = episodeDto(700L, 1, 3, dateDays(-1))
        val harness = Harness(
            initialEpisodes = listOf(
                watchedEpisode(1L, 1, 3), // المسلسل الأول مواكب.
                watchedEpisode(2L, 1, 1),
                watchedEpisode(2L, 1, 2), // المسلسل الثاني متأخر بحلقة.
            ),
            initialUserMedia = listOf(watchedShow(1L), watchedShow(2L)),
            shows = mapOf(
                1L to showSnapshot(1L, lastAired = aired),
                2L to showSnapshot(2L, lastAired = aired.copy(id = 701L)),
            ),
        )

        val summary = harness.engine(now).scan(NotificationPreferences())

        assertThat(summary.discovered).isEqualTo(1)
        assertThat(harness.inbox.rows.map { it.eventKey }).containsExactly("backlog_2_S1E3")
    }

    @Test
    fun `إيقاف نوع الإشعارات يمنع حفظ مسوداته في صندوق الوارد`() = runTest {
        val harness = Harness(
            initialSubscriptions = listOf(subscription(1L)),
            shows = mapOf(
                1L to showSnapshot(1L, lastAired = episodeDto(800L, 1, 3, dateDays(-1))),
            ),
        )
        val episodesOff = NotificationPreferences(
            kinds = defaultKindToggles() + (NotificationKind.NEW_EPISODE to false),
        )

        assertThat(harness.engine(now).scan(episodesOff).discovered).isEqualTo(0)
        assertThat(harness.inbox.rows).isEmpty()

        // مسح منفصل بنفس البيانات: الاشتراك يُهيّأ في المسح الأول بغض النظر عن مفتاح التفضيل.
        val fresh = Harness(
            initialSubscriptions = listOf(subscription(1L)),
            shows = mapOf(
                1L to showSnapshot(1L, lastAired = episodeDto(800L, 1, 3, dateDays(-1))),
            ),
        )
        val episodesOn = NotificationPreferences(
            kinds = defaultKindToggles() + (NotificationKind.NEW_EPISODE to true),
        )
        assertThat(fresh.engine(now).scan(episodesOn).discovered).isEqualTo(1)
        assertThat(fresh.inbox.rows.map { it.eventKey }).containsExactly("episode_1_S1E3")
    }

    @Test
    fun `تعطيل الإشعارات يوقف المسح قبل كتابة أي نقطة تحقق`() = runTest {
        val harness = Harness(initialBadges = listOf(badge("first", now - 1L)))
        val disabled = NotificationPreferences(
            enabled = false,
            kinds = defaultKindToggles() + (NotificationKind.WEEKLY_DIGEST to true),
        )

        val summary = harness.engine(now).scan(disabled)

        assertThat(summary.discovered).isEqualTo(0)
        assertThat(summary.failed).isEqualTo(0)
        assertThat(summary.nextAirAt).isNull()
        assertThat(harness.inbox.rows).isEmpty()
        assertThat(harness.checkpoints.values).isEmpty()
    }

    // ---- أدوات البناء: قيم مشتقة من بيانات ثابتة، بلا ثوابت flow عامة ----

    private companion object {
        const val DAY = 24L * 60 * 60 * 1_000L
        const val TV = "tv"
        const val MOVIE = "movie"

        fun dateDays(offset: Long): String =
            LocalDate.ofInstant(
                Instant.parse("2026-06-01T12:00:00Z"),
                ZoneOffset.UTC,
            ).plusDays(offset).toString()

        fun episodeDto(id: Long, season: Int, number: Int, airDate: String) = TmdbEpisodeToAirDto(
            id = id,
            name = "Episode $season/$number",
            seasonNumber = season,
            episodeNumber = number,
            airDate = airDate,
        )

        fun showSnapshot(
            id: Long,
            lastAired: TmdbEpisodeToAirDto? = null,
            next: TmdbEpisodeToAirDto? = null,
        ) = TmdbShowResponse(
            id = id,
            name = "Show $id",
            posterPath = null,
            numberOfSeasons = 1,
            seasons = listOf(
                TmdbSeasonSummaryDto(
                    id = id,
                    seasonNumber = 1,
                    airDate = dateDays(-60),
                    episodeCount = 10,
                ),
            ),
            lastEpisodeToAir = lastAired,
            nextEpisodeToAir = next,
        )

        fun subscription(
            id: Long,
            primed: Boolean = true,
            lastSeason: Int? = 1,
            lastEpisode: Int? = 2,
            notifyPremieres: Boolean = false,
            notifyUpcoming: Boolean = false,
        ) = NotificationSubscriptionEntity(
            mediaId = id,
            mediaType = TV,
            title = "Show $id",
            posterPath = null,
            createdAt = 0L,
            notifyEpisodes = true,
            notifyPremieres = notifyPremieres,
            notifyUpcoming = notifyUpcoming,
            primed = primed,
            lastSeenSeason = lastSeason,
            lastSeenEpisode = lastEpisode,
        )

        fun watchedEpisode(
            showId: Long,
            season: Int,
            number: Int,
            watchedAt: Long = Instant.parse("2026-06-01T12:00:00Z").toEpochMilli(),
        ) = EpisodeEntity(
            episodeId = showId * 1_000L + season * 100L + number,
            showId = showId,
            mediaType = TV,
            season = season,
            episode = number,
            title = "Watched",
            isWatched = true,
            watchedAt = watchedAt,
            userRating = null,
        )

        fun watchedShow(id: Long) = UserMediaEntity(
            mediaId = id,
            mediaType = TV,
            title = "Show $id",
            posterPath = null,
            backdropPath = null,
            userRating = null,
            review = null,
            isLiked = false,
            isInWatchlist = false,
            isWatched = true,
            watchedAt = Instant.parse("2026-06-01T12:00:00Z").toEpochMilli(),
            createdAt = 0L,
            updatedAt = Instant.parse("2026-06-01T12:00:00Z").toEpochMilli(),
        )

        fun watchedMovie(id: Long, watchedAt: Long) = UserMediaEntity(
            mediaId = id,
            mediaType = MOVIE,
            title = "Movie $id",
            posterPath = null,
            backdropPath = null,
            userRating = null,
            review = null,
            isLiked = false,
            isInWatchlist = false,
            isWatched = true,
            watchedAt = watchedAt,
            createdAt = 0L,
            updatedAt = watchedAt,
        )

        fun favoritePerson(id: Long, seen: String) = FavoritePersonEntity(
            personId = id,
            name = "Actor $id",
            profilePath = null,
            lastCheckedWorkIds = seen,
            addedAt = 0L,
        )

        fun mediaDto(id: Long, title: String, releaseDate: String) = TmdbMediaDto(
            id = id,
            title = title,
            mediaType = MOVIE,
            releaseDate = releaseDate,
        )

        fun personWithCredits(id: Long, vararg credits: TmdbMediaDto) = TmdbPersonResponse(
            id = id,
            name = "Actor $id",
            combinedCredits = TmdbCombinedCredits(cast = credits.toList()),
        )

        fun badge(id: String, unlockedAt: Long) = BadgeEntity(
            badgeId = id,
            tier = "bronze",
            unlockedAt = unlockedAt,
        )
    }

    /** كل الـfakes تتشارك مخزنًا واحدًا لكل DAO، وتُشتق استعلاماتها من صفوفه بعد كل كتابة. */
    private class Harness(
        initialSubscriptions: List<NotificationSubscriptionEntity> = emptyList(),
        initialFavoritePeople: List<FavoritePersonEntity> = emptyList(),
        initialBadges: List<BadgeEntity> = emptyList(),
        initialEpisodes: List<EpisodeEntity> = emptyList(),
        initialUserMedia: List<UserMediaEntity> = emptyList(),
        shows: Map<Long, TmdbShowResponse> = emptyMap(),
        people: Map<Long, TmdbPersonResponse> = emptyMap(),
    ) {
        val inbox = EngineInboxDao()
        val subscriptions = EngineSubscriptionDao(initialSubscriptions)
        val checkpoints = EngineCheckpointDao()
        val favoritePeople = EnginePersonDao(initialFavoritePeople)
        val badges = EngineBadgeDao(initialBadges)
        val episodes = EngineEpisodeDao(initialEpisodes)
        val userMedia = EngineUserMediaDao(initialUserMedia)
        val people: MutableMap<Long, TmdbPersonResponse> = people.toMutableMap()

        private val tmdb = EngineTmdbApi(shows.toMutableMap(), this.people)

        var transactions = FlagTransactionRunner()
            set(value) {
                field = value
                inbox.inTransaction = { value.inTransaction }
                subscriptions.inTransaction = { value.inTransaction }
            }

        init {
            inbox.inTransaction = { transactions.inTransaction }
            subscriptions.inTransaction = { transactions.inTransaction }
        }

        fun engine(at: Long) = NotificationEngine(
            inboxDao = inbox,
            subscriptionDao = subscriptions,
            checkpointDao = checkpoints,
            favoritePersonDao = favoritePeople,
            badgeDao = badges,
            episodeDao = episodes,
            userMediaDao = userMedia,
            tmdbApi = tmdb,
            text = FakeNotificationText,
            clock = Clock.fixed(Instant.ofEpochMilli(at), ZoneOffset.UTC),
            transactionRunner = transactions,
        )
    }
}

private fun engineUnused(): Nothing = error("not exercised by NotificationEngine")

/** Runs the block inline while raising a flag the fakes read at each write. */
private class FlagTransactionRunner : TransactionRunner {
    var inTransaction = false
    var runs = 0

    override suspend fun run(block: suspend () -> Unit) {
        runs++
        inTransaction = true
        try {
            block()
        } finally {
            inTransaction = false
        }
    }
}

/** يحاكي `OnConflictStrategy.IGNORE` والفهرس الفريد على eventKey. */
private class EngineInboxDao : NotificationInboxDao {
    val rows = mutableListOf<NotificationInboxEntity>()
    var inTransaction: () -> Boolean = { false }
    val writeStates = mutableListOf<Pair<String, Boolean>>()

    override suspend fun insert(entity: NotificationInboxEntity): Long {
        writeStates += "insert" to inTransaction()
        if (rows.any { it.eventKey == entity.eventKey }) return -1L
        val stored = entity.copy(id = (rows.maxOfOrNull { it.id } ?: 0L) + 1L)
        rows += stored
        return stored.id
    }

    override suspend fun deleteOlderThan(cutoff: Long) {
        rows.removeAll { it.createdAt < cutoff }
    }

    override suspend fun findByEventKey(eventKey: String): NotificationInboxEntity? =
        rows.firstOrNull { it.eventKey == eventKey }

    override fun observeInbox(now: Long, limit: Int): Flow<List<NotificationInboxEntity>> = engineUnused()
    override fun observeUnreadCount(now: Long): Flow<Int> = engineUnused()
    override fun observeUnreadCountsByKind(now: Long): Flow<List<NotificationKindCount>> = engineUnused()
    override fun search(pattern: String, now: Long, limit: Int): Flow<List<NotificationInboxEntity>> =
        engineUnused()
    override suspend fun pendingForDelivery(since: Long, now: Long): List<NotificationInboxEntity> = engineUnused()
    override suspend fun deliveredSince(since: Long): Int = engineUnused()
    override suspend fun get(id: Long): NotificationInboxEntity? = engineUnused()
    override suspend fun markRead(id: Long, at: Long) = engineUnused()
    override suspend fun markUnread(id: Long) = engineUnused()
    override suspend fun markAllRead(at: Long) = engineUnused()
    override suspend fun snooze(id: Long, until: Long) = engineUnused()
    override suspend fun markDelivered(ids: List<Long>, at: Long) = engineUnused()
    override suspend fun delete(id: Long) = engineUnused()
    override suspend fun deleteAll() = engineUnused()
}

private class EngineSubscriptionDao(initial: List<NotificationSubscriptionEntity>) : NotificationSubscriptionDao {
    val rows = initial.toMutableList()
    var inTransaction: () -> Boolean = { false }
    val writeStates = mutableListOf<Pair<String, Boolean>>()

    override suspend fun all(): List<NotificationSubscriptionEntity> = rows.toList()

    override suspend fun upsert(entity: NotificationSubscriptionEntity) {
        writeStates += "upsert" to inTransaction()
        rows.removeAll { it.mediaId == entity.mediaId && it.mediaType == entity.mediaType }
        rows += entity
    }

    override fun observeAll(): Flow<List<NotificationSubscriptionEntity>> = engineUnused()
    override suspend fun get(mediaId: Long, mediaType: String): NotificationSubscriptionEntity? = engineUnused()
    override fun observeForMedia(
        mediaId: Long,
        mediaType: String,
    ): Flow<NotificationSubscriptionEntity?> = engineUnused()
    override fun observeCount(): Flow<Int> = engineUnused()
    override suspend fun setSubscriptionEnabled(mediaId: Long, mediaType: String, enabled: Boolean) =
        engineUnused()
    override suspend fun remove(mediaId: Long, mediaType: String) = engineUnused()
}

internal class EngineCheckpointDao : NotificationCheckpointDao {
    val values = mutableMapOf<String, String>()

    override suspend fun get(key: String): String? = values[key]

    override suspend fun put(entity: NotificationCheckpointEntity) {
        values[entity.key] = entity.value
    }

    override suspend fun delete(key: String) {
        values.remove(key)
    }
}

internal class EnginePersonDao(initial: List<FavoritePersonEntity>) : FavoritePersonDao {
    private val state = MutableStateFlow(initial.toList())
    val rows: List<FavoritePersonEntity> get() = state.value

    override suspend fun all(): List<FavoritePersonEntity> = state.value

    override suspend fun setCheckedWorks(personId: Long, workIds: String) {
        state.value = state.value.map { row ->
            if (row.personId == personId) row.copy(lastCheckedWorkIds = workIds) else row
        }
    }

    override fun observeAll(): Flow<List<FavoritePersonEntity>> = state
    override fun observe(personId: Long): Flow<FavoritePersonEntity?> =
        state.map { rows -> rows.firstOrNull { it.personId == personId } }
    override suspend fun upsert(entity: FavoritePersonEntity) = engineUnused()
    override fun observeCount(): Flow<Int> = engineUnused()
    override suspend fun remove(personId: Long) = engineUnused()
}

internal class EngineBadgeDao(initial: List<BadgeEntity>) : BadgeDao {
    private val state = MutableStateFlow(initial.toList())

    override fun observeAll(): Flow<List<BadgeEntity>> = state

    override suspend fun upsert(entity: BadgeEntity) {
        state.value = state.value.filterNot { it.badgeId == entity.badgeId } + entity
    }

    override suspend fun insertAll(badges: List<BadgeEntity>) {
        state.value = (state.value + badges).distinctBy { it.badgeId }
    }

    override fun observeCount(): Flow<Int> = state.map { it.size }
    override fun observeIds(): Flow<List<String>> = state.map { rows -> rows.map { it.badgeId } }
    override suspend fun get(badgeId: String): BadgeEntity? = state.value.firstOrNull { it.badgeId == badgeId }
}

internal class EngineEpisodeDao(initial: List<EpisodeEntity>) : EpisodeDao {
    override suspend fun tasteSummary(): List<EpisodeTasteProjection> = emptyList()
    private val state = MutableStateFlow(initial.toList())

    fun upsert(entity: EpisodeEntity) {
        state.value = state.value.filterNot {
            it.showId == entity.showId && it.mediaType == entity.mediaType &&
                it.season == entity.season && it.episode == entity.episode
        } + entity
    }

    override suspend fun watchedFor(showId: Long): List<EpisodeEntity> =
        state.value.filter { it.showId == showId && it.isWatched }

    override fun observeWatched(): Flow<List<EpisodeEntity>> =
        state.map { rows -> rows.filter { it.isWatched } }

    override suspend fun countWatchedSince(since: Long): Int =
        state.value.count { it.isWatched && (it.watchedAt ?: Long.MIN_VALUE) >= since }

    override fun observeForShow(showId: Long): Flow<List<EpisodeEntity>> =
        state.map { rows -> rows.filter { it.showId == showId } }
    override suspend fun allForShow(showId: Long, mediaType: String): List<EpisodeEntity> =
        state.value.filter { it.showId == showId && it.mediaType == mediaType }
    override suspend fun allWithUserData(): List<EpisodeEntity> = state.value
    override suspend fun missingArtwork(limit: Int): List<EpisodeEntity> = engineUnused()
    override fun observeRated(): Flow<List<EpisodeEntity>> = engineUnused()
    override fun observeRatedCount(mediaType: String?): Flow<Int> = engineUnused()
    override suspend fun get(
        showId: Long,
        mediaType: String,
        season: Int,
        episode: Int,
    ): EpisodeEntity? = engineUnused()
    override suspend fun upsertAll(shown: List<EpisodeEntity>) = engineUnused()
    override suspend fun countWatched(showId: Long): Int = engineUnused()
    override fun observeWatchedCount(mediaType: String?): Flow<Int> = engineUnused()
    override fun observeWatchedShowsCount(): Flow<Int> = engineUnused()
    override fun observeLikedCount(mediaType: String?): Flow<Int> = engineUnused()
    override fun observeCompletedSeasonsCount(mediaType: String?): Flow<Int> = engineUnused()
}

internal class EngineUserMediaDao(initial: List<UserMediaEntity>) : UserMediaDao {
    private val state = MutableStateFlow(initial.toList())

    fun put(entity: UserMediaEntity) {
        state.value = state.value.filterNot {
            it.mediaId == entity.mediaId && it.mediaType == entity.mediaType
        } + entity
    }

    override fun observeWatched(mediaType: String): Flow<List<UserMediaEntity>> =
        state.map { rows -> rows.filter { it.isWatched && it.mediaType == mediaType } }

    override suspend fun countWatchedMoviesSince(since: Long): Int =
        state.value.count { it.isWatched && it.mediaType == "movie" && (it.watchedAt ?: Long.MIN_VALUE) >= since }

    override fun observeByType(mediaType: String): Flow<List<UserMediaEntity>> = engineUnused()
    override fun observeWatchlist(mediaType: String): Flow<List<UserMediaEntity>> = engineUnused()
    override fun observeWatchlistAll(): Flow<List<UserMediaEntity>> = engineUnused()
    override fun observeWatchedAll(): Flow<List<UserMediaEntity>> = engineUnused()
    override fun observeRated(): Flow<List<UserMediaEntity>> = engineUnused()
    override fun observeLiked(): Flow<List<UserMediaEntity>> = engineUnused()
    override fun observeAllRows(): Flow<List<UserMediaEntity>> = state
    override suspend fun get(mediaId: Long, mediaType: String): UserMediaEntity? = engineUnused()
    override fun observe(mediaId: Long, mediaType: String): Flow<UserMediaEntity?> = engineUnused()
    override suspend fun upsert(entity: UserMediaEntity) = engineUnused()
    override suspend fun staleForLanguage(language: String, limit: Int): List<UserMediaEntity> = engineUnused()
    override suspend fun updateLocalized(
        mediaId: Long,
        mediaType: String,
        title: String,
        posterPath: String?,
        backdropPath: String?,
        language: String,
        releaseDate: String?,
        runtimeMinutes: Int?,
    ) = engineUnused()
    override suspend fun delete(mediaId: Long, mediaType: String) = engineUnused()
    override fun observeRatedCount(mediaType: String?): Flow<Int> = engineUnused()
    override fun observeWatchlistCount(mediaType: String?): Flow<Int> = engineUnused()
    override fun observeWatchedCount(mediaType: String?): Flow<Int> = engineUnused()
    override fun observeLikedCount(mediaType: String?): Flow<Int> = engineUnused()
    override fun observeWatchedMovieCount(): Flow<Int> = engineUnused()
    override fun observeWatchedSeriesCount(): Flow<Int> = engineUnused()
    override fun observeProfileCounts(): Flow<ProfileCounts> = engineUnused()
    override fun observePerfectRatedCount(scale: Double): Flow<Int> = engineUnused()
    override fun observeLowRatingCount(): Flow<Int> = engineUnused()
    override fun observeClassicMovieCount(before: String): Flow<Int> = engineUnused()
    override suspend fun insertReplace(entity: UserMediaEntity) = engineUnused()
}

internal class EngineTmdbApi(
    private val shows: MutableMap<Long, TmdbShowResponse>,
    private val people: MutableMap<Long, TmdbPersonResponse>,
) : TmdbApi {

    override suspend fun show(id: Long, language: String, appendToResponse: String): TmdbShowResponse =
        shows[id] ?: error("no show fixture for $id")

    override suspend fun person(
        personId: Long,
        language: String,
        appendToResponse: String,
    ): TmdbPersonResponse = people[personId] ?: error("no person fixture for $personId")

    override suspend fun trendingMovies(language: String, page: Int): TmdbPagedResponse = engineUnused()
    override suspend fun trendingSeries(language: String, page: Int): TmdbPagedResponse = engineUnused()
    override suspend fun discover(
        kind: String,
        language: String,
        page: Int,
        sortBy: String,
        withGenres: String?,
        withoutGenres: String?,
        providers: String?,
        watchRegion: String?,
        monetization: String?,
        releaseYear: Int?,
        airYear: Int?,
        releaseDateGte: String?,
        firstAirDateGte: String?,
        voteCount: Int?,
    ): TmdbPagedResponse = engineUnused()
    override suspend fun nowPlayingMovies(language: String, page: Int): TmdbPagedResponse = engineUnused()
    override suspend fun upcomingMovies(language: String, page: Int): TmdbPagedResponse = engineUnused()
    override suspend fun airingTodaySeries(language: String, page: Int): TmdbPagedResponse = engineUnused()
    override suspend fun onTheAirSeries(language: String, page: Int): TmdbPagedResponse = engineUnused()
    override suspend fun genres(kind: String, language: String): TmdbGenreListResponse = engineUnused()
    override suspend fun watchProviders(
        kind: String,
        language: String,
        watchRegion: String,
    ): TmdbWatchProvidersResponse = engineUnused()
    override suspend fun searchMulti(
        query: String,
        language: String,
        page: Int,
        includeAdult: Boolean,
    ): TmdbPagedResponse = engineUnused()
    override suspend fun movieImages(id: Long, languages: String): TmdbImagesDto = engineUnused()
    override suspend fun tvImages(id: Long, languages: String): TmdbImagesDto = engineUnused()
    override suspend fun seasonImages(id: Long, season: Int, languages: String): TmdbImagesDto = engineUnused()
    override suspend fun episodeImages(
        id: Long,
        season: Int,
        episode: Int,
        languages: String,
    ): TmdbImagesDto = engineUnused()
    override suspend fun personImages(id: Long): TmdbImagesDto = engineUnused()
    override suspend fun externalIds(kind: String, id: Long): TmdbExternalIdsDto = engineUnused()
    override suspend fun episodeExternalIds(id: Long, season: Int, episode: Int): TmdbExternalIdsDto = engineUnused()
    override suspend fun details(
        kind: String,
        id: Long,
        language: String,
        appendToResponse: String,
        includeImageLanguage: String,
        includeVideoLanguage: String,
    ): TmdbDetailsResponse = engineUnused()
    override suspend fun titleArt(
        kind: String,
        id: Long,
        language: String,
        appendToResponse: String,
        includeImageLanguage: String,
    ): TmdbDetailsResponse = engineUnused()
    override suspend fun season(id: Long, season: Int, language: String): TmdbSeasonResponse = engineUnused()
    override suspend fun recommendations(
        kind: String,
        id: Long,
        language: String,
        page: Int,
    ): TmdbPagedResponse = engineUnused()
    override suspend fun reviews(kind: String, id: Long, language: String, page: Int): TmdbReviewsDto = engineUnused()
    override suspend fun titleWatchProviders(kind: String, id: Long): TmdbTitleWatchProvidersResponse = engineUnused()
}
