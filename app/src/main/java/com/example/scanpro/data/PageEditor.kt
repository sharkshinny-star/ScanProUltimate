package com.example.scanpro.data

import com.example.scanpro.model.rotatedClockwise
import com.example.scanpro.model.AnnotationType
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import com.example.scanpro.model.OcrScript
import com.example.scanpro.model.OcrWord
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageAnnotation
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanPage
import com.example.scanpro.model.WatermarkPosition
import com.example.scanpro.model.WatermarkStyle
import android.graphics.Bitmap
import com.example.scanpro.R
import com.example.scanpro.core.text.userError
import com.example.scanpro.core.text.userRequire
import com.example.scanpro.imaging.AnnotationRemap
import com.example.scanpro.imaging.ImageProcessor
import com.example.scanpro.imaging.PaperColors
import java.io.File
import java.util.UUID
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import com.example.scanpro.model.SignaturePlacement
import com.example.scanpro.model.TextPlacement
import kotlinx.coroutines.CancellationException

/** Edits to one page or its look: filters, crop, markup, text, signature, watermark, OCR and Undo/Redo (R9). */
internal class PageEditor(private val store: DocumentStore) {
    private val context get() = store.context
    private val db get() = store.db
    private val ocr get() = store.ocr
    private val history get() = store.history
    private fun requireDocument(id: String) = store.requireDocument(id)

    /**
     * Saves the pages that differ from [doc]'s into the document as it is now (R185), so a step that read [doc] a while
     * ago does not undo a rename, a favourite mark or an edit to another page made since. Fails, changing nothing,
     * if one of the pages was redrawn meanwhile.
     */
    private fun commitEdits(doc: ScanDocument, pages: List<ScanPage>): ScanDocument {
        val changes = doc.pages.mapIndexedNotNull { i, old -> pages[i].takeIf { it != old }?.let { DocumentStore.PageChange(old, it) } }
        return try {
            store.commitPages(doc.id, changes).saved
        } catch (changed: DocumentStore.PageChangedException) {
            userError(R.string.err_page_changed)
        }
    }

    private suspend fun <T> allOrNothing(block: suspend (touched: MutableList<ScanPage>) -> T): T = store.allOrNothing(block)
    private suspend fun renderAndOcr(
        page: ScanPage, runOcr: Boolean = true, redactionChanged: Boolean = false, script: OcrScript? = null, wordsMoved: Boolean = true
    ) = store.renderAndOcr(page, runOcr, redactionChanged, script, wordsMoved)

    /** Pages drawn again whose text was left for later ([redraw]), by document. Read and written holding itself. */
    private val textBehind = HashMap<String, LinkedHashSet<String>>()

    /**
     * [page] drawn again after a change that moves no word. With [textLater] it keeps the text it has, to be read again by
     * [readTextBehind], so nobody waits for that to see the picture. A page with something blacked out or erased is read at
     * once all the same: its text must never be older than what hides a part of it.
     */
    private suspend fun redraw(page: ScanPage, textLater: Boolean): ScanPage {
        val later = textLater && page.annotations.none { it.hidesContent }
        val drawn = renderAndOcr(page, runOcr = !later, wordsMoved = false)
        if (later && !page.ocrEdited) synchronized(textBehind) { textBehind.getOrPut(page.documentId, ::LinkedHashSet) += page.id }
        return drawn
    }

    /**
     * Reads the text of the next page of [documentId] whose picture is newer than its text; false when there is none. A page
     * that was corrected by hand, blacked out in, drawn again or removed meanwhile keeps what it has.
     */
    suspend fun readTextBehind(documentId: String): Boolean = withContext(Dispatchers.IO) {
        val pageId = synchronized(textBehind) { textBehind[documentId]?.firstOrNull() } ?: return@withContext false
        val doc = db.loadDocument(documentId)
        val page = doc?.pages?.firstOrNull { it.id == pageId }
        if (page != null && !page.ocrEdited && page.annotations.none { it.hidesContent }) {
            // A stop leaves the page in the list; a page that cannot be read keeps its text.
            val read = try {
                ocr.recognizeDetailed(File(page.imagePath), doc.ocrScript)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                null // Out of memory too: this runs in the background and must not end the app (F969).
            }
            if (read != null && (read.text != page.ocrText || read.words != page.ocrWords)) {
                store.commitPages(documentId, listOf(DocumentStore.PageChange(page, page.copy(ocrText = read.text, ocrWords = read.words), imageEdit = false)))
                // The saved steps belong to the pages as they are: with the new text they were thrown away at the next start (F967).
                history.persist(documentId)
            }
        }
        synchronized(textBehind) {
            textBehind[documentId]?.let { pages ->
                pages -= pageId
                if (pages.isEmpty()) textBehind -= documentId
            }
        }
        true
    }

