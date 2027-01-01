package com.example.scanpro.feature.tools.edit.doc

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.doc.DocCvFixtures
import com.example.scanpro.imaging.doc.DocExtractor
import com.example.scanpro.imaging.doc.DocSaver
import com.example.scanpro.imaging.doc.edited
import com.example.scanpro.imaging.doc.textBlock
import com.example.scanpro.imaging.doc.withBlock
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Steps kept before a paragraph knew where its lines are ([DocSnapshot] version 1) still load, and save with the page's own spacing. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class DocOldStepsTest {
    @Test fun stepsKeptByAnOlderVersionLoadAndSaveAlike() {
        val context: Application = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context)
        val cv = DocCvFixtures.build(context.cacheDir, DocCvFixtures.ALL.first())
        val model = PDDocument.load(cv.file).use { DocExtractor.extract(it) }
        val b = model.pages[0].textBlocks.first { t -> t.paragraphs.any { "rainfall" in it.text } }
        val changed = model.withBlock(0, b.edited(b.paragraphs.map { p -> p.copy(runs = p.runs.map { it.copy(text = it.text.replace("rainfall", "snowfall")) }) }))
        val kept = DocSnapshot(listOf(model, changed), 1, model)
        // As it is kept now: read back the same.
        assertEquals(kept, DocSnapshot.decode(kept.encode(), model))
        // As an older version kept it: no version, no marker styles or tab places, and its estimated spacing.
        val old = JSONObject(DocEditTestKit.stepsOfOldVersion(kept.encode(), 3))
        // (Version 3 as it was written still reads the same.)
        assertEquals(kept, DocSnapshot.decode(old.toString(), model))
        old.remove("v")
        val blocks = old.getJSONArray("steps").getJSONArray(1)
        for (i in 0 until blocks.length()) {
            val paragraphs = blocks.getJSONObject(i).getJSONArray("paragraphs")
            for (k in 0 until paragraphs.length()) paragraphs.getJSONObject(k).apply { remove("ms"); remove("tabs"); put("ls", 1.2) }
        }
        val back = DocSnapshot.decode(old.toString(), model)!!
        assertTrue("snowfall" in back.current.textBlock(0, b.id)!!.text)
        fun lines(m: com.example.scanpro.imaging.doc.DocModel): List<Pair<Float, Float>> {
            val out = File(context.cacheDir, "old.pdf")
            assertEquals(emptyList<Any>(), DocSaver.saveTo(cv.file, m, out, DocSaver.Options(), model).stops)
            return PDDocument.load(out).use { d -> com.example.scanpro.imaging.PdfTextEditor.lines(d, 0).map { it.baseline to it.left } }
        }
        assertEquals(lines(changed), lines(back.current))
    }
}
