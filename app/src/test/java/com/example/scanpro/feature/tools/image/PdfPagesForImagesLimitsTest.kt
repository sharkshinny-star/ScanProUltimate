package com.example.scanpro.feature.tools.image

import android.app.Application
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.AnnotatedString
import androidx.core.view.children
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.feature.tools.LockedPdfRenderer
import com.example.scanpro.feature.tools.ThreePagePdfRenderer
import com.example.scanpro.imaging.PdfSecurity
import com.example.scanpro.imaging.ProtectRequest
import com.example.scanpro.model.ThemeMode
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import java.io.File
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper

/** Opens the real page on a PDF and reads and answers what is on screen. */
internal abstract class PdfPagesForImagesTestBase {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()

    @get:Rule val folder = TemporaryFolder()

    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()
    protected var dismissed = 0
    protected var added = 0

    @Before fun fonts() = PDFBoxResourceLoader.init(ctx)

    protected fun pdf(protect: ProtectRequest?): File {
        val plain = folder.newFile("plain.pdf")
        PDDocument().use { doc -> repeat(3) { doc.addPage(PDPage()) }; doc.save(plain) }
        return if (protect == null) plain else File(folder.root, "contract.pdf").also { PdfSecurity.protect(plain, it, protect) }
    }

    protected fun open(file: File) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                PdfPagesForImages(Uri.fromFile(file), "contract.pdf", { folder.root }, onDismiss = { dismissed++ }, onPages = { _, _ -> added++ })
            }
        }
    }

    // Read straight from the window: a dialog with a text field never goes idle under Robolectric (BUILD_AND_TEST.md).
    protected fun nodes(): List<SemanticsNode> =
        ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }?.window?.decorView?.let(::composeRoot)
            ?.semanticsOwner?.getAllSemanticsNodes(mergingEnabled = true).orEmpty()

    private fun composeRoot(view: View): RootForTest? =
        view as? RootForTest ?: (view as? ViewGroup)?.children?.firstNotNullOfOrNull(::composeRoot)

    protected fun node(text: Int) = nodes().firstOrNull { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == ctx.getString(text) } }
    protected fun pagesShown() = nodes().any { it.config.getOrNull(SemanticsProperties.TestTag) == "pdf_pages_add" && !it.config.contains(SemanticsProperties.Disabled) }

    protected fun until(what: () -> Boolean) {
        val end = System.nanoTime() + 30_000_000_000
        while (true) {
            rule.mainClock.advanceTimeByFrame()
            ShadowLooper.idleMainLooper(16, TimeUnit.MILLISECONDS)
            if (what()) return
            assertTrue("nothing happened within 30 s", System.nanoTime() < end)
            Thread.sleep(5)
        }
    }

    protected fun answer(password: String, button: Int) {
        nodes().single { it.config.contains(SemanticsActions.SetText) }.config[SemanticsActions.SetText].action!!(AnnotatedString(password))
        until { node(button)?.config?.contains(SemanticsProperties.Disabled) == false }
        node(button)!!.config[SemanticsActions.OnClick].action!!()
    }

    protected companion object {
        const val OPEN = "open-pass-1"
        const val OWNER = "owner-pass-1"
    }
}

/** R413: pages of a PDF that forbids copying join Images to PDF only after its permissions password. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h740dp-xhdpi", shadows = [ThreePagePdfRenderer::class])
internal class PdfPagesForImagesLimitsTest : PdfPagesForImagesTestBase() {
    @Test fun aPdfThatForbidsCopyingAsksFirstAndTheRightPasswordShowsItsPages() {
        open(pdf(ProtectRequest(permissionsPassword = OWNER)))
        until { node(R.string.viewer_limit_copy_body) != null || pagesShown() }
        assertFalse("no page is shown before the password", pagesShown())

        answer("not-the-password", R.string.common_continue)
        until { node(R.string.viewer_wrong_password) != null }
        assertFalse(pagesShown())

        answer(OWNER, R.string.common_continue)
        until { pagesShown() }
    }

    @Test fun cancelAddsNothingAndClosesThePage() {
        open(pdf(ProtectRequest(permissionsPassword = OWNER)))
        until { node(R.string.viewer_limit_copy_body) != null }
        node(R.string.common_cancel)!!.config[SemanticsActions.OnClick].action!!()
        until { dismissed == 1 }
        assertEquals(0, added)
    }

    @Test fun aPdfWithoutLimitsIsNotAskedAbout() {
        open(pdf(null))
        until { pagesShown() || node(R.string.viewer_limit_copy_body) != null }
        assertTrue(pagesShown())
    }
}

/** The same with a renderer that refuses the file, as a phone refuses a PDF with an open password. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h740dp-xhdpi", shadows = [LockedPdfRenderer::class])
internal class PdfPagesForImagesBothPasswordsTest : PdfPagesForImagesTestBase() {
    @Test fun thePasswordThatOnlyOpensThePdfIsNotEnough() {
        open(pdf(ProtectRequest(openPassword = OPEN, permissionsPassword = OWNER)))
        until { nodes().any { it.config.contains(SemanticsActions.SetText) } }
        assertTrue("first the password that opens it", node(R.string.viewer_limit_copy_body) == null)
        answer(OPEN, R.string.common_continue)
        until { node(R.string.viewer_limit_copy_body) != null }
        answer(OWNER, R.string.common_continue)
        // Past the question: no page can be drawn here, which the page only finds out once it may open the PDF.
        until { node(R.string.edit_err_cannot_read) != null }
        assertEquals(0, dismissed)
    }

    /** The permissions password opens it with every right, so there is no second question. */
    @Test fun thePermissionsPasswordIsAskedOnlyOnce() {
        open(pdf(ProtectRequest(openPassword = OPEN, permissionsPassword = OWNER)))
        until { nodes().any { it.config.contains(SemanticsActions.SetText) } }
        answer(OWNER, R.string.common_continue)
        until { node(R.string.edit_err_cannot_read) != null || node(R.string.viewer_limit_copy_body) != null }
        assertTrue(node(R.string.viewer_limit_copy_body) == null)
    }
}
