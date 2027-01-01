package com.example.scanpro.feature.tools

import android.net.Uri
import android.os.Looper
import com.example.scanpro.R
import com.example.scanpro.core.notifications.AppNotifications
import com.example.scanpro.core.operations.OperationRunner
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.data.DocumentLibrary
import com.example.scanpro.data.RecentPdfStore
import com.example.scanpro.data.RepositoryTestBase
import com.example.scanpro.data.SettingsStore
import com.example.scanpro.data.ToolResultsStore
import com.example.scanpro.model.OcrScript
import com.example.scanpro.imaging.SplitMode
import com.example.scanpro.imaging.TranslationOutput
import com.example.scanpro.intelligence.TranslationSession
import com.example.scanpro.intelligence.Translator
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/** F876: a translation left in the background does not keep the other tools waiting while its language pack is downloaded. */
class ToolTurnsTest : RepositoryTestBase() {
    private lateinit var operations: OperationRunner
    private val pack = CompletableDeferred<Unit>()
    private var closed = 0

    private inner class Slow : Translator {
        override suspend fun open(sample: String, targetTag: String, onDownload: (percent: Int?) -> Unit): TranslationSession {
            onDownload(40)
            pack.await()
            return object : TranslationSession {
                override val sourceTag = "en"
                override var leftInOtherLanguages = 0
                override suspend fun paragraph(text: String) = text.uppercase()
                override fun close() { closed++ }
            }
        }
    }

    private fun viewModel(): PdfToolsViewModel {
        PDFBoxResourceLoader.init(context)
        AppStrings.init(context)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val notifications = AppNotifications(context, SettingsStore(context))
        operations = OperationRunner(context, DocumentLibrary(repository, scope), scope, notifications)
        return PdfToolsViewModel(context, RecentPdfStore(context), ToolResultsStore(context), ocr, operations, notifications)
            .also { it.translatorSource = { _, _ -> Slow() }; made = it }
    }

    private fun pdf(password: String? = null): Uri {
        val file = File(context.cacheDir, "turns_${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            val page = PDPage().also(doc::addPage)
            doc.addPage(PDPage()) // Split needs two.
            PDPageContentStream(doc, page).use { s ->
                s.beginText(); s.setFont(PDType1Font.HELVETICA, 12f); s.newLineAtOffset(72f, 700f); s.showText("Good morning to all of you"); s.endText()
            }
            password?.let { doc.protect(StandardProtectionPolicy(it, it, AccessPermission()).apply { encryptionKeyLength = 128 }) }
            doc.save(file)
        }
        return Uri.fromFile(file)
    }

    private var made: PdfToolsViewModel? = null

    private fun waitFor(what: String, done: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 30_000
        while (!done() && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            Thread.sleep(10)
        }
        assertTrue("timed out waiting for $what (failure: ${made?.failure?.value}, ready: ${made?.toolReady?.value})", done())
    }

    private fun PdfToolsViewModel.translate(uri: Uri = pdf()) = translatePdf(uri, "hi", TranslationOutput.TEXT, OcrScript.entries.first())

    private fun waitingTranslation(): PdfToolsViewModel = viewModel().apply {
        translate()
        waitFor("the download") { progress.value?.subtitle?.contains("40") == true }
        assertNull("the card is still up, so it keeps its turn", waiting.value)
        keepUsingTheApp()
        waitFor("the turn to be given away") { waiting.value != null }
        assertNull(progress.value)
        assertNull(currentJob.value)
        assertTrue("its banner stays: ${operations.backgroundTool.value}", operations.backgroundTool.value!!.status.contains("40"))
    }

