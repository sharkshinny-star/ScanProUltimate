package com.example.scanpro.core.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F887: a strip draws one page at a time and only pages that are on screen, so it does not hold up the page being read. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi")
class PageThumbStripDrawsTest {
    @get:Rule val rule = createComposeRule()

    private val asked = CopyOnWriteArrayList<Int>()
    private val atOnce = AtomicInteger()
    private var most = 0

    private fun strip(gate: CompletableDeferred<Unit>) = rule.setContent {
        ScanProTheme(themeMode = ThemeMode.LIGHT) {
            Box(Modifier.width(340.dp)) {
                PageThumbStrip(pageCount = 200, currentPage = 0, onJump = {}, cacheKey = "pdf", thumbnail = { page ->
                    asked += page
                    synchronized(atOnce) { most = maxOf(most, atOnce.incrementAndGet()) }
                    // Also when it is dropped half-way.
                    try { gate.await() } finally { atOnce.decrementAndGet() }
                    Bitmap.createBitmap(4, 6, Bitmap.Config.ARGB_8888)
                })
            }
        }
    }

    @Test fun pagesScrolledPastAreNeverDrawn() {
        val gate = CompletableDeferred<Unit>()
        strip(gate)
        rule.waitUntil(10_000) { asked.isNotEmpty() }
        assertEquals("the others wait for the first", listOf(0), asked.toList())
        rule.onNode(hasScrollToIndexAction()).performScrollToIndex(100)
        rule.waitForIdle()
        gate.complete(Unit)
        rule.waitUntil(10_000) { asked.size > 5 && atOnce.get() == 0 }
        rule.waitForIdle()
        assertEquals("one at a time", 1, most)
        // The edge of page 99 still shows in the strip's own margin.
        assertTrue("only the first page and those on screen now: $asked", asked.drop(1).all { it >= 99 })
    }
}
