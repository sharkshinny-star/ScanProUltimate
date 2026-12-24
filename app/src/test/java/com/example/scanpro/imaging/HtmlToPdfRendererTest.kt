package com.example.scanpro.imaging

import android.app.Activity
import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.model.OcrScript
import com.example.scanpro.model.OcrWord
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Office to PDF and Translate PDF when Android ends the WebView's renderer, or there is no WebView at all. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, shadows = [FakePdfRenderer::class, FakePdfRendererPage::class])
class HtmlToPdfRendererTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val realFactory = HtmlToPdf.newWebView
    private lateinit var output: File
    private var view: FakeWebView? = null

    /** A page that says it has loaded only when told to, and prints with [printer]. */
    private class FakeWebView(context: Context, val printer: FakePrinter) : WebView(context) {
        var client: WebViewClient? = null
        var loading = false
        var destroyed = 0

        override fun setWebViewClient(client: WebViewClient) { this.client = client }
        override fun loadDataWithBaseURL(baseUrl: String?, data: String, mimeType: String?, encoding: String?, historyUrl: String?) { loading = true }
        override fun createPrintDocumentAdapter(documentName: String): PrintDocumentAdapter = printer
        override fun destroy() { destroyed++ }
    }

    /** Writes a few bytes, then answers only if [answers]: a print engine whose renderer has gone never does. */
    private class FakePrinter(val answers: Boolean) : PrintDocumentAdapter() {
        var written = false

        override fun onLayout(old: PrintAttributes?, new: PrintAttributes?, cancel: CancellationSignal?, callback: LayoutResultCallback, extras: Bundle?) =
            callback.onLayoutFinished(PrintDocumentInfo.Builder("page").build(), true)

        override fun onWrite(pages: Array<out PageRange>?, destination: ParcelFileDescriptor, cancel: CancellationSignal?, callback: WriteResultCallback) {
            ParcelFileDescriptor.AutoCloseOutputStream(destination.dup()).use { it.write("%PDF".toByteArray()) }
            written = true
            if (answers) callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        }
    }

    private object Gone : RenderProcessGoneDetail() {
        override fun didCrash() = false
        override fun rendererPriorityAtExit() = WebView.RENDERER_PRIORITY_BOUND
    }

    @Before fun setUp() {
        output = File(context.cacheDir, "renderer-test.pdf").apply { delete() }
    }

    @After fun tearDown() {
        HtmlToPdf.newWebView = realFactory
        scope.cancel()
    }

    private fun fake(answers: Boolean = false): () -> FakeWebView {
        HtmlToPdf.newWebView = { FakeWebView(it, FakePrinter(answers)).also { made -> view = made } }
        return { requireNotNull(view) }
    }

    private fun noWebView() {
        HtmlToPdf.newWebView = { throw android.util.AndroidRuntimeException("No WebView installed") }
    }

    /** Runs the main thread until [done]: the WebView work is posted to it from the background. */
    private fun until(what: String, done: () -> Boolean) {
        val end = System.nanoTime() + 60_000_000_000L
        while (!done()) {
            assertTrue("timed out waiting for $what", System.nanoTime() < end)
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun Deferred<*>.failure(): Throwable? {
        until("the end of the job") { isCompleted }
        return getCompletionExceptionOrNull()
    }

    private fun write() = scope.async { HtmlToPdf.write(context, "<p>Hello</p>", output) }

    @Test fun aRendererEndedWhileThePageLoadsFailsTheJobAndKeepsTheAppOpen() {
        val page = fake()
        val job = write()
        until("the page") { view?.loading == true }
        assertTrue("true keeps the app's process alive", page().client!!.onRenderProcessGone(page(), Gone))
        val failure = job.failure()
        assertTrue("$failure", failure is HtmlToPdf.RendererGone)
        assertEquals(1, page().destroyed)
        assertFalse(output.exists())
    }

    @Test fun aRendererEndedWhilePrintingStopsTheWaitAndLeavesNoPartialFile() {
        val page = fake(answers = false)
        val job = write()
        until("the page") { view?.loading == true }
        page().client!!.onPageFinished(page(), "about:blank")
        until("the printing") { page().printer.written }
        assertTrue(output.exists())
        assertTrue(page().client!!.onRenderProcessGone(page(), Gone))
        val failure = job.failure()
        assertTrue("$failure", failure is HtmlToPdf.RendererGone)
        assertEquals(1, page().destroyed)
        assertFalse("no half-written PDF", output.exists())
    }

    @Test fun aFinishedPdfIsKeptAndTheViewDestroyedOnce() {
        val page = fake(answers = true)
        val job = write()
        until("the page") { view?.loading == true }
        page().client!!.onPageFinished(page(), "about:blank")
        assertNull(job.failure())
        assertEquals(1, page().destroyed)
        assertEquals("%PDF", output.readText())
    }

    @Test fun stoppingWhilePrintingDestroysTheViewOnce() {
        val page = fake(answers = false)
        val job = write()
        until("the page") { view?.loading == true }
        page().client!!.onPageFinished(page(), "about:blank")
        until("the printing") { page().printer.written }
        job.cancel()
        assertTrue(job.failure() is CancellationException)
        assertEquals(1, page().destroyed)
    }

    @Test fun withoutAWebViewTheJobFailsPlainlyAndThePrintDialogueIsNotOpened() {
        noWebView()
        val failure = write().failure()
        assertTrue("$failure", failure is HtmlToPdf.RendererGone)
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val dialogue = scope.async { HtmlToPdf.printWithDialog(activity, "<p>Hello</p>", "page") }
        assertNull(dialogue.failure())
        assertFalse(dialogue.getCompleted())
    }

    @Test fun withoutAWebViewAFinishedTranslationIsGivenAsAWordFile() {
        noWebView()
        PDFBoxResourceLoader.init(context)
        FakePdfRenderer.reset(1)
        val scan = File(context.cacheDir, "renderer-scan.pdf")
        PDDocument().use { doc -> doc.addPage(PDPage()); doc.save(scan) }
        val ocr = object : OcrEngine(context) {
            override suspend fun prepare(script: OcrScript) = Unit
            override suspend fun recognizeDetailed(file: File, script: OcrScript) =
                OcrResult("Hello", listOf(OcrWord("Hello", 0.1f, 0.1f, 0.3f, 0.15f)))
        }
        val job = scope.async {
            PdfTranslateTool.translate(
                context, Uri.fromFile(scan), TranslationOutput.PDF, OcrScript.LATIN, ocr, "scan", output, report = { _, _, _ -> }
            ) { { "Bonjour" } }
        }
        assertNull(job.failure())
        val done = job.getCompleted()
        assertEquals("docx", done.file.extension)
        assertTrue(done.file.length() > 0)
        assertTrue(done.text, "Bonjour" in done.text)
        assertEquals(listOf(AppStrings.get(R.string.tools_translate_word_instead)), done.notes)
        done.file.delete()
    }
}
