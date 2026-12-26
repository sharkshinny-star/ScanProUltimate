package com.example.scanpro.feature.viewer

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Looper
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.imaging.PdfLimits
import com.example.scanpro.imaging.PdfProtection
import com.example.scanpro.imaging.PdfSecurity
import com.example.scanpro.imaging.ProtectRequest
import com.example.scanpro.imaging.ViewerShareEngine
import com.example.scanpro.model.ThemeMode
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import java.io.File
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast

private const val OPEN = "open-secret-1"
private const val OWNER = "owner-secret-1"

/**
 * R413: selected pages or a smaller copy shared from the viewer, of a PDF with an open password and a different
 * permissions password, keep "no printing, no copying" as well as the open password. Runs the real Share sheet.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi")
class ViewerShareLimitsTest {
    // The v2 rule: the share goes on on the main thread after its work, as on a phone, so its message can be shown.
    @get:Rule
    val rule = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()
    private lateinit var original: File
    private lateinit var unlocked: File

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(ctx)
        AppStrings.init(ctx)
        ShadowToast.reset()
        // FileProvider remembers its folders for the whole process, and each Robolectric test has its own cache folder.
        FileProvider::class.java.getDeclaredField("sCache").run {
            isAccessible = true
            (get(null) as MutableMap<*, *>).clear()
        }
    }

    /** Three pages; with [scans] each holds a noisy photo and a line of text, big enough for a smaller copy. */
    private fun protect(request: ProtectRequest, scans: Boolean = false) {
        val plain = folder.newFile("plain.pdf")
        PDDocument().use { doc ->
            repeat(3) { n ->
                val page = PDPage(PDRectangle.A4).also(doc::addPage)
                if (scans) PDPageContentStream(doc, page).use { content ->
                    content.drawImage(JPEGFactory.createFromImage(doc, noise(n), 0.97f), 0f, 0f, PDRectangle.A4.width, PDRectangle.A4.height)
                    // The text keeps Compress on its picture-shrinking pass: Robolectric cannot draw pages with PdfRenderer.
                    content.beginText()
                    content.setFont(PDType1Font.HELVETICA, 10f)
                    content.newLineAtOffset(36f, 800f)
                    content.showText("Scan page ${n + 1}")
                    content.endText()
                }
            }
            doc.save(plain)
        }
        original = File(folder.root, "contract.pdf")
        PdfSecurity.protect(plain, original, request)
        // As the viewer does once the password was typed.
        unlocked = File(folder.root, "view_unlocked.pdf")
        PdfSecurity.unlock(original, unlocked, OPEN)
    }

    private fun noise(seed: Int): Bitmap {
        val random = Random(seed)
        val pixels = IntArray(1500 * 2000) { 0xFF000000.toInt() or random.nextInt(0x1000000) }
        return Bitmap.createBitmap(pixels, 1500, 2000, Bitmap.Config.ARGB_8888)
    }

    private fun show(original: File = this.original, permissions: PdfPermissionGate? = null) = rule.setContent {
        ScanProTheme(themeMode = ThemeMode.LIGHT) {
            ViewerShare(
                source = Uri.fromFile(unlocked), original = Uri.fromFile(original), title = "contract.pdf", pageCount = 3,
                thumbnail = { null }, onShareOriginal = {}, onDismiss = {}, password = OPEN, permissions = permissions
            )
        }
    }

    private fun sharePages() {
        rule.onNodeWithText(ctx.getString(R.string.share_mode_pages)).performClick()
        rule.onNodeWithTag("viewer-share-range").performTextInput("1, 3")
        rule.onNodeWithTag("viewer-share-go").performScrollTo().performClick()
    }

    /** The PDF handed to the share chooser. */
    private fun shared(): File {
        var chooser: Intent? = null
        rule.waitUntil(30_000) {
            shadowOf(Looper.getMainLooper()).idle()
            chooser = chooser ?: shadowOf(ctx).nextStartedActivity
            chooser != null || ShadowToast.shownToastCount() > 0
        }
        assertNotNull("shared, not failed: ${ShadowToast.getTextOfLatestToast()}", chooser)
        val send = chooser!!.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)!!
        val uri = send.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)!!
        return File(folder.root, "shared.pdf").also { out ->
            ctx.contentResolver.openInputStream(uri)!!.use { input -> out.outputStream().use { input.copyTo(it) } }
        }
    }

    private fun assertStillLimited(shared: File, pages: Int) {
        assertEquals("still needs a password", PdfProtection.PASSWORD_REQUIRED, PdfSecurity.protection(shared))
        PDDocument.load(shared, OPEN).use { doc ->
            assertEquals(pages, doc.numberOfPages)
            val rights = doc.currentAccessPermission
            assertFalse("not the owner", rights.isOwnerPermission)
            assertFalse("no printing", rights.canPrint())
            assertFalse("no copying", rights.canExtractContent())
        }
        assertEquals("the same limits", limits(original), limits(shared))
    }

    private fun limits(file: File) = PdfSecurity.limits(ctx, Uri.fromFile(file), OPEN)

    @Test
    fun selectedPagesKeepTheOpenPasswordAndTheLimits() {
        protect(ProtectRequest(OPEN, OWNER))
        show()
        sharePages()
        assertStillLimited(shared(), pages = 2)
    }

    @Test
    fun aSmallerCopyKeepsTheOpenPasswordAndTheLimits() {
        protect(ProtectRequest(OPEN, OWNER), scans = true)
        assertTrue("big enough not to be shared as it is", original.length() > ViewerShareEngine.SMALL_TARGET)
        show()
        rule.onNodeWithText(ctx.getString(R.string.share_mode_smaller)).performClick()
        rule.onNodeWithTag("viewer-share-go").performScrollTo().performClick()
        assertStillLimited(shared(), pages = 3)
    }

    @Test
    fun theTypedPermissionsPasswordLiftsTheLimitsOfTheCopyToo() {
        protect(ProtectRequest(OPEN, OWNER))
        val gate = PdfPermissionGate(ctx, Uri.fromFile(original), OPEN, CoroutineScope(Dispatchers.Unconfined), known = limits(original))
        gate.run(PdfRight.COPY) {}
        assertTrue(runBlocking { gate.submit(OWNER) })
        show(permissions = gate)
        sharePages()
        val copy = shared()
        assertStillLimited(copy, pages = 2)
        assertTrue(PdfSecurity.isPermissionsPassword(ctx, Uri.fromFile(copy), OWNER))
    }

    @Test
    fun anOpenPasswordAloneGetsNoLimits() {
        protect(ProtectRequest(openPassword = OPEN))
        show()
        sharePages()
        val copy = shared()
        assertEquals(PdfProtection.PASSWORD_REQUIRED, PdfSecurity.protection(copy))
        assertEquals(PdfLimits.NONE, limits(copy))
    }

    @Test
    fun limitsThatCannotBeReadShareNothingAndSaySo() {
        protect(ProtectRequest(OPEN, OWNER))
        show(original = File(folder.root, "gone.pdf"))
        sharePages()
        rule.waitUntil(30_000) {
            shadowOf(Looper.getMainLooper()).idle()
            ShadowToast.shownToastCount() > 0
        }
        assertEquals(ctx.getString(R.string.share_failed), ShadowToast.getTextOfLatestToast())
        assertNull("nothing was shared", shadowOf(ctx).nextStartedActivity)
    }
}
