package com.example.scanpro.core.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import java.io.Closeable
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The shared preview helper: opens off the main thread, closes off it on dispose or a new key, reports a failed open. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RememberPdfPreviewSessionTest {
    @get:Rule val rule = createComposeRule()

    private class Fake(val id: Int) : Closeable {
        val closed = CountDownLatch(1)
        @Volatile var closedOnMain = false
        override fun close() {
            closedOnMain = android.os.Looper.myLooper() == android.os.Looper.getMainLooper()
            closed.countDown()
        }
    }

    private val made = CopyOnWriteArrayList<Fake>()
    private val open: suspend (Int) -> Fake = { key ->
        check(key >= 0) { "cannot open" }
        Fake(key).also { made += it }
    }

    @Test
    fun opensThenClosesOffTheMainThreadOnDispose() {
        var show by mutableStateOf(true)
        var seen: Fake? = null
        rule.setContent {
            if (show) {
                val session by rememberOpenedCloseable(1, {}, open)
                seen = session
            }
        }
        rule.waitUntil(5_000) { seen != null }
        assertEquals(1, seen!!.id)
        show = false
        rule.waitForIdle()
        assertTrue(made[0].closed.await(5, TimeUnit.SECONDS))
        assertTrue(!made[0].closedOnMain)
    }

    @Test
    fun aNewKeyClosesTheOldSessionAndOpensAnother() {
        var key by mutableIntStateOf(1)
        var seen: Fake? = null
        rule.setContent {
            val session by rememberOpenedCloseable(key, {}, open)
            seen = session
        }
        rule.waitUntil(5_000) { seen?.id == 1 }
        // Changed inside the test rule's idle hook, so Compose sees the write and recomposes.
        key = 2
        rule.waitForIdle()
        rule.waitUntil(5_000) { seen?.id == 2 }
        assertTrue(made[0].closed.await(5, TimeUnit.SECONDS))
        assertEquals(1L, made[1].closed.count)
    }

    @Test
    fun aFailedOpenGivesNullAndReportsIt() {
        var failures = 0
        var seen: Fake? = null
        rule.setContent {
            val session by rememberOpenedCloseable(-1, { failures++ }, open)
            seen = session
        }
        rule.waitUntil(5_000) { failures == 1 }
        assertNull(seen)
    }

    /** Crop PDF pages, seen on a phone: the first pages were asked for before the file had opened and stayed grey for good. */
    @Test
    fun aPageAskedForBeforeTheFileIsOpenWaitsForIt() {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        var drawn: Int? = null
        rule.setContent {
            val session by rememberOpenedCloseable(7, {}) { key: Int -> gate.await(); Fake(key) }
            androidx.compose.runtime.LaunchedEffect(Unit) { drawn = awaitOpened({ session }, { false })?.id }
        }
        rule.waitForIdle()
        assertEquals("nothing to show yet, and no giving up", null, drawn)
        gate.complete(Unit)
        rule.waitUntil(5_000) { drawn == 7 }
    }

    @Test
    fun aFileThatCannotBeOpenedEndsTheWait() {
        var asked = false
        var result: Fake? = Fake(0)
        rule.setContent {
            var failed by androidx.compose.runtime.remember { mutableStateOf(false) }
            val session by rememberOpenedCloseable(-1, { failed = true }, open)
            androidx.compose.runtime.LaunchedEffect(Unit) { result = awaitOpened({ session }, { failed }); asked = true }
        }
        rule.waitUntil(5_000) { asked }
        assertEquals(null, result)
    }

    /** F962: opening reads a file and does not notice that its screen has gone; what it opened must be closed all the same. */
    @Test
    fun aFileStillOpeningWhenTheScreenIsLeftIsClosedToo() {
        val begun = CountDownLatch(1)
        val goOn = CountDownLatch(1)
        var show by mutableStateOf(true)
        rule.setContent {
            if (show) rememberOpenedCloseable(3, {}) { key: Int ->
                begun.countDown(); goOn.await(5, TimeUnit.SECONDS)
                Fake(key).also { made += it }
            }
        }
        rule.waitUntil(5_000) { begun.count == 0L }
        show = false
        rule.waitForIdle()
        goOn.countDown()
        rule.waitUntil(5_000) { made.isNotEmpty() }
        // Waited for by the rule: the closing starts on the main thread, which must not be held up here.
        rule.waitUntil(5_000) { made[0].closed.count == 0L }
    }
}
