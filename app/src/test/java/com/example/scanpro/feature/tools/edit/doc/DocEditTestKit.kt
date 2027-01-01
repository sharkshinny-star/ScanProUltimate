package com.example.scanpro.feature.tools.edit.doc

import android.graphics.Bitmap
import com.example.scanpro.feature.tools.edit.EditTopRow
import com.example.scanpro.feature.tools.edit.EditHost
import com.example.scanpro.imaging.PdfTextEditor
import com.example.scanpro.imaging.doc.ColumnBand
import com.example.scanpro.imaging.doc.DocAlign
import com.example.scanpro.imaging.doc.DocModel
import com.example.scanpro.imaging.doc.DocPage
import com.example.scanpro.imaging.doc.DocParagraph
import com.example.scanpro.imaging.doc.DocRect
import com.example.scanpro.imaging.doc.DocRun
import com.example.scanpro.imaging.doc.PageKind
import com.example.scanpro.imaging.doc.RunStyle
import com.example.scanpro.imaging.doc.TextBlock

/** A hand-made document for the screen tests: two pages of A4, the first with a title and a two-line paragraph in one column. */
internal object DocEditTestKit {
    /** Kept steps as versions 1 to 3 wrote them: each block whole in every step that has it. */
    fun stepsOfOldVersion(json: String, version: Int): String {
        val o = org.json.JSONObject(json)
        val blocks = o.remove("blocks") as org.json.JSONArray
        val steps = o.getJSONArray("steps")
        for (i in 0 until steps.length()) steps.getJSONArray(i).let { s ->
            for (k in 0 until s.length()) (s.get(k) as? Int)?.let { s.put(k, org.json.JSONObject(blocks.getJSONObject(it).toString())) }
        }
        return o.put("v", version).toString()
    }


    val body = RunStyle("", PdfTextEditor.Family.SANS, 12f, bold = false, italic = false, colour = 0)
    const val FIRST = "Hello brave new world"

    fun paragraph(text: String, region: DocRect, baseline: Float, style: RunStyle = body) =
        DocParagraph(listOf(DocRun(text, style)), region, DocAlign.LEFT, baseline = baseline, lastBaseline = baseline, lineCount = 1)

    fun block(id: Int, text: String, top: Float, width: Float = 300f): TextBlock {
        val region = DocRect(72f, top, 72f + width, top + 14f)
        return TextBlock(
            id, region, 0, id, listOf(paragraph(text, region, top + 11f)), band = DocRect(72f, 72f, 523f, 770f),
            sourceSpans = listOf(id), baseline = top + 11f, lastBaseline = top + 11f
        )
    }

    fun model(): DocModel = DocModel(
        (0..1).map { i ->
            DocPage(
                i, 595f, 842f, 0, PageKind.VECTOR,
                blocks = listOf(block(1, FIRST, 100f), block(2, "Second block", 160f)),
                fixed = emptyList(), columns = listOf(ColumnBand(72f, 523f, 72f, 770f))
            )
        }
    )

    /** Pages as plain bitmaps, and the "re-cut" picture unavailable (the screen draws the changes itself). */
    class FakePages(private val count: Int = 0) : DocPageSource {
        var closed = false
        override suspend fun pageCount() = count
        override suspend fun aspect(page: Int): Float? = 595f / 842f
        override suspend fun original(page: Int, widthPx: Int): Bitmap? = Bitmap.createBitmap(8, 11, Bitmap.Config.ARGB_8888)
        override suspend fun edited(page: Int, model: DocModel, original: DocModel, widthPx: Int): Bitmap? = null
        override fun close() { closed = true }
    }

    var closes = 0
    val host = EditHost(
        bar = { undo -> EditTopRow(emptyList(), undo.lead, undo.canUndo, undo.canRedo, undo.undo, undo.redo) },
        onClose = { closes++ }
    )
}
