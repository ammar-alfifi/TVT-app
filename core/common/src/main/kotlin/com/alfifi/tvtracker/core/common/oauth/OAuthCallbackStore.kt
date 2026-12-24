package com.alfifi.tvtracker.core.common.oauth

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * One-slot handoff for the OAuth redirect delivered to the singleTop Activity. MainActivity
 * writes the callback URI here (and routes the user back to the account screen); the account
 * ViewModel consumes and exchanges it for tokens. No token is ever kept here after consumption.
 */
object OAuthCallbackStore {

    private val pending = MutableStateFlow<String?>(null)
    val callback: StateFlow<String?> = pending

    fun deliver(uri: String) {
        pending.value = uri
    }

    fun consume() {
        pending.value = null
    }
}
