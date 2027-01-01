package com.example.scanpro.feature.tools.edit.doc

import java.util.concurrent.ConcurrentHashMap
import java.util.Optional
import com.example.scanpro.core.util.FileLimits
import com.example.scanpro.imaging.doc.RunStyle
import com.example.scanpro.imaging.CarriedFonts
import androidx.core.content.res.ResourcesCompat
import android.graphics.Typeface
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.example.scanpro.core.concurrent.BackgroundWork
import com.example.scanpro.imaging.PdfPreviewSession
import com.example.scanpro.imaging.PdfToolsEngine
import com.example.scanpro.imaging.doc.DocEditTool
import com.example.scanpro.imaging.doc.DocExtractor
import com.example.scanpro.imaging.doc.DocModel
import com.example.scanpro.imaging.doc.DocReading
import java.io.Closeable
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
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

    /** The pages being changed, each as a PDF of its own ([DocEditTool.pageAlone]), the one used last at the end. Read and written holding itself. */
    private val pages = LinkedHashMap<Int, File>(4, 0.75f, true)
    private val lock = Mutex()
    @Volatile private var closed = false

    /** The open PDF its pages are drawn from, opened on first use. */
    private suspend fun drawn(): PdfPreviewSession? = lock.withLock {
        if (closed) return null
        session ?: runCatching { PdfPreviewSession.open(context, uri) }.getOrNull()?.let { made -> keepUnlessClosed(made, { session = it }, { it.close() }) }
    }

    /** Notes [made] with [keep] so that [close] finds it, or ends it with [drop] when the editor was closed meanwhile: one or the other, whatever the moment. */
    private fun <T : Any> keepUnlessClosed(made: T, keep: (T) -> Unit, drop: (T) -> Unit): T? = synchronized(pages) {
        if (!closed) return made.also(keep)
        runCatching { drop(made) }
        null
    }

    override suspend fun original(page: Int, widthPx: Int): Bitmap? = withContext(Dispatchers.IO) { drawn()?.render(page, widthPx) }

    override suspend fun pageCount(): Int = withContext(Dispatchers.IO) { drawn()?.pageCount ?: 0 }

    override suspend fun aspect(page: Int): Float? = withContext(Dispatchers.IO) {
        drawn()?.pageSizePoints(page)?.let { (w, h) -> if (w > 0 && h > 0) w.toFloat() / h else null }
    }

    /**
     * The copy of the PDF the edited pages and fonts come from, made once (under [lock]). To the end and noted also when the
     * editor is left meanwhile: a stopped step forgot the copy it had just made, and the whole PDF stayed in the cache (F1050).
     */
    private suspend fun copyLocked(): File? = copy ?: withContext(NonCancellable + Dispatchers.IO) {
        runCatching { PdfToolsEngine.copyUriToTemp(context, uri, "pdfedit_docsrc_${UUID.randomUUID()}.pdf") }.getOrNull()
            ?.let { made -> keepUnlessClosed(made, { copy = it }, { it.delete() }) }
    }

    override suspend fun edited(page: Int, model: DocModel, original: DocModel, widthPx: Int): Bitmap? = editedPage(page, model, original, widthPx)?.picture

    override suspend fun editedPage(page: Int, model: DocModel, original: DocModel, widthPx: Int): DocEditTool.Preview? {
        val file = lock.withLock { if (closed) return null else copyLocked() } ?: return null
        return lock.withLock { pageLocked(file, page)?.let { alone -> DocEditTool.previewPage(context, alone, page, model, original, widthPx) } }
    }

    /**
     * Page [page] of [file] alone, taken out of the PDF once and kept (under [lock]): each pause in typing used to read the
     * whole PDF again for it (F887). The PDF does not change while it is edited, so a kept page never goes out of date.
     */
    private suspend fun pageLocked(file: File, page: Int): File? {
        synchronized(pages) { pages[page] }?.let { return it }
        val alone = File(context.cacheDir, "pdfedit_doc/page_${page}_${UUID.randomUUID()}.pdf")
        // To the end and noted below, also when a key is pressed or the editor left meanwhile: the page stayed in the cache
        // for up to an hour, that of a protected PDF without its password (F962).
        val made = withContext(NonCancellable) {
            withContext(BackgroundWork.previews) { runCatching { alone.parentFile?.mkdirs(); DocEditTool.pageAlone(file, page, alone) }.isSuccess }
        }
        synchronized(pages) {
            if (!made || closed) { alone.delete(); return null }
            while (pages.size >= KEPT_PAGES) pages.remove(pages.keys.first())?.delete()
            pages[page] = alone
        }
        return alone
    }

    override suspend fun fonts(): DocScreenFonts? = lock.withLock {
        if (closed) return null
        fonts ?: copyLocked()?.let { file ->
            // As the copy: a PDF opened by a step that was stopped must be closed too.
            withContext(NonCancellable + Dispatchers.IO) {
                runCatching {
                    // Open for as long as the PDF is edited: from a scratch file, not with all its pages in memory.
                    val doc = PdfToolsEngine.openPdf(file)
                    DocScreenFonts(doc, DocEditTool.options(context, true), context.cacheDir, carriedFaces(context))
                }.getOrNull()?.let { made -> keepUnlessClosed(made, { fonts = it }, { it.close() }) }
            }
        }
    }

    override fun close() {
        val s: PdfPreviewSession?; val c: File?; val f: DocScreenFonts?; val p: List<File>
        synchronized(pages) {
            closed = true
            s = session; c = copy; f = fonts; p = pages.values.toList()
            session = null; copy = null; fonts = null; pages.clear()
        }
        // The font files under cache/pdfedit_doc/fonts/ go with the session.
        Thread { runCatching { s?.close() }; runCatching { f?.close() }; c?.delete(); p.forEach(File::delete) }.start()
    }

    companion object {
        /** Pages kept on their own: the one typed in, and the ones its text and pictures were last changed on. */
        private const val KEPT_PAGES = 3

        /** The typefaces of the fonts the app carries ([CarriedFonts]), each read once: the files the save puts in the PDF. */
        fun carriedFaces(context: Context): (RunStyle) -> Typeface? {
            val read = ConcurrentHashMap<Int, Optional<Typeface>>()
            return { style ->
                CarriedFonts.resourceOf(style.family, style.bold, style.italic)?.let { id ->
                    read.getOrPut(id) { Optional.ofNullable(runCatching { ResourcesCompat.getFont(context, id) }.getOrNull()) }.orElse(null)
                }
            }
        }

        /** Extracts the model of the PDF at [uri] (off the main thread); [how] it was read before, when it was. */
        suspend fun extract(context: Context, uri: Uri, how: DocReading? = null): DocModel = withContext(Dispatchers.Default) {
            val temp = FileLimits.stoppable { PdfToolsEngine.copyUriToTemp(context, uri, "pdfedit_docx_${UUID.randomUUID()}.pdf") }
            try {
                PdfToolsEngine.openPdf(temp).use { DocExtractor.extract(it, DocEditTool.READ, how) }
            } finally {
                temp.delete()
            }
        }
    }
}
