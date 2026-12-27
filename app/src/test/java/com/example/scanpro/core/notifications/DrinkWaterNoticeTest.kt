package com.example.scanpro.core.notifications

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.data.SettingsStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The drink-water notice (owner, 2026-12-10): photos for the time of day and three buttons; nothing is counted. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class DrinkWaterNoticeTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test fun theNoticeShowsPicturesAndThreeButtons() = runBlocking {
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val settings = SettingsStore(context)
        settings.setHydrationReminders(true)
        AppNotifications(context, settings).drinkWater(HydrationSchedule.Wording.MIDDAY)
        val manager = context.getSystemService(NotificationManager::class.java)
        val posted = shadowOf(manager).allNotifications.single()
        val extras = posted.extras
        assertEquals(3, posted.actions.size)
        assertEquals(listOf("I drank", "In 30 min", "Skip"), posted.actions.map { it.title.toString() })
        assertEquals("no progress bar: nothing is counted", 0, extras.getInt(NotificationCompat.EXTRA_PROGRESS_MAX))
        assertNotNull("a picture when expanded", extras.get(NotificationCompat.EXTRA_PICTURE) ?: extras.get("android.pictureIcon"))
        assertNotNull("a small picture", posted.getLargeIcon())
        assertTrue("water blue accent", posted.color != 0)
    }

    private fun posted(wording: HydrationSchedule.Wording, turn: Int): Pair<String, String> = runBlocking {
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val settings = SettingsStore(context)
        settings.setHydrationReminders(true)
        AppNotifications(context, settings).drinkWater(wording, turn)
        val extras = shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications.single().extras
        extras.getCharSequence(NotificationCompat.EXTRA_TITLE).toString() to extras.getCharSequence(NotificationCompat.EXTRA_TEXT).toString()
    }

    @Test fun theDayStartsWithWarmWaterAndTheTextsTakeTurns() {
        val texts = (0..2).map { posted(HydrationSchedule.Wording.FIRST, it).second }
        assertEquals(3, texts.distinct().size)
        texts.forEach { assertTrue(it, it.contains("warm water", ignoreCase = true)) }
        assertEquals("the first again", texts[0], posted(HydrationSchedule.Wording.FIRST, 3).second)
    }

    @Test @Config(qualifiers = "te") fun theReminderIsInTelugu() {
        val telugu = Regex("[\\u0C00-\\u0C7F]")
        for (wording in HydrationSchedule.Wording.entries) for (turn in 0..2) {
            val (title, text) = posted(wording, turn)
            assertTrue(title, telugu.containsMatchIn(title))
            assertTrue(text, telugu.containsMatchIn(text) && !Regex("[A-Za-z]").containsMatchIn(text))
        }
        assertTrue(posted(HydrationSchedule.Wording.FIRST, 0).second.contains("గోరువెచ్చని"))
    }
}