    suspend fun applyFilter(documentId: String, pageId: String, filter: PageFilter, textLater: Boolean = false) =
        editSinglePage(documentId, pageId) { page -> redraw(page.copy(filter = filter), textLater) }

    /** Applies [filter] to every page whose filter differs, as one undoable step. */
    suspend fun applyFilterToAll(documentId: String, filter: PageFilter, textLater: Boolean = false) = withContext(Dispatchers.IO) {
        val doc = requireDocument(documentId)
        if (doc.pages.all { it.filter == filter }) return@withContext doc
        allOrNothing { touched ->
            val pages = doc.pages.map { page ->
                if (page.filter == filter) page else {
                    touched += page
                    redraw(page.copy(filter = filter), textLater)
                }
            }
            commitEdits(doc, pages)
        }.also { history.record(doc.id, doc.pages) }
    }

    suspend fun rotatePage(documentId: String, pageId: String) =
        editSinglePage(documentId, pageId) { page ->
            // Markup is placed on the finished page, so it turns with it; otherwise a redaction would slide off its text.
            // The eraser brush is a fraction of the page width, which changes with the turn.
            val aspect = ImageProcessor.imageAspect(page.imagePath) ?: 1f
            val updated = page.copy(
                rotationDegrees = (page.rotationDegrees + 90) % 360,
                annotations = page.annotations.map { it.rotatedClockwise(pageAspect = aspect) }
            )
            store.turnedPage(updated) ?: renderAndOcr(updated)
        }

    /**
     * Reads a turned page's text again, now that it may stand upright (F1016). What it had stays when nothing is read, when the
     * person corrected it, or when the page changed meanwhile. True when the text changed.
     */
    suspend fun rereadPage(documentId: String, pageId: String): Boolean = withContext(Dispatchers.IO) {
        val doc = db.loadDocument(documentId) ?: return@withContext false
        val page = doc.pages.firstOrNull { it.id == pageId } ?: return@withContext false
        if (page.ocrEdited) return@withContext false
        val read = ocr.recognizeDetailed(File(page.imagePath), doc.ocrScript)
        if (read.text.isBlank() || read.text == page.ocrText && read.words == page.ocrWords) return@withContext false
        store.commitPages(documentId, listOf(DocumentStore.PageChange(page, page.copy(ocrText = read.text, ocrWords = read.words), imageEdit = false))).dropped.isEmpty()
    }

    suspend fun applyCrop(documentId: String, pageId: String, crop: CropQuad) =
        editSinglePage(documentId, pageId) { page ->
            // Mark-up is placed on the cropped page, so move it with its content; otherwise a redaction would
            // slide off the text it hides when the crop changes.
            val outline = crop.copy(asSeen = keepsShape(page, crop))
            val annotations = ImageProcessor.orientedAspect(page.sourcePath)?.let { aspect ->
                AnnotationRemap.remap(page.annotations, page.crop, outline, page.rotationDegrees, aspect)
            } ?: page.annotations
            renderAndOcr(page.copy(crop = outline, annotations = annotations))
        }

    /**
     * True when [page], still in its old proportions, stays in them with its new outline [crop]: the outline is the same, or
     * something on it depends on them. A box (a redaction, a highlight, replaced words) is a share of the page and covers the
     * same content in either shape; an eraser or pen stroke is as thick as a share of the width, and a turned stamp is turned
     * on the page as it is shaped, so those would cover something else.
     */
    private fun keepsShape(page: ScanPage, crop: CropQuad): Boolean = page.crop.asSeen && !crop.isIdentity() &&
        (crop.copy(asSeen = true) == page.crop || page.annotations.any { it.strokes.isNotEmpty() || it.rotationDegrees % 90f != 0f })

    suspend fun applyAdjustments(documentId: String, pageId: String, adjustments: PageAdjustments, textLater: Boolean = false) =
        editSinglePage(documentId, pageId) { page -> redraw(page.copy(adjustments = adjustments.normalized()), textLater) }

