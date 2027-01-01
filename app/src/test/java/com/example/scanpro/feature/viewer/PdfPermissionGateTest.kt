package com.example.scanpro.feature.viewer

import android.app.Application
import android.net.Uri
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintJob
import android.print.PrintManager
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.children
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.imaging.PdfLimits
import com.example.scanpro.imaging.PdfSecurity
import com.example.scanpro.imaging.ProtectRequest
import com.example.scanpro.model.ThemeMode
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper

/**
 * Owner's report: a PDF protected with "Opens, but can't be printed, copied or edited" was printed from the viewer all the
 * same, since the viewer shows an unlocked copy. Print and "as pictures" now ask for the permissions password first.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi",
    shadows = [RecordingPdfRenderer::class, RecordingPdfPage::class, CountingPrintManager::class]
)
class PdfPermissionGateTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()

    @get:Rule val folder = TemporaryFolder()

    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()

    @Before fun reset() {
        RecordingPdfRenderer.reset()
        CountingPrintManager.jobs.set(0)
        PDFBoxResourceLoader.init(ctx)
    }

    private fun plain(): File = folder.newFile("open.pdf").also { file ->
        PDDocument().use { doc -> repeat(2) { doc.addPage(PDPage()) }; doc.save(file) }
    }

    private fun restricted(open: String? = null): File = File(folder.root, "contract.pdf").also {
        PdfSecurity.protect(plain(), it, ProtectRequest(openPassword = open, permissionsPassword = OWNER))
    }

    /** The real viewer on [file], with its first pages drawn. */
    private fun openViewer(file: File) {
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                PdfViewerScreen(title = "contract.pdf", pdfUri = Uri.fromFile(file), onBack = {}, onShare = {}, firstPageMaxWaitMs = 0)
            }
        }
        rule.waitUntil(30_000) { RecordingPdfRenderer.uses.count { it.width == 0 } >= RecordingPdfRenderer.pages }
        rule.waitForIdle()
    }

    /**
     * What the question on screen is made of, null when there is none. Read straight from its window: a Material dialog with a
     * text field never goes idle under Robolectric (BUILD_AND_TEST.md), and the test rule's own finders wait for that.
     */
    private fun question(): List<SemanticsNode>? {
        val root = ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }?.window?.decorView?.let(::composeRoot) ?: return null
        return root.semanticsOwner.getAllSemanticsNodes(mergingEnabled = true).takeIf { nodes -> nodes.any { it.tag == PDF_PERMISSION_DIALOG_TAG } }
    }

    private fun composeRoot(view: View): RootForTest? =
        view as? RootForTest ?: (view as? ViewGroup)?.children?.firstNotNullOfOrNull(::composeRoot)

    private val SemanticsNode.tag get() = config.getOrNull(SemanticsProperties.TestTag)
    private fun says(id: Int) = question().orEmpty().any { node ->
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == ctx.getString(id) }
    }

    /** Waits for [what], moving the test's clock and the main thread on by hand. */
    private fun until(what: () -> Boolean) {
        val end = System.nanoTime() + 30_000_000_000
        while (true) {
            rule.mainClock.advanceTimeByFrame()
            ShadowLooper.idleMainLooper(16, TimeUnit.MILLISECONDS)
            if (what()) return
            assertTrue("nothing happened within 30 s", System.nanoTime() < end)
            Thread.sleep(5)
        }
    }

    private fun type(password: String) {
        question()!!.single { it.tag == VIEWER_PASSWORD_FIELD_TAG }.config[SemanticsActions.SetText].action!!(AnnotatedString(password))
        until { !question()!!.single { it.tag == PDF_PERMISSION_CONFIRM_TAG }.config.contains(SemanticsProperties.Disabled) }
        question()!!.single { it.tag == PDF_PERMISSION_CONFIRM_TAG }.config[SemanticsActions.OnClick].action!!()
    }

    private fun tapCancel() {
        question()!!.single { node -> node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == ctx.getString(R.string.common_cancel) } == true }
            .config[SemanticsActions.OnClick].action!!()
    }

    private fun tapPrint() {
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText(ctx.getString(R.string.doc_print)).performClick()
    }

    @Test fun printAsksForThePermissionsPasswordFirst() {
        openViewer(restricted())
        tapPrint()
        until { says(R.string.viewer_limit_print_body) }
        assertEquals("nothing is printed before the password", 0, CountingPrintManager.jobs.get())

        type("not-the-password")
        until { says(R.string.viewer_wrong_password) }
        assertEquals("a wrong password prints nothing", 0, CountingPrintManager.jobs.get())

        type(OWNER)
        until { CountingPrintManager.jobs.get() == 1 }
        until { question() == null }

        tapPrint()
        until { CountingPrintManager.jobs.get() == 2 }
        assertNull("asked once for this open PDF", question())
    }

    @Test fun cancelPrintsNothing() {
        openViewer(restricted())
        tapPrint()
        until { says(R.string.viewer_limit_print_body) }
        tapCancel()
        until { question() == null }
        assertEquals(0, CountingPrintManager.jobs.get())
    }

    @Test fun aPdfWithoutLimitsPrintsAtOnce() {
        openViewer(plain())
        tapPrint()
        until { CountingPrintManager.jobs.get() == 1 }
        assertNull(question())
    }

    @Test fun markUpAsksForThePermissionsPasswordFirst() {
        openViewer(restricted())
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText(ctx.getString(R.string.viewer_mk_short)).performClick()
        until { says(R.string.viewer_limit_change_body) }
        tapCancel()
        until { question() == null }
        rule.onNodeWithTag("viewer_markup_save").assertDoesNotExist()

        rule.onNodeWithText(ctx.getString(R.string.viewer_mk_short)).performClick()
        until { says(R.string.viewer_limit_change_body) }
        type(OWNER)
        until { question() == null }
        rule.mainClock.autoAdvance = true
        rule.onNodeWithTag("viewer_markup_save").assertExists()
    }

    @Test fun aPdfThatOnlyForbidsPrintingIsMarkedUpAtOnce() {
        val file = File(folder.root, "no-print.pdf")
        PdfSecurity.restrict(plain(), file, AccessPermission().apply { setCanPrint(false) }.permissionBytes)
        openViewer(file)
        rule.onNodeWithText(ctx.getString(R.string.viewer_mk_short)).performClick()
        rule.waitUntil(30_000) { rule.onAllNodesWithTag("viewer_markup_save").fetchSemanticsNodes().isNotEmpty() }
        assertNull(question())
    }

    @Test fun picturesOfARestrictedPdfAskToo() {
        openViewer(restricted())
        rule.onNodeWithText(ctx.getString(R.string.common_share)).performClick()
        rule.onNodeWithText(ctx.getString(R.string.share_mode_images)).performScrollTo().performClick()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("viewer-share-go").performScrollTo().performClick()
        until { says(R.string.viewer_limit_copy_body) }
    }

    @Test fun theLimitsAndThePermissionsPasswordAreRead() {
        val both = Uri.fromFile(restricted(open = OPEN))
        val limits = PdfSecurity.limits(ctx, both, OPEN)
        assertFalse(limits.canPrint)
        assertFalse(limits.canCopy)
        assertFalse("the open password lifts nothing", PdfSecurity.isPermissionsPassword(ctx, both, OPEN))
        assertFalse(PdfSecurity.isPermissionsPassword(ctx, both, "neither-of-them"))
        assertTrue(PdfSecurity.isPermissionsPassword(ctx, both, OWNER))
        val opened = PdfSecurity.limits(ctx, both, OWNER)
        assertTrue("opened with the permissions password: every right", opened.canPrint && opened.canCopy)
        assertTrue("not known: as before", PdfLimits.UNKNOWN.canPrint && PdfLimits.UNKNOWN.canCopy)
        assertTrue(PdfLimits.NONE.canPrint && PdfLimits.NONE.canCopy)
    }

    /** The dialog's real body in the space a dialog leaves it on a 360 dp phone at 2x text: nothing wider, the field whole. */
    @Test fun theQuestionFitsASmallPhoneAtLargeText() {
        var sent = 0
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                    Box(Modifier.requiredSize(264.dp, 240.dp)) {
                        var typed by remember { mutableStateOf("") }
                        PdfPermissionFields(PdfRight.PRINT, typed, { typed = it }, error = ctx.getString(R.string.viewer_wrong_password), onDone = { sent++ })
                    }
                }
            }
        }
        val density = rule.density.density
        val field = rule.onNodeWithTag(VIEWER_PASSWORD_FIELD_TAG).performScrollTo()
        field.performTextInput("secret")
        val bounds = field.fetchSemanticsNode().boundsInRoot
        assertTrue("the field is inside the dialog, was $bounds", bounds.width / density in 200f..264.5f)
        assertTrue("and keeps its height, was $bounds", bounds.height / density in 48f..160f)
        field.performImeAction()
        assertEquals(1, sent)
        rule.onNodeWithText(ctx.getString(R.string.viewer_wrong_password)).performScrollTo()
        rule.onNodeWithText(ctx.getString(R.string.viewer_limit_print_body)).performScrollTo()
    }

    private companion object {
        const val OWNER = "owner-secret-1"
        const val OPEN = "open-secret-1"
    }
}

/** Counts the print jobs started instead of asking a print service, which Robolectric does not have. */
@Suppress("unused", "UNUSED_PARAMETER")
@Implements(PrintManager::class)
class CountingPrintManager {
    @Implementation
    protected fun print(name: String, adapter: PrintDocumentAdapter, attributes: PrintAttributes?): PrintJob? {
        jobs.incrementAndGet()
        return null
    }

    companion object {
        val jobs = AtomicInteger()
    }
}
