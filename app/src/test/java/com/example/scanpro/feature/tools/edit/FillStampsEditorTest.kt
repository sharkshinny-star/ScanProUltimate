package com.example.scanpro.feature.tools.edit

import android.app.Application
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.foundation.layout.width as layoutWidth
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.PdfFillScanTools
import com.example.scanpro.imaging.PdfFillScanTools.Mark
import com.example.scanpro.imaging.PdfFillScanToolsTest
import com.example.scanpro.imaging.SyntheticPages
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * W8-E: the stamp row of Fill scanned form, rendered for real at 360 x 640 dp and 200 % font: one bounded line that
 * scrolls, Save stays on screen, a tap places a stamp that can then be dragged, resized and deleted, and the initials
 * are asked for once and remembered.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class FillStampsEditorTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val models = ArrayList<FillScanViewModel>()

    @Before fun setUp() {
        PDFBoxResourceLoader.init(context)
        context.getSharedPreferences("fill_scan_stamps", android.content.Context.MODE_PRIVATE).edit().clear().commit()
    }

    @After fun tearDown() { models.forEach { it.close() } }

    private fun boundsDp(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.let {
        val d = rule.density.density
        Rect(it.left / d, it.top / d, it.right / d, it.bottom / d)
    }

    private fun open(font: Float = 2f, form: Boolean = false): FillScanViewModel {
        val file = File(context.cacheDir, "stamps_editor_${System.nanoTime()}.pdf")
        PDDocument().use { doc -> doc.addPage(PDPage(PDRectangle.A4)); doc.save(file) }
        val model = FillScanViewModel(context, SavedStateHandle()).also { models += it }
        model.open(Uri.fromFile(file))
        val blank = AnnotatePageImages { _, _ ->
            (if (form) PdfFillScanToolsTest.form() else SyntheticPages.Page(PdfFillScanToolsTest.W, PdfFillScanToolsTest.H)).bitmap()
        }
        rule.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, font)) {
                MaterialTheme { FillScanEditor(model, onDismiss = {}, onConfirm = { _, _ -> }, images = blank) }
            }
        }
        rule.waitUntil(60_000) { model.state.value.pageSizes.isNotEmpty() && model.state.value.fields[0] != null }
        rule.waitForIdle()
        return model
    }

    private fun tapPage(x: Float, y: Float) {
        rule.onNodeWithTag("fill_scan_page").performTouchInput {
            val fitW = minOf(width.toFloat(), height * 595f / 842f)
            val fitH = fitW * 842f / 595f
            click(Offset((width - fitW) / 2f + x * fitW, (height - fitH) / 2f + y * fitH))
        }
        rule.waitForIdle()
    }

    @Test fun theStampRowIsOneBoundedLineAndSaveStaysOnScreenAt200PercentFont() {
        open()
        // Round 5 (E15): the stamp kinds are one row of 80 dp icon-and-label cards that scrolls sideways.
        val row = boundsDp("fill_scan_mode")
        assertEquals(80f, row.height, 0.5f)
        assertTrue("row $row inside the screen", row.left >= 0f && row.right <= 360.5f)
        for (kind in listOf("cross", "dot", "date", "initials")) {
            // Some chips are past the screen's edge at this font size: the row scrolls sideways to them.
            val chip = rule.onNodeWithTag("fill_scan_stamp_$kind").getUnclippedBoundsInRoot()
            assertTrue("$kind chip $chip", chip.height.value in 48f..80.5f && chip.top.value >= row.top - 0.5f && chip.bottom.value <= row.bottom + 0.5f && chip.width.value < 300f)
            rule.onNodeWithTag("fill_scan_stamp_$kind").performScrollTo()
            assertTrue("$kind reachable", boundsDp("fill_scan_stamp_$kind").width > 0f)
        }
        val save = boundsDp("fill_scan_save")
        assertTrue("save $save on screen", save.bottom <= 640f && save.top >= row.bottom - 0.5f)
        assertTrue("page ${boundsDp("fill_scan_page")} above the row", boundsDp("fill_scan_page").bottom <= row.top + 0.5f)
        assertTrue("page still tall enough to use: ${boundsDp("fill_scan_page").height}", boundsDp("fill_scan_page").height >= 150f)
    }

    @Test fun aCrossIsPlacedByTapThenDraggedResizedAndDeleted() {
        val model = open()
        rule.onNodeWithTag("fill_scan_stamp_cross").performScrollTo().performClick()
        tapPage(0.3f, 0.3f)
        var e = model.state.value.entries.single()
        assertEquals(Mark.CROSS, e.mark)
        assertEquals(0.3f, (e.left + e.right) / 2f, 0.02f)
        assertEquals(0.3f, (e.top + e.bottom) / 2f, 0.02f)
        // Placed stamps are picked at once: the controls are there, bounded at 48 dp.
        assertEquals(48f, boundsDp("fill_scan_stamp_bigger").height, 0.5f)
        assertEquals(48f, boundsDp("fill_scan_stamp_controls").height, 0.5f)
        assertTrue(boundsDp("fill_scan_stamp_controls").right <= 360.5f)

        // Bigger, smaller.
        val side = e.right - e.left
        rule.onNodeWithTag("fill_scan_stamp_bigger").performClick()
        e = model.state.value.entries.single()
        assertEquals(side * 1.25f, e.right - e.left, 0.002f)
        rule.onNodeWithTag("fill_scan_stamp_smaller").performClick()
        assertEquals(side, model.state.value.entries.single().let { it.right - it.left }, 0.002f)

        // Drag it from its centre to the right and down.
        val before = model.state.value.entries.single()
        rule.onNodeWithTag("fill_scan_page").performTouchInput {
            val fitW = minOf(width.toFloat(), height * 595f / 842f)
            val fitH = fitW * 842f / 595f
            val ox = (width - fitW) / 2f
            val oy = (height - fitH) / 2f
            val from = Offset(ox + 0.3f * fitW, oy + 0.3f * fitH)
            swipe(from, Offset(from.x + 0.2f * fitW, from.y + 0.1f * fitH), durationMillis = 300)
        }
        rule.waitForIdle()
        val after = model.state.value.entries.single()
        assertTrue("moved right by ${after.left - before.left}", after.left - before.left in 0.12f..0.22f)
        assertTrue("moved down by ${after.top - before.top}", after.top - before.top in 0.05f..0.12f)
        assertEquals(before.right - before.left, after.right - after.left, 0.0005f)
        // One undo step for the whole drag.
        val undoSteps = model.state.value.undo.size
        model.undo()
        assertEquals(before.left, model.state.value.entries.single().left, 0.0005f)
        assertEquals(undoSteps - 1, model.state.value.undo.size)
        // Undo leaves nothing picked (as the Undo button always did); pick the stamp again to delete it.
        assertEquals(-1, model.state.value.selected)
        rule.runOnIdle { model.select(0) }
        rule.waitForIdle()

        rule.onNodeWithTag("fill_scan_stamp_delete").performClick()
        assertTrue(model.state.value.entries.isEmpty())
        rule.onNodeWithTag("fill_scan_stamp_controls").assertDoesNotExist()
    }

    @Test fun aTapOnAnotherSpotPlacesTheNextStampAndATapOnAStampPicksIt() {
        val model = open()
        rule.onNodeWithTag("fill_scan_stamp_dot").performScrollTo().performClick()
        tapPage(0.2f, 0.2f)
        tapPage(0.6f, 0.6f)
        assertEquals(listOf(Mark.DOT, Mark.DOT), model.state.value.entries.map { it.mark })
        rule.onNodeWithTag("fill_scan_stamp_done").performClick()
        rule.onNodeWithTag("fill_scan_stamp_controls").assertDoesNotExist()
        // Tapping an existing stamp picks it; it is not removed, and nothing new is added.
        tapPage(0.2f, 0.2f)
        assertEquals(2, model.state.value.entries.size)
        rule.onNodeWithTag("fill_scan_stamp_controls").assertExists()
        // The tick of the old Tick mode is a stamp too now.
        rule.onNodeWithTag("fill_scan_mode_tick").performScrollTo().performClick()
        tapPage(0.8f, 0.8f)
        val tick = model.state.value.entries.last()
        assertTrue(tick.tick)
        assertEquals(Mark.TICK, tick.mark)
    }

    @Test fun theDateIsTodaysInThePhonesFormatAndNeedsNoTyping() {
        val model = open()
        val format = android.text.format.DateFormat.getDateFormat(context)
        val earlier = PdfFillScanTools.dateText(System.currentTimeMillis(), format)
        rule.onNodeWithTag("fill_scan_stamp_date").performScrollTo().performClick()
        tapPage(0.5f, 0.4f)
        val later = PdfFillScanTools.dateText(System.currentTimeMillis(), format)
        val e = model.state.value.entries.single()
        assertEquals(Mark.DATE, e.mark)
        assertTrue("${e.text} is today", e.text == earlier || e.text == later)
        rule.onNodeWithTag("fill_scan_field").assertDoesNotExist()
        // Text stamps can be resized too.
        val h = e.bottom - e.top
        rule.onNodeWithTag("fill_scan_stamp_bigger").performClick()
        assertTrue(model.state.value.entries.single().let { it.bottom - it.top } > h * 1.2f)
    }

    // A Material dialog holding a text field never goes idle in Robolectric (BUILD_AND_TEST.md), so the question's body
    // is rendered without the dialog window, and the answer is kept through the view model, as the dialog's Done does.
    @Test fun theInitialsQuestionFitsAt200PercentFontAndTheAnswerIsKeptOnThePhone() {
        val model = FillScanViewModel(context, SavedStateHandle()).also { models += it }
        rule.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, 2f)) {
                MaterialTheme { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.layoutWidth(280.dp)) { StampInitialsFields("A") {} } }
            }
        }
        val field = boundsDp("fill_scan_initials_field")
        assertTrue("field $field", field.width <= 280f && field.height in 56f..200f)
        assertEquals("", model.initials.value)
        model.setInitials("ABCDE\uD83D\uDE00")
        assertEquals("an emoji is never cut in half", "ABCDE", model.initials.value)
        model.setInitials("  AR ")
        assertEquals("AR", model.initials.value)
        model.setInitials("ABCDEFGHIJ")
        assertEquals("ABCDEF", model.initials.value)
        model.setInitials("AR")
        // A new session on the same phone has them already.
        // (read and written off the main thread, so the new session has them a moment later)
        val again = FillScanViewModel(context, SavedStateHandle()).also { models += it }
        val deadline = System.currentTimeMillis() + 10_000
        while (again.initials.value != "AR" && System.currentTimeMillis() < deadline) Thread.sleep(20)
        assertEquals("AR", again.initials.value)
    }

    /** m5 (round 5): the picked stamp is the same stamp when an entry before it is removed. */
    @Test fun theSelectedStampStaysTheSameWhenAnEarlierEntryIsRemoved() {
        val model = FillScanViewModel(context, SavedStateHandle()).also { models += it }
        val a = PdfFillScanTools.FillEntry(0, 0.1f, 0.1f, 0.2f, 0.12f, "first")
        val b = PdfFillScanTools.FillEntry(0, 0.3f, 0.3f, 0.35f, 0.35f, "", true, Mark.CROSS)
        val c = PdfFillScanTools.FillEntry(0, 0.6f, 0.6f, 0.65f, 0.65f, "", false, Mark.DOT)
        model.add(a); model.add(b); model.addAndSelect(c)
        assertEquals(2, model.state.value.selected)

        model.remove(0)                                   // an earlier entry goes (a tick tap, or blank text)
        assertEquals(1, model.state.value.selected)
        assertEquals(c, model.state.value.entries[model.state.value.selected])

        model.setText(0, "  ")                            // blank text removes the first entry too
        assertEquals(0, model.state.value.selected)
        assertEquals(c, model.state.value.entries[model.state.value.selected])

        model.remove(0)                                   // the picked stamp itself: nothing is picked
        assertEquals(-1, model.state.value.selected)
        assertTrue(model.state.value.entries.isEmpty())
    }

    @Test fun aLaterEntryRemovedAndAnUndoLeaveNoWrongStampPicked() {
        val model = FillScanViewModel(context, SavedStateHandle()).also { models += it }
        model.add(PdfFillScanTools.FillEntry(0, 0.1f, 0.1f, 0.2f, 0.12f, "x"))
        model.addAndSelect(PdfFillScanTools.FillEntry(0, 0.3f, 0.3f, 0.35f, 0.35f, "", false, Mark.DOT))
        model.add(PdfFillScanTools.FillEntry(0, 0.5f, 0.5f, 0.6f, 0.52f, "z"))
        model.remove(2)
        assertEquals(1, model.state.value.selected)
        model.undo()
        assertEquals(-1, model.state.value.selected)
    }

    @Test fun withInitialsKnownTheChipPlacesThemAtOnce() {
        val model = open(1f)
        model.setInitials("AR")
        rule.waitForIdle()
        rule.onNodeWithTag("fill_scan_stamp_initials").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("fill_scan_initials_field").assertDoesNotExist()
        tapPage(0.5f, 0.5f)
        val e = model.state.value.entries.single()
        assertEquals(Mark.INITIALS, e.mark)
        assertEquals("AR", e.text)
        rule.onNodeWithTag("fill_scan_field").assertDoesNotExist()
    }

    @Test fun stampsSurviveTheSavedStateAndOldSavedEntriesStillRead() {
        val e = PdfFillScanTools.FillEntry(0, 0.1f, 0.2f, 0.3f, 0.4f, "AR", tick = false, mark = Mark.INITIALS)
        assertEquals(e, FillScanViewModel.decode(FillScanViewModel.encode(e), "AR"))
        val tick = PdfFillScanTools.FillEntry(1, 0.1f, 0.2f, 0.3f, 0.4f, "", tick = true, mark = Mark.TICK)
        assertEquals(tick, FillScanViewModel.decode(FillScanViewModel.encode(tick), ""))
        // Saved before stamps existed: page, tick, four edges.
        val old = FillScanViewModel.decode("0,1,0.1,0.2,0.3,0.4", "")!!
        assertTrue(old.tick)
        assertEquals(Mark.NONE, old.mark)
        assertEquals(Mark.NONE, FillScanViewModel.decode("0,0,0.1,0.2,0.3,0.4,SPARKLE", "x")!!.mark)
    }

    /** A picture of the editor with every stamp placed, written when SCANPRO_SHOTS names a folder (never into the source tree). */
    @Test fun everyStampIsDrawnOnTheFormAndOnlyOneIsPicked() {
        val model = open(1f, form = true)
        model.setInitials("AR")
        rule.waitForIdle()
        fun chip(kind: String) = rule.onNodeWithTag("fill_scan_stamp_$kind").performScrollTo().performClick()
        rule.onNodeWithTag("fill_scan_mode_tick").performClick(); tapPage(0.20f, 0.62f)
        chip("cross"); tapPage(0.35f, 0.62f)
        chip("cross"); chip("dot"); tapPage(0.50f, 0.62f)
        chip("dot"); chip("date"); tapPage(0.30f, 0.70f)
        chip("date"); chip("initials"); tapPage(0.70f, 0.70f)
        assertEquals(listOf(Mark.TICK, Mark.CROSS, Mark.DOT, Mark.DATE, Mark.INITIALS), model.state.value.entries.map { it.mark })
        val dir = System.getenv("SCANPRO_SHOTS") ?: return
        val shot = rule.onAllNodes(androidx.compose.ui.test.isDialog()).onFirst().captureToImage().asAndroidBitmap()
        File(dir, "fill_stamps.png").outputStream().use { shot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }
}
