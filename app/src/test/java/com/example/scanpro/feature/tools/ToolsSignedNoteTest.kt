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
import com.example.scanpro.imaging.BatchStep
import com.example.scanpro.imaging.CompressionPreset
import com.example.scanpro.imaging.PageInsertion
import com.example.scanpro.imaging.PageNumbersConfig
import com.example.scanpro.imaging.PageSpec
import com.example.scanpro.imaging.PdfSanitiseTools
import com.example.scanpro.imaging.PdfSecurity
import com.example.scanpro.imaging.PdfToolResult
import com.example.scanpro.imaging.ProtectRequest
import com.example.scanpro.imaging.SplitMode
import com.example.scanpro.imaging.SplitOutput
import com.example.scanpro.imaging.isKnownSigned
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.interactive.digitalsignature.PDSignature
import com.tom_roush.pdfbox.pdmodel.interactive.digitalsignature.SignatureInterface
import java.io.File
import java.util.Calendar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/** A page tool saves the PDF afresh, so a digital signature is not valid in its result: the result says so. */
class ToolsSignedNoteTest : RepositoryTestBase() {
    private val vm by lazy {
        PDFBoxResourceLoader.init(context)
        AppStrings.init(context)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val notifications = AppNotifications(context, SettingsStore(context))
        PdfToolsViewModel(
            context, RecentPdfStore(context), ToolResultsStore(context), ocr,
            OperationRunner(context, DocumentLibrary(repository, scope), scope, notifications), notifications
        )
    }

    private fun plain(pages: Int = 2): File {
        vm
        return File(context.filesDir, "plain_${System.nanoTime()}.pdf").also { file ->
            PDDocument().use { doc ->
                repeat(pages) {
                    val page = PDPage().also(doc::addPage)
                    PDPageContentStream(doc, page).use { it.beginText(); it.setFont(PDType1Font.HELVETICA, 12f); it.newLineAtOffset(72f, 700f); it.showText("Clause one"); it.endText() }
                }
                doc.save(file)
            }
        }
    }

    /** Signed by an incremental save, as signing apps do; what the signature holds does not matter here. */
    private fun signed(): File = File(context.filesDir, "signed_${System.nanoTime()}.pdf").also { out ->
        PDDocument.load(plain()).use { doc ->
            val signature = PDSignature().apply {
                setFilter(PDSignature.FILTER_ADOBE_PPKLITE)
                setSubFilter(PDSignature.SUBFILTER_ADBE_PKCS7_DETACHED)
                signDate = Calendar.getInstance()
            }
            doc.addSignature(signature, SignatureInterface { ByteArray(64) { 1 } })
            out.outputStream().use(doc::saveIncremental)
        }
    }

    private fun result(): PdfToolResult {
        val deadline = System.currentTimeMillis() + 30_000
        while ((vm.progress.value != null || (vm.result.value == null && vm.failure.value == null)) && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            Thread.sleep(20)
        }
        assertNull(vm.failure.value)
        return vm.result.value!!
    }

    private val note get() = context.getString(R.string.viewer_mk_note_signed)

    private fun assertNoted(times: Int = 1) = result().let { assertEquals(it.message, times, it.message.split(note).size - 1) }

    @Test fun pageNumbersOnASignedPdfSaySo() {
        vm.addPageNumbers(Uri.fromFile(signed()), PageNumbersConfig())
        assertNoted()
    }

    @Test fun anUnsignedPdfGetsNoNote() {
        vm.addPageNumbers(Uri.fromFile(plain()), PageNumbersConfig())
        assertNoted(0)
    }

    @Test fun aMergeWithASignedPdfSaysSo() {
        vm.merge(listOf(plain(), signed()).map(Uri::fromFile))
        assertNoted()
    }