    @Test fun anotherToolRunsMeanwhile_andTheTranslationGoesOnOnceItsResultIsClosed() {
        val vm = waitingTranslation()
        vm.split(pdf(), SplitMode.SINGLE_PAGES, "", 1)
        assertNull("not refused", vm.stillWorking.value)
        waitFor("the split") { vm.result.value != null && vm.progress.value == null }
        val split = vm.result.value!!.outputFile
        pack.complete(Unit)
        waitFor("the pack") { vm.waiting.value?.status == context.getString(R.string.tools_translate_waits) }
        repeat(5) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100)); Thread.sleep(20) }
        assertEquals("the other tool's result is left alone", split, vm.result.value?.outputFile)
        vm.clearResult()
        waitFor("the translation") { vm.result.value != null && vm.progress.value == null }
        assertTrue(vm.result.value!!.copyableText.orEmpty().contains("GOOD MORNING"))
        assertNull(vm.waiting.value)
        assertNull(operations.backgroundTool.value)
        assertFalse(vm.minimised.value)
        assertEquals(1, closed)
    }

    @Test fun anOpenPageIsNotDisturbed() {
        val vm = waitingTranslation()
        vm.toolsTabFilled(true)
        pack.complete(Unit)
        waitFor("the pack") { vm.waiting.value?.status == context.getString(R.string.tools_translate_waits) }
        assertNull(vm.progress.value)
        vm.toolsTabFilled(false)
        waitFor("the translation") { vm.result.value != null }
    }

    @Test fun stopWhileAnotherToolRunsStopsOnlyTheTranslation() {
        val vm = waitingTranslation()
        vm.split(pdf(), SplitMode.SINGLE_PAGES, "", 1)
        vm.waiting.value!!.job.cancel()
        waitFor("the translation to stop") { vm.waiting.value == null }
        waitFor("the split") { vm.result.value != null && vm.progress.value == null }
        assertNull(operations.backgroundTool.value)
    }

    @Test fun aFailedDownloadIsSaidWithoutTheOtherToolsFailurePage() {
        val vm = waitingTranslation()
        vm.toolsScreenShown(false)
        vm.split(pdf(), SplitMode.SINGLE_PAGES, "", 1)
        pack.completeExceptionally(IOException("gone"))
        waitFor("the message") { operations.message.value?.isError == true }
        waitFor("the split") { vm.result.value != null && vm.progress.value == null }
        assertNull(vm.failure.value)
        assertNull(vm.waiting.value)
    }

    /** F884: the question names a job that then gives its turn away: Stop it did nothing. */
    @Test fun stopItStopsTheTranslationItNamesAlsoWhenThatWaitsByThen() {
        val vm = viewModel()
        vm.translate()
        waitFor("the download") { vm.progress.value?.subtitle?.contains("40") == true }
        vm.split(pdf(), SplitMode.SINGLE_PAGES, "", 1)
        val question = vm.stillWorking.value!!
        vm.keepUsingTheApp()
        waitFor("the turn to be given away") { vm.waiting.value != null }
        question.stop()
        waitFor("the translation to stop") { vm.waiting.value == null }
    }

    /** What the result page offers belongs to the tool that ran, not to the one opened since. */
    @Test fun theResultIsAboutTheTranslationNotTheToolOpenedMeanwhile() {
        val vm = viewModel()
        val source = pdf()
        vm.openedTool = { OpenedTool(TRANSLATE_ID, source) }
        vm.translate(source)
        waitFor("the download") { vm.progress.value?.subtitle?.contains("40") == true }
        vm.keepUsingTheApp()
        waitFor("the turn to be given away") { vm.waiting.value != null }
        vm.openedTool = { OpenedTool("split", null) }
        vm.split(pdf(), SplitMode.SINGLE_PAGES, "", 1)
        waitFor("the split") { vm.result.value != null && vm.progress.value == null }
        assertEquals("split", vm.ranTool.value?.tool)
        vm.clearResult()
        pack.complete(Unit)
        waitFor("the translation") { vm.result.value != null && vm.progress.value == null }
        assertEquals(OpenedTool(TRANSLATE_ID, source), vm.ranTool.value)
    }

    @Test fun aSecondTranslationIsRefusedAndNamesTheFirst() {
        val vm = waitingTranslation()
        vm.translate()
        assertEquals(context.getString(R.string.tools_translate_progress), vm.stillWorking.value?.title)
        vm.stillWorking.value!!.stop()
        waitFor("the first to stop") { vm.waiting.value == null }
        assertNull(vm.stillWorking.value)
    }

    /** Its password is held for the tool at work only: given away, the result could not be locked with it again. */
    @org.robolectric.annotation.Config(shadows = [LockedPdfRenderer::class]) // Robolectric's own renderer opens any file.
    @Test fun aPdfOpenedWithAPasswordKeepsItsTurn() {
        val vm = viewModel()
        vm.prepareTool(TRANSLATE_ID, pdf("pw"))
        waitFor("the password question") { vm.sourcePassword.value != null }
        vm.submitSourcePassword("pw")
        waitFor("the unlocked copy") { vm.toolReady.value != null }
        val copy = vm.toolReady.value!!.uri
        vm.clearToolReady()
        waitFor("the check to end") { vm.currentJob.value == null }
        vm.translate(copy)
        waitFor("the download") { vm.progress.value?.subtitle?.contains("40") == true }
        vm.keepUsingTheApp()
        repeat(5) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100)); Thread.sleep(20) }
        assertNull(vm.waiting.value)
        vm.split(pdf(), SplitMode.SINGLE_PAGES, "", 1)
        assertNotNull("others are refused", vm.stillWorking.value)
        vm.clearStillWorking()
        pack.complete(Unit)
        waitFor("the translation") { vm.result.value != null }
        // F883: text cannot be locked, and this said nothing of it, as PDF to text and the picture tools do.
        val note = context.getString(R.string.msg_pdf_text_unprotected)
        assertTrue(vm.result.value!!.message, vm.result.value!!.message.endsWith(note))
    }
}
