package com.example.scanpro.feature.settings

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * A page of Settings another part of the app wants open (a notice about a failed scheduled backup opens Backup). The
 * Settings screen takes the request once and clears it, so going back does not open the page again.
 */
internal object SettingsDeepLink {
    private val requested = MutableStateFlow<SettingsPage?>(null)
    val pending: StateFlow<SettingsPage?> = requested.asStateFlow()

    fun open(page: SettingsPage) { requested.value = page }
    fun clear(page: SettingsPage) { requested.compareAndSet(page, null) }
}