    @Test fun insertedPagesOfASignedPdfSaySo() {
        vm.insertPages(Uri.fromFile(plain()), listOf(PageSpec(0), PageSpec(1)), PageInsertion(Uri.fromFile(signed()), null, 1))
        assertNoted()
    }

    @Test fun aSplitSaysSoAsAZip() {
        vm.split(Uri.fromFile(signed()), SplitMode.EVERY_N_PAGES, "", 1)
        assertNoted()
    }

    @Test fun aSplitSaysSoAsSeparateFiles() {
        vm.split(Uri.fromFile(signed()), SplitMode.EVERY_N_PAGES, "", 1, output = SplitOutput.SEPARATE)
        assertNoted()
    }

    @Test fun protectSaysSo() {
        vm.protect(Uri.fromFile(signed()), "open-secret-1")
        assertNoted()
    }

    /** A signed PDF that also needs a password (an e-Aadhaar): the password typed for Unlock opens it for the check too. */
    @Test fun unlockSaysSo() {
        val locked = File(context.filesDir, "locked.pdf")
        PdfSecurity.protect(signed(), locked, ProtectRequest(openPassword = "open-secret-1"))
        vm.unlock(Uri.fromFile(locked), "open-secret-1")
        assertNoted()
    }

    /** Compress keeps a PDF it cannot make smaller byte for byte, so its signature is still valid. */
    @Test fun anExactCopyIsNotSaidToHaveLostItsSignature() {
        vm.compress(Uri.fromFile(signed()), CompressionPreset.HIGH)
        assertNoted()
        val source = result().outputFile.copyTo(File(context.filesDir, "small.pdf"))
        assertTrue(isKnownSigned(context, Uri.fromFile(source)))
        vm.compress(Uri.fromFile(source), CompressionPreset.HIGH)
        assertArrayEquals(source.readBytes(), result().outputFile.readBytes())
        assertNoted(0)
    }

    private fun batchNote(vararg files: File) = context.resources.getQuantityString(
        R.plurals.tools_batch_signatures_not_valid, files.size, files.size, files.joinToString(", ") { it.nameWithoutExtension }
    )

    @Test fun aBatchNamesOnlyTheSignedPdf() {
        val signed = signed()
        vm.batch(listOf(signed, plain()).map(Uri::fromFile), listOf(BatchStep.Rotate(90)), null)
        val message = result().message
        assertTrue(message, message.endsWith("\n" + batchNote(signed)))
    }

    @Test fun aBatchCountsEverySignedPdf() {
        val files = arrayOf(signed(), signed())
        vm.batch(files.map(Uri::fromFile), listOf(BatchStep.Protect), "open-secret-1")
        val message = result().message
        assertTrue(message, message.endsWith("\n" + batchNote(*files)))
    }

    /** Remove watermark with none to remove passes the file on byte for byte, so its signature is still valid. */
    @Test fun aBatchThatChangesNothingSaysNothing() {
        val signed = signed()
        vm.batch(listOf(Uri.fromFile(signed)), listOf(BatchStep.RemoveWatermark), null)
        val made = result()
        assertArrayEquals(signed.readBytes(), made.outputFile.readBytes())
        assertEquals(context.resources.getQuantityString(R.plurals.tools_batch_result, 1, 1, 1), made.message)
    }

    /** Remove hidden data's page has warned already. */
    @Test fun removeHiddenDataIsNotToldTwice() {
        vm.sanitise(Uri.fromFile(signed()), PdfSanitiseTools.DEFAULT_ON)
        assertNoted(0)
    }

    @Test fun aFileThatCannotBeReadIsNotKnownToBeSigned() {
        assertTrue(isKnownSigned(context, Uri.fromFile(signed())))
        assertFalse(isKnownSigned(context, Uri.fromFile(File(context.filesDir, "gone.pdf"))))
        assertFalse(isKnownSigned(context, Uri.fromFile(File(context.filesDir, "bad.pdf").apply { writeText("%PDF-1.4 /ByteRange") })))
    }
}
