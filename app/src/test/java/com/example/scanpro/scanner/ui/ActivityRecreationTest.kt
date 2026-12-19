package com.example.scanpro.scanner.ui

import android.app.Application
import androidx.activity.ComponentActivity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Review M1: telling the system destroying the activity apart from a real leave. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ActivityRecreationTest {
    @Test
    fun `destroyed by the system without finishing keeps the session`() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().destroy().get()
        assertTrue(activityDestroyedWithoutFinishing(activity))
    }

    @Test
    fun `a finished activity, a live one and no activity are real leaves`() {
        val finished = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        finished.finish()
        assertFalse(activityDestroyedWithoutFinishing(finished))
        val live = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        assertFalse("an entry popped while the activity lives", activityDestroyedWithoutFinishing(live))
        assertFalse(activityDestroyedWithoutFinishing(null))
    }
}
