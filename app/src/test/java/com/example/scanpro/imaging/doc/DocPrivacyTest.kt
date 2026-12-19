package com.example.scanpro.imaging.doc

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Document mode R2, privacy: a deleted paragraph leaves nothing behind (cut, not covered; ActualText, /Alt, structure tree). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class DocPrivacyTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File
    private val secretWords = listOf("Zanzibar", "quokka", "Pemberton", "merger")

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "docprivacy").apply { deleteRecursively(); mkdirs() }
    }

    @Test
    fun theFixtureReallyHoldsTheSecretEverywhere() {
        val input = DocR2Fixtures.tagged(dir)
        for (w in secretWords) assertTrue(w, PdfByteScan.contains(input, w))
    }

    @Test
    fun aDeletedParagraphIsGoneFromEveryByteActualTextAndTheStructureTree() {
        val input = DocR2Fixtures.tagged(dir)
        val m = PDDocument.load(input).use { DocExtractor.extract(it) }
        val block = m.pages[0].textBlocks.first { b -> b.paragraphs.any { "Zanzibar" in it.text } }
        val kept = block.paragraphs.filterNot { "Zanzibar" in it.text }
        val out = File(dir, "deleted.pdf")
        val report = DocSaver.saveTo(input, m.withBlock(0, block.edited(kept)), out)
        for (w in secretWords) assertFalse("$w survives", PdfByteScan.contains(out, w))
        // The other paragraphs are still there, and the tree is still a tree.
        assertTrue(PdfByteScan.contains(out, "Charlie"))
        assertTrue(PdfByteScan.contains(out, "Alpha"))
        PDDocument.load(out).use { doc ->
            val root = doc.documentCatalog.structureTreeRoot
            assertTrue(root != null)
            val kids = root!!.cosObject.getDictionaryObject(COSName.K)
            assertTrue(kids != null)
            val props = doc.getPage(0).resources.cosObject.getDictionaryObject(COSName.PROPERTIES) as? COSDictionary
            assertTrue(props == null || props.values.none { it.toString().contains("Zanzibar") })
        }
        assertTrue(report.edited == 1)
    }

    @Test
    fun anEditedWordIsCutNotCovered() {
        val input = DocR2Fixtures.article(dir)
        val m = PDDocument.load(input).use { DocExtractor.extract(it) }
        val block = m.pages[0].textBlocks.first { b -> b.paragraphs.any { "Bravo" in it.text } }
        val paras = block.paragraphs.map { p -> if ("Bravo" in p.text) p.withText(p.text.replace("Bravo", "Delta").replace("trouble", "fuss")) else p }
        val out = File(dir, "cut.pdf")
        DocSaver.saveTo(input, m.withBlock(0, block.edited(paras)), out)
        assertFalse(PdfByteScan.contains(out, "Bravo"))
        assertFalse(PdfByteScan.contains(out, "trouble"))
        assertTrue(PdfByteScan.contains(out, "Delta"))
    }
}
