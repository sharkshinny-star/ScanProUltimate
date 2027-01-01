package com.example.scanpro.feature.viewer

import android.app.Application
import android.net.Uri
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.imaging.PdfProtection
import com.example.scanpro.imaging.PdfSecurity
import com.example.scanpro.imaging.ProtectRequest
import com.example.scanpro.imaging.ViewerShareEngine
import com.example.scanpro.model.ThemeMode
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Viewer Share of selected pages (or a smaller copy) from a PDF that opens without a password but does not allow
 * printing, copying or editing: the shared copy keeps the same limits, and when they cannot be put on, nothing is shared
 * until the user says so.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi")
class ViewerShareRestrictionsTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val rule = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()

    private fun plain(name: String, pages: Int = 3): File {
        PDFBoxResourceLoader.init(ctx)
        val file = folder.newFile(name)
        PDDocument().use { doc -> repeat(pages) { doc.addPage(PDPage()) }; doc.save(file) }
        return file
    }

    private fun restricted(): File {
        val out = File(folder.root, "contract.pdf")
        PdfSecurity.protect(plain("open.pdf"), out, ProtectRequest(permissionsPassword = "owner-secret-1"))
        return out
    }

    @Test
    fun pagesSharedFromARestrictedPdfKeepTheSameLimits() = runBlocking {
        val source = restricted()
        val limits = sourceRestrictions(ctx, Uri.fromFile(source))
        assertNotNull("the source's limits are read", limits)
        assertEquals(PdfSecurity.restrictionFlags(source), limits)

        val pages = ViewerShareEngine.selectedPages(ctx, Uri.fromFile(source), listOf(0, 2), "contract (pages).pdf")
        assertEquals("the copy the engine makes carries no limits yet", PdfProtection.NONE, PdfSecurity.protection(pages))

        val pageCount = PDDocument.load(pages).use { it.numberOfPages }
        val shared = lockSharedCopy(pages, password = null, restrictions = limits)
        assertEquals("opens without a password, with limits", PdfProtection.RESTRICTED_ONLY, PdfSecurity.protection(shared))
        assertEquals("the same permission bits as the source", limits, PdfSecurity.restrictionFlags(shared))
        PDDocument.load(shared).use { doc ->
            assertEquals(pageCount, doc.numberOfPages)
            val permission = doc.currentAccessPermission
            assertFalse(permission.isOwnerPermission)
            assertFalse(permission.canPrint())
            assertFalse(permission.canExtractContent())
            assertFalse(permission.canModify())
            assertTrue(permission.canExtractForAccessibility())
        }
        // The owner password is a new random one: the source's does not lift the copy's limits.
        try {
            PDDocument.load(shared, "owner-secret-1").close()
            fail("the source's permissions password must not open the copy as its owner")
        } catch (_: InvalidPasswordException) {
        }
        assertFalse("no half-written file is left", File(shared.parentFile, shared.name + ".locking").exists())
    }

    @Test
    fun aPdfWithoutLimitsIsSharedAsItIs() = runBlocking {
        val open = plain("plain.pdf")
        assertNull(sourceRestrictions(ctx, Uri.fromFile(open)))
        assertEquals(PdfProtection.NONE, PdfSecurity.protection(lockSharedCopy(open, password = null, restrictions = null)))
    }

    @Test
    fun aCopyThatCannotBeRestrictedIsKeptForTheUsersAnswerNotShared() = runBlocking {
        val copy = plain("contract (pages).pdf")
        try {
            lockSharedCopy(copy, password = null, restrictions = -3904) { _, _, _ -> throw IllegalStateException("no crypto") }
            fail("a copy without the source's limits must not be returned for sharing")
        } catch (open: SharedCopyNotRestricted) {
            assertEquals(copy, open.file)
            assertTrue("kept until the user answers", copy.exists())
        }
    }

    @Test
    fun theQuestionSharesOnlyOnShareAnyway() {
        var shared = 0
        var cancelled = 0
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) { UnrestrictedShareDialog(onShare = { shared++ }, onCancel = { cancelled++ }) }
        }
        rule.onNodeWithTag(VIEWER_SHARE_UNRESTRICTED_TAG).assertExists()
        rule.onNodeWithText(ctx.getString(R.string.viewer_share_unrestricted_body)).assertExists()
        rule.onNodeWithText(ctx.getString(R.string.common_cancel)).performClick()
        assertEquals(0, shared)
        assertEquals(1, cancelled)
        rule.onNodeWithTag(VIEWER_SHARE_UNRESTRICTED_CONFIRM_TAG).performClick()
        assertEquals(1, shared)
    }
}
