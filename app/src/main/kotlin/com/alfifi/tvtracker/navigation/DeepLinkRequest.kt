package com.alfifi.tvtracker.navigation

/**
 * A link handed to the activity by a tap.
 *
 * [token] distinguishes two deliveries of the same link so a warm start can navigate again; the
 * initial intent uses 0.
 */
data class DeepLinkRequest(val uri: String, val token: Long = 0L)