    /** [adjustments] on [pageId]; every other page gets only its shadow and finger clean-up switches. */
    suspend fun applyAdjustmentsToAll(documentId: String, pageId: String, adjustments: PageAdjustments, textLater: Boolean = false) = withContext(Dispatchers.IO) {
        val doc = requireDocument(documentId)
        val clean = adjustments.normalized()
        fun adjustmentsFor(page: ScanPage) = if (page.id == pageId) clean
        else page.adjustments.copy(removeShadows = clean.removeShadows, removeFingers = clean.removeFingers, penInk = clean.penInk)
        // Nothing to draw or save: don't add an undo step that changes nothing.
        if (doc.pages.all { adjustmentsFor(it) == it.adjustments }) return@withContext doc
        allOrNothing { touched ->
            val pages = doc.pages.map { page ->
                val updated = adjustmentsFor(page)
                if (updated == page.adjustments) page else {
                    touched += page
                    redraw(page.copy(adjustments = updated), textLater)
                }
            }
            commitEdits(doc, pages)
        }.also { history.record(doc.id, doc.pages) }
    }

    suspend fun resetPage(documentId: String, pageId: String) {
        val removed = annotationsOf(documentId, pageId)
        // A reset page starts like a new one: untouched, with auto-enhance as Settings says (T55-05).
        val fresh = store.settings.newPageAdjustments()
        editSinglePage(documentId, pageId) { page ->
            renderAndOcr(
                page.copy(
                    filter = PageFilter.ORIGINAL,
                    rotationDegrees = 0,
                    crop = CropQuad.DEFAULT,
                    adjustments = fresh,
                    annotations = emptyList()
                ),
                redactionChanged = removed.any { it.hidesContent }
            )
        }
        // Signature images stay until the document is closed, so Undo can bring the signature back.
    }

    private suspend fun annotationsOf(documentId: String, pageId: String): List<PageAnnotation> =
        withContext(Dispatchers.IO) { requireDocument(documentId).pages.firstOrNull { it.id == pageId }?.annotations.orEmpty() }

    /** The page as it looks without its markup, so the markup editor can show boxes over a clean image. */
    suspend fun markupBase(documentId: String, pageId: String): File = withContext(Dispatchers.IO) {
        val page = requireDocument(documentId).pages.firstOrNull { it.id == pageId } ?: userError(R.string.err_page_not_found)
        val out = File(context.cacheDir, "markup_${page.id}.jpg")
        store.pageRenderer.render(File(page.sourcePath), out, page.filter, page.rotationDegrees, page.crop, page.adjustments, emptyList())
        out
    }

    /** Replaces a page's markup with an edited list (moved, resized or removed boxes). */
    suspend fun replaceAnnotations(documentId: String, pageId: String, annotations: List<PageAnnotation>) {
        val before = annotationsOf(documentId, pageId)
        editSinglePage(documentId, pageId) { page ->
            // Only a redaction that was added, moved, resized or removed changes which text is visible.
            val changed = redactions(before) != redactions(annotations)
            renderAndOcr(page.copy(annotations = annotations), runOcr = changed, redactionChanged = changed)
        }
    }

    /**
     * Adds typed text. With a [placement] (S3: placed on the page, by default in its largest blank area) the box and
     * colour are exactly those shown while placing; without one (older queued edits) it goes to the old fixed spot.
     */
    suspend fun addTextAnnotation(documentId: String, pageId: String, text: String, placement: TextPlacement? = null) =
        addAnnotation(
            documentId,
            pageId,
            PageAnnotation(
                type = AnnotationType.TEXT,
                x = placement?.x?.coerceIn(0f, 0.99f) ?: 0.08f,
                y = placement?.y?.coerceIn(0f, 0.99f) ?: 0.08f,
                width = placement?.let { it.width.coerceIn(0.01f, 1f - it.x.coerceIn(0f, 0.99f)) } ?: 0.58f,
                height = placement?.let { it.height.coerceIn(0.005f, 1f - it.y.coerceIn(0f, 0.99f)) } ?: 0.12f,
                text = text.trim().take(400),
                color = placement?.color ?: PageAnnotation.DEFAULT_TEXT_COLOR
            )
        )

    suspend fun addHighlight(documentId: String, pageId: String) =
        addAnnotation(
            documentId,
            pageId,
            newHighlight()
        )

    suspend fun addRedaction(documentId: String, pageId: String) =
        addAnnotation(
            documentId,
            pageId,
            newRedaction()
        )

