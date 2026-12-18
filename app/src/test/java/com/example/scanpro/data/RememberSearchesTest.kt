package com.example.scanpro.data

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** H24: "Remember searches" is on by default; off stores nothing and clears what was there. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RememberSearchesTest {
    private val store = SettingsStore(ApplicationProvider.getApplicationContext<Application>())

    @Test fun onByDefaultAndStoresSearches() = runBlocking {
        assertTrue(store.rememberSearches.first())
        store.recordSearch("invoice")
        assertEquals(listOf("invoice"), store.recentSearches.first())
    }

    @Test fun offStoresNothingAndClearsTheExisting() = runBlocking {
        store.recordSearch("receipt")
        store.setRememberSearches(false)
        assertTrue("existing searches cleared", store.recentSearches.first().isEmpty())
        store.recordSearch("passport")
        assertTrue("nothing stored while off", store.recentSearches.first().isEmpty())
        store.setRememberSearches(true)
        store.recordSearch("passport")
        assertEquals(listOf("passport"), store.recentSearches.first())
    }
}
