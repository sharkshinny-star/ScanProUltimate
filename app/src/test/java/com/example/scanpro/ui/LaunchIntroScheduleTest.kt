package com.example.scanpro.ui

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.time.LocalDate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The launch animation plays on the first start after an install or update, and on the first start of each day. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LaunchIntroScheduleTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before fun clear() { context.getSharedPreferences("launch_intro", Context.MODE_PRIVATE).edit().clear().commit() }

    @Test fun theRule() {
        assertTrue("new install", LaunchIntroSchedule.isDue(-1, 7, Long.MIN_VALUE, 100))
        assertTrue("update", LaunchIntroSchedule.isDue(6, 7, 100, 100))
        assertTrue("new day", LaunchIntroSchedule.isDue(7, 7, 99, 100))
        assertFalse("same version, same day", LaunchIntroSchedule.isDue(7, 7, 100, 100))
    }

    @Test fun playsOncePerDay() {
        val day = LocalDate.of(2026, 12, 17)
        assertTrue(LaunchIntroSchedule.consumeIfDue(context, day))
        assertFalse(LaunchIntroSchedule.consumeIfDue(context, day))
        assertFalse(LaunchIntroSchedule.consumeIfDue(context, day))
        assertTrue(LaunchIntroSchedule.consumeIfDue(context, day.plusDays(1)))
    }
}
