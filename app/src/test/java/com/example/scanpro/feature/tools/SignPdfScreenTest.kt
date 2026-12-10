package com.example.scanpro.feature.tools

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.data.SignatureLibrary
import com.example.scanpro.feature.tools.sign.SignPdfScreen
import com.example.scanpro.feature.tools.sign.SignPdfViewModel
import com.example.scanpro.feature.viewer.OnePagePdfRenderer
import com.example.scanpro.imaging.SignPlacement
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import java.io.File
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

/**
 * R44: renders the real Sign PDF screen. The page picture is a stand-in image (the platform PdfRenderer does not render
 * under Robolectric), so the stamps are not fitted to a page shape here; this does not close the R44 device checks.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    application = Application::class,
    qualifiers = "w411dp-h891dp-xxhdpi",
    shadows = [OnePagePdfRenderer::class]
)
class SignPdfScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    private fun pdf(userPassword: String? = null): File {
        val file = File(context.cacheDir, "sign_screen_${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            doc.addPage(PDPage(PDRectangle.A4))
            if (userPassword != null) {
                doc.protect(StandardProtectionPolicy("owner-secret", userPassword, AccessPermission()).apply { encryptionKeyLength = 128 })
            }
            doc.save(file)
        }
        return file
    }

    private val whitePage: suspend (File, Int, Int) -> Bitmap? = { _, _, width ->
        Bitmap.createBitmap(width, (width * 842f / 595f).toInt(), Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
    }

    private fun show(vm: SignPdfViewModel, signed: MutableList<List<SignPlacement>> = mutableListOf(), closed: () -> Unit = {}) {
        rule.setContent {
            MaterialTheme {
                SignPdfScreen(vm, busy = false, onSign = { _, placements, _ -> signed += placements }, onClosed = closed, pageImage = whitePage)
            }
        }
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

    private fun openPlain(vm: SignPdfViewModel) {
        vm.open(Uri.fromFile(pdf()))
        waitFor("file opened") { vm.state.value.file != null }
    }

    @Test fun addingATextStampEnablesSaveAndSignsOnePlacement() {
        val vm = SignPdfViewModel(context, SignatureLibrary(context), SavedStateHandle())
        val signed = mutableListOf<List<SignPlacement>>()
        openPlain(vm)
        show(vm, signed)
        settle()
        val density = context.resources.displayMetrics.density
        rule.onNodeWithText("Save").assertIsNotEnabled()
        val addText = rule.onNodeWithText("Text or date")
        assertTrue("add-text button touch height", addText.fetchSemanticsNode().touchBoundsInRoot.height / density >= 47.5f)
        // The dialog's own Add button is not driven: a Material dialog holding a text field never goes idle in
        // Robolectric (see DialogKeyboardLayoutTest), so the stamp is added through the same view model call.
        rule.runOnUiThread { vm.addText("12 Jan 2026") }
        waitFor("stamp placed") { vm.state.value.placements.size == 1 }
        val placement = vm.state.value.placements.single()
        assertEquals(0, placement.pageIndex)
        assertTrue(placement.centerX in 0f..1f && placement.centerY in 0f..1f)
        val save = rule.onNodeWithText("Save")
        save.assertIsEnabled()
        assertTrue("save touch height", save.fetchSemanticsNode().touchBoundsInRoot.height / density >= 47.5f)
        // A date stamp is as big as its text (about 116 x 30 dp): its height is under 48 dp by design; it can be enlarged with the Size slider.
        // The stamp picture is decoded off the main thread; in the full suite it can reach the unmerged tree a frame
        // before the merged one, so wait for the node the finder reads rather than only the view model.
        val stampText = context.getString(com.example.scanpro.R.string.sign_stamp_description, 1)
        waitFor("stamp drawn") { rule.onAllNodesWithContentDescription(stampText).fetchSemanticsNodes().isNotEmpty() }
        val stamp = rule.onNodeWithContentDescriptionStamp().fetchSemanticsNode().boundsInRoot
        assertTrue("stamp ${stamp.width / density} x ${stamp.height / density} dp", stamp.width / density >= 48f && stamp.height / density >= 24f)
        save.performClick()
        settle()
        assertEquals(1, signed.single().size)
    }

    /** The password dialog itself holds a text field and cannot be rendered here, so this checks what drives it. */
    @Test fun aProtectedFileAsksForItsPassword() {
        val vm = SignPdfViewModel(context, SignatureLibrary(context), SavedStateHandle())
        val file = pdf(userPassword = "user-secret")
        vm.open(Uri.fromFile(file))
        waitFor("password requested") { vm.state.value.passwordFor == Uri.fromFile(file) }
        assertEquals(null, vm.state.value.file)
        assertTrue(!vm.state.value.wrongPassword)
    }

    @Test fun backWithAStampAsksBeforeDiscarding() {
        val vm = SignPdfViewModel(context, SignatureLibrary(context), SavedStateHandle())
        var closed = false
        openPlain(vm)
        show(vm, closed = { closed = true })
        settle()
        rule.runOnUiThread { vm.addText("12 Jan 2026") }
        waitFor("stamp placed") { vm.state.value.placements.size == 1 }
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
        rule.onNodeWithText("Discard your changes?").assertExists()
        assertTrue("not closed yet", !closed)
        rule.onNodeWithText("Discard").performClick()
        settle()
        assertTrue(closed)
    }

    /** tools-edit-image-2: on a 360 dp phone, Remove and "On every page" both fit the panel and offer Undo. */
    @Config(qualifiers = "w360dp-h740dp-xxhdpi")
    @Test fun removeAndEveryPageFitAtThreeSixtyDpAndOfferUndo() {
        val work = pdf()
        val stamp = File(context.cacheDir, "sign_stamps/stamp_layout.png").apply {
            parentFile?.mkdirs()
            val bitmap = Bitmap.createBitmap(200, 60, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }
            outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        val handle = SavedStateHandle(
            mapOf(
                "sign_file" to work.absolutePath, "sign_name" to "Contract", "sign_pages" to 3, "sign_signed" to false,
                "sign_page" to 0, "sign_stamps" to arrayListOf(stamp.absolutePath),
                "sign_geometry" to floatArrayOf(0f, 0.5f, 0.8f, 0.3f, 0f),
            )
        )
        val vm = SignPdfViewModel(context, SignatureLibrary(context), handle)
        show(vm)
        rule.runOnUiThread { vm.select(0) }
        settle()
        val density = context.resources.displayMetrics.density
        val rootWidth = rule.onRoot().fetchSemanticsNode().boundsInRoot.width
        for (label in listOf("Remove", "On every page")) {
            val node = rule.onNodeWithText(label).fetchSemanticsNode()
            assertTrue("$label touch height", node.touchBoundsInRoot.height / density >= 47.5f)
            assertTrue("$label inside the panel", node.boundsInRoot.left >= 0f && node.boundsInRoot.right <= rootWidth)
            assertTrue("$label not clipped", node.boundsInRoot.width / density >= 48f)
        }
        rule.onNodeWithText("On every page").performClick()
        waitFor("copied") { vm.state.value.placements.size == 3 }
        waitFor("copy snackbar") { rule.onAllNodesWithText("Added to 2 more pages").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Undo").performClick()
        waitFor("copies undone") { vm.state.value.placements.size == 1 }
        rule.runOnUiThread { vm.select(0) }
        settle()
        rule.onNodeWithText("Remove").performClick()
        waitFor("removed") { vm.state.value.placements.isEmpty() }
        waitFor("remove snackbar") { rule.onAllNodesWithText("Signature or text removed").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Undo").performClick()
        waitFor("restored") { vm.state.value.placements.size == 1 }
    }

    private fun androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, *>.onNodeWithContentDescriptionStamp() =
        onNodeWithContentDescription(context.getString(com.example.scanpro.R.string.sign_stamp_description, 1))
}