    suspend fun removeLastAnnotation(documentId: String, pageId: String) {
        val removed = annotationsOf(documentId, pageId).takeLast(1)
        val redaction = removed.any { it.hidesContent }
        editSinglePage(documentId, pageId) { page ->
            // Removing a highlight, text or signature leaves the page's words as they were; a redaction uncovers some.
            renderAndOcr(page.copy(annotations = page.annotations.dropLast(1)), runOcr = redaction, redactionChanged = redaction)
        }
    }

    /**
     * Replaces a line of printed words: the box ([left]..[bottom], fractions of the page) is painted in the paper
     * colour sampled around it and [text] is written there in the ink colour of the original words. Blank text
     * just removes the words.
     */
    suspend fun replaceText(documentId: String, pageId: String, left: Float, top: Float, right: Float, bottom: Float, text: String) {
        val page = requireDocument(documentId).pages.firstOrNull { it.id == pageId } ?: userError(R.string.err_page_not_found)
        val colours = withContext(Dispatchers.IO) { sampleColours(File(page.imagePath), left, top, right, bottom) }
        val padX = (bottom - top) * 0.15f
        // Keep the padded box on the page: clamping only the left edge used to push the right edge past the page.
        val boxLeft = (left - padX).coerceAtLeast(0f)
        val boxRight = (right + padX).coerceAtMost(1f)
        val boxTop = top.coerceIn(0f, 1f)
        val boxBottom = bottom.coerceIn(boxTop, 1f)
        addAnnotation(
            documentId,
            pageId,
            PageAnnotation(
                type = AnnotationType.TEXT,
                x = boxLeft.coerceAtMost(0.99f),
                y = boxTop,
                width = (boxRight - boxLeft).coerceAtLeast(0.01f).coerceAtMost(1f - boxLeft.coerceAtMost(0.99f)),
                height = (boxBottom - boxTop).coerceAtLeast(0.005f).coerceAtMost((1f - boxTop).coerceAtLeast(0.005f)),
                text = text.trim().take(400),
                color = colours.ink,
                background = colours.paper
            )
        )
    }

    /** Paper and ink colours of a box on the rendered page, read from a reduced copy of it. */
    private fun sampleColours(image: File, left: Float, top: Float, right: Float, bottom: Float): PaperColors.Estimate {
        val bitmap = ImageProcessor.decodeOrientedScaled(image.absolutePath, 1600) ?: return PaperColors.estimate(IntArray(0))
        try {
            val margin = (bottom - top) * 0.2f
            val x0 = ((left - margin) * bitmap.width).toInt().coerceIn(0, bitmap.width - 1)
            val y0 = ((top - margin) * bitmap.height).toInt().coerceIn(0, bitmap.height - 1)
            val x1 = ((right + margin) * bitmap.width).toInt().coerceIn(x0 + 1, bitmap.width)
            val y1 = ((bottom + margin) * bitmap.height).toInt().coerceIn(y0 + 1, bitmap.height)
            val pixels = IntArray((x1 - x0) * (y1 - y0))
            bitmap.getPixels(pixels, 0, x1 - x0, x0, y0, x1 - x0, y1 - y0)
            return PaperColors.estimate(pixels)
        } finally {
            bitmap.recycle()
        }
    }

    /**
     * Erases brush strokes (points as fractions of the page), grouped by brush size (a fraction of the page
     * width): the marks under them are filled in from the surrounding paper. One undo step for all of them.
     */
    suspend fun erase(documentId: String, pageId: String, strokesByBrush: Map<Float, List<List<NormalizedPoint>>>) {
        val erasers = strokesByBrush.entries.sortedBy { it.key }.mapNotNull { (size, strokes) -> eraser(strokes.filter { it.isNotEmpty() }, size) }
        userRequire(erasers.isNotEmpty(), R.string.err_erase_nothing_selected)
        editSinglePage(documentId, pageId) { page ->
            renderAndOcr(page.copy(annotations = page.annotations + erasers), runOcr = true, redactionChanged = true)
        }
    }

    private fun eraser(strokes: List<List<NormalizedPoint>>, brushSize: Float): PageAnnotation? = eraserAnnotation(strokes, brushSize)

