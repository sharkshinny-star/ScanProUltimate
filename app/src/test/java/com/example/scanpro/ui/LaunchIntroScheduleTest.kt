package com.example.scanpro.ui

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.util.TimeZone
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
        val morning = 1_797_500_000_000L
        assertTrue(LaunchIntroSchedule.consumeIfDue(context, morning))
        assertFalse(LaunchIntroSchedule.consumeIfDue(context, morning + 60_000))
        assertFalse(LaunchIntroSchedule.consumeIfDue(context, morning + 3_600_000))
        assertTrue(LaunchIntroSchedule.consumeIfDue(context, morning + 86_400_000))
    }

    @Test fun theDayFollowsTheLocalClock() {
        val india = TimeZone.getTimeZone("Asia/Kolkata")
        // 2026-12-17 23:00 and 2026-12-18 01:00 in India are different days, though the same UTC day.
        val lateEvening = 1_797_528_600_000L
        assertTrue(LaunchIntroSchedule.localDay(lateEvening, india) + 1 == LaunchIntroSchedule.localDay(lateEvening + 7_200_000, india))
    }
}
