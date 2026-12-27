package com.example.scanpro.feature.tools.image

import android.app.Application
import android.net.Uri
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.ui.Sweep
import com.example.scanpro.feature.tools.edit.PasswordPurpose
import com.example.scanpro.feature.tools.ThreePagePdfRenderer
import com.example.scanpro.imaging.PdfSecurity
import com.example.scanpro.imaging.ProtectRequest
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.core.designsystem.ScanProTheme
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F908: Images to PDF took pages out of a PDF that forbids copying without asking for its permissions password. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xhdpi", shadows = [ThreePagePdfRenderer::class])
internal class PdfPagesPermissionTest {
    @get:Rule val rule = Sweep.newRule()
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val pagesShown = hasTestTag("pdf_pages_add")
    private val passwordAsked = hasSetTextAction()

    private fun show(open: String?, limited: Boolean = true) {
        PDFBoxResourceLoader.init(app)
        val plain = File(app.cacheDir, "plain.pdf")
        PDDocument().use { doc -> repeat(3) { doc.addPage(PDPage()) }; doc.save(plain) }
        val pdf = if (!limited) plain else File(app.cacheDir, "limited.pdf").also {
            PdfSecurity.protect(plain, it, ProtectRequest(openPassword = open, permissionsPassword = "owner-pass"))
        }
        rule.mainClock.autoAdvance = false
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                PdfPagesForImages(Uri.fromFile(pdf), pdf.name, dirFor = { app.cacheDir }, onDismiss = {}, onPages = { _, _ -> })
            }
        }
    }

    /** The loading look never stands still, so the clock is moved by hand. */
    private fun waitFor(matcher: SemanticsMatcher) {
        val deadline = System.currentTimeMillis() + 30_000
        while (rule.onAllNodes(matcher).fetchSemanticsNodes().isEmpty()) {
            check(System.currentTimeMillis() < deadline) { "not shown: ${matcher.description}" }
            Thread.sleep(20)
            Sweep.settle(rule)
        }
    }

    private fun type(password: String) {
        rule.onNode(passwordAsked).performTextReplacement(password)
        rule.onNodeWithText(app.getString(R.string.common_continue)).performClick()
        Sweep.settle(rule)
    }

    @Test fun aPdfThatForbidsCopyingAsksForItsPermissionsPassword() {
        show(open = null)
        waitFor(passwordAsked)
        rule.onAllNodes(pagesShown).fetchSemanticsNodes().let { assert(it.isEmpty()) }
        type("wrong")
        waitFor(hasText(app.getString(R.string.tools_wrong_password_try_again)))
        type("owner-pass")
        waitFor(pagesShown)
    }

    @Test fun theOpenPasswordAloneIsNotEnough() {
        show(open = "open-pass")
        waitFor(passwordAsked)
        type("open-pass")
        waitFor(hasText(app.getString(PasswordPurpose.COPY.label)))
        rule.onAllNodes(pagesShown).fetchSemanticsNodes().let { assert(it.isEmpty()) }
        type("owner-pass")
        waitFor(pagesShown)
    }

    @Test fun thePermissionsPasswordGivenAtOnceIsEnough() {
        show(open = "open-pass")
        waitFor(passwordAsked)
        type("owner-pass")
        waitFor(pagesShown)
    }

    @Test fun aPdfWithoutLimitsAsksNothing() {
        show(open = null, limited = false)
        waitFor(pagesShown)
    }
}
