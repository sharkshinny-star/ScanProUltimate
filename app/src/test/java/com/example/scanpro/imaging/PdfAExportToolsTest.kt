package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.text.UserFacingException
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDDocumentNameDictionary
import com.tom_roush.pdfbox.pdmodel.PDJavascriptNameTreeNode
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionJavaScript
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import java.util.Calendar
import java.util.TimeZone
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
import org.robolectric.annotation.GraphicsMode

/**
 * PDF/A export (N6): the copy has an sRGB output intent, XMP that agrees with the document information, embedded
 * fonts on every page, no scripts or protection; pages that cannot conform become pictures; input that needs a password is refused, and
 * print or copy restrictions alone are removed.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class PdfAExportToolsTest {
    @get:Rule val folder = TemporaryFolder()
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    private fun text(cs: PDPageContentStream, font: PDType1Font, line: String, y: Float = 700f) {
        cs.beginText(); cs.setFont(font, 12f); cs.newLineAtOffset(72f, y); cs.showText(line); cs.endText()
    }

    /**
     * Page 1: Helvetica text (not embedded) and a link that runs JavaScript; page 2: Times text (not embedded);
     * page 3: a CMYK box; page 4: Helvetica again. The file opens with JavaScript and has a document-level script.
     */
    private fun fixture(): File {
        val file = folder.newFile("in.pdf")
        PDDocument().use { doc ->
            repeat(4) { doc.addPage(PDPage(PDRectangle.A4)) }
            PDPageContentStream(doc, doc.getPage(0)).use { cs -> text(cs, PDType1Font.HELVETICA, "Quarterly “figures” ‘quoted’ – page one") }
            PDPageContentStream(doc, doc.getPage(1)).use { cs -> text(cs, PDType1Font.TIMES_ROMAN, "Set in Times, which is not embedded") }
            PDPageContentStream(doc, doc.getPage(2)).use { cs -> cs.setNonStrokingColor(0.1f, 0.6f, 0.2f, 0f); cs.addRect(100f, 100f, 200f, 200f); cs.fill() }
            PDPageContentStream(doc, doc.getPage(3)).use { cs -> text(cs, PDType1Font.HELVETICA, "Page four, Helvetica again") }
            val script = PDActionJavaScript("app.alert('hi');")
            doc.getPage(0).annotations = listOf(PDAnnotationLink().apply { rectangle = PDRectangle(72f, 690f, 200f, 20f); action = script })
            doc.documentCatalog.openAction = PDActionJavaScript("app.alert('open');")
            val names = PDDocumentNameDictionary(doc.documentCatalog)
            val scripts = PDJavascriptNameTreeNode()
            scripts.setNames(mapOf("init" to PDActionJavaScript("var x = 1;")))
            names.setJavascript(scripts)
            doc.documentCatalog.names = names
            doc.documentInformation.title = "Archive <test> & co"
            doc.documentInformation.author = "A. Writer"
            doc.documentInformation.creationDate = Calendar.getInstance(TimeZone.getTimeZone("GMT+05:30")).apply { set(2024, 2, 4, 10, 20, 30) }
            doc.save(file)
        }
        return file
    }

    private val greyPage: (Int, android.graphics.Bitmap) -> Unit = { _, bitmap -> bitmap.eraseColor(Color.LTGRAY) }

    private fun convert(file: File): Pair<PdfAExportTools.Report, File> {
        val out = folder.newFile("out_${System.nanoTime()}.pdf")
        val report = PDDocument.load(file).use { doc ->
            val r = runBlocking { PdfAExportTools.convert(doc, greyPage, "ScanPro", Calendar.getInstance()) }
            doc.save(out)
            r
        }
        return report to out
    }

    @Test
    fun theCopyCarriesOutputIntentXmpAndEmbeddedFonts() {
        val (report, out) = convert(fixture())
        assertEquals(1, report.fontsEmbedded)
        assertEquals(2, report.pagesRasterised)
        assertTrue("removed ${report.itemsRemoved}", report.itemsRemoved >= 3)
        PDDocument.load(out).use { doc ->
            assertFalse(doc.isEncrypted)
            val catalog = doc.documentCatalog.cosObject

            // One sRGB output intent with an ICC display profile.
            val intents = catalog.getDictionaryObject(COSName.OUTPUT_INTENTS) as COSArray
            assertEquals(1, intents.size())
            val intent = intents.getObject(0) as COSDictionary
            assertEquals("GTS_PDFA1", intent.getNameAsString(COSName.S))
            val profile = intent.getDictionaryObject(COSName.DEST_OUTPUT_PROFILE) as COSStream
            assertEquals(3, profile.getInt(COSName.N))
            val icc = profile.createInputStream().use { it.readBytes() }
            assertEquals("acsp", String(icc, 36, 4))
            assertEquals("mntr", String(icc, 12, 4))

            // XMP: unfiltered, PDF/A-2B, and the same title, author, producer and dates as the document information.
            val metadata = doc.documentCatalog.metadata
            assertNotNull(metadata)
            assertNull(metadata.cosObject.getDictionaryObject(COSName.FILTER))
            val xmp = metadata.createInputStream().use { String(it.readBytes(), Charsets.UTF_8) }
            assertTrue(xmp.startsWith("<?xpacket begin=\"\uFEFF\" id=\"W5M0MpCehiHzreSzNTczkc9d\"?>"))
            assertTrue(xmp.contains("<pdfaid:part>2</pdfaid:part>"))
            assertTrue(xmp.contains("<pdfaid:conformance>B</pdfaid:conformance>"))
            val info = doc.documentInformation
            assertEquals("Archive <test> & co", info.title)
            assertTrue(xmp.contains("<rdf:li xml:lang=\"x-default\">Archive &lt;test&gt; &amp; co</rdf:li>"))
            assertTrue(xmp.contains("<rdf:Seq><rdf:li>A. Writer</rdf:li></rdf:Seq>"))
            assertTrue(xmp.contains("<pdf:Producer>${info.producer}</pdf:Producer>"))
            assertTrue(xmp.contains("<xmp:CreateDate>${PdfAExportTools.xmpDate(info.creationDate)}</xmp:CreateDate>"))
            assertTrue(xmp.contains("<xmp:CreateDate>2024-03-04T10:20:30+05:30</xmp:CreateDate>"))
            assertTrue(xmp.contains("<xmp:ModifyDate>${PdfAExportTools.xmpDate(info.modificationDate)}</xmp:ModifyDate>"))
            javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(metadata.createInputStream())

            // A document ID of two parts.
            assertEquals(2, (doc.document.trailer.getDictionaryObject(COSName.ID) as COSArray).size())

            // No scripts anywhere, the link kept without its script.
            assertNull(catalog.getDictionaryObject(COSName.OPEN_ACTION))
            assertNull((catalog.getDictionaryObject(COSName.NAMES) as? COSDictionary)?.getDictionaryObject(COSName.JAVA_SCRIPT))
            val link = doc.getPage(0).annotations.single()
            assertNull(link.cosObject.getDictionaryObject(COSName.A))
            assertTrue("printable", link.isPrinted)

            // Every font a page uses has its program embedded.
            for (i in 0 until doc.numberOfPages) {
                val resources: PDResources = doc.getPage(i).resources
                for (name in resources.fontNames) assertTrue("page ${i + 1} font $name", resources.getFont(name).isEmbedded)
            }
            // Pages 1 and 4 keep their text, in Liberation Sans; pages 2 and 3 are pictures.
            val stripper = PDFTextStripper()
            stripper.startPage = 1; stripper.endPage = 1
            assertTrue(stripper.getText(doc).contains("Quarterly “figures” ‘quoted’ – page one"))
            assertTrue(doc.getPage(0).resources.getFont(doc.getPage(0).resources.fontNames.first()).name.contains("Liberation"))
            stripper.startPage = 4; stripper.endPage = 4
            assertTrue(stripper.getText(doc).contains("Page four"))
            for (i in listOf(1, 2)) {
                val page = doc.getPage(i)
                assertEquals(0, page.resources.fontNames.count())
                assertEquals(1, page.resources.xObjectNames.count())
            }
        }
    }

    @Test
    fun helveticaPagesNeedNoPictures() {
        val file = folder.newFile("plain.pdf")
        PDDocument().use { doc ->
            doc.addPage(PDPage(PDRectangle.A4))
            PDPageContentStream(doc, doc.getPage(0)).use { cs -> cs.setNonStrokingColor(0.2f, 0.4f, 0.6f); text(cs, PDType1Font.HELVETICA, "Only Helvetica and RGB") }
            doc.save(file)
        }
        var drawn = 0
        PDDocument.load(file).use { doc ->
            val report = runBlocking { PdfAExportTools.convert(doc, { _, b -> drawn++; b.eraseColor(Color.WHITE) }, "ScanPro", Calendar.getInstance()) }
            assertEquals(0, report.pagesRasterised)
            assertEquals(0, drawn)
        }
    }

    private fun locked(userPassword: String): File {
        val file = folder.newFile("locked_${userPassword.length}.pdf")
        PDDocument().use { doc ->
            doc.addPage(PDPage(PDRectangle.A4))
            PDPageContentStream(doc, doc.getPage(0)).use { cs -> text(cs, PDType1Font.HELVETICA, "Bank statement") }
            val perms = AccessPermission().apply { setCanPrint(false); setCanExtractContent(false); setCanModify(false) }
            doc.protect(StandardProtectionPolicy("owner", userPassword, perms).apply { encryptionKeyLength = 128 })
            doc.save(file)
        }
        return file
    }

    /** A PDF with only print or copy restrictions opens without a password, so PDF/A exports it without them. */
    @Test
    fun ownerRestrictedInputIsExportedWithoutItsRestrictions() {
        // AppStrings is process-wide, and another test class may already have set it up: set it here so the message
        // holds the real text whatever order the classes run in.
        com.example.scanpro.core.text.AppStrings.init(context)
        val out = File(folder.root, "restricted_out.pdf")
        val result = runBlocking { PdfAExportTools.export(context, Uri.fromFile(locked("")), out, "ScanPro") }
        val removed = context.getString(com.example.scanpro.R.string.pdfa_done_restrictions_removed)
        assertTrue(result.message, result.message.contains(removed))
        PDDocument.load(out).use { doc ->
            assertFalse(doc.isEncrypted)
            val xmp = doc.documentCatalog.metadata.createInputStream().use { String(it.readBytes(), Charsets.UTF_8) }
            assertTrue(xmp.contains("<pdfaid:part>2</pdfaid:part>"))
            assertTrue(PDFTextStripper().getText(doc).contains("Bank statement"))
        }
    }

    @Test
    fun passwordProtectedInputIsRefused() {
        val out = File(folder.root, "locked_out.pdf")
        try {
            runBlocking { PdfAExportTools.export(context, Uri.fromFile(locked("secret")), out, "ScanPro") }
            fail("a file that needs a password must be refused")
        } catch (expected: UserFacingException) {
            assertEquals(com.example.scanpro.R.string.tools_err_password_protected, expected.messageRes)
            assertFalse(out.exists())
        }
    }

    /** An encrypted document that is not set to be saved without its security is still refused by convert. */
    @Test
    fun convertRefusesADocumentStillEncrypted() {
        PDDocument.load(locked("")).use { doc ->
            assertTrue(doc.isEncrypted)
            assertFalse(doc.isAllSecurityToBeRemoved)
            try {
                runBlocking { PdfAExportTools.convert(doc, greyPage, "ScanPro", Calendar.getInstance()) }
                fail("an encrypted document must be refused")
            } catch (expected: UserFacingException) {
                assertEquals(com.example.scanpro.R.string.pdfa_err_encrypted, expected.messageRes)
            }
        }
    }

    @Test
    fun forbiddenActionsAreTold() {
        fun action(s: String, extra: COSDictionary.() -> Unit = {}) = COSDictionary().apply { setName(COSName.S, s); extra() }
        assertTrue(PdfAExportTools.actionAllowed(action("URI")))
        assertTrue(PdfAExportTools.actionAllowed(action("Named") { setName(COSName.N, "NextPage") }))
        assertFalse(PdfAExportTools.actionAllowed(action("Named") { setName(COSName.N, "Print") }))
        assertFalse(PdfAExportTools.actionAllowed(action("Launch")))
        assertFalse(PdfAExportTools.actionAllowed(action("GoTo") { setItem(COSName.NEXT, action("JavaScript")) }))
    }

    @Test
    fun theIccProfileIsWellFormed() {
        val icc = PdfAExportTools.srgbIccProfile()
        val size = java.nio.ByteBuffer.wrap(icc, 0, 4).int
        assertEquals(icc.size, size)
        assertEquals("RGB ", String(icc, 16, 4))
        assertEquals("XYZ ", String(icc, 20, 4))
        assertEquals(0x02100000, java.nio.ByteBuffer.wrap(icc, 8, 4).int)
        val tags = java.nio.ByteBuffer.wrap(icc, 128, 4).int
        val names = (0 until tags).map { String(icc, 132 + it * 12, 4) }.toSet()
        assertEquals(setOf("desc", "cprt", "wtpt", "rXYZ", "gXYZ", "bXYZ", "rTRC", "gTRC", "bTRC"), names)
        for (k in 0 until tags) {
            val b = java.nio.ByteBuffer.wrap(icc, 132 + k * 12 + 4, 8)
            val offset = b.int
            val length = b.int
            assertEquals(0, offset % 4)
            assertTrue(offset + length <= icc.size)
        }
    }
}
