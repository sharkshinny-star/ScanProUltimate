package com.example.scanpro.feature.tools.edit.doc

import android.content.Context
import android.graphics.Bitmap
import com.example.scanpro.imaging.doc.DocEditTool
import com.example.scanpro.imaging.doc.DocModel
import com.example.scanpro.imaging.doc.DocSaver
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.File

/** A real PDF for the screen tests: pages drawn by PDFBox, edited pages through the save's own code, the PDF's own fonts. */
internal class DocRenderedPages(private val context: Context, val file: File, private val withFonts: Boolean = true, private val recut: Boolean = true) : DocPageSource {
    private var fonts: DocScreenFonts? = null
    override suspend fun original(page: Int, widthPx: Int): Bitmap = render(file, page, widthPx)
    override suspend fun edited(page: Int, model: DocModel, original: DocModel, widthPx: Int): Bitmap? = editedPage(page, model, original, widthPx)?.picture
    override suspend fun editedPage(page: Int, model: DocModel, original: DocModel, widthPx: Int): DocEditTool.Preview? {
        if (!recut) return null
        val out = File.createTempFile("recut", ".pdf", context.cacheDir)
        return try {
            val report = DocSaver.saveTo(file, model, out, DocSaver.Options(), original)
            DocEditTool.Preview(render(out, page, widthPx), report.moved[page].orEmpty(), report.movedImages[page].orEmpty(),
                report.newPages.map { render(out, it, widthPx) }, report.jumps[page].orEmpty())
        } finally { out.delete() }
    }
    override suspend fun fonts(): DocScreenFonts? = if (!withFonts) null else fonts ?: DocScreenFonts(PDDocument.load(file), DocSaver.Options(), context.cacheDir).also { fonts = it }
    override fun close() { fonts?.close(); fonts = null }

    companion object {
        fun render(file: File, page: Int, widthPx: Int): Bitmap = PDDocument.load(file).use { doc ->
            val w = doc.getPage(page).cropBox.width
            com.example.scanpro.imaging.PdfPageDrawer(doc).renderImage(page, widthPx / w).copy(Bitmap.Config.ARGB_8888, false)
        }
    }
}
