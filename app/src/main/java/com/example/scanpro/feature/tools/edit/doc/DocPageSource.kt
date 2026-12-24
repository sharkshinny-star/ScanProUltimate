package com.example.scanpro.feature.tools.edit.doc

import java.util.concurrent.ConcurrentHashMap
import java.util.Optional
import com.example.scanpro.imaging.doc.RunStyle
import com.example.scanpro.imaging.CarriedFonts
import androidx.core.content.res.ResourcesCompat
import android.graphics.Typeface
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.example.scanpro.imaging.PdfPreviewSession
import com.example.scanpro.imaging.PdfToolsEngine
import com.example.scanpro.imaging.doc.DocEditTool
import com.example.scanpro.imaging.doc.DocExtractor
import com.example.scanpro.imaging.doc.DocModel
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.Closeable
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Where the editor gets its pictures of the pages: the PDF as it is, and a page with the changes drawn. */
internal interface DocPageSource : Closeable {
    /** Page [page] of the PDF as it is, [widthPx] wide; null when it cannot be drawn. */
    suspend fun original(page: Int, widthPx: Int): Bitmap?

    /** How many pages the PDF has, known at once; 0 when it is not known before the words are read. */
    suspend fun pageCount(): Int = 0

    /** Page [page]'s width over its height as shown, or null when it cannot be read. */
    suspend fun aspect(page: Int): Float? = null

    /** Page [page] with [model]'s changes cut and laid out again as the save does, or null (the screen then draws them itself). */
    suspend fun edited(page: Int, model: DocModel, original: DocModel, widthPx: Int): Bitmap?

    /** [edited] with how far each block moved; what a source that only draws gives when it does not know. */
    suspend fun editedPage(page: Int, model: DocModel, original: DocModel, widthPx: Int): DocEditTool.Preview? =
        edited(page, model, original, widthPx)?.let { DocEditTool.Preview(it, emptyMap()) }

    /** The PDF's fonts for drawing changed text as the save lays it out (R5); null: the screen measures with its own. */
    suspend fun fonts(): DocScreenFonts? = null
}

/** The phone's [DocPageSource] for the PDF at [uri]: previews through [PdfPreviewSession], edited pages through [DocEditTool.previewPage]. */
internal class PdfDocPageSource(private val context: Context, private val uri: Uri) : DocPageSource {
    private var session: PdfPreviewSession? = null
    private var copy: File? = null
    private var fonts: DocScreenFonts? = null
    private val lock = Mutex()
    @Volatile private var closed = false

    /** The open PDF its pages are drawn from, opened on first use. */
    private suspend fun drawn(): PdfPreviewSession? = lock.withLock { if (closed) null else session ?: runCatching { PdfPreviewSession.open(context, uri) }.getOrNull()?.let { made -> if (closed) { runCatching { made.close() }; null } else made.also { session = it } } }

    override suspend fun original(page: Int, widthPx: Int): Bitmap? = withContext(Dispatchers.IO) { drawn()?.render(page, widthPx) }

    override suspend fun pageCount(): Int = withContext(Dispatchers.IO) { drawn()?.pageCount ?: 0 }

    override suspend fun aspect(page: Int): Float? = withContext(Dispatchers.IO) {
        drawn()?.pageSizePoints(page)?.let { (w, h) -> if (w > 0 && h > 0) w.toFloat() / h else null }
    }

    /** The copy of the PDF the edited pages and fonts come from, made once (under [lock]). */
    private suspend fun copyLocked(): File? = copy ?: withContext(Dispatchers.IO) {
        runCatching { PdfToolsEngine.copyUriToTemp(context, uri, "pdfedit_docsrc_${UUID.randomUUID()}.pdf") }.getOrNull()
    }?.also { if (closed) it.delete() else copy = it }?.takeIf { !closed }

    override suspend fun edited(page: Int, model: DocModel, original: DocModel, widthPx: Int): Bitmap? = editedPage(page, model, original, widthPx)?.picture

    override suspend fun editedPage(page: Int, model: DocModel, original: DocModel, widthPx: Int): DocEditTool.Preview? {
        val file = lock.withLock { if (closed) return null else copyLocked() } ?: return null
        return lock.withLock { DocEditTool.previewPage(context, file, page, model, original, widthPx) }
    }

    override suspend fun fonts(): DocScreenFonts? = lock.withLock {
        if (closed) return null
        fonts ?: copyLocked()?.let { file ->
            withContext(Dispatchers.IO) {
                runCatching {
                    val doc = PDDocument.load(file)
                    if (doc.isEncrypted) doc.isAllSecurityToBeRemoved = true
                    DocScreenFonts(doc, DocEditTool.options(context, true), context.cacheDir, carriedFaces(context))
                }.getOrNull()
            }
        }?.let { made -> if (closed) { runCatching { made.close() }; null } else made.also { fonts = it } }
    }

    override fun close() {
        closed = true
        val s = session; val c = copy; val f = fonts
        session = null; copy = null; fonts = null
        // The font files under cache/pdfedit_doc/fonts/ go with the session.
        Thread { runCatching { s?.close() }; runCatching { f?.close() }; c?.delete() }.start()
    }

    companion object {
        /** The typefaces of the fonts the app carries ([CarriedFonts]), each read once: the files the save puts in the PDF. */
        fun carriedFaces(context: Context): (RunStyle) -> Typeface? {
            val read = ConcurrentHashMap<Int, Optional<Typeface>>()
            return { style ->
                CarriedFonts.resourceOf(style.family, style.bold, style.italic)?.let { id ->
                    read.getOrPut(id) { Optional.ofNullable(runCatching { ResourcesCompat.getFont(context, id) }.getOrNull()) }.orElse(null)
                }
            }
        }

        /** Extracts the model of the PDF at [uri] (off the main thread). */
        suspend fun extract(context: Context, uri: Uri): DocModel = withContext(Dispatchers.Default) {
            val temp = PdfToolsEngine.copyUriToTemp(context, uri, "pdfedit_docx_${UUID.randomUUID()}.pdf")
            try {
                PDDocument.load(temp).use { doc ->
                    if (doc.isEncrypted) doc.isAllSecurityToBeRemoved = true
                    DocExtractor.extract(doc)
                }
            } finally {
                temp.delete()
            }
        }
    }
}