    /** Stamps [signature] on the page, fitted into [placement] (fractions of the page) or, without one, the lower right. */
    suspend fun stampSignature(documentId: String, pageId: String, signature: Bitmap, placement: SignaturePlacement? = null) =
        editSinglePage(documentId, pageId) { page ->
            val folder = File(page.imagePath).parentFile?.parentFile ?: error("Invalid page folder")
            val signatureDir = File(folder, "signatures").apply { mkdirs() }
            val asset = File(signatureDir, "sig_${UUID.randomUUID()}.png")
            ImageProcessor.saveSignature(signature, asset)
            val annotation = PageAnnotation(
                type = AnnotationType.SIGNATURE,
                x = placement?.x?.coerceIn(0f, 0.99f) ?: 0.56f,
                y = placement?.y?.coerceIn(0f, 0.99f) ?: 0.78f,
                width = placement?.width?.coerceIn(0.01f, 1f) ?: 0.34f,
                height = placement?.height?.coerceIn(0.01f, 1f) ?: 0.12f,
                rotationDegrees = placement?.rotationDegrees ?: 0f,
                assetPath = asset.absolutePath
            )
            try {
                // The signature is drawn over the page, as a watermark is: every word stays where it was and readable. Reading
                // the page again took a second or two, and gave the pen strokes as words.
                renderAndOcr(page.copy(annotations = page.annotations + annotation), runOcr = false)
            } catch (error: Throwable) {
                asset.delete()
                throw error
            }
        }

    suspend fun addWatermark(documentId: String, style: WatermarkStyle) = withContext(Dispatchers.IO) {
        val clean = style.text.trim()
        userRequire(clean.isNotBlank(), R.string.err_watermark_blank)
        val doc = requireDocument(documentId)
        val height = style.size.height
        val (y, rotation) = when (style.position) {
            WatermarkPosition.DIAGONAL -> (0.5f - height / 2f) to -28f
            WatermarkPosition.CENTER -> (0.5f - height / 2f) to 0f
            WatermarkPosition.BOTTOM -> (0.95f - height) to 0f
        }
        allOrNothing { touched ->
            val pages = doc.pages.map { page ->
                touched += page
                val annotation = PageAnnotation(
                    type = AnnotationType.TEXT,
                    x = 0.12f,
                    y = y,
                    width = 0.76f,
                    height = height,
                    rotationDegrees = rotation,
                    text = clean.take(80),
                    opacity = style.opacity.coerceIn(0.1f, 1f),
                    color = style.color
                )
                // The watermark is drawn over the page; the text underneath stays readable, so OCR is kept.
                renderAndOcr(page.copy(annotations = page.annotations + annotation), runOcr = false)
            }
            commitEdits(doc, pages)
        }.also { history.record(doc.id, doc.pages) }
    }

    suspend fun updatePageOcrText(documentId: String, pageId: String, text: String) = withContext(Dispatchers.IO) {
        val doc = requireDocument(documentId)
        val page = doc.pages.firstOrNull { it.id == pageId } ?: userError(R.string.err_page_not_found)
        val corrected = text.trim()
        // Marked as hand-corrected so filters, crops and rotations afterwards do not read the page again and replace it.
        // The word boxes follow the corrected words, and are dropped only when the text was rewritten (R186).
        val words = correctedWords(page.ocrText, page.ocrWords, corrected, page.annotations.any { it.hidesContent })
        val updated = page.copy(ocrText = corrected, ocrEdited = true, ocrWords = words)
        val saved = try {
            store.commitPages(documentId, listOf(DocumentStore.PageChange(page, updated))).saved
        } catch (changed: DocumentStore.PageChangedException) {
            userError(R.string.err_page_changed)
        }
        saved.also { history.record(doc.id, doc.pages) }
    }

