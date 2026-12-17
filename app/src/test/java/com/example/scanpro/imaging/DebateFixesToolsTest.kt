package com.example.scanpro.imaging

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.text.UserFacingException
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Debate 2026-12-17 fixes in the PDF tools: document information (#26), inherited resources (#29), Unicode read-back (#30). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DebateFixesToolsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @get:Rule
    val tmp = TemporaryFolder()

    @Before
    fun setUp() = PDFBoxResourceLoader.init(context)

    private fun titled(file: File, pages: Int, title: String?, author: String?, subject: String? = null, keywords: String? = null) {
        PDDocument().use { doc ->
            repeat(pages) { doc.addPage(PDPage(PDRectangle.A4)) }
            doc.documentInformation.apply {
                this.title = title
                this.author = author
                this.subject = subject
                this.keywords = keywords
            }
            doc.save(file)
        }
    }

    // ---- #26 ----

    @Test
    fun `merge split extract and organise keep title author subject and keywords`() = runBlocking {
        val a = tmp.newFile("a.pdf").also { titled(it, 3, "Annual report", "Asha", "Finance", "tax, 2026") }
        val b = tmp.newFile("b.pdf").also { titled(it, 2, "Other", "Someone") }

        val merged = File(tmp.root, "merged.pdf")
        PdfToolsEngine.mergePdfs(context, listOf(Uri.fromFile(a), Uri.fromFile(b)), merged)
        assertInfo(merged, "Annual report", "Asha", "Finance", "tax, 2026")

        val out = File(tmp.root, "split").apply { mkdirs() }
        val parts = PdfToolsEngine.splitPdf(context, Uri.fromFile(a), SplitMode.SINGLE_PAGES, outputDir = out)
        assertEquals(3, parts.size)
        parts.forEach { assertInfo(it, "Annual report", "Asha", "Finance", "tax, 2026") }
        val chunks = PdfToolsEngine.splitPdf(context, Uri.fromFile(a), SplitMode.EVERY_N_PAGES, everyNPages = 2, outputDir = File(tmp.root, "chunks"))
        chunks.forEach { assertInfo(it, "Annual report", "Asha", "Finance", "tax, 2026") }
        val ranges = PdfToolsEngine.splitPdf(context, Uri.fromFile(a), SplitMode.PAGE_RANGES, customRangesText = "1-2", outputDir = File(tmp.root, "ranges"))
        ranges.forEach { assertInfo(it, "Annual report", "Asha", "Finance", "tax, 2026") }

        val extracted = File(tmp.root, "extracted.pdf")
        PdfToolsEngine.extractPages(context, Uri.fromFile(a), listOf(0, 2), extracted)
        assertInfo(extracted, "Annual report", "Asha", "Finance", "tax, 2026")

        val organised = File(tmp.root, "organised.pdf")
        PdfToolsEngine.organizePages(context, Uri.fromFile(a), listOf(PageSpec(2, 0), PageSpec(0, 0)), organised)
        assertInfo(organised, "Annual report", "Asha", "Finance", "tax, 2026")
    }

    @Test
    fun `a source without document information gives an output without it`() = runBlocking {
        val a = tmp.newFile("plain.pdf").also { titled(it, 2, null, null) }
        val extracted = File(tmp.root, "plain-out.pdf")
        PdfToolsEngine.extractPages(context, Uri.fromFile(a), listOf(1), extracted)
        PDDocument.load(extracted).use { doc ->
            assertEquals(null, doc.documentInformation.title)
            assertEquals(null, doc.documentInformation.author)
        }
    }

    private fun assertInfo(file: File, title: String, author: String, subject: String?, keywords: String?) {
        PDDocument.load(file).use { doc ->
            assertEquals(title, doc.documentInformation.title)
            assertEquals(author, doc.documentInformation.author)
            assertEquals(subject, doc.documentInformation.subject)
            assertEquals(keywords, doc.documentInformation.keywords)
        }
    }

    // ---- #29 ----

    /** [pages] one-picture pages whose pictures (about [bytes] each) are all listed in the /Pages root's /Resources only. */
    private fun sharedResources(file: File, pages: Int, bytes: Int) {
        PDDocument().use { doc ->
            val xobjects = COSDictionary()
            repeat(pages) { n ->
                val page = PDPage(PDRectangle.A4).also(doc::addPage)
                val image = COSStream()
                image.setItem(COSName.TYPE, COSName.XOBJECT)
                image.setItem(COSName.SUBTYPE, COSName.IMAGE)
                image.setInt(COSName.WIDTH, 100)
                image.setInt(COSName.HEIGHT, bytes / 100)
                image.setInt(COSName.BITS_PER_COMPONENT, 8)
                image.setItem(COSName.COLORSPACE, COSName.DEVICEGRAY)
                image.createRawOutputStream().use { out -> out.write(ByteArray(bytes) { ((it * 31 + n * 7) % 251).toByte() }) }
                xobjects.setItem(COSName.getPDFName("Im$n"), image)
                val content = COSStream()
                content.createOutputStream().use { it.write("q 200 0 0 200 20 20 cm /Im$n Do Q".toByteArray()) }
                page.cosObject.setItem(COSName.CONTENTS, content)
            }
            val root = doc.pages.cosObject
            val resources = COSDictionary().apply { setItem(COSName.XOBJECT, xobjects) }
            root.setItem(COSName.RESOURCES, resources)
            doc.save(file)
        }
    }

    @Test
    fun `a one page split of a document with shared inherited resources is a small part`() = runBlocking {
        val src = tmp.newFile("shared.pdf").also { sharedResources(it, pages = 8, bytes = 50_000) }
        assertTrue(src.length() > 350_000)
        val parts = PdfToolsEngine.splitPdf(context, Uri.fromFile(src), SplitMode.SINGLE_PAGES, outputDir = File(tmp.root, "shared-out"))
        assertEquals(8, parts.size)
        parts.forEach { part ->
            assertTrue("part ${part.name} is ${part.length()} bytes of ${src.length()}", part.length() < src.length() / 4)
            PDDocument.load(part).use { doc ->
                val xo = doc.getPage(0).resources.cosObject.getDictionaryObject(COSName.XOBJECT) as COSDictionary
                assertEquals("only the picture the page draws is kept", 1, xo.keySet().size)
            }
        }
        // The extract tool shares the path, and a page keeps the picture it draws.
        val extracted = File(tmp.root, "shared-extract.pdf")
        PdfToolsEngine.extractPages(context, Uri.fromFile(src), listOf(0, 1), extracted)
        assertTrue(extracted.length() < src.length() / 2)
        PDDocument.load(extracted).use { doc ->
            doc.pages.forEachIndexed { i, page ->
                val xo = page.resources.cosObject.getDictionaryObject(COSName.XOBJECT) as COSDictionary
                assertTrue(xo.containsKey(COSName.getPDFName("Im$i")))
            }
        }
    }

    // ---- #30 ----

    private fun withTitle(name: String, title: String): File {
        val file = File(tmp.root, name)
        PDDocument().use { doc ->
            doc.addPage(PDPage(PDRectangle.A4))
            doc.documentInformation.title = title
            doc.save(file)
        }
        return file
    }

    private fun refused(file: File, vararg terms: String, wholeWords: Boolean = true): Boolean = try {
        PdfRedactTools.verifyRedacted(file, terms.toList(), wholeWords)
        false
    } catch (_: UserFacingException) {
        true
    }

    @Test
    fun `the read back refuses a Hindi term still in the written file and passes one that is not`() {
        val file = withTitle("hindi.pdf", "राम शर्मा का खाता")
        assertTrue(refused(file, "शर्मा"))
        assertFalse(refused(file, "कृष्ण"))
    }

    @Test
    fun `the read back compares in normalised form so a decomposed spelling still matches`() {
        // "é" stored as one letter, searched as "e" and a combining accent; and a different case.
        val file = withTitle("accent.pdf", "Contact: JOSÉ Garcia")
        assertTrue(refused(file, "Jose\u0301"))
        assertTrue(refused(file, "josé"))
        assertFalse(refused(file, "Josef"))
    }

    @Test
    fun `the read back finds a Unicode term in a stream written as UTF 8 or UTF 16`() {
        for ((name, bytes) in listOf(
            "utf8" to "BT (x) Tj % நிதி அறிக்கை\n".toByteArray(Charsets.UTF_8),
            "utf16" to "நிதி அறிக்கை".toByteArray(Charsets.UTF_16BE)
        )) {
            val file = File(tmp.root, "$name.pdf")
            PDDocument().use { doc ->
                val page = PDPage(PDRectangle.A4).also(doc::addPage)
                val stream = COSStream()
                stream.createOutputStream().use { it.write(bytes) }
                page.cosObject.setItem(COSName.CONTENTS, stream)
                doc.save(file)
            }
            assertTrue(name, refused(file, "அறிக்கை", wholeWords = false))
            assertFalse(name, refused(file, "வரவு", wholeWords = false))
        }
    }

    @Test
    fun `ASCII terms are still checked and a short ASCII term is still skipped`() {
        val file = withTitle("ascii.pdf", "Account 12345")
        assertTrue(refused(file, "12345"))
        assertFalse(refused(file, "99999"))
        assertNotNull(file)
    }

    @Test
    fun `the read back stays quiet when only unrelated Unicode text is present`() {
        val file = withTitle("quiet.pdf", "ಕನ್ನಡ ಪುಸ್ತಕ")
        if (refused(file, "മലയാളം")) fail("an unrelated Malayalam term refused a Kannada title")
    }
}
