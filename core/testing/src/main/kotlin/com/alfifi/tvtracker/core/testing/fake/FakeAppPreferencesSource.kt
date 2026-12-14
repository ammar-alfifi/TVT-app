package com.alfifi.tvtracker.core.testing.fake

import com.alfifi.tvtracker.core.common.preference.AppPreferences
import com.alfifi.tvtracker.core.common.preference.AppPreferencesSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * In-memory [AppPreferencesSource] shared by the ViewModel tests.
 *
 * [values] is exposed (as the details/library copies did) so a test can push a new preference
 * set mid-flight; tests that only need the default read [preferences] and never touch it.
 */
class FakeAppPreferencesSource(
    initial: AppPreferences = AppPreferences(),
) : AppPreferencesSource {

    val values = MutableStateFlow(initial)

    override val preferences: Flow<AppPreferences> = values
}
