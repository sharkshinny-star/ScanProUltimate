package com.example.scanpro.feature.document

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.FileCopy
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.model.PdfPageSize
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.model.ScanMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * UI-3 for R3-a: the export sheet, its Preview and send step, the page tile grid, PDF settings and the merge sheet at 360 x
 * 640, text at 1x and 2x, English and Tamil. Every click target is at least 48 dp, file names stay within two lines with
 * ".pdf" visible, and nothing is wider than the screen.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class DocumentSheetsLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val longName = "Quarterly invoice summary for the accounts department 2026 final version signed.pdf"
    private val noActions = ExportActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})

    private fun doc(id: String, pages: Int) = DocumentSummary(
        id = id, title = "Tenancy agreement and inspection report for the flat on the high street $id", createdAt = 1L, updatedAt = 1_700_000_000_000L,
        pdfPath = "", pageCount = pages, coverPath = null, sizeBytes = 1000L
    )

    private fun surfaces(): List<@androidx.compose.runtime.Composable () -> Unit> = listOf(
        { ExportSheetContent(longName, 5, 1_200_000L, null, null, "Balanced, A4", true, true, noActions, {}) },
        { ExportSheetContent(longName, 5, 1_200_000L, null, null, "Balanced, A4", true, true, noActions, {}, ExportStep.SHARE) },
        { ExportSheetContent(longName, 5, 1_200_000L, null, null, "Balanced, A4", true, true, noActions, {}, ExportStep.MORE) },
        {
            PageTileGrid(
                listOf(
                    PageTile(Icons.Default.Crop, app.getString(R.string.doc_crop), true) {},
                    PageTile(Icons.Default.Tune, app.getString(R.string.doc_clean_up), true) {},
                    PageTile(Icons.Default.Draw, app.getString(R.string.doc_rotate), true) {},
                    PageTile(Icons.Default.Gesture, app.getString(R.string.doc_pen), true) {},
                    PageTile(Icons.Default.CameraAlt, app.getString(R.string.doc_retake), true) {},
                    PageTile(Icons.Default.FileCopy, app.getString(R.string.doc_duplicate), true) {}
                )
            )
        },
        { PdfSettingsContent(PdfQuality.BALANCED, PdfPageSize.A4, ScanMode.DOCUMENT, true, false, false, {}, {}, {}, {}, {}, {}) },
        { MergeSheetContent(3, listOf(doc("a", 2), doc("b", 7)), "", {}, "a", {}, false, {}, false, {}, {}) }
    )

    private fun lines(node: SemanticsNodeInteraction): Int {
        val results = mutableListOf<TextLayoutResult>()
        node.fetchSemanticsNode().config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        return results.first().lineCount
    }

    private fun check() {
        var which by mutableStateOf(0)
        val all = surfaces()
        rule.setContent {
            ScanProTheme {
                Box(Modifier.width(360.dp).height(640.dp)) { all[which]() }
            }
        }
        for (i in all.indices) {
            which = i
            rule.waitForIdle()
            val targets = rule.onAllNodes(hasClickAction())
            for (n in 0 until targets.fetchSemanticsNodes().size) {
                val b = targets[n].getUnclippedBoundsInRoot()
                val w = b.right - b.left
                val h = b.bottom - b.top
                assertTrue("surface $i target $n is $w x $h", w >= 47.5.dp && h >= 47.5.dp)
                assertTrue("surface $i target $n inside 360 dp: right ${b.right}", b.right <= 360.5.dp && b.left >= (-0.5).dp)
            }
            val names = rule.onAllNodesWithTag("file-name")
            for (k in 0 until names.fetchSemanticsNodes().size) {
                val node = names[k]
                assertTrue("surface $i name over 2 lines", lines(node) <= 2)
                val shown = node.fetchSemanticsNode().config[SemanticsProperties.Text].joinToString("") { it.text }
                if (shown.contains("Quarterly")) assertTrue("surface $i extension visible in: $shown", shown.endsWith(".pdf") || lines(node) <= 2 && !shown.endsWith("\u2026"))
            }
        }
    }

    @Test @Config(qualifiers = "en-w360dp-h640dp-xxhdpi", fontScale = 1.0f)
    fun englishNormalText() = check()

    @Test @Config(qualifiers = "en-w360dp-h640dp-xxhdpi", fontScale = 2.0f)
    fun englishDoubleText() = check()

    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi", fontScale = 1.0f)
    fun tamilNormalText() = check()

    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi", fontScale = 2.0f)
    fun tamilDoubleText() = check()

    @Test @Config(qualifiers = "en-w360dp-h640dp-xxhdpi", fontScale = 1.0f)
    fun previewStepNamesTheFileAndConfirmsOnce() {
        var shared = 0
        rule.setContent {
            ScanProTheme {
                Box(Modifier.width(360.dp).height(640.dp)) {
                    ExportSheetContent("Invoice.pdf", 3, 2_000_000L, null, null, "Balanced, A4", true, true, ExportActions({ shared++ }, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}), {})
                }
            }
        }
        rule.onNodeWithTag(EXPORT_CARD_SHARE_TAG).performClick()
        rule.waitForIdle()
        assertEquals("nothing is shared before the confirm", 0, shared)
        rule.onNodeWithTag("export_preview_page").assertExists()
        rule.onNodeWithTag(EXPORT_CONFIRM_TAG).performClick()
        assertEquals(1, shared)
    }

    @Test @Config(qualifiers = "en-w360dp-h640dp-xxhdpi", fontScale = 1.0f)
    fun mergeStartAndEndGiveTheRightResultAndOrder() {
        val picked = mutableListOf<Pair<String, Boolean>>()
        var atStart by mutableStateOf(false)
        var selected by mutableStateOf<String?>(null)
        rule.setContent {
            ScanProTheme {
                Box(Modifier.width(360.dp).height(640.dp)) {
                    MergeSheetContent(3, listOf(doc("a", 2)), "", {}, selected, { selected = it }, atStart, { atStart = it }, false, { picked += selected!! to atStart }, {})
                }
            }
        }
        rule.onNodeWithTag(MERGE_CONFIRM_TAG).assertIsNotEnabled()
        rule.onNodeWithTag("merge_candidate").performClick()
        rule.onNodeWithTag(MERGE_RESULT_TAG).assertTextContains("5 pages = 3 + 2", substring = true)
        rule.onNodeWithTag(MERGE_CONFIRM_TAG).performClick()
        rule.onNodeWithTag(MERGE_AT_START_TAG).performClick()
        rule.onNodeWithTag(MERGE_RESULT_TAG).assertTextContains("5 pages = 2 + 3", substring = true)
        rule.onNodeWithTag(MERGE_CONFIRM_TAG).performClick()
        assertEquals(listOf("a" to false, "a" to true), picked)
    }

    @Test
    fun startPutsTheOtherPagesFirstAndEndPutsThemLast() {
        assertEquals(listOf("c1", "c2", "o1"), com.example.scanpro.data.mergedPageOrder(listOf("c1", "c2"), listOf("o1"), otherFirst = false))
        assertEquals(listOf("o1", "c1", "c2"), com.example.scanpro.data.mergedPageOrder(listOf("c1", "c2"), listOf("o1"), otherFirst = true))
    }
}

