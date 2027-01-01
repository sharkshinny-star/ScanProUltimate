package com.example.scanpro.feature.tools

import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import com.example.scanpro.feature.tools.image.ADD_IMAGE_PREVIEW_TAG
import com.example.scanpro.feature.tools.image.AddImagePageContent
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.PdfAddImageTools
import com.example.scanpro.imaging.PdfAddImageTools.Mark
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import androidx.compose.ui.semantics.getOrNull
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
 * Add image or stamp (N4): the real options page on a phone-sized screen, with the page preview at its fixed height,
 * the stamp's text field focused and typed into, and the choices reaching the action.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class AddImagePageTest {
    @get:Rule val rule = createComposeRule()
    private val uri = Uri.parse("file:///nowhere/invoice.pdf")
    private val page: Bitmap = Bitmap.createBitmap(600, 848, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
    private val facts = PdfFacts(3, 120_000, page, 595, 842)

    @Before fun setUp() = PDFBoxResourceLoader.init(ApplicationProvider.getApplicationContext())

    private fun SemanticsNodeInteraction.assertOnScreen() {
        val bounds = fetchSemanticsNode().boundsInRoot
        val root = rule.onAllNodes(isRoot()).fetchSemanticsNodes().last().boundsInRoot
        assertTrue("$bounds outside $root", bounds.top >= root.top && bounds.bottom <= root.bottom && bounds.left >= root.left && bounds.right <= root.right)
        assertTrue("$bounds has no size", bounds.width > 0f && bounds.height > 0f)
    }

    private fun dp(px: Float) = px / rule.density.density

    private fun action() = rule.onNode(hasText("Add to PDF") and hasClickAction())

    private fun show(onConfirm: (PdfAddImageTools.Options) -> Unit = {}) {
        rule.setContent { MaterialTheme { AddImagePageContent(uri, facts, onDismiss = {}, onConfirm = onConfirm) } }
        rule.waitForIdle()
    }

    @Test
    fun thePreviewKeepsItsHeightAndAPresetStampReachesTheAction() {
        var confirmed: PdfAddImageTools.Options? = null
        show { confirmed = it }
        val preview = rule.onNodeWithTag(ADD_IMAGE_PREVIEW_TAG)
        preview.assertOnScreen()
        assertEquals("preview height", 320f, dp(preview.fetchSemanticsNode().boundsInRoot.height), 0.5f)
        val root = rule.onAllNodes(isRoot()).fetchSemanticsNodes().last().boundsInRoot
        assertTrue(preview.fetchSemanticsNode().boundsInRoot.width <= root.width)
        listOf("PAID", "APPROVED", "Your own").forEach { rule.onNodeWithText(it).performScrollTo().assertOnScreen() }
        action().assertOnScreen()
        action().assertIsEnabled()
        rule.onNodeWithText("APPROVED").performClick()
        action().performClick()
        val options = confirmed!!
        assertEquals("APPROVED", (options.mark as Mark.Stamp).text)
        assertEquals(null, options.pages)
        assertTrue(options.placement.width in PdfAddImageTools.MIN_WIDTH..PdfAddImageTools.MAX_WIDTH)
    }

    @Test
    fun theOwnTextFieldTakesFocusKeepsALineHighAndIsUsed() {
        var confirmed: PdfAddImageTools.Options? = null
        show { confirmed = it }
        rule.onNodeWithText("Your own").performScrollTo().performClick()
        val field = rule.onNode(hasSetTextAction())
        field.performScrollTo().performClick()
        field.assertIsFocused()
        field.performTextInput("CHECKED")
        val height = dp(field.fetchSemanticsNode().boundsInRoot.height)
        assertTrue("text field height $height", height in 40f..96f)
        field.assertOnScreen()
        assertEquals("preview height after typing", 320f, dp(rule.onNodeWithTag(ADD_IMAGE_PREVIEW_TAG).fetchSemanticsNode().boundsInRoot.height), 0.5f)
        action().assertOnScreen()
        action().performClick()
        assertEquals("CHECKED", (confirmed!!.mark as Mark.Stamp).text)
    }

    @Test
    fun chosenPagesAreCheckedAndPassedOn() {
        var confirmed: PdfAddImageTools.Options? = null
        show { confirmed = it }
        rule.onNodeWithText("Choose pages").performScrollTo().performClick()
        val field = rule.onNode(hasSetTextAction())
        field.performScrollTo().performClick()
        field.assertIsFocused()
        field.performTextInput("9")
        action().assertIsNotEnabled()
        field.performTextReplacement("2-3")
        action().assertIsEnabled()
        action().performClick()
        assertEquals(setOf(1, 2), confirmed!!.pages)
    }

    @Test
    fun aPictureIsAskedForBeforeTheActionTurnsOn() {
        show()
        rule.onNodeWithText("Picture").performClick()
        rule.onNodeWithText("Choose picture").performScrollTo().assertOnScreen()
        rule.onNodeWithText("Choose a picture to add.").assertOnScreen()
        action().assertIsNotEnabled()
    }

    // ---- W1-D: inside Edit PDF the mark goes on the page being shown, not page 1

    private val landscape: Bitmap = Bitmap.createBitmap(848, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }

    /** R368 (d): a stamp set up and not added yet is handed on to be kept, and the page starts with it the next time. */
    @Test
    fun aStampBeingSetUpIsKeptAndStartedWith() {
        var kept: String? = null
        var given by androidx.compose.runtime.mutableStateOf<String?>(null)
        var round by androidx.compose.runtime.mutableIntStateOf(0)
        var waiting = false
        rule.setContent {
            MaterialTheme {
                androidx.compose.runtime.key(round) {
                    val host = com.example.scanpro.feature.tools.edit.EditHost(
                        bar = {}, onClose = {}, onUnapplied = { waiting = it != null }, markSetup = given, onMarkSetup = { kept = it }
                    )
                    AddImagePageContent(uri, facts, onDismiss = {}, onConfirm = {}, host = host, pageIndex = 0)
                }
            }
        }
        rule.waitForIdle()
        assertEquals("nothing set up", null, kept)
        rule.onNodeWithText("APPROVED").performScrollTo().performClick()
        rule.waitUntil(10_000) { kept != null }
        val setup = com.example.scanpro.feature.tools.image.MarkSetup.decode(kept!!)!!
        assertEquals(1, setup.preset)
        given = kept; round = 1
        rule.waitForIdle()
        assertTrue("still to be added", waiting)
        rule.waitUntil(10_000) { kept != null }
        assertEquals(setup, com.example.scanpro.feature.tools.image.MarkSetup.decode(kept!!))
    }

    @Test
    fun insideEditPdfTheDefaultIsThePageShownAndItsNameSaysSo() {
        var confirmed: PdfAddImageTools.Options? = null
        val seventh = PdfFacts(10, 120_000, landscape, 842, 595)
        rule.setContent { MaterialTheme { AddImagePageContent(uri, seventh, onDismiss = {}, onConfirm = { confirmed = it }, pageIndex = 6) } }
        rule.waitForIdle()
        rule.onNodeWithText("This page").performScrollTo().assertOnScreen()
        assertEquals("page 1 is not offered by name here", 0, rule.onAllNodesWithText("First page").fetchSemanticsNodes().size)
        rule.onNodeWithText("PAID").performScrollTo().performClick()
        action().performClick()
        assertEquals(setOf(6), confirmed!!.pages)
        rule.onNodeWithText("All pages").performScrollTo().performClick()
        action().performClick()
        assertEquals(null, confirmed!!.pages)
    }

    @Test
    fun onItsOwnTheToolStillOffersFirstPage() {
        show()
        rule.onNodeWithText("First page").performScrollTo().assertOnScreen()
        assertEquals(0, rule.onAllNodesWithText("This page").fetchSemanticsNodes().size)
    }

    @Test
    fun thePageShownIsHeldToThePagesThereAre() {
        var confirmed: PdfAddImageTools.Options? = null
        rule.setContent { MaterialTheme { AddImagePageContent(uri, facts, onDismiss = {}, onConfirm = { confirmed = it }, pageIndex = 40) } }
        rule.waitForIdle()
        action().performClick()
        assertEquals(setOf(2), confirmed!!.pages)
    }

    /** Rotate: its slider sits on screen at 360 dp, and the preview offers TalkBack actions to turn and resize. */
    @Config(qualifiers = "w360dp-h740dp-xxhdpi")
    @Test
    fun theRotateSliderFitsAt360DpAndThePreviewOffersTurnAndSizeActions() {
        show()
        rule.onNodeWithText("Rotate").performScrollTo().assertOnScreen()
        val actions = rule.onNodeWithTag(ADD_IMAGE_PREVIEW_TAG).fetchSemanticsNode().children
            .flatMap { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.CustomActions).orEmpty() }
            .map { it.label }
        assertEquals(listOf("Rotate left 15°", "Rotate right 15°", "Bigger", "Smaller"), actions)
    }

    /** F1030: the border's own choices take the place of the stamp's, the page keeps its height, and what is shown is added. */
    @Test
    fun aPageBorderHasItsOwnChoicesAndReachesTheAction() {
        var confirmed: PdfAddImageTools.Options? = null
        show { confirmed = it }
        rule.onNodeWithText("Page border").performScrollTo().performClick()
        assertEquals(0, rule.onAllNodes(hasText("APPROVED")).fetchSemanticsNodes().size)
        rule.onNodeWithText("Thick").performScrollTo().performClick()
        rule.onNodeWithText("Double line").performScrollTo().performClick()
        val blue = rule.onNodeWithTag("colour-dot-ff1565c0").performScrollTo()
        assertEquals(48f, dp(blue.fetchSemanticsNode().boundsInRoot.height), 0.5f)
        blue.performClick()
        rule.onNodeWithTag("border-distance").performScrollTo().assertOnScreen()
        assertEquals("preview height", 320f, dp(rule.onNodeWithTag(ADD_IMAGE_PREVIEW_TAG).fetchSemanticsNode().boundsInRoot.height), 0.5f)
        action().assertIsEnabled()
        action().performClick()
        val border = confirmed!!.mark as Mark.Border
        assertEquals(Mark.Border(0xFF1565C0.toInt(), 5f, Mark.Border().insetPt, true), border)
    }

    @Test
    fun theBorderIsDrawnOnThePreviewAtItsPlace() {
        show()
        rule.onNodeWithText("Page border").performScrollTo().performClick()
        rule.waitForIdle()
        val shot = rule.onNodeWithTag(ADD_IMAGE_PREVIEW_TAG).performScrollTo().captureToImage().asAndroidBitmap()
        val y = shot.height / 2
        val dark = (0 until shot.width).filter { Color.red(shot.getPixel(it, y)) < 110 && Color.red(shot.getPixel(it, y + 40)) < 110 }
        assertTrue("a line left and right of the middle: $dark", dark.any { it < shot.width / 2 } && dark.any { it > shot.width / 2 })
        assertEquals("the same distance on both sides", dark.first().toFloat(), (shot.width - 1 - dark.last()).toFloat(), 3f)
        java.io.File("build/screenshots").apply { mkdirs() }.resolve("page_border.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
