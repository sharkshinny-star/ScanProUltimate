package com.example.scanpro.imaging.doc
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*
import java.io.File
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [35], application = Application::class)
class DocCvProbeTest {
    @Test fun dump() {
        val c: Application = ApplicationProvider.getApplicationContext(); PDFBoxResourceLoader.init(c)
        val out = File("/tmp/claude-0/s/455063306718/scratchpad/doclayout/probe"); out.mkdirs()
        val log = StringBuilder()
        for (s in DocCvFixtures.ALL) {
            val cv = DocCvFixtures.build(out, s)
            val m = PDDocument.load(cv.file).use { DocExtractor.extract(it) }
            log.append("== $s\n")
            fun f(v: Float) = "%.1f".format(v)
            for (b in m.pages[0].blocks) { log.append("BLOCK ${b.id} ${(b as? TextBlock)?.kind} r=${f(b.region.left)},${f(b.region.top)},${f(b.region.right)},${f(b.region.bottom)}\n")
                (b as? TextBlock)?.paragraphs?.forEach { p -> log.append("  b=${f(p.baseline)}..${f(p.lastBaseline)} gap=${f(p.gapBefore)} ls=${"%.2f".format(p.lineSpacing)} il=${f(p.indentLeft)} fi=${f(p.firstIndent)} ${p.align} ${p.list} '${p.listMarker}' n=${p.lineCount} u=${p.runs.any{it.style.underline}} ${p.runs.map{it.style.size}.distinct()} ${p.text.take(40)}\n") } }
            val b = m.pages[0].textBlocks.first { tb -> tb.paragraphs.any { "kitchen garden" in it.text } }
            val e = m.withBlock(0, b.edited(b.paragraphs.map { if ("kitchen garden" in it.text) it.withText(it.text.replace("forty", "forty-five or so very willing")) else it }))
            val rep = DocSaver.saveTo(cv.file, e, File(out, "saved_${s}.pdf"), DocSaver.Options(), m)
            log.append("stops ${rep.stops}\n")
        }
        File(out, "log.txt").writeText(log.toString())
    }
}