    /** Reads every page again. Returns how many pages could not be read (they keep their old text). */
    suspend fun reOcrDocument(id: String, script: OcrScript? = null): Int = withContext(Dispatchers.IO) {
        val doc = requireDocument(id)
        val selected = script ?: doc.ocrScript
        // Fails with a clear message when the script's model can't be fetched, instead of silently blanking every page.
        ocr.prepare(selected)
        var failed = 0
        val changes = mutableListOf<DocumentStore.PageChange>()
        doc.pages.forEach { page ->
            coroutineContext.ensureActive()
            // Re-running recognition is an explicit request to read the pages again, so it replaces corrections.
            // Not runCatching: that would swallow a cancellation (Stop), counting it as a failed page and saving anyway.
            val read = try {
                ocr.recognizeDetailed(File(page.imagePath), selected)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            if (read == null) failed++
            else changes += DocumentStore.PageChange(page, page.copy(ocrText = read.text, ocrWords = read.words, ocrEdited = false), imageEdit = false)
        }
        // Merged into the document as it is now. A page redrawn while it was being read keeps the result of its own
        // edit: these words describe the old image (R185), so that page counts as not read.
        val commit = store.commitPages(id, changes) { it.copy(ocrScript = selected) }
        history.record(doc.id, commit.before.pages)
        failed + commit.dropped.size
    }

    private suspend fun addAnnotation(documentId: String, pageId: String, annotation: PageAnnotation) =
        editSinglePage(documentId, pageId) { page ->
            // Replaced words may be blank (the words are just removed); added text may not.
            userRequire(annotation.type != AnnotationType.TEXT || annotation.text.isNotBlank() || annotation.background != null, R.string.err_text_blank)
            // A redaction re-reads the flattened page: the text it covers must not stay in search, copy or text export.
            val redacting = annotation.hidesContent
            renderAndOcr(page.copy(annotations = page.annotations + annotation), runOcr = redacting, redactionChanged = redacting)
        }

    /** Goes back one edit; false when there is nothing to undo. */
    suspend fun undo(documentId: String): Boolean = step(documentId, back = true)

    /** Re-applies an undone edit; false when there is nothing to redo. */
    suspend fun redo(documentId: String): Boolean = step(documentId, back = false)

    /** Reads the undo and redo steps an earlier session saved, so the buttons show them when a document opens. */
    suspend fun restoreHistory(documentId: String) = withContext(Dispatchers.IO) {
        val doc = db.loadDocument(documentId) ?: return@withContext
        history.ensureLoaded(documentId, doc.pages)
    }

    private suspend fun step(documentId: String, back: Boolean): Boolean = withContext(Dispatchers.IO) {
        val doc = requireDocument(documentId)
        val target = (if (back) history.undo(documentId, doc.pages) else history.redo(documentId, doc.pages))
            ?: return@withContext false
        val current = doc.pages.associateBy { it.id }
        // A step from before a scan's text was read holds pages without any: the text read since stays (F971).
        fun withText(page: ScanPage): ScanPage {
            val now = current.getValue(page.id)
            if (page.ocrText.isNotBlank() || page.ocrEdited || now.ocrEdited || now.ocrText.isBlank() || page.annotations.any { it.hidesContent }) return page
            val moved = page.rotationDegrees != now.rotationDegrees || page.crop != now.crop
            return page.copy(ocrText = now.ocrText, ocrWords = if (moved) emptyList() else now.ocrWords)
        }
        if (target.size != doc.pages.size || target.any { it.id !in current }) {
            // Pages were added or removed outside the history; its steps no longer fit this document.
            history.clear(documentId)
            userError(R.string.err_change_cannot_be_undone)
        }
        try {
            // Only pages whose look differs are drawn again; text, corrections and order come back as they were.
            allOrNothing { touched ->
                val restored = target.map { page ->
                    val now = current.getValue(page.id)
                    if (!sameRendering(now, page)) {
                        touched += now
                        store.pageRenderer.render(
                            File(page.sourcePath), File(page.imagePath), page.filter, page.rotationDegrees,
                            page.crop, page.adjustments, page.annotations
                        )
                    }
                    withText(page)
                }
                try {
                    store.commitStructure(doc, restored)
                } catch (changed: DocumentStore.PageSetChangedException) {
                    // Someone changed the pages while this step was drawn: redraw them as saved now, and the step no longer fits.
                    touched.clear()
                    touched += changed.currentPages
                    userError(R.string.err_page_changed)
                }
            }
            // The pages now match the steps: save them (the steps changed in undo or redo, before the pages did).
            history.persist(documentId)
            true
        } catch (error: Throwable) {
            history.rollback(documentId, back, target)
            throw error
        }
    }

    /**
     * Deletes signature images that neither the document nor any undo step uses. Removing a signature keeps its
     * image so Undo can bring it back; this runs when the document is closed. [alsoInUse] holds pages kept outside
     * the document, such as a removed page still offered for Undo.
     */
    suspend fun cleanUnusedSignatures(documentId: String, alsoInUse: List<ScanPage> = emptyList()) = withContext(Dispatchers.IO) {
        val doc = db.loadDocument(documentId) ?: return@withContext
        val folder = File(doc.pdfPath).parentFile ?: return@withContext
        // After a restart the steps are on disk, not in memory: read them first, so their signature images are kept.
        history.ensureLoaded(documentId, doc.pages)
        val inUse = (doc.pages + history.retained(documentId) + alsoInUse)
            .flatMap { it.annotations }
            .mapNotNull { it.assetPath.takeIf(String::isNotBlank)?.let { path -> File(path).canonicalPath } }
            .toSet()
        File(folder, "signatures").listFiles()?.filter { it.isFile && it.canonicalPath !in inUse }?.forEach { it.delete() }
    }

    private suspend fun editSinglePage(
        documentId: String,
        pageId: String,
        block: suspend (ScanPage) -> ScanPage
    ) = withContext(Dispatchers.IO) {
        // One edit per document at a time: the page is read inside the lock, so it is never a step behind an edit
        // that finished while this one waited.
        store.editLock(documentId).withLock {
            val doc = requireDocument(documentId)
            val target = doc.pages.firstOrNull { it.id == pageId } ?: userError(R.string.err_page_not_found)
            allOrNothing { touched ->
                touched += target
                val updatedPage = block(target)
                // Saved into the document as it is now, if the page's image is still the one this edit started from (R185).
                try {
                    store.commitPages(documentId, listOf(DocumentStore.PageChange(target, updatedPage)))
                } catch (changed: DocumentStore.PageChangedException) {
                    // Redraw the page as it is saved now, not as this edit read it.
                    touched.clear()
                    touched += changed.current
                    userError(R.string.err_page_changed)
                }
            }.also { history.record(doc.id, it.before.pages) }.saved
        }
    }

    private fun redactions(list: List<PageAnnotation>) =
        list.filter { it.hidesContent }.map { listOf(it.id, it.x, it.y, it.width, it.height, it.rotationDegrees) }
}

/**
 * A new highlight band where the document screen starts one: across the page, a little above the middle. The screen
 * opens it in the mark-up editor so the user moves it onto the words before it is added (E05).
 */
internal fun newHighlight() = PageAnnotation(type = AnnotationType.HIGHLIGHT, x = 0.12f, y = 0.40f, width = 0.70f, height = 0.055f, opacity = 0.55f)

/** A new redaction box where the document screen starts one; placed by the user in the mark-up editor first (E05). */
internal fun newRedaction() = PageAnnotation(type = AnnotationType.REDACT, x = 0.12f, y = 0.48f, width = 0.70f, height = 0.07f)

/** The new mark-up a document-screen chip starts (E05), or null for any other type. */
internal fun newMarkup(type: AnnotationType): PageAnnotation? = when (type) {
    AnnotationType.HIGHLIGHT -> newHighlight()
    AnnotationType.REDACT -> newRedaction()
    else -> null
}

/**
 * [corrected] text's word boxes (R186), always one per corrected word, or none at all.
 *
 * With as many words as before, each word is the same word edited and takes the old box. Otherwise the words that did
 * not change keep their boxes exactly, and only the runs between them are worked out: words replaced by others share the
 * old words' boxes, a removed word's box goes, and an added word, which was never seen on the picture, gets a box of no
 * width beside its neighbour. That keeps it in its line and its place, but the PDF text layer treats it as unpositioned.
 *
 * With [hidesContent] (the page has a black-out or eraser mark) shared boxes are not guessed at either: such words get no
 * width, so they stay out of the PDF text layer, where a wrong guess could step around the mark.
 *
 * Empty when the old text and boxes disagree, or when fewer than half of the old words are still there (a rewrite).
 */
internal fun correctedWords(oldText: String, oldWords: List<OcrWord>, corrected: String, hidesContent: Boolean = false): List<OcrWord> {
    if (oldWords.isEmpty()) return emptyList()
    val split = Regex("\\s+")
    val before = oldText.trim().split(split).filter { it.isNotEmpty() }
    val after = corrected.trim().split(split).filter { it.isNotEmpty() }
    if (before.size != oldWords.size) return emptyList()
    if (after.size == oldWords.size) return oldWords.mapIndexed { i, word -> word.copy(text = after[i]) }
    val kept = keptWords(before, after)
    if (kept.count { it >= 0 } * 2 < before.size) return emptyList()
    val result = ArrayList<OcrWord>(after.size)
    var old = 0
    var new = 0
    while (new < after.size) {
        if (kept[new] == old) {
            result += oldWords[old++].copy(text = after[new++])
            continue
        }
        var newEnd = new
        while (newEnd < after.size && kept[newEnd] < 0) newEnd++
        val oldEnd = if (newEnd < after.size) kept[newEnd] else oldWords.size
        val texts = after.subList(new, newEnd)
        if (oldEnd > old) {
            result += replacedWords(oldWords.subList(old, oldEnd), texts, hidesContent)
        } else {
            val previous = result.lastOrNull()
            val beside = previous ?: oldWords[oldEnd]
            val x = previous?.right ?: beside.left
            texts.forEach { result += OcrWord(it, x, beside.top, x, beside.bottom) }
        }
        old = oldEnd
        new = newEnd
    }
    return result
}

/** Most word pairs compared when looking for unchanged words; a longer changed stretch counts as replaced throughout. */
private const val MAX_WORD_PAIRS = 1_000_000L

/** For each word of [after], the index of the same unchanged word in [before], or -1; the indices only ever go up. */
private fun keptWords(before: List<String>, after: List<String>): IntArray {
    val kept = IntArray(after.size) { -1 }
    val shorter = minOf(before.size, after.size)
    var start = 0
    while (start < shorter && before[start] == after[start]) kept[start] = start++
    var tail = 0
    while (tail < shorter - start && before[before.size - 1 - tail] == after[after.size - 1 - tail]) {
        tail++
        kept[after.size - tail] = before.size - tail
    }
    // The longest common subsequence of what is left in the middle.
    val m = before.size - tail - start
    val n = after.size - tail - start
    if (m == 0 || n == 0 || m.toLong() * n > MAX_WORD_PAIRS) return kept
    val row = n + 1
    val common = IntArray((m + 1) * row)
    for (i in m - 1 downTo 0) for (j in n - 1 downTo 0) {
        common[i * row + j] = if (before[start + i] == after[start + j]) common[(i + 1) * row + j + 1] + 1
        else maxOf(common[(i + 1) * row + j], common[i * row + j + 1])
    }
    var i = 0
    var j = 0
    while (i < m && j < n) when {
        before[start + i] == after[start + j] -> kept[start + j++] = start + i++
        common[(i + 1) * row + j] >= common[i * row + j + 1] -> i++
        else -> j++
    }
    return kept
}

/** Boxes for [texts], typed in place of the words [old]; see [correctedWords] for [hidesContent]. */
private fun replacedWords(old: List<OcrWord>, texts: List<String>, hidesContent: Boolean): List<OcrWord> {
    val m = old.size
    val n = texts.size
    if (m == n) return old.mapIndexed { i, word -> word.copy(text = texts[i]) }
    if (hidesContent) return texts.mapIndexed { j, text -> old[j * m / n].let { OcrWord(text, it.left, it.top, it.left, it.bottom) } }
    if (n < m) return texts.mapIndexed { j, text ->
        // Its share of the old boxes, but never reaching over to another line.
        val share = old.subList(j * m / n, (j + 1) * m / n)
        val first = share.first()
        val line = share.filter { minOf(it.bottom, first.bottom) - maxOf(it.top, first.top) >= 0.5f * minOf(it.bottom - it.top, first.bottom - first.top) }
        OcrWord(text, line.minOf { it.left }, line.minOf { it.top }, line.maxOf { it.right }, line.maxOf { it.bottom })
    }
    return texts.indices.groupBy { it * m / n }.flatMap { (box, words) ->
        // One old box split between its words, left to right, by how long each word is.
        val whole = old[box]
        val total = words.sumOf { texts[it].length }
        var done = 0
        var left = whole.left
        words.map { j ->
            done += texts[j].length
            val right = if (done == total) whole.right else whole.left + (whole.right - whole.left) * done / total
            OcrWord(texts[j], left, whole.top, right, whole.bottom).also { left = right }
        }
    }
}

/** R147: the eraser annotation for [strokes] (fractions of the page); the brush is clamped to 0.5 % to 20 % of the width. */
internal fun eraserAnnotation(strokes: List<List<NormalizedPoint>>, brushSize: Float): PageAnnotation? {
    val points = strokes.flatten()
    if (points.isEmpty()) return null
    val brush = brushSize.coerceIn(0.005f, 0.2f)
    val left = (points.minOf { it.x } - brush).coerceIn(0f, 1f)
    val top = (points.minOf { it.y } - brush).coerceIn(0f, 1f)
    val width = ((points.maxOf { it.x } + brush).coerceIn(0f, 1f) - left).coerceAtLeast(0.001f)
    val height = ((points.maxOf { it.y } + brush).coerceIn(0f, 1f) - top).coerceAtLeast(0.001f)
    return PageAnnotation(
        type = AnnotationType.ERASE,
        x = left,
        y = top,
        width = width,
        height = height,
        // Stored relative to the box, so moving or resizing it in the markup editor carries the strokes.
        strokes = strokes.map { stroke -> stroke.map { NormalizedPoint((it.x - left) / width, (it.y - top) / height).clamped() } },
        brushSize = brush
    )
}
