package com.example.scanpro.imaging

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** PDF to PowerPoint (R156): the package is well-formed, has one slide per group of text, and escapes the text. */
class PptxExporterTest {
    private fun parts(slides: List<PptxExporter.Slide>): Map<String, String> {
        val out = ByteArrayOutputStream()
        PptxExporter.write(slides, out)
        val map = linkedMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                map[entry.name] = zip.readBytes().toString(Charsets.UTF_8)
            }
        }
        return map
    }

    @Test fun everyPartIsWellFormedXmlAndTheRequiredPartsExist() {
        val p = parts(listOf(PptxExporter.Slide("Page 1", listOf("a")), PptxExporter.Slide("Page 2", listOf("b"))))
        listOf("[Content_Types].xml", "_rels/.rels", "ppt/presentation.xml", "ppt/slideMasters/slideMaster1.xml",
            "ppt/slideLayouts/slideLayout1.xml", "ppt/theme/theme1.xml", "ppt/slides/slide1.xml", "ppt/slides/slide2.xml",
            "ppt/slides/_rels/slide2.xml.rels").forEach { assertTrue("missing $it", it in p) }
        val builder = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder()
        p.forEach { (name, xml) -> builder.parse(ByteArrayInputStream(xml.toByteArray())).also { assertTrue(name, it.documentElement != null) } }
        assertEquals(2, Regex("<p:sldId ").findAll(p.getValue("ppt/presentation.xml")).count())
        assertTrue(p.getValue("[Content_Types].xml").contains("/ppt/slides/slide2.xml"))
    }

    @Test fun textIsEscapedAndKeptOneParagraphPerLine() {
        val xml = parts(listOf(PptxExporter.Slide("T & <1>", listOf("Gamma & <delta>", "second")))).getValue("ppt/slides/slide1.xml")
        assertTrue(xml.contains("T &amp; &lt;1&gt;"))
        assertTrue(xml.contains("Gamma &amp; &lt;delta&gt;"))
        assertEquals(3, Regex("<a:p>").findAll(xml).count())
    }

    @Test fun noSlidesStillGivesAValidOneSlideFile() {
        assertTrue("ppt/slides/slide1.xml" in parts(emptyList()))
    }

    @Test fun aLongPageContinuesOnFurtherSlides() {
        val text = (1..40).joinToString("\n") { "line $it" }
        val slides = PptxExporter.paginate("Page 3", text, "none")
        assertEquals(3, slides.size)
        assertEquals(listOf("Page 3", "Page 3 (2)", "Page 3 (3)"), slides.map { it.title })
        assertEquals(40, slides.sumOf { it.lines.size })
        assertTrue(slides.all { it.lines.size <= PptxExporter.MAX_LINES_PER_SLIDE })
    }

    @Test fun wrappedLinesCountMoreAndBlankPagesGetTheNote() {
        val long = "x".repeat(PptxExporter.CHARS_PER_LINE * 4)
        assertEquals(2, PptxExporter.paginate("P", List(5) { long }.joinToString("\n"), "n").size)
        assertEquals(listOf("none"), PptxExporter.paginate("P", " \n\n", "none").single().lines)
    }
}
