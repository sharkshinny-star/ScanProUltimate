package com.example.scanpro.feature.tools.convert

import android.app.Application
import android.net.Uri
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.feature.tools.FileInfoSession
import com.example.scanpro.imaging.metadata.FileMetadataEngine
import com.example.scanpro.imaging.metadata.MetaField
import com.example.scanpro.imaging.metadata.MetaGroup
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * tools-convert-security-5: File info shows the details the app names itself in the phone's language (here Hindi),
 * keeps the English name as the export key, and leaves a format tag's own name alone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "hi")
class FileInfoLabelsLocaleTest {
    private val context: Application = ApplicationProvider.getApplicationContext()
    @get:Rule val compose = createComposeRule()

    private fun pdf(): File {
        PDFBoxResourceLoader.init(context)
        val dir = File(context.cacheDir, "fileinfo-hi").apply { deleteRecursively(); mkdirs() }
        return File(dir, "Bill.pdf").also { f -> PDDocument().use { d -> repeat(3) { d.addPage(PDPage()) }; d.save(f) } }
    }

    @Test
    fun everyDetailTheAppNamesHasALabel() {
        val appNamed = listOf(
            "file.name", "file.format", "file.mime", "file.mismatch", "file.size", "file.modified", "file.sha256",
            "pdf.title", "pdf.author", "pdf.subject", "pdf.keywords", "pdf.creator", "pdf.producer", "pdf.created",
            "pdf.modified", "pdf.pages", "pdf.version", "pdf.encrypted", "pdf.xmp", "image.size", "image.megapixels",
            "image.dpi", "image.orientation", "video.size", "video.rotation", "location.coordinates", "location.altitude",
            "exif.description", "exif.artist", "exif.copyright", "exif.comment", "exif.make", "exif.model",
            "exif.software", "exif.dateTaken",
        )
        appNamed.forEach { id -> assertTrue("label for $id", (FileMetadataEngine.FIELD_LABELS[id] ?: 0) != 0) }
    }

    @Test
    fun pdfDetailsReadInHindiButExportInEnglish() {
        val meta = FileMetadataEngine.read(context, pdf(), "Bill.pdf", "application/pdf", null)
        val pages = meta.fields.first { it.id == "pdf.pages" }
        assertEquals("Pages", pages.name)
        assertEquals("3", pages.value)
        assertEquals("पेज", context.getString(pages.label))
        assertEquals("नाम", context.getString(meta.fields.first { it.id == "file.name" }.label))
    }

    @Test
    fun screenShowsHindiLabelAndKeepsTagNames() {
        val read = FileMetadataEngine.read(context, pdf(), "Bill.pdf", "application/pdf", null)
        val tag = MetaField("tag.Exif IFD0.271", MetaGroup.CAMERA, "Make", "Acme", source = "Exif IFD0")
        val meta = read.copy(fields = read.fields + tag)
        compose.setContent {
            FileInfoScreen(FileInfoSession(Uri.fromFile(File("Bill.pdf")), meta), onDismiss = {}, onSave = {}, onExport = {})
        }
        compose.onAllNodesWithText("पेज").fetchSemanticsNodes().let { assertTrue("Hindi Pages label shown", it.isNotEmpty()) }
        assertTrue("English Pages label not shown", compose.onAllNodesWithText("Pages").fetchSemanticsNodes().isEmpty())
        assertTrue("tag keeps its own name", compose.onAllNodesWithText("Make").fetchSemanticsNodes().isNotEmpty())
    }
}
