package com.example.scanpro.feature.tools

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val DAY = 24L * 60 * 60 * 1000

/** The scoring of Most used: decay, ties, filling, pins and merged ids. Plain JVM, no Android. */
class MostUsedScoringTest {
    private val now = 1_000_000_000_000L
    private fun e(score: Double, daysAgo: Long = 0) = MostUsed.Entry(score, now - daysAgo * DAY)
    private fun pick(usage: Map<String, MostUsed.Entry>, pins: List<String> = emptyList(), popular: List<String> = MostUsed.POPULAR_PDF, slots: Int = 6, aliases: Map<String, String> = MostUsed.ALIASES) =
        MostUsed.pick(pins, usage, popular, now, slots, aliases)

    @Test fun aNewUserGetsThePopularListInOrder() {
        assertEquals(MostUsed.POPULAR_PDF, pick(emptyMap()))
    }

    @Test fun scoreHalvesEveryThirtyDays() {
        assertEquals(0.5, MostUsed.decayed(e(1.0, 30), now), 1e-9)
        assertEquals(0.25, MostUsed.decayed(e(1.0, 60), now), 1e-9)
    }

    @Test fun recentUseBeatsOlderHeavierUse() {
        // 4 runs 90 days ago (0.5) against 1 run today (1.0).
        val out = pick(mapOf("ocr" to e(4.0, 90), "protect" to e(1.0)))
        assertEquals(listOf("protect", "ocr"), out.take(2))
    }

    @Test fun usedToolsComeFirstThenPopularToolsFillTheRest() {
        val out = pick(mapOf("ocr" to e(3.0), "protect" to e(2.0)))
        assertEquals(listOf("ocr", "protect", "merge", "compress", "edit_pdf", "sign"), out)
    }

    @Test fun equalScoresAreBrokenByPopularOrderThenName() {
        val out = pick(mapOf("zeta" to e(1.0), "split" to e(1.0), "merge" to e(1.0), "alpha" to e(1.0)))
        assertEquals(listOf("merge", "split", "alpha", "zeta"), out.take(4))
    }

    @Test fun nearlyForgottenToolsDropOut() {
        val out = pick(mapOf("ocr" to e(1.0, 365)))
        assertEquals(MostUsed.POPULAR_PDF, out)
    }

    @Test fun mergedIdsCountTogether() {
        val aliases = mapOf("watermark" to "add_image")
        val out = pick(mapOf("watermark" to e(1.0), "add_image" to e(1.0), "ocr" to e(1.5)), aliases = aliases)
        assertEquals(listOf("add_image", "ocr"), out.take(2))
        val recorded = MostUsed.record(mapOf("add_image" to e(1.0)), "watermark", now, aliases)
        assertEquals(setOf("add_image"), recorded.keys)
        assertEquals(2.0, recorded.getValue("add_image").score, 1e-9)
    }

    @Test fun pinsKeepTheFirstSlotsInPinOrderWhateverTheUsage() {
        val usage = mapOf("ocr" to e(50.0), "merge" to e(40.0))
        val out = pick(usage, pins = listOf("protect", "viewer"))
        assertEquals(listOf("protect", "viewer", "ocr", "merge", "compress", "edit_pdf"), out)
    }

    @Test fun unpinningReturnsTheSlotToTheRanking() {
        val usage = mapOf("ocr" to e(5.0))
        assertEquals("protect", pick(usage, pins = listOf("protect")).first())
        assertEquals("ocr", pick(usage).first())
    }

    @Test fun sixPinsLeaveNoRoomForUsage() {
        val pins = listOf("a", "b", "c", "d", "e", "f")
        assertEquals(pins, pick(mapOf("ocr" to e(9.0)), pins = pins))
    }

    @Test fun aPinnedToolIsNotShownTwice() {
        val out = pick(mapOf("merge" to e(9.0)), pins = listOf("merge"))
        assertEquals(1, out.count { it == "merge" })
    }

