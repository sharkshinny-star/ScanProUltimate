package com.example.scanpro.feature.document

import android.app.Activity
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** R95 (5): a PDF rebuilt while the phone turned goes to the screen showing now, never to a closed one. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReadyTargetTest {
    @Test fun afterATurnTheNewScreenGetsIt() {
        val old = Robolectric.buildActivity(Activity::class.java).setup()
        val new = Robolectric.buildActivity(Activity::class.java).setup().get()
        old.pause().stop().destroy()
        assertSame(new, readyTarget(new, old.get()))
    }

    @Test fun withNoScreenShowingTheAskingScreenGetsItWhileOpen() {
        val asking = Robolectric.buildActivity(Activity::class.java).setup().get()
        assertSame(asking, readyTarget(null, asking))
    }

    @Test fun aClosedScreenNeverGetsIt() {
        val asking = Robolectric.buildActivity(Activity::class.java).setup()
        asking.pause().stop().destroy()
        assertNull(readyTarget(null, asking.get()))
    }
}
