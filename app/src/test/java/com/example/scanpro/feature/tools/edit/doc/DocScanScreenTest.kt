package com.example.scanpro.feature.tools.edit.doc

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.imaging.doc.BlockKind
import com.example.scanpro.imaging.doc.ColumnBand
import com.example.scanpro.imaging.doc.DocModel
import com.example.scanpro.imaging.doc.DocPage
import com.example.scanpro.imaging.doc.PageKind
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R6 on the real screen: on a scanned page the OCR blocks can be tapped and edited, the first tap shows the one-time
 * note "This page is a scan…" and later taps do not; a tap on a scan with no words says it can't be edited (no crash);
 * OCR words on a normal page stay out of reach. The layout holds at 360 by 640 dp, text size 1 and 2, English and Tamil.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
open class DocScanScreenTest {
    @get:Rule val rule = createComposeRule()

    /** The app does this as it starts; without it the PDF fonts fail to load for every later test of the same process. */
    @org.junit.Before fun pdfFonts() = com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(ApplicationProvider.getApplicationContext())
    protected val context: Application = ApplicationProvider.getApplicationContext()

    private fun scanModel(): DocModel = DocModel(
        listOf(
            DocPage(
                0, 595f, 842f, 0, PageKind.SCANNED,
                blocks = listOf(DocEditTestKit.block(1, "Scanned words here", 100f).copy(kind = BlockKind.OCR), DocEditTestKit.block(2, "More scanned words", 160f).copy(kind = BlockKind.OCR)),
                fixed = emptyList(), columns = listOf(ColumnBand(72f, 523f, 72f, 770f))
            ),
            DocPage(1, 595f, 842f, 0, PageKind.SCANNED, blocks = emptyList(), fixed = emptyList(), columns = emptyList()),
            DocPage(
                2, 595f, 842f, 0, PageKind.MIXED,
                blocks = listOf(DocEditTestKit.block(1, "Hidden words on a normal page", 100f).copy(kind = BlockKind.OCR)),
                fixed = emptyList(), columns = emptyList()
            )
        )
    )

    private val vm = DocEditViewModel().also { it.begin("file:///scan.pdf"); it.loaded(scanModel()) }

    private fun show(fontScale: Float = 1f, viewModel: DocEditViewModel = vm) {
        rule.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale)) {
                ScanProTheme {
                    DocEditScreen(uri = Uri.parse("file:///scan.pdf"), vm = viewModel, host = DocEditTestKit.host, onMoveLine = {}, source = DocEditTestKit.FakePages())
                }
            }
        }
        rule.waitForIdle()
    }

    private val scale get() = 360f * 3f / 595f
    private fun tapAt(page: Int, xPt: Float, yPt: Float) = rule.onNodeWithTag(DOC_PAGE_TAG + page).performTouchInput { click(Offset(xPt * scale, yPt * scale)) }
    private fun shown(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    @Test fun theFirstTapOnAScanShowsTheNoteOnceAndEditsTheBlock() {
        show()
        val note = context.getString(R.string.doc_scan_note)
        rule.mainClock.autoAdvance = false
        tapAt(0, 100f, 107f)
        rule.mainClock.advanceTimeBy(200)
        assertEquals(1, vm.focus?.blockId)
        assertTrue(vm.scanNoteShown)
        assertTrue(shown(note))
        // Let it go, then tap the other block: no second note.
        rule.mainClock.advanceTimeBy(12_000)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertFalse(shown(note))
        rule.mainClock.autoAdvance = false
        tapAt(0, 100f, 167f)
        rule.mainClock.advanceTimeBy(200)
        assertEquals(2, vm.focus?.blockId)
        assertFalse(shown(note))
        rule.mainClock.autoAdvance = true
    }

    @Test fun theNoteShowsOnceEverAcrossTwoSessions() {
        val first = DocEditViewModel().also { it.begin("file:///scan.pdf"); it.loaded(scanModel()) }
        assertTrue(first.scanNoteDue(0, 1, context))
        // A new session (a new view model, as after leaving the tool): the first-run storage remembers.
        val second = DocEditViewModel().also { it.begin("file:///scan.pdf"); it.loaded(scanModel()) }
        assertFalse(second.scanNoteDue(0, 1, context))
        assertFalse(second.scanNoteDue(0, 2, context))
    }

    @Test fun theNoteIsDueOnceAndOnlyForAScan() {
        assertFalse(vm.scanNoteDue(2, 1))
        assertTrue(vm.scanNoteDue(0, 1))
        assertFalse(vm.scanNoteDue(0, 2))
        assertFalse(vm.scanNoteDue(0, 1))
    }

    @Test fun ocrBlocksAreEditableOnAScanOnly() {
        val m = vm.model!!
        assertTrue(blockAt(m.pages[0], 100f, 107f, 2f) != null)
        assertNull(blockAt(m.pages[2], 100f, 107f, 2f))
    }

    @Test fun aScanWithoutWordsSaysItCantBeEdited() {
        val bare = DocEditViewModel().also { it.begin("file:///scan.pdf"); it.loaded(DocModel(listOf(scanModel().pages[1].copy(index = 0)))) }
        show(viewModel = bare)
        rule.mainClock.autoAdvance = false
        tapAt(0, 300f, 300f)
        rule.mainClock.advanceTimeBy(200)
        assertNull(bare.focus)
        assertTrue(shown(context.getString(R.string.doc_scan_no_text)))
        rule.mainClock.autoAdvance = true
    }

    protected fun layoutHolds(fontScale: Float) {
        show(fontScale)
        tapAt(0, 100f, 107f)
        rule.waitForIdle()
        val screen = rule.onNodeWithTag(DOC_SCREEN_TAG).getBoundsInRoot()
        assertEquals(360f, (screen.right - screen.left).value, 1f)
        assertEquals(640f, (screen.bottom - screen.top).value, 1f)
        val page = rule.onNodeWithTag(DOC_PAGE_TAG + 0).getBoundsInRoot()
        assertTrue("page full width", (page.right - page.left) >= 359.dp)
        assertTrue("page inside the screen", page.left >= (-1).dp)
    }

    @Test fun layoutHoldsAtTextSize1() = layoutHolds(1f)
    @Test fun layoutHoldsAtTextSize2() = layoutHolds(2f)

    @Test fun everyLanguageHasTheScanStrings() {
        val names = listOf("doc_scan_note", "doc_scan_no_text", "doc_scan_too_long", "doc_scan_failed")
        for (dir in listOf("values", "values-hi", "values-te", "values-kn", "values-ta", "values-ml")) {
            val file = listOf("src/main/res/$dir/strings_doc_scan.xml", "app/src/main/res/$dir/strings_doc_scan.xml").map(::File).first { it.exists() }
            val xml = file.readText()
            for (n in names) assertTrue("$dir $n", xml.contains("name=\"$n\""))
            assertTrue("$dir placeholders", Regex("%1\\\$d").findAll(xml).count() == 2)
        }
    }
}

/** The same in Tamil (the longest strings and the tallest script). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "ta-w360dp-h640dp-xxhdpi")
class DocScanScreenTamilTest : DocScanScreenTest()
