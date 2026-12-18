package com.example.scanpro.feature.tools

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.data.SignatureLibrary
import com.example.scanpro.feature.tools.sign.SignPdfScreen
import com.example.scanpro.feature.tools.sign.SignPdfViewModel
import com.example.scanpro.feature.viewer.OnePagePdfRenderer
import com.example.scanpro.imaging.SignPdfEngine
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import java.io.File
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
import org.robolectric.shadows.ShadowLooper

/** Sign PDF's page pager: swiping changes the page, dragging a stamp does not, and stamps stay on their own pages. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi", shadows = [OnePagePdfRenderer::class])
class SignPdfPagerTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    private fun pdf(pages: Int): File {
        val file = File(context.cacheDir, "sign_pager_${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            repeat(pages) { doc.addPage(PDPage(PDRectangle.A4)) }
            doc.save(file)
        }
        return file
    }

    private val whitePage: suspend (File, Int, Int) -> Bitmap? = { _, _, width ->
        Bitmap.createBitmap(width, (width * 842f / 595f).toInt(), Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
    }

    private fun settle() {
        ShadowLooper.idleMainLooper()
        rule.waitForIdle()
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        rule.waitUntil(60_000) { ShadowLooper.idleMainLooper(); condition() }
        settle()
        assertTrue(what, condition())
    }

    private fun openFour(): SignPdfViewModel {
        // The platform PdfRenderer is a one-page stand-in here, so the four-page session is restored from saved state.
        val handle = SavedStateHandle(
            mapOf(
                "sign_file" to pdf(4).absolutePath, "sign_name" to "Contract", "sign_pages" to 4, "sign_signed" to false,
                "sign_page" to 0, "sign_stamps" to arrayListOf<String>(), "sign_geometry" to FloatArray(0),
            )
        )
        val vm = SignPdfViewModel(context, SignatureLibrary(context), handle)
        assertEquals(4, vm.state.value.pageCount)
        return vm
    }

    private fun show(vm: SignPdfViewModel) {
        rule.setContent { MaterialTheme { SignPdfScreen(vm, busy = false, onSign = { _, _, _ -> }, pageImage = whitePage) } }
        settle()
    }

    private fun stampDescription(page: Int) = context.getString(R.string.sign_stamp_description, page)

    @Test fun stampsOnSeveralPagesAreKeptAndSavedToTheirOwnPagesOnly() {
        val vm = openFour()
        show(vm)
        rule.runOnUiThread { vm.showPage(1); vm.addText("Page two") }
        waitFor("first stamp") { vm.state.value.placements.size == 1 }
        rule.runOnUiThread { vm.showPage(3); vm.addText("Page four") }
        waitFor("second stamp") { vm.state.value.placements.size == 2 }
        assertEquals(listOf(1, 3), vm.state.value.placements.map { it.pageIndex })
        // Going back shows the first page's stamp again; it never moved.
        rule.runOnUiThread { vm.showPage(1) }
        waitFor("page two on screen") { rule.onAllNodesWithContentDescription(stampDescription(2)).fetchSemanticsNodes().isNotEmpty() }
        val out = File(context.cacheDir, "sign_pager_out.pdf")
        runBlocking { SignPdfEngine.stamp(vm.state.value.file!!, vm.state.value.placements, out) }
        PDDocument.load(out).use { doc ->
            val withImage = (0 until doc.numberOfPages).filter { i ->
                val r = doc.getPage(i).resources
                r != null && r.xObjectNames.any { r.isImageXObject(it) }
            }
            assertEquals(listOf(1, 3), withImage)
        }
    }

    @Test fun aSwipeChangesThePageAndADragOnTheStampDoesNot() {
        val vm = openFour()
        show(vm)
        rule.runOnUiThread { vm.addText("12 Jan 2026") }
        waitFor("stamp on page 1") { rule.onAllNodesWithContentDescription(stampDescription(1)).fetchSemanticsNodes().isNotEmpty() }
        val before = vm.state.value.placements.single()
        // A drag on the stamp moves it and stays on page 1.
        rule.onAllNodesWithContentDescription(stampDescription(1)).onFirst().performTouchInput {
            swipeLeft(startX = centerX + 100f, endX = centerX - 100f)
        }
        settle()
        assertEquals(0, vm.state.value.page)
        assertTrue("stamp moved", vm.state.value.placements.single().centerX != before.centerX)
        // A swipe on the empty page (top of the screen) turns the page.
        rule.onRoot().performTouchInput {
            swipeLeft(startX = width * 0.9f, endX = width * 0.1f)
        }
        waitFor("page two") { vm.state.value.page == 1 }
        rule.onNodeWithText("Page 2 of 4").assertExistsCompat()
        rule.onRoot().performTouchInput { swipeRight(startX = width * 0.1f, endX = width * 0.9f) }
        waitFor("back on page one") { vm.state.value.page == 0 }
        assertTrue("indicator says signed", rule.onAllNodesWithText("Page 1 of 4 · signed").fetchSemanticsNodes().isNotEmpty())
    }

    @Config(qualifiers = "w360dp-h740dp-xxhdpi")
    @Test fun theIndicatorArrowsAndPagerFitAtThreeSixtyDp() {
        val vm = openFour()
        show(vm)
        val width = rule.onRoot().fetchSemanticsNode().boundsInRoot.width
        for (label in listOf("Previous page", "Next page")) {
            val node = rule.onAllNodesWithContentDescription(label).onFirst().fetchSemanticsNode()
            assertTrue("$label inside", node.boundsInRoot.left >= 0f && node.boundsInRoot.right <= width)
            assertTrue("$label touch size", node.touchBoundsInRoot.height / context.resources.displayMetrics.density >= 47.5f)
        }
        val indicator = rule.onNodeWithText("Page 1 of 4").fetchSemanticsNode().boundsInRoot
        assertTrue("indicator inside", indicator.left >= 0f && indicator.right <= width)
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertExistsCompat() = fetchSemanticsNode()
    private fun androidx.compose.ui.test.SemanticsNodeInteractionCollection.onFirst() = get(0)
}
