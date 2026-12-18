package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.feature.tools.convert.PrivacyStage
import com.example.scanpro.feature.tools.convert.stagedEdit
import com.example.scanpro.feature.tools.convert.stagedRemovalIds
import com.example.scanpro.imaging.PdfSanitiseTools.Category
import com.example.scanpro.imaging.metadata.FileMetadataEngine
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDMetadata
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** R7-a engine acceptance: Protect with restrictions (T8), Sanitise (T24) and File info (T4) round trips. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class R7TrustEngineTest {
    @get:Rule val folder = TemporaryFolder()
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before fun setUp() {
        PDFBoxResourceLoader.init(context)
        AppStrings.init(context)
    }

    /** A one-page PDF with personal details in the Info dictionary (a custom key too) and an XMP packet. */
    private fun withDetails(): File {
        val file = folder.newFile("details.pdf")
        PDDocument().use { doc ->
            doc.addPage(PDPage())
            doc.documentInformation.apply {
                title = "Quarterly plan"
                author = "J. Smith"
                creator = "Word"
                producer = "Acme PDF"
                setCustomMetadataValue("Company", "Acme Ltd")
            }
            doc.documentCatalog.metadata = PDMetadata(doc).apply {
                importXMPMetadata("<x:xmpmeta xmlns:x='adobe:ns:meta/'><dc:creator>J. Smith</dc:creator></x:xmpmeta>".toByteArray())
            }
            doc.save(file)
        }
        return file
    }

    private fun plain(): File = folder.newFile("plain.pdf").also { f -> PDDocument().use { it.addPage(PDPage()); it.save(f) } }

    // ---- T8: Protect -------------------------------------------------------------------------------------------------

    @Test fun ownerPasswordOnly_opensWithoutPassword_andDeniesPrintCopyModify() {
        val out = File(folder.root, "restricted.pdf")
        PdfSecurity.protect(plain(), out, ProtectRequest(permissionsPassword = "owner-secret-1"))
        PDDocument.load(out).use { doc ->
            assertTrue(doc.isEncrypted)
            val perms = doc.currentAccessPermission
            assertFalse(perms.isOwnerPermission)
            assertFalse(perms.canPrint())
            assertFalse(perms.canExtractContent())
            assertFalse(perms.canModify())
            assertFalse(perms.canModifyAnnotations())
            assertFalse(perms.canAssembleDocument())
        }
        assertEquals(PdfProtection.RESTRICTED_ONLY, PdfSecurity.protection(out))
        // The permissions password lifts the limits.
        PDDocument.load(out, "owner-secret-1").use { assertTrue(it.currentAccessPermission.isOwnerPermission) }
    }

    @Test fun both_needsOpenPassword_andStaysRestrictedWithIt() {
        val out = File(folder.root, "both.pdf")
        PdfSecurity.protect(plain(), out, ProtectRequest(openPassword = "open-secret-1", permissionsPassword = "owner-secret-1"))
        try {
            PDDocument.load(out).close()
            fail("Opened without a password")
        } catch (expected: InvalidPasswordException) {
        }
        PDDocument.load(out, "open-secret-1").use { doc ->
            assertFalse(doc.currentAccessPermission.canPrint())
            assertFalse(doc.currentAccessPermission.canExtractContent())
            assertFalse(doc.currentAccessPermission.canModify())
        }
    }

    @Test fun openPasswordOnly_keepsEveryRightForWhoeverHasIt() {
        val out = File(folder.root, "open.pdf")
        PdfSecurity.protect(plain(), out, "open-secret-1")
        assertEquals(PdfProtection.PASSWORD_REQUIRED, PdfSecurity.protection(out))
        PDDocument.load(out, "open-secret-1").use { assertTrue(it.currentAccessPermission.canPrint()) }
    }

    @Test fun both_withTheSamePassword_isRefused() {
        try {
            PdfSecurity.protect(plain(), File(folder.root, "same.pdf"), ProtectRequest("same-secret-1", "same-secret-1"))
            fail("Same password accepted for both")
        } catch (expected: IllegalArgumentException) {
        }
    }

    // ---- T24: Sanitise -----------------------------------------------------------------------------------------------

    @Test fun sanitise_showsExampleValues_andRemovesEveryInfoKeyAndXmp() = runBlocking {
        val source = withDetails()
        val findings = PdfSanitiseTools.inspect(context, Uri.fromFile(source))
        val examples = findings.examples(Category.METADATA)
        assertTrue(examples.size in 2..PdfSanitiseTools.MAX_EXAMPLES)
        assertEquals(PdfSanitiseTools.Example("Author", "J. Smith"), examples[0])
        assertEquals(PdfSanitiseTools.Example("Creator", "Word"), examples[1])

        val out = File(folder.root, "clean.pdf")
        PdfSanitiseTools.sanitise(context, Uri.fromFile(source), setOf(Category.METADATA), out)
        PDDocument.load(out).use { doc ->
            val info = doc.documentInformation.cosObject
            for (key in listOf("Title", "Author", "Creator", "Producer", "Company")) assertNull(key, info.getDictionaryObject(COSName.getPDFName(key)))
            assertNull(doc.documentCatalog.metadata)
        }
    }

    // ---- T4: File info -----------------------------------------------------------------------------------------------

    @Test fun fileInfo_removePersonal_leavesNoAuthorCustomKeyOrXmp() = runBlocking {
        val source = withDetails()
        val meta = FileMetadataEngine.read(context, Uri.fromFile(source))
        val stage = PrivacyStage(personal = true)
        val staged = stagedRemovalIds(meta, stage)
        assertTrue("$staged in ${meta.fields.map { it.id }}", staged.containsAll(setOf("pdf.author", "pdf.custom.Company", "pdf.xmp")))
        assertFalse("pdf.title" in staged)
        val out = File(folder.root, "personal.pdf")
        FileMetadataEngine.write(context, Uri.fromFile(source), meta, stagedEdit(emptyMap(), stage), out)
        PDDocument.load(out).use { doc ->
            assertNull(doc.documentInformation.author)
            assertNull(doc.documentInformation.getCustomMetadataValue("Company"))
            assertNull(doc.documentCatalog.metadata)
            assertEquals("Quarterly plan", doc.documentInformation.title)
        }
        // Every row the screen struck through is gone when the copy is read back.
        val after = FileMetadataEngine.read(context, Uri.fromFile(out)).fields.filter { it.value.isNotEmpty() }.map { it.id }.toSet()
        assertTrue("left: ${staged intersect after}", (staged intersect after).isEmpty())
    }

    @Test fun fileInfo_removeAll_leavesNoInfoKeyOrXmp() = runBlocking {
        val source = withDetails()
        val meta = FileMetadataEngine.read(context, Uri.fromFile(source))
        val stage = PrivacyStage(all = true)
        val staged = stagedRemovalIds(meta, stage)
        assertTrue("$staged in ${meta.fields.map { it.id }}", staged.containsAll(setOf("pdf.title", "pdf.author", "pdf.creator", "pdf.producer", "pdf.custom.Company", "pdf.xmp")))
        val out = File(folder.root, "all.pdf")
        FileMetadataEngine.write(context, Uri.fromFile(source), meta, stagedEdit(emptyMap(), stage), out)
        PDDocument.load(out).use { doc ->
            for (key in listOf("Title", "Author", "Creator", "Producer", "Company")) {
                assertNull(key, doc.documentInformation.cosObject.getDictionaryObject(COSName.getPDFName(key)))
            }
            assertNull(doc.documentCatalog.metadata)
        }
        val after = FileMetadataEngine.read(context, Uri.fromFile(out)).fields.filter { it.value.isNotEmpty() }.map { it.id }.toSet()
        assertTrue("left: ${staged intersect after}", (staged intersect after).isEmpty())
    }
}
