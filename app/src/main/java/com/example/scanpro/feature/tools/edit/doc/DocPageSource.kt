package com.example.scanpro.feature.tools.edit.doc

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

    /** Page [page] with [model]'s changes cut and laid out again as the save does, or null (the screen then draws them itself). */
    suspend fun edited(page: Int, model: DocModel, original: DocModel, widthPx: Int): Bitmap?
}

/** The phone's [DocPageSource] for the PDF at [uri]: previews through [PdfPreviewSession], edited pages through [DocEditTool.previewPage]. */
internal class PdfDocPageSource(private val context: Context, private val uri: Uri) : DocPageSource {
    private var session: PdfPreviewSession? = null
    private var copy: File? = null
    private val lock = Mutex()
    private var closed = false

    override suspend fun original(page: Int, widthPx: Int): Bitmap? = withContext(Dispatchers.IO) {
        val s = lock.withLock { if (closed) null else session ?: runCatching { PdfPreviewSession.open(context, uri) }.getOrNull()?.also { session = it } }
        s?.render(page, widthPx)
    }

    override suspend fun edited(page: Int, model: DocModel, original: DocModel, widthPx: Int): Bitmap? {
        val file = lock.withLock {
            if (closed) return null
            copy ?: withContext(Dispatchers.IO) {
                runCatching { PdfToolsEngine.copyUriToTemp(context, uri, "pdfedit_docsrc_${UUID.randomUUID()}.pdf") }.getOrNull()
            }?.also { copy = it }
        } ?: return null
        return lock.withLock { DocEditTool.previewPage(context, file, page, model, original, widthPx) }
    }

    override fun close() {
        closed = true
        val s = session; val c = copy
        session = null; copy = null
        Thread { runCatching { s?.close() }; c?.delete() }.start()
    }

    companion object {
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
