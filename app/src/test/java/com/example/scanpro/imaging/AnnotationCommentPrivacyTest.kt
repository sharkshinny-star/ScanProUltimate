package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.PdfAnnotateTools.Kind
import com.example.scanpro.imaging.PdfAnnotateTools.PageAnnotation
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSInteger
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotation
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationPopup
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationText
import java.io.File
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** M1 (review 2026-12-18): a deleted comment leaves no words in the file; a moved shape keeps its comment and replies. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AnnotationCommentPrivacyTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val ink = 0xFF212121.toInt()
    private val irt = COSName.getPDFName("IRT")
    private val rc = COSName.getPDFName("RC")

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    private fun file(tag: String) = File(context.cacheDir, "annot_${tag}_${System.nanoTime()}.pdf")

    /** A tagged page with [main] (structure parent 0, with a pop-up), a reply to it and the structure element that holds it. */
    private fun tagged(main: PDAnnotation, doc: PDDocument, page: PDPage): COSDictionary {
        val popup = PDAnnotationPopup().apply { rectangle = PDRectangle(300f, 600f, 120f, 60f) }
        (main as? com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationMarkup)?.popup = popup
        popup.cosObject.setItem(COSName.PARENT, main.cosObject)
        main.cosObject.setInt(COSName.getPDFName("StructParent"), 0)
        val reply = PDAnnotationText().apply {
            contents = "Reply about pay"
            rectangle = PDRectangle(140f, 600f, 20f, 20f)
            cosObject.setItem(irt, main.cosObject)
        }
        page.annotations = listOf(main, popup, reply)
        val objr = COSDictionary().apply {
            setItem(COSName.TYPE, COSName.getPDFName("OBJR"))
            setItem(COSName.getPDFName("Obj"), main.cosObject)
            setItem(COSName.PG, page.cosObject)
        }
        val element = COSDictionary().apply {
            setItem(COSName.TYPE, COSName.getPDFName("StructElem"))
            setItem(COSName.S, COSName.getPDFName("Annot"))
            setItem(COSName.K, COSArray().apply { add(objr) })
        }
        val root = COSDictionary().apply {
            setItem(COSName.TYPE, COSName.STRUCT_TREE_ROOT)
            setItem(COSName.K, element)
            setItem(COSName.getPDFName("ParentTree"), COSDictionary().apply { setItem(COSName.NUMS, COSArray().apply { add(COSInteger.ZERO); add(element) }) })
        }
        element.setItem(COSName.P, root)
        doc.documentCatalog.cosObject.setItem(COSName.STRUCT_TREE_ROOT, root)
        doc.documentCatalog.cosObject.setItem(COSName.getPDFName("MarkInfo"), COSDictionary().apply { setBoolean(COSName.getPDFName("Marked"), true) })
        return element
    }

    private fun rewrite(input: File, vararg items: PageAnnotation): File {
        val out = file("out")
        PDDocument.load(input).use { d ->
            PdfAnnotateTools.writeAnnotations(d, items.toList(), "Tester", Calendar.getInstance())
            d.save(out)
        }
        return out
    }

    @Test fun aDeletedCommentAndItsReplyLeaveNoWordsInTheSavedFile() {
        val input = file("comment")
        PDDocument().use { d ->
            val page = PDPage(PDRectangle.LETTER)
            d.addPage(page)
            val comment = PDAnnotationText().apply {
                contents = "Salary 85k"
                rectangle = PDRectangle(100f, 600f, 20f, 20f)
                cosObject.setItem(rc, COSString("<body><p>Salary 85k</p></body>"))
                cosObject.setString(COSName.SUBJ, "Pay rise")
            }
            tagged(comment, d, page)
            d.save(input)
        }
        val existing = PdfAnnotateTools.readAnnotations(input)
        val note = existing.first { it.annotation.text == "Salary 85k" }
        val out = rewrite(input, note.annotation.copy(removed = true))
        val bytes = String(out.readBytes(), Charsets.ISO_8859_1)
        assertFalse("the deleted comment's words are gone", bytes.contains("Salary 85k"))
        assertFalse("its subject is gone", bytes.contains("Pay rise"))
        assertFalse("the reply to it is gone", bytes.contains("Reply about pay"))
        PDDocument.load(out).use { d ->
            assertEquals("comment, pop-up and reply are all off the page", 0, d.getPage(0).annotations.size)
            val root = d.documentCatalog.cosObject.getDictionaryObject(COSName.STRUCT_TREE_ROOT) as COSDictionary
            val element = root.getDictionaryObject(COSName.K) as COSDictionary
            assertEquals("the structure no longer points at it", 0, (element.getDictionaryObject(COSName.K) as COSArray).size())
        }
    }

    @Test fun aMovedRectangleKeepsItsCommentPopUpRepliesAndStructure() {
        val input = file("square")
        PDDocument().use { d ->
            val page = PDPage(PDRectangle.LETTER)
            d.addPage(page)
            PdfAnnotateTools.writeAnnotations(d, listOf(PageAnnotation(0, Kind.RECTANGLE, ink, 2f, listOf(0.2f, 0.2f, 0.4f, 0.3f))), "Tester", Calendar.getInstance())
            val square = page.annotations.single() as com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationMarkup
            square.contents = "Check this figure"
            square.cosObject.setItem(rc, COSString("<body><p>Check this figure</p></body>"))
            square.cosObject.setString(COSName.SUBJ, "Figure")
            tagged(square, d, page)
            d.save(input)
        }
        val existing = PdfAnnotateTools.readAnnotations(input).first { it.annotation.kind == Kind.RECTANGLE }
        val moved = existing.annotation.copy(points = existing.annotation.points.mapIndexed { i, v -> if (i % 2 == 0) v + 0.1f else v })
        val out = rewrite(input, moved)
        PDDocument.load(out).use { d ->
            val annotations = d.getPage(0).annotations
            val squares = annotations.filter { it.subtype == "Square" }
            assertEquals(1, squares.size)
            val square = squares.single().cosObject
            assertEquals("Check this figure", square.getString(COSName.CONTENTS))
            assertEquals("Figure", square.getString(COSName.SUBJ))
            assertTrue("rich text kept while the words are unchanged", square.containsKey(rc))
            val popup = annotations.single { it.subtype == "Popup" }.cosObject
            assertSame(popup, square.getDictionaryObject(COSName.getPDFName("Popup")))
            assertSame(square, popup.getDictionaryObject(COSName.PARENT))
            val reply = annotations.single { it.subtype == "Text" }.cosObject
            assertSame("the reply answers the moved rectangle", square, reply.getDictionaryObject(irt))
            val root = d.documentCatalog.cosObject.getDictionaryObject(COSName.STRUCT_TREE_ROOT) as COSDictionary
            val objr = ((root.getDictionaryObject(COSName.K) as COSDictionary).getDictionaryObject(COSName.K) as COSArray).getObject(0) as COSDictionary
            assertSame("the structure points at the moved rectangle", square, objr.getDictionaryObject(COSName.getPDFName("Obj")))
            assertEquals(0, square.getInt(COSName.getPDFName("StructParent")))
        }
        val bytes = String(out.readBytes(), Charsets.ISO_8859_1)
        assertEquals("the comment is in the file once, on the moved rectangle", 1, Regex("\\(Check this figure\\)").findAll(bytes).count())
    }
}
