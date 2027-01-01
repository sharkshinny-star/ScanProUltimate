package com.example.scanpro.feature.tools

import com.example.scanpro.feature.tools.edit.AnnotatePageImages
import com.example.scanpro.feature.tools.edit.FillScanEditor
import com.example.scanpro.feature.tools.edit.FillScanViewModel
import com.example.scanpro.feature.tools.edit.kind
import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.PdfFillScanTools.FieldKind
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
 * Fill scanned forms (N8): the editor rendered on a real two-page PDF at phone size, with the synthetic form as page
 * 1's picture (PdfRenderer does not run under Robolectric). The places found are listed, the page area, status line and
 * Save button keep bounded sizes, tapping the line opens a focused text field under the page whose text lands on the line, tapping a
 * tick box ticks it, a tap elsewhere places free text, and the session survives the system closing the app.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class FillScanEditorTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val made = mutableListOf<FillScanViewModel>()

    private fun viewModel(handle: SavedStateHandle = SavedStateHandle()) = FillScanViewModel(context, handle).also { made += it }

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    @After fun tearDown() = made.forEach { it.close() }

    private fun pdf(): File {
        val file = File(context.cacheDir, "fillscan_${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            repeat(2) { doc.addPage(PDPage(PDRectangle.A4)) }
            doc.save(file)
        }
        return file
    }

    private val formBitmap by lazy { PdfFillScanToolsTest.form().bitmap() }
    private val pictures = AnnotatePageImages { page, _ ->
        if (page == 0) formBitmap else SyntheticPages.Page(PdfFillScanToolsTest.W, PdfFillScanToolsTest.H).bitmap()
    }

    private fun save(name: String) {
        // Only when a folder is given (SCANPRO_SHOTS): never into the source tree.
        val dir = System.getenv("SCANPRO_SHOTS") ?: return
        val bmp = rule.onAllNodes(isDialog()).onFirst().captureToImage().asAndroidBitmap()
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun boundsDp(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.let {
        val d = rule.density.density
        androidx.compose.ui.geometry.Rect(it.left / d, it.top / d, it.right / d, it.bottom / d)
    }

    /** Taps the page at a normalised point of the A4 page fitted in the page area. */
    private fun tapPage(x: Float, y: Float) {
        rule.onNodeWithTag("fill_scan_page").performTouchInput {
            val fitW = minOf(width.toFloat(), height * 595f / 842f)
            val fitH = fitW * 842f / 595f
            click(Offset((width - fitW) / 2f + x * fitW, (height - fitH) / 2f + y * fitH))
        }
        rule.waitForIdle()
    }

    @Test fun fieldsAreFoundAndTappingTypesAndTicksWithBoundedSizes() {
        val vm = viewModel()
        vm.open(Uri.fromFile(pdf()))
        rule.setContent { MaterialTheme { FillScanEditor(vm, onDismiss = { vm.close() }, onConfirm = { _, _ -> }, images = pictures) } }
        try {
            rule.waitUntil(60_000) { vm.state.value.fields[0] != null }
        } catch (timeout: Throwable) {
            val st = vm.state.value
            throw AssertionError("Not found: failed=${st.failed} sizes=${st.pageSizes.size} fields=${st.fields.keys}", timeout)
        }
        rule.waitForIdle()
        val fields = vm.state.value.fields[0]!!
        assertEquals(4, fields.size)
        rule.onNodeWithText("Found 4 places to write. Tap one to type, or tap anywhere to add text.").assertExists()
        save("fill_scan_found")

        // Sizes: status line, page area and Save button are bounded and on screen.
        val status = boundsDp("fill_scan_status")
        val page = boundsDp("fill_scan_page")
        val button = boundsDp("fill_scan_save")
        assertTrue("status $status", status.height in 20f..60f)
        assertTrue("page $page between status and button", page.top >= status.bottom - 0.5f && page.bottom <= button.top + 0.5f)
        assertTrue("page area ${page.height} dp", page.height > 400f && page.width <= 411f)
        assertTrue("button $button", button.bottom <= 891f && button.height in 40f..60f)

        // The line: tap it, type into the focused field, Done.
        val line = fields.first { it.kind == FieldKind.LINE }
        tapPage((line.left + line.right) / 2f, line.bottom - 0.005f)
        rule.onNodeWithTag("fill_scan_field").performClick()
        rule.onNodeWithTag("fill_scan_field").assertIsFocused()
        val fieldBounds = boundsDp("fill_scan_field")
        assertEquals(60f, fieldBounds.height, 0.5f)
        assertTrue("text field $fieldBounds above Save", fieldBounds.width <= 411f && fieldBounds.bottom <= boundsDp("fill_scan_save").top + 0.5f)
        assertTrue("page still shown above the field", boundsDp("fill_scan_page").bottom <= fieldBounds.top + 0.5f)
        rule.onNodeWithTag("fill_scan_field").performTextInput("Jane Doe")
        save("fill_scan_typing")
        rule.onNodeWithTag("fill_scan_done").performClick()
        val typed = vm.state.value.entries.single()
        assertEquals("Jane Doe", typed.text)
        assertEquals(line.left, typed.left, 0.0001f)
        assertEquals(line.bottom, typed.bottom, 0.0001f)

        // A tick box: one tap ticks it, a second unticks it.
        val tick = fields.first { it.kind == FieldKind.CHECKBOX }
        tapPage((tick.left + tick.right) / 2f, (tick.top + tick.bottom) / 2f)
        assertTrue(vm.state.value.entries.last().tick)
        tapPage((tick.left + tick.right) / 2f, (tick.top + tick.bottom) / 2f)
        assertEquals(1, vm.state.value.entries.size)

        // Anywhere else: free text at the tap.
        tapPage(0.5f, 0.8f)
        rule.onNodeWithTag("fill_scan_field").performClick()
        rule.onNodeWithTag("fill_scan_field").performTextInput("Free")
        rule.onNodeWithTag("fill_scan_done").performClick()
        val free = vm.state.value.entries.last()
        assertEquals(0.5f, free.left, 0.01f)
        assertTrue(free.top < 0.8f && free.bottom > 0.8f)
        rule.onNodeWithText("Review and save (2)").assertExists()
        save("fill_scan_filled")

        // Undo takes the free text away; the system closing the app keeps the rest.
        rule.onNodeWithContentDescription("Undo").performClick()
        assertEquals(1, vm.state.value.entries.size)
        val handle = SavedStateHandle()
        val first = viewModel(handle)
        first.open(Uri.fromFile(pdf()))
        first.add(typed)
        rule.waitForIdle()
        val restored = viewModel(SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) }))
        assertEquals(listOf(typed), restored.state.value.entries)

        // Close with unsaved entries asks first.
        rule.onNodeWithContentDescription("Close").performClick()
        rule.onAllNodesWithText("Save your changes?").onFirst().assertExists()
    }

    @Test fun tappingElsewhereKeepsWhatIsBeingTyped() {
        val vm = viewModel()
        vm.open(Uri.fromFile(pdf()))
        rule.setContent { MaterialTheme { FillScanEditor(vm, onDismiss = { vm.close() }, onConfirm = { _, _ -> }, images = pictures) } }
        rule.waitUntil(60_000) { vm.state.value.fields[0] != null }
        rule.waitForIdle()
        val line = vm.state.value.fields[0]!!.first { it.kind == FieldKind.LINE }
        fun tapLine() = tapPage((line.left + line.right) / 2f, line.bottom - 0.005f)

        // New words, then a tap elsewhere without Done: kept on the line, and an empty field opens for the new place.
        tapLine()
        rule.onNodeWithTag("fill_scan_field").performTextInput("Jane Doe")
        tapPage(0.5f, 0.8f)
        val typed = vm.state.value.entries.single()
        assertEquals("Jane Doe", typed.text)
        assertEquals(line.left, typed.left, 0.0001f)
        assertEquals(line.bottom, typed.bottom, 0.0001f)
        assertEquals("", rule.onNodeWithTag("fill_scan_field").fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text)

        // Nothing typed there: a tap back on the line leaves nothing behind and reopens its words; the change is kept.
        tapLine()
        assertEquals(1, vm.state.value.entries.size)
        rule.onNodeWithTag("fill_scan_field").performTextReplacement("Jane Smith")
        tapPage(0.5f, 0.8f)
        assertEquals("Jane Smith", vm.state.value.entries.single().text)

        // Reopened but not changed: no empty Undo step.
        val steps = vm.state.value.undo.size
        tapLine()
        tapPage(0.5f, 0.8f)
        assertEquals("Jane Smith", vm.state.value.entries.single().text)
        assertEquals(steps, vm.state.value.undo.size)

        // Emptied: the entry goes, as with Done.
        tapLine()
        rule.onNodeWithTag("fill_scan_field").performTextReplacement("")
        tapPage(0.5f, 0.8f)
        assertEquals(0, vm.state.value.entries.size)
    }
}