    @Test fun eachTabKeepsToItsOwnTools() {
        val snap = ToolUsageStore.Snapshot(mapOf("ocr" to e(5.0), "resize_img" to e(1.0)), 6)
        assertEquals("resize_img", mostUsedFor(ToolsTab.IMAGES, emptyList(), snap, now).first())
        assertTrue("ocr" !in mostUsedFor(ToolsTab.IMAGES, emptyList(), snap, now))
        assertEquals("ocr", mostUsedFor(ToolsTab.PDF, emptyList(), snap, now).first())
        assertEquals(MostUsed.POPULAR_IMAGES, mostUsedFor(ToolsTab.IMAGES, emptyList(), ToolUsageStore.Snapshot(emptyMap(), 0), now))
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h3400dp-xxhdpi")
class MostUsedLandingTest {
    @get:Rule val rule = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<Application>()

    @Before fun firstVisit() {
        ToolsMemory.forgetForTests()
        app.getSharedPreferences("tools_ui", 0).edit().clear().commit()
        app.getSharedPreferences(ToolUsageStore.FILE, 0).edit().clear().commit()
    }

    private fun memory() = ToolsMemory(app, CoroutineScope(Dispatchers.Unconfined)).also { runBlocking { it.load() } }

    private fun show() = rule.setContent {
        ScanProTheme(themeMode = ThemeMode.LIGHT) { MaterialTheme { PdfToolsScreen() } }
    }

    private fun shown() = ALL_TOOLS.map { it.id }.filter { rule.onAllNodes(hasTestTag("most-used-$it")).fetchSemanticsNodes().isNotEmpty() }

    @Test fun storeRecordsAndReadsBack() {
        val store = ToolUsageStore(app)
        store.record("ocr", 1_000L)
        store.record("ocr", 1_000L)
        store.record("merge", 2_000L)
        store.record("pdf2img_choice", 2_000L) // a chooser tile is not a tool run
        val read = ToolUsageStore(app).read()
        assertEquals(3, read.runs)
        assertEquals(2.0, read.usage.getValue("ocr").score, 1e-9)
        assertEquals(2_000L, read.usage.getValue("merge").at)
        store.reset()
        assertEquals(0, ToolUsageStore(app).read().runs)
    }

    @Test fun aNewUserSeesThePopularToolsWithAPopularSubtitle() {
        show()
        assertEquals("one row", MostUsed.POPULAR_PDF.take(3).toSet(), shown().toSet())
        rule.onNode(hasText("Popular tools")).assertExists()
        assertEquals("no reset before any run", 0, rule.onAllNodes(hasTestTag("most-used-menu")).fetchSemanticsNodes().size)
    }

    @Test fun afterRunsTheOrderChangesOnReEntryButNotWhileLooking() {
        val first = memory()
        assertEquals(MostUsed.POPULAR_PDF, first.mostUsed(ToolsTab.PDF))
        val store = ToolUsageStore(app)
        repeat(3) { store.record("ocr") }
        assertEquals("stable within the visit", MostUsed.POPULAR_PDF, first.mostUsed(ToolsTab.PDF))
        val second = memory()
        assertEquals("ocr", second.mostUsed(ToolsTab.PDF).first())
        assertTrue(second.personal)
    }

    @Test fun theScreenShowsWhatWasUsedAndTheBasedOnSubtitle() {
        val store = ToolUsageStore(app)
        repeat(3) { store.record("ocr") }
        show()
        rule.onNode(hasText("Based on what you use")).assertExists()
        assertTrue("ocr" in shown())
        rule.onNodeWithTag("most-used-menu").performClick()
        rule.onNodeWithTag("most-used-reset").performClick()
        rule.waitForIdle()
        assertEquals(0, ToolUsageStore(app).read().runs)
    }

    @Test fun pinsStayFirstAndResetKeepsThem() {
        app.getSharedPreferences("tools_ui", 0).edit().putString("pinned", "protect,unlock").commit()
        val store = ToolUsageStore(app)
        repeat(5) { store.record("ocr") }
        val m = memory()
        assertEquals(listOf("protect", "unlock", "ocr"), m.mostUsed(ToolsTab.PDF).take(3))
        m.resetUsage()
        assertEquals(listOf("protect", "unlock", "merge"), m.mostUsed(ToolsTab.PDF).take(3))
        assertEquals(listOf("protect", "unlock"), m.pinned)
    }

    @Test fun aSeventhPinIsRefused() {
        val m = memory()
        listOf("merge", "split", "sign", "ocr", "protect", "unlock").forEach { m.togglePin(it) }
        m.togglePin("compress")
        assertEquals(6, m.pinned.size)
        assertTrue("compress" !in m.pinned)
        m.togglePin("ocr")
        m.togglePin("compress")
        assertTrue("compress" in m.pinned)
    }

    @Test fun theSectionFitsA360DpScreen() {
        show()
        val screen = rule.onRoot().getUnclippedBoundsInRoot()
        MostUsed.POPULAR_PDF.take(3).forEach { id ->
            val b = rule.onNodeWithTag("most-used-$id").assertHeightIsAtLeast(48.dp).getUnclippedBoundsInRoot()
            assertTrue("$id leaves the window", b.left >= 0.dp && b.right <= screen.right)
        }
    }
}
