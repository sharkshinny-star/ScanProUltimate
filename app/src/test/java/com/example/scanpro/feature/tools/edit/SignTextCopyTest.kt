package com.example.scanpro.feature.tools.edit

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.data.SignatureLibrary
import com.example.scanpro.imaging.FakePdfRenderer
import com.example.scanpro.imaging.FakePdfRendererPage
import com.example.scanpro.imaging.PdfToolsEngine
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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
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

    private fun pdf(word: String, y: Float): ByteArray = pdf(listOf(word), y)

    private fun pdf(words: List<String>, y: Float): ByteArray = PDDocument().use { doc ->
        for (word in words) {
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { s ->
                s.beginText(); s.setFont(PDType1Font.HELVETICA_BOLD, 12f); s.newLineAtOffset(72f, y); s.showText(word); s.endText()
            }
        }
        ByteArrayOutputStream().also(doc::save).toByteArray()
    }

    private fun serve(stream: () -> InputStream) =
        shadowOf(context.contentResolver).registerInputStreamSupplier(uri) { opened++; stream() }

    private fun words(copy: SignTextCopy) = words(copy, 0)

    private fun words(copy: SignTextCopy, page: Int) = runBlocking { copy.words(page) }.map { it.text.trim() }

    /** speed-1: each page shown used to read the whole PDF again. */
    @Test fun thePdfIsLoadedOnceForAllItsPages() {
        val own = File(context.cacheDir, "signtext_own.pdf").apply { writeBytes(pdf(listOf("Alpha", "Beta", "Gamma"), 780f)) }
        serve { own.inputStream() }
        for (from in listOf(uri, Uri.fromFile(own))) {
            val docs = mutableListOf<PDDocument>()
            val text = SignTextCopy(context, from) { file -> PdfToolsEngine.loadPdf(file).also(docs::add) }
            assertEquals(listOf("Alpha", "Beta", "Gamma"), (0..2).flatMap { words(text, it) })
            assertTrue("Match PDF sees the bold text", runBlocking { text.matchedLook(1) }.second)
            assertEquals("whole-file loads of $from", 1, docs.size)
            text.close()
            assertEquals("no copy is left", emptyList<File>(), copies())
            assertEquals("nothing is read once closed", emptyList<String>(), words(text, 0))
            assertEquals("nor loaded again", 1, docs.size)
            // The close was queued on the reading thread before that last read.
            assertTrue("the document is closed", docs.single().document.isClosed)
            assertTrue("the user's own file stays", own.exists())
        }
        own.delete()
    }

    /** Pages turned quickly: one read at a time, and a page left before its turn is not read at all. */
    @Test fun aPageLeftBeforeItsTurnIsNotRead() = runBlocking {
        val bytes = pdf("Alpha", 780f)
        serve { ByteArrayInputStream(bytes) }
        val loads = AtomicInteger()
        val begun = CountDownLatch(1)
        val go = CountDownLatch(1)
        val text = SignTextCopy(context, uri) {
            loads.incrementAndGet(); begun.countDown(); go.await(30, TimeUnit.SECONDS)
            throw IOException("unreadable")
        }
        val first = scope.launch { text.words(0) }
        assertTrue(begun.await(30, TimeUnit.SECONDS))
        val passed = List(5) { scope.launch { text.words(it) } }
        Thread.sleep(200)
        assertEquals("one load at a time", 1, loads.get())
        passed.forEach { it.cancel() }
        go.countDown()
        first.join()
        passed.forEach { it.cancelAndJoin() }
        assertEquals("only the page still wanted", emptyList<Any>(), text.words(0))
        assertEquals(2, loads.get())
        text.close()
    }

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
