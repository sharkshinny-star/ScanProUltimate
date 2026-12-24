package com.example.scanpro.feature.tools.edit

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.data.SignatureLibrary
import com.example.scanpro.feature.tools.sign.SignStamps
import com.example.scanpro.imaging.FakePdfRenderer
import com.example.scanpro.imaging.FakePdfRendererPage
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** edit-pdf-5: Sign mode reads the words of the PDF as it is now, and leaves no copy of it in the cache. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi",
    shadows = [FakePdfRenderer::class, FakePdfRendererPage::class]
)
class SignTextCopyTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val stamps = File(context.cacheDir, "signtext_stamps")
    private val uri = Uri.parse("content://phone.files/contract.pdf")

    @Volatile private var opened = 0

    @Before fun setUp() {
        PDFBoxResourceLoader.init(context)
        FakePdfRenderer.reset(1)
        copies().forEach { it.delete() }
    }

    @After fun tearDown() {
        scope.cancel()
        stamps.deleteRecursively()
    }

    private fun copies() = context.cacheDir.listFiles { file -> file.name.startsWith("sign_text_") }.orEmpty().toList()

    private fun pdf(word: String, y: Float): ByteArray = PDDocument().use { doc ->
        val page = PDPage(PDRectangle.A4)
        doc.addPage(page)
        PDPageContentStream(doc, page).use { s ->
            s.beginText(); s.setFont(PDType1Font.HELVETICA, 12f); s.newLineAtOffset(72f, y); s.showText(word); s.endText()
        }
        ByteArrayOutputStream().also(doc::save).toByteArray()
    }

    private fun serve(stream: () -> InputStream) =
        shadowOf(context.contentResolver).registerInputStreamSupplier(uri) { opened++; stream() }

    private fun words(copy: SignTextCopy) = SignStamps.pageWords(copy.file, 0).map { it.text.trim() }

    @Test fun thePdfSavedOverIsReadAfresh() {
        serve { ByteArrayInputStream(pdf("Alpha", 780f)) }
        val first = SignTextCopy(context, uri)
        assertEquals(listOf("Alpha"), words(first))
        serve { ByteArrayInputStream(pdf("Beta", 60f)) }
        assertEquals("one opening keeps its copy", listOf("Alpha"), words(first))
        // The next opening, even while the first one's copy is still there (as after the app was killed).
        val second = SignTextCopy(context, uri)
        assertEquals(listOf("Beta"), words(second))
        first.close()
        assertEquals("closing one leaves the other's copy", listOf("Beta"), words(second))
        second.close()
        assertEquals(emptyList<File>(), copies())
    }

    @Test fun aCopyCutShortIsNotUsedAndNotKept() {
        val whole = pdf("Alpha", 780f)
        serve {
            object : InputStream() {
                private var at = 0
                override fun read(): Int = if (at < whole.size / 2) whole[at++].toInt() and 0xFF else throw IOException("gone")
            }
        }
        assertNull(SignTextCopy(context, uri).file)
        assertEquals(emptyList<File>(), copies())
    }

    @Test fun closingWhileTheCopyIsMadeLeavesNothing() {
        val copy = SignTextCopy(context, uri)
        serve { copy.close(); ByteArrayInputStream(pdf("Alpha", 780f)) }
        assertNull(copy.file)
        assertEquals(emptyList<File>(), copies())
    }

    @Test fun theUsersOwnFileIsReadInPlaceAndNeverDeleted() {
        val own = File(context.cacheDir, "signtext_own.pdf").apply { writeBytes(pdf("Alpha", 780f)) }
        val text = SignTextCopy(context, Uri.fromFile(own))
        assertEquals(listOf("Alpha"), words(text))
        assertEquals(emptyList<File>(), copies())
        text.close()
        assertTrue(own.exists())
        own.delete()
    }

    @Test fun leavingSignModeDeletesTheCopy() {
        serve { ByteArrayInputStream(pdf("Alpha", 780f)) }
        val draft = EditSignDraft(context, SavedStateHandle(), scope, SignatureLibrary(context)) { stamps }
        var shown by mutableStateOf(true)
        rule.setContent {
            ScanProTheme {
                if (shown) SignModePage(uri, draft, 0, onClose = {}, host = EditHost(bar = {}, onClose = {}, onPage = {}))
            }
        }
        rule.waitUntil(30_000) { copies().isNotEmpty() }
        val before = opened
        shown = false
        rule.waitUntil(30_000) { copies().isEmpty() }
        rule.waitForIdle()
        assertTrue("the PDF was read through its provider", before > 0)
        assertEquals(emptyList<File>(), copies())
    }
}
