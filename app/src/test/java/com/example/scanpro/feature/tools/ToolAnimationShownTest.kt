package com.example.scanpro.feature.tools

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.data.SignatureLibrary
import com.example.scanpro.feature.tools.convert.FileInfoScreen
import com.example.scanpro.feature.tools.edit.EditHost
import com.example.scanpro.feature.tools.edit.EditSignDraft
import com.example.scanpro.feature.tools.edit.SIGN_BOTTOM_TAG
import com.example.scanpro.feature.tools.edit.SignModePage
import com.example.scanpro.feature.tools.edit.SignPageSource
import com.example.scanpro.feature.tools.image.ImageCropEditor
import com.example.scanpro.feature.tools.image.ImagesToPdfEditor
import com.example.scanpro.feature.tools.pages.PdfPageOrganizerSheet
import com.example.scanpro.imaging.FakePdfRenderer
import com.example.scanpro.imaging.FakePdfRendererPage
import com.example.scanpro.imaging.metadata.DetectedFormat
import com.example.scanpro.imaging.metadata.FileFamily
import com.example.scanpro.imaging.metadata.FileMetadata
import com.example.scanpro.imaging.metadata.MetadataAbilities
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
import java.io.File

/**
 * Owner, 2026-12-26: "Few tools animations are missing". [ToolDemoCoverageTest] asks that every tool has an animation;
 * this asks that the screen the tool opens lets one see it: its card, its help button or the "How it works" menu row.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xhdpi", shadows = [FakePdfRenderer::class, FakePdfRendererPage::class])
class ToolAnimationShownTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val files = ToolScreenFixture(rule)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var shown by mutableStateOf<Pair<String, @Composable () -> Unit>?>(null)

    @Before fun setUp() {
        PDFBoxResourceLoader.init(context)
        FakePdfRenderer.reset(PAGES)
        // Not a new user: the cards are folded, as on every later visit.
        context.getSharedPreferences("first_run_hints", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @After fun tearDown() = scope.cancel()

    private fun text(id: Int) = context.getString(id)
    private fun count(matcher: SemanticsMatcher) = rule.onAllNodes(matcher).fetchSemanticsNodes().size

    private fun appears(matcher: SemanticsMatcher) = runCatching { rule.waitUntil(5_000) { count(matcher) > 0 } }.isSuccess

    /** Opens [screen] and the demonstration on it; null when [id]'s animation then plays, else what is wrong. */
    private fun problem(id: String, screen: @Composable () -> Unit): String? {
        shown = id to screen
        rule.waitForIdle()
        val card = hasStateDescription(text(R.string.tool_demo_hidden))
        val button = hasContentDescription(text(R.string.tool_demo_how_it_works)) and hasClickAction()
        val more = hasContentDescription(text(R.string.common_more)) and hasClickAction() and ENABLED
        if (!appears(card or button or more)) return "$id: no card, help button or menu"
        when {
            // By its action, not by a touch: a page still loading its picture moves the card under the finger.
            count(card) > 0 -> rule.onAllNodes(card).onFirst().performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            count(button) > 0 -> rule.onAllNodes(button).onFirst().performClick()
            else -> {
                // The bar's own menu, the topmost: Organise pages has one on every page too.
                val tops = rule.onAllNodes(more).fetchSemanticsNodes().map { it.boundsInRoot.top }
                rule.onAllNodes(more)[tops.indexOf(tops.min())].performClick()
                val row = hasText(text(R.string.tool_demo_how_it_works)) and hasClickAction()
                if (!appears(row)) return "$id: no How it works in the menu"
                rule.onAllNodes(row).onFirst().performClick()
            }
        }
        return if (appears(hasTestTag("tool-demo-$id"))) null else "$id: its animation does not play"
    }

    private fun start() = rule.setContent { ScanProTheme { shown?.let { (id, screen) -> key(id) { screen() } } } }

    @Test fun everyToolWithAFirstPageShowsItThere() {
        start()
        val picks = listOf(PickFile(Uri.fromFile(File(context.cacheDir, "A.pdf")), "A.pdf", 1_000, 4096L, null))
        val wrong = PAGE_TOOL_IDS.mapNotNull { id ->
            problem(id) {
                ToolStartPage(
                    tool = ALL_TOOLS.first { it.id == id }, kind = pickKindFor(id)!!, files = picks,
                    onBrowse = {}, onUse = {}, onRemoveRecent = {}, onClearRecent = {}, onClose = {}
                )
            }
        }
        assertEquals("tools whose first page hides the animation", emptyList<String>(), wrong)
    }

    private fun signScreen(): @Composable () -> Unit {
        val pdf = files.pdf
        val draft = EditSignDraft(context, SavedStateHandle(), scope, SignatureLibrary(context)) { File(context.cacheDir, "shown_stamps") }
        val pages = SignPageSource(PAGES, render = { _, w -> Bitmap.createBitmap(w.coerceAtLeast(1), (w * 1.415f).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888) }, aspect = { 1.415f })
        return { SignModePage(pdf, draft, 0, onClose = {}, host = EditHost(bar = {}, onClose = {}), pages = pages) }
    }

    /**
     * The tools with no first page of their own, and the screens a tool opens on straight from a file in the viewer or
     * Files, where the first page is skipped. Left out on purpose: the QR maker and the viewer (no animation), Edit PDF
     * (its bar has no room on a phone; the first page has the card and the editor its own tour) and Add scan, which
     * goes on to the camera.
     */
    @Test fun theScreenAFileOpensShowsItToo() {
        start()
        val picture = files.picture
        val pdf = files.pdf
        val meta = FileMetadata("report.pdf", DetectedFormat(FileFamily.PDF, "PDF", "pdf", "application/pdf"), 1000, emptyList(), MetadataAbilities())
        val sweep = mapOf("office" to "officeToPdf", "compress_img" to "compressImage", "convert_img" to "convertImage", "resize_img" to "resizeImage", "enhance_img" to "enhanceImage", PASSPORT_ID to "passportPhotos", "img2text" to "imageToText", "translate" to "translate")
        val screens = buildMap<String, @Composable () -> Unit> {
            sweep.forEach { (id, name) -> put(id) { TOOL_SCREENS.getValue(name).content(files) } }
            put("crop_img") { ImageCropEditor(picture.path!!, onDismiss = {}, onConfirm = {}) }
            put("img2pdf") { ImagesToPdfEditor(listOf(picture), { "Photo" }, onDismiss = {}, onConfirm = {}, onScan = {}) }
            listOf("organize", "rotate", "extract", DELETE_PAGES_ID).forEach { id ->
                put(id) { PdfPageOrganizerSheet(pdf, if (id == DELETE_PAGES_ID) "delete" else id, onClose = {}, onApply = { _, _, _ -> }) }
            }
            put("pdf_info") { FileInfoScreen(FileInfoSession(pdf, meta), onDismiss = {}, onSave = {}, onExport = {}) }
            put("sign", signScreen())
        }
        val covered = PAGE_TOOL_IDS + screens.keys + setOf(QR_GENERATOR_ID, VIEWER_TOOL.id, CONVERT_TO_PDF_ID) // Convert to PDF goes on to Images or Office to PDF
        assertEquals("a tool with no screen here", emptyList<String>(), ALL_TOOLS.map { it.id } - covered)
        assertEquals("screens that hide the animation", emptyList<String>(), screens.mapNotNull { (id, screen) -> problem(id, screen) })
    }

    /** The help button in Crop photo and Sign: 48 dp, whole, and the page or picture keeps its room. */
    @Test fun theHelpButtonsAreWholeOnASmallPhone() {
        start()
        val picture = files.picture
        shown = "crop_img" to { ImageCropEditor(picture.path!!, onDismiss = {}, onConfirm = {}) }
        rule.waitForIdle()
        val help = hasContentDescription(text(R.string.tool_demo_how_it_works)) and hasClickAction()
        val frame = hasContentDescription(text(R.string.img_crop_frame))
        rule.waitUntil(10_000) { count(frame) == 1 }
        fun dp(px: Float) = px / rule.density.density
        val button = rule.onNode(help).fetchSemanticsNode().touchBoundsInRoot
        val area = rule.onNode(frame).fetchSemanticsNode().boundsInRoot
        assertEquals(48f, dp(button.width), 0.6f)
        assertEquals(48f, dp(button.height), 0.6f)
        assertTrue("on screen: $button", button.left >= 0f && dp(button.right) <= 360f && dp(button.bottom) <= 640f)
        assertTrue("under the picture: $button $area", button.top >= area.bottom)
        assertTrue("the picture keeps its room: ${dp(area.height)} dp", dp(area.height) >= 300f)

        shown = "sign" to signScreen()
        rule.waitUntil(10_000) { count(hasTestTag(SIGN_BOTTOM_TAG)) == 1 }
        val inBar = rule.onNode(help).fetchSemanticsNode().touchBoundsInRoot
        val bar = rule.onNodeWithTag(SIGN_BOTTOM_TAG).fetchSemanticsNode().boundsInRoot
        assertEquals(48f, dp(inBar.width), 0.6f)
        assertEquals(48f, dp(inBar.height), 0.6f)
        assertTrue("inside the bottom bar: $inBar $bar", inBar.top >= bar.top && inBar.bottom <= bar.bottom && dp(inBar.right) <= 360f)
    }

    private companion object {
        const val PAGES = 3
        val ENABLED = SemanticsMatcher("is enabled") { it.config.getOrNull(SemanticsProperties.Disabled) == null }
    }
}
