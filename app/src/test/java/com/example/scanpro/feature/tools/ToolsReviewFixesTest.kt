package com.example.scanpro.feature.tools

import android.net.Uri
import android.os.Looper
import androidx.lifecycle.SavedStateHandle
import com.example.scanpro.core.notifications.AppNotifications
import com.example.scanpro.core.operations.OperationRunner
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.data.DocumentLibrary
import com.example.scanpro.data.RecentPdfStore
import com.example.scanpro.data.RepositoryTestBase
import com.example.scanpro.data.SettingsStore
import com.example.scanpro.data.ToolResultsStore
import com.example.scanpro.feature.settings.backupIsComplete
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotation
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy

/** Fixes from the 2026-12-19 tools review: M3, M5, m1, m2, m3, m6. */
class ToolsReviewFixesTest : RepositoryTestBase() {
    private fun viewModel(saved: SavedStateHandle = SavedStateHandle()): PdfToolsViewModel {
        PDFBoxResourceLoader.init(context)
        AppStrings.init(context)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val notifications = AppNotifications(context, SettingsStore(context))
        return PdfToolsViewModel(
            context, RecentPdfStore(context), ToolResultsStore(context), ocr,
            OperationRunner(context, DocumentLibrary(repository, scope), scope, notifications), notifications,
            savedState = saved
        )
    }

    private fun waitFor(what: String, done: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 30_000
        while (!done() && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            Thread.sleep(20)
        }
        assertTrue("timed out waiting for $what", done())
    }

    private fun formPdf(): Uri {
        val file = File(context.filesDir, "form_${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            val page = PDPage().also { doc.addPage(it) }
            val form = PDAcroForm(doc).also { doc.documentCatalog.acroForm = it }
            form.defaultResources = PDResources().apply { put(COSName.getPDFName("Helv"), PDType1Font.HELVETICA) }
            form.defaultAppearance = "/Helv 0 Tf 0 g"
            val textField = PDTextField(form).apply { partialName = "name"; defaultAppearance = "/Helv 12 Tf 0 g" }
            val widget = textField.widgets.first().apply { rectangle = PDRectangle(50f, 700f, 200f, 20f); this.page = page }
            page.annotations = listOf<PDAnnotation>(widget)
            form.fields.add(textField)
            doc.save(file)
        }
        return Uri.fromFile(file)
    }

    private fun finished(vm: PdfToolsViewModel) = vm.progress.value == null && (vm.result.value != null || vm.failure.value != null)

    /**
     * M5: Sign goes through the password check (OPENS_PAGES -> prepareTool), as Edit PDF does: a protected PDF is asked
     * about, and the session then works on the unlocked copy that is locked again on save. The system renderer refuses
     * the file here, as it does on a phone.
     */
    @Test @Config(shadows = [LockedPdfRenderer::class])
    fun signChecksForAPasswordFirst() {
        assertTrue("sign" in OPENS_PAGES)
        val vm = viewModel()
        val file = File(context.cacheDir, "locked_${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            doc.addPage(PDPage())
            doc.protect(StandardProtectionPolicy("owner-pass", "open-pass", AccessPermission()).apply { encryptionKeyLength = 128 })
            doc.save(file)
        }
        vm.prepareTool("sign", Uri.fromFile(file))
        waitFor("the password question") { vm.sourcePassword.value != null }
        assertNull(vm.toolReady.value)
    }

    /** M3: a hand-over asks first when it would end work open on another file. */
    @Test fun handOverAsksOnlyWhenWorkIsOpen() {
        val b = Uri.parse("content://x/b.pdf")
        assertFalse(handOverEndsOpenWork(b, null, organiserOpen = false, formChanged = false, fillScanChanged = false))
        assertTrue(handOverEndsOpenWork(b, "content://x/a.pdf", organiserOpen = false, formChanged = false, fillScanChanged = false))
        assertFalse("the same PDF keeps its session", handOverEndsOpenWork(b, b.toString(), false, false, false))
        assertTrue(handOverEndsOpenWork(b, null, organiserOpen = true, formChanged = false, fillScanChanged = false))
        assertTrue(handOverEndsOpenWork(b, null, organiserOpen = false, formChanged = true, fillScanChanged = false))
        assertTrue(handOverEndsOpenWork(b, null, organiserOpen = false, formChanged = false, fillScanChanged = true))
    }

    /** m2: chosen pages belong to the first file, so "Same settings on another PDF" is not offered for them. */
    @Test fun chosenPagesAreNotRepeatedOnAnotherPdf() {
        val vm = viewModel()
        vm.flatten(formPdf(), pages = setOf(0))
        waitFor("flatten with pages") { finished(vm) }
        assertNull(vm.failure.value)
        assertNull(vm.repeatTool.value)
        vm.clearResult()
        vm.flatten(formPdf())
        waitFor("flatten of every page") { finished(vm) }
        assertEquals("flatten", vm.repeatTool.value)
    }

    /** m3: a typed output name survives a failed run (Try again uses it) and is used up once a result is kept. */
    @Test fun aTypedNameSurvivesAFailure() {
        val vm = viewModel()
        val missing = Uri.fromFile(File(context.cacheDir, "gone_${System.nanoTime()}.pdf"))
        vm.chooseOutputName(missing, "flatten", "My typed name")
        vm.flatten(missing)
        waitFor("the failure") { finished(vm) }
        assertTrue(vm.failure.value != null)
        assertEquals("My typed name.pdf", vm.plannedOutputName(missing, "flatten"))

        val file = formPdf()
        vm.clearFailure()
        vm.chooseOutputName(file, "flatten", "Kept name")
        vm.flatten(file)
        waitFor("the result") { finished(vm) }
        assertEquals("Kept name.pdf", vm.result.value!!.outputFile.name)
        assertFalse(vm.plannedOutputName(file, "flatten")!!.startsWith("Kept name"))
    }

    /** m1: an open form and its answers are in the saved state, and come back in a new view model. */
    @Test fun formAnswersComeBackAfterTheAppWasEnded() {
        val saved = SavedStateHandle()
        val uri = formPdf()
        val first = viewModel(saved)
        first.openForm(uri)
        waitFor("the form") { first.form.value != null }
        first.updateFormValue("name", "Ada Lovelace")
        waitFor("the saved answers") { saved.get<ArrayList<String>>("tools_form_answers")?.contains("Ada Lovelace") == true }

        val restored = viewModel(SavedStateHandle(saved.keys().associateWith { saved.get<Any>(it) }))
        waitFor("the restored form") { restored.form.value != null }
        assertEquals(uri, restored.form.value!!.uri)
        assertEquals("Ada Lovelace", restored.form.value!!.values["name"])

        first.closeForm()
        waitFor("the form forgotten") { saved.get<String>("tools_form_uri") == null }
    }

    /** m6: "Last backed up" only for a backup that wrote something and skipped nothing. */
    @Test fun anIncompleteBackupIsNotRecorded() {
        assertTrue(backupIsComplete(written = 3, skipped = 0))
        assertFalse(backupIsComplete(written = 3, skipped = 1))
        assertFalse(backupIsComplete(written = 0, skipped = 0))
    }
}

/** A PdfRenderer that cannot open the file, as the system's cannot open a PDF that needs a password. */
@Suppress("unused")
@Implements(PdfRenderer::class)
class LockedPdfRenderer {
    @Implementation
    fun __constructor__(@Suppress("UNUSED_PARAMETER") input: ParcelFileDescriptor) {
        throw SecurityException("password required")
    }
}
