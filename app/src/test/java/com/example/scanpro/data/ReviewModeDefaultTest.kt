package com.example.scanpro.data

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.model.ReviewMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Owner's decision 2026-12-17: "Check pages before saving" starts on Always; a value the person chose is kept. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ReviewModeDefaultTest {
    private val context: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun theDefaultIsAlwaysAndAChosenValueIsKept() = runBlocking {
        val store = SettingsStore(context)
        assertEquals(ReviewMode.ALWAYS, store.reviewMode.first())
        store.setReviewMode(ReviewMode.WHEN_NEEDED)
        assertEquals(ReviewMode.WHEN_NEEDED, store.reviewMode.first())
        store.setReviewMode(ReviewMode.NEVER)
        assertEquals(ReviewMode.NEVER, store.reviewMode.first())
    }
}
