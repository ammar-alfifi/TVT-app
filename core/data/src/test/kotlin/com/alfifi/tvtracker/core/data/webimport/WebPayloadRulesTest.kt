package com.alfifi.tvtracker.core.data.webimport

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Pins the web's backup rules (`tvt-web/js/database.js:626-648`) as a constant.
 *
 * The list is duplicated here on purpose: if the web grows or drops a fragment, this test fails and
 * someone reads the new source line by line. A shared constant would have drifted silently.
 */
class WebPayloadRulesTest {

    @Test
    fun `the exclusion list matches the web source in order`() {
        assertThat(WebPayloadRules.EXCLUDED_FRAGMENTS).containsExactly(
            "movie_details_",
            "series_details_",
            "episode_details_",
            "season_details_",
            "person_details_",
            "person_movie_details_",
            "series_summary_",
            "omdb_",
            "omdb_v2_",
            "cached_",
            "search_results_",
            "sync_code",
            "profile_data_changed",
            "profile_last_type",
            "profile_last_tab",
            "find_imdb_",
            "person_series_details_",
            "google_access_token",
            "google_token_expiration",
            "gd_access_token",
            "gd_backup_file_id",
            "badges_last_check",
        ).inOrder()
    }

    @Test
    fun `exclusion is substring, not prefix`() {
        // `key.startsWith(p) || key.includes(p)` is what the web runs; a prefix-only port would
        // upload `my_omdb_cache` and would refuse to upload nothing else.
        assertThat(WebPayloadRules.isExcluded("my_omdb_cache")).isTrue()
        assertThat(WebPayloadRules.isExcluded("omdb_v2_603")).isTrue()
        assertThat(WebPayloadRules.isExcluded("legacy_sync_code")).isTrue()
        assertThat(WebPayloadRules.isExcluded("theme")).isFalse()
        assertThat(WebPayloadRules.isExcluded("cloud_username")).isFalse()
    }

    @Test
    fun `a payload of preferences only is not restorable`() {
        assertThat(
            WebPayloadRules.hasRestorableData(
                listOf("theme", "animationsEnabled", "personalRatingScale", "cloud_username"),
            ),
        ).isFalse()
        assertThat(WebPayloadRules.hasRestorableData(listOf("theme", "customTabs"))).isTrue()
    }

    @Test
    fun `modelled keys are the ones the codec rebuilds`() {
        listOf(
            "customTabs",
            "customTabItems_l1",
            "personalRating_l1_movie:603",
            "personalRatingScale",
            "favorite_people",
            "notification_subscriptions",
            "episodeProgress",
            "titleRatingDates",
            "smartLists",
            "mlate",
            "tvlate",
            "listPoster_l1_movie:603",
            "moviePoster_603",
            "rating_tv_1396",
            "watched_date_tv_1396",
        ).forEach { key ->
            assertThat(WebPayloadRules.isModelled(key)).isTrue()
        }
        listOf("theme", "unlocked_badges", "_profile", "cloud_username").forEach { key ->
            assertThat(WebPayloadRules.isModelled(key)).isFalse()
        }
    }
}
