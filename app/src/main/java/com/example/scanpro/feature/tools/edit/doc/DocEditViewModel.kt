package com.example.scanpro.feature.tools.edit.doc

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.scanpro.core.ui.UndoStack
import com.example.scanpro.imaging.doc.BlockKind
import com.example.scanpro.imaging.doc.DocAlign
import com.example.scanpro.imaging.doc.DocFlow
import com.example.scanpro.imaging.doc.DocLayout
import com.example.scanpro.imaging.doc.DocModel
import com.example.scanpro.imaging.doc.DocParagraph
import com.example.scanpro.imaging.doc.DocReading
import com.example.scanpro.imaging.doc.DocRect
import com.example.scanpro.imaging.doc.DocRun
import com.example.scanpro.imaging.doc.DocSaver
import com.example.scanpro.imaging.doc.RunStyle
import com.example.scanpro.imaging.doc.TextBlock
import com.example.scanpro.imaging.doc.changedBlocks
import com.example.scanpro.imaging.doc.changedImages
import com.example.scanpro.imaging.doc.rebuiltPages
import com.example.scanpro.imaging.doc.withNewImage
import com.example.scanpro.imaging.doc.allows
import com.example.scanpro.imaging.doc.DocCell
import com.example.scanpro.imaging.doc.DocImage
import com.example.scanpro.imaging.doc.DocTable
import com.example.scanpro.imaging.doc.NewGrid
import com.example.scanpro.imaging.doc.TableChange
import com.example.scanpro.imaging.doc.TableOp
import com.example.scanpro.imaging.doc.image
import com.example.scanpro.imaging.doc.withImage
import com.example.scanpro.imaging.doc.edited
import com.example.scanpro.imaging.doc.textBlock
import com.example.scanpro.imaging.doc.withBlock
import com.example.scanpro.imaging.doc.withNewBlock
import com.example.scanpro.imaging.doc.withoutBlock
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The Word-like Edit text screen's state (R3, plan §3), outside the screen: the document model as extracted ([original]),
 * its Undo steps ([stack], model snapshots from [UndoStack]; typing is coalesced into one step for about a second or
 * up to a word boundary), the block being typed in ([focus]) and what the last save said. The model follows each
 * keystroke, so Undo and the saved file always agree with what is on the page.
 *
 * The steps are written to [stateFile] as they change (only the changed blocks, [DocSnapshot]), so a session the system
 * ended comes back with its text and Undo steps: [begin] reads them again once the model is extracted.
 */
internal class DocEditViewModel(@Suppress("unused") private val saved: SavedStateHandle = SavedStateHandle()) : ViewModel() {
    /** The PDF these changes are on, and the file their Undo steps are kept in. */
    var source: String? = null
        private set
    private var stateFile: File? = null
    private var restore: String? = null
    /** The kept steps' file, still to be read when the model is in ([load] reads it off the main thread). */
    private var restoreFile: File? = null

    var original: DocModel? by mutableStateOf(null)
        private set
    var stack: UndoStack<DocModel>? by mutableStateOf(null)
        private set
    var failed: Boolean by mutableStateOf(false)
        private set

    /**
     * True while changes kept from before wait for the PDF to be read again: until then this editor cannot say what was
     * changed, so nothing may close it in favour of another mode (F915).
     */
    var restoring: Boolean by mutableStateOf(false)
        private set

    /** The block being typed in, or null. */
    var focus: RichBlockState? by mutableStateOf(null)
        private set

    /** The selection and the very model it was made in: after any other change (Undo, typing) it is no longer one (F1031). */
    private var selected: Pair<DocModel, DocSelection>? by mutableStateOf(null)

    /** Text selected over several blocks, or null. */
    val range: DocSelection? get() = selected?.takeIf { it.first === model }?.second

    /** The picture in hand (its page and id), or null: it has a frame to move and resize it by, and the picture bar. */
    var picture: Pair<Int, Int>? by mutableStateOf(null)
        private set

    /** The save step's switch: also remove bookmark titles, document details and notes that quote removed words (default on). */
    var scrubMentions: Boolean by mutableStateOf(true)

    /** What the last write found: how many of those mentions there are, and where text could not move past a drawing. */
    var mentions: Int by mutableIntStateOf(0)
        private set
    var stops: List<DocSaver.FlowStop> by mutableStateOf(emptyList())
        private set
    var newPages: Int by mutableIntStateOf(0)
        private set

    /** Replaceable in tests. */
    var clock: () -> Long = System::currentTimeMillis

    val model: DocModel? get() = stack?.current
    val canUndo: Boolean get() = stack?.canUndo == true
    val canRedo: Boolean get() = stack?.canRedo == true

    private var typingBlock = -1 to -1
    private var typedAt = 0L

    /** Starts (or keeps) the session for the PDF [uri]; the same one again keeps what was done. */
    fun begin(uri: String, file: File? = null) {
        if (source == uri) { if (stateFile == null) stateFile = file; return }
        source = uri
        stateFile = file
        restore = null
        restoreFile = file
        restoring = file?.isFile == true
        original = null; stack = null; focus = null; failed = false; picture = null
        typingBlock = -1 to -1
    }

    /** The extraction finished: the model is [model], with the steps kept from before when there are any. */
    fun loaded(model: DocModel) = finishLoad(model, keptSteps(restore, restoreFile, source, model))

    /** [loaded], with the kept steps read and decoded off the main thread (they can be a hundred copies of the changed blocks). */
    suspend fun load(model: DocModel) {
        val uri = source
        val text = restore
        val file = restoreFile
        if (text == null && file == null) { finishLoad(model, null); return }
        val kept = kotlinx.coroutines.withContext(Dispatchers.IO) { keptSteps(text, file, uri, model) }
        if (source == uri) finishLoad(model, kept)
    }

    /** The steps kept in [text] (else in [file], when they are for the PDF [uri]) over [model]; null when there are none. */
    private fun keptSteps(text: String?, file: File?, uri: String?, model: DocModel): DocSnapshot? =
        stepsKept(text, file, uri)?.let { runCatching { DocSnapshot.decode(it, model) }.getOrNull() }

    private fun stepsKept(text: String?, file: File?, uri: String?): String? {
        val json = text ?: runCatching { file?.takeIf { it.isFile }?.readText() }.getOrNull()?.takeIf { t ->
            runCatching { org.json.JSONObject(t).getString("source") == uri }.getOrDefault(false)
        }
        return json?.let { runCatching { org.json.JSONObject(it).getString("snapshot") }.getOrNull() }
    }

    /** How the PDF was read when the steps that wait for it were made: read so again, its blocks are the ones they name (F1054). */
    suspend fun reading(): DocReading? {
        val uri = source
        val text = restore
        val file = restoreFile
        if (text == null && file == null) return null
        return kotlinx.coroutines.withContext(Dispatchers.IO) { stepsKept(text, file, uri)?.let(DocSnapshot::reading) }
    }

    private fun finishLoad(model: DocModel, kept: DocSnapshot?) {
        original = model
        source?.let { remember(it, model) }
        restore = null
        restoreFile = null
        restoring = false
        stack = if (kept != null) UndoStack.restore(kept.models, kept.index, STEPS) else UndoStack(model, STEPS)
        if (undoAfterLoad) { undoAfterLoad = false; stack = stack?.undo() }
        overflowing.clear(); settled = stack?.current
        failed = false
    }

    fun loadFailed() { failed = true; restoring = false }

    /** Starts with [snapshot]'s steps: Edit PDF stepping back into this editor (the next Undo takes back the last change). */
    fun restoreFrom(uri: String, snapshot: DocSnapshot) {
        source = uri
        original = snapshot.original
        restoring = false
        stack = UndoStack.restore(snapshot.models, snapshot.index, STEPS)
        focus = null
        failed = false
        persist()
    }

    /**
     * Edit PDF stepping back into this editor (Undo with nothing left in the open mode): the PDF [uri] is read again,
     * [snapshotJson]'s steps are put back over it and the next Undo takes back the last change made there.
     */
    fun stepInto(uri: String, snapshotJson: String) {
        resume(uri, snapshotJson)
        undoAfterLoad = true
    }

    /** Goes on with kept work: the PDF [uri] is read again and [snapshotJson]'s steps are put back over it as they were. */
    fun resume(uri: String, snapshotJson: String) {
        source = uri
        restore = org.json.JSONObject().put("source", uri).put("snapshot", snapshotJson).toString()
        undoAfterLoad = false
        original = null; stack = null; focus = null; failed = false
        restoring = true
    }

    private var undoAfterLoad = false

    /** Forgets everything: the editor was closed or its changes were written into a working copy. */
    fun clear() {
        val file = stateFile
        source = null; stateFile = null; restore = null; restoreFile = null; latest = null; restoring = false
        original = null; stack = null; focus = null; failed = false; picture = null
        mentions = 0; stops = emptyList(); newPages = 0
        typingBlock = -1 to -1
        // Under the writers' lock, and only while nothing new is to be written: a write still on its way cannot bring the
        // file (which holds the document's words, removed ones too) back after this.
        if (file != null) viewModelScope.launch(Dispatchers.IO) {
            synchronized(writeLock) { if (latest == null) runCatching { file.delete(); File(file.path + PART).delete() } }
        }
    }

    /** Deletes the steps kept in [file] when they are for a PDF [of] accepts and no editor is open on it: their kept work was removed. */
    fun forgetSteps(file: File, of: (source: String) -> Boolean) {
        if (source?.let(of) == true) return
        viewModelScope.launch(Dispatchers.IO) {
            synchronized(writeLock) {
                val kept = runCatching { org.json.JSONObject(file.readText()).getString("source") }.getOrNull()
                if (kept != null && of(kept)) file.delete()
            }
        }
    }

    fun snapshot(): DocSnapshot? {
        val s = stack ?: return null
        val (models, index) = s.snapshots()
        return DocSnapshot(models, index, original ?: return null)
    }

    /** Whether there is anything to save: a block changed (an empty new block does not count) or a picture did. */
    val hasChanges: Boolean get() { val m = model ?: return false; val o = original ?: return false; return m.changedBlocks(o).isNotEmpty() || m.changedImages(o).isNotEmpty() || m.rebuiltPages().isNotEmpty() }

    // ---- what is put in, and rows and columns (F1036, F1037) -------------------------------------------------------

    /**
     * True when the newest step changed how a page is built (a page or table put in, a row or column added or taken out): the
     * session writes it into its working copy at once ([rebuilt]), so that what is new can be typed in.
     */
    val toRebuild: Boolean get() = model?.rebuiltPages()?.isNotEmpty() == true

    /** Counts up when typing ended with text past the foot of a page that the next page can take: the session then moves it there. */
    var flowsOn: Int by mutableIntStateOf(0)
        private set

    /** Which pages have more text now than they have room for, as the screen laid them out. */
    private val overflowing = HashSet<Int>()
    fun overflows(page: Int, more: Boolean) { if (more) overflowing += page else overflowing -= page }
    /** The text as it was opened, or as Undo left it: nothing was typed since, so nothing is moved to the next page. */
    private var settled: DocModel? = null

    /** Typing ended: text past a page's foot goes on to the next page now, where that is a plain page of text too. */
    private fun flowOn() {
        val m = model ?: return
        val o = original ?: return
        if (m === settled || overflowing.isEmpty()) return
        settled = m
        if (overflowing.any { p -> m.pages.firstOrNull { it.index == p }?.textBlocks?.any { it.dirty } == true && DocFlow.goesOn(m, o, p) }) flowsOn++
    }

    /** The page to show after something was put in, and a counter so that the same page works twice. */
    var showPage: Pair<Int, Int>? by mutableStateOf(null)
        private set

    /** The documents read lately, so that Undo over a working copy does not read the PDF again; let go when memory is short. */
    private var read = java.lang.ref.SoftReference<LinkedHashMap<String, DocModel>>(null)

    /** The model of the PDF [uri] when it was read before in this session. */
    fun known(uri: String): DocModel? = read.get()?.get(uri)

    private fun remember(uri: String, model: DocModel) {
        val map = read.get() ?: LinkedHashMap<String, DocModel>().also { read = java.lang.ref.SoftReference(it) }
        map.remove(uri)
        map[uri] = model
        while (map.size > 4) map.remove(map.keys.first())
    }

    /**
     * The changes were written into the working copy [uri], read as [model]: the editor goes on there with no steps of its own
     * (Undo steps back into the copy before), with the cursor at [landing].
     */
    fun rebuilt(uri: String, model: DocModel, landing: DocSaver.Landing?) {
        source = uri
        // What was to be cleaned (bookmark titles, details) was, with this write: the save step has nothing to ask about it.
        mentions = 0
        restore = null; restoreFile = null; restoring = false; undoAfterLoad = false
        original = model
        stack = UndoStack(model, STEPS)
        overflowing.clear(); settled = model
        focus = null; selected = null; picture = null; failed = false
        typingBlock = -1 to -1
        remember(uri, model)
        if (landing != null) {
            val page = model.pages.firstOrNull { it.index == landing.page }
            val cell = page?.tables?.firstNotNullOfOrNull { t ->
                val c = t.colEdges.zipWithNext().indexOfFirst { (a, b) -> landing.x >= a && landing.x < b }
                val r = t.rowEdges.zipWithNext().indexOfFirst { (a, b) -> landing.y >= a && landing.y < b }
                t.cells.firstOrNull { it.row <= r && r < it.row + it.rowSpan && it.col <= c && c < it.col + it.colSpan && it.blockId >= 0 }
            }
            showPage = landing.page to (showPage?.second ?: 0) + 1
            if (cell != null) focusBlock(landing.page, cell.blockId)
        }
        persist()
    }

    /** What was asked for cannot be done on this page: the step is taken back as if it had not been made. */
    fun refuseRebuild() {
        val s = stack ?: return
        if (toRebuild) stack = if (s.canUndo) s.undo() else UndoStack(original ?: return, STEPS)
        afterStep()
    }

    /** Where the cursor is, or the middle of what is seen ([page], [y] down it) when there is none: where something is put in. */
    fun place(page: Int, y: Float): InsertPlace? {
        val m = model ?: return null
        val f = focus
        val block = f?.let { m.textBlock(it.page, it.blockId) }
        val p = m.pages.firstOrNull { it.index == (f?.page ?: page) } ?: return null
        if (f != null && block != null) return InsertPlace(p.index, block.region.left, block.region.bottom, (block.band ?: block.region).width, block.id, (f.borrowedSelection ?: f.field.selection).max)
        val (left, right) = p.columns.maxByOrNull { it.right - it.left }?.let { it.left to it.right } ?: (p.width * 0.1f to p.width * 0.9f)
        return InsertPlace(p.index, left, y.coerceIn(p.height * 0.08f, p.height * 0.92f), right - left)
    }

    /** Types [text] at [at] in the style there; beside all text, in a new block. One Undo step. */
    fun insertText(at: InsertPlace, text: String, style: RunStyle) {
        val own = at.block?.takeIf { model?.textBlock(at.page, it) != null }
        if (own != null) focusBlock(at.page, own, at.offset)
        else {
            val p = model?.pages?.firstOrNull { it.index == at.page } ?: return
            val box = DocInsert.free(p, at, minOf(at.width, 160f), style.size * 1.3f)
            newBlock(at.page, box.left, box.top, maxOf(box.width, at.left + at.width - box.left), style) ?: return
        }
        val f = focus ?: return
        val was = f.field.text.toString()
        val k = (if (own != null) at.offset else 0).coerceIn(0, was.length)
        val before = if (k > 0 && !was[k - 1].isWhitespace()) " " else ""
        val after = if (k < was.length && was[k].isLetterOrDigit()) " " else ""
        f.field.edit { replace(k, k, before + text + after); selection = TextRange(k + before.length + text.length) }
        typingBlock = -1 to -1
        typed(f.page, f.blockId, f.field.text.toString())
        typingBlock = -1 to -1
    }

    /** A new, empty table of [grid] under the paragraph at [at], or on its own where there is no text. One Undo step. */
    fun insertTable(at: InsertPlace, grid: NewGrid, style: RunStyle): Boolean {
        letGo()
        val s = stack ?: return false
        val p = s.current.pages.firstOrNull { it.index == at.page } ?: return false
        fun takes(b: TextBlock) = b.kind == BlockKind.BODY && !b.text.isBlank()
        // In a cell, a heading of the page or the words of a scan no table can stand: it goes by the nearest plain text above.
        val block = at.block?.let { id -> p.textBlocks.firstOrNull { it.id == id && takes(it) } }
            ?: p.textBlocks.filter { takes(it) && it.region.top < at.y }.maxByOrNull { it.region.bottom } ?: p.textBlocks.filter(::takes).minByOrNull { it.region.top }
        if (p.kind == com.example.scanpro.imaging.doc.PageKind.SCANNED) return false
        fun holder(look: RunStyle, like: DocParagraph?, box: DocRect) = DocParagraph(
            listOf(DocRun("", look.copy(underline = false, strike = false, highlight = null))), box, DocAlign.LEFT, lineSpacing = like?.lineSpacing ?: 1.2f, grid = grid
        )
        val next = if (block != null) {
            val k = if (block.id == at.block) RichFormat.paragraphAt(block.paragraphs, at.offset) else block.paragraphs.indexOfLast { it.region.top < at.y }.coerceAtLeast(0)
            val like = block.paragraphs[k]
            s.current.withBlock(at.page, block.edited(block.paragraphs.take(k + 1) + holder(like.runs.last().style, like, like.region) + block.paragraphs.drop(k + 1)))
        } else {
            val high = grid.height(style.size)
            val top = at.y.coerceAtMost(maxOf(p.height * 0.08f, p.height * 0.92f - high))
            val region = DocRect(at.left, top, at.left + at.width, top + high)
            s.current.withNewBlock(at.page, TextBlock(newId(s.current), region, 0, (p.blocks.maxOfOrNull { it.order } ?: 0) + 1, listOf(holder(style, null, region)), dirty = true))
        }
        stack = s.push(next)
        typingBlock = -1 to -1
        persist()
        return true
    }

    private fun newId(m: DocModel): Int = (m.pages.flatMap { p -> p.blocks.map { it.id } + p.editBlocks.map { it.id } }.maxOrNull() ?: 0) + 1

    /** An empty page after page [page], as large as it. One Undo step. */
    fun insertPage(page: Int) {
        letGo()
        val s = stack ?: return
        stack = s.push(s.current.copy(pages = s.current.pages.map { if (it.index == page) it.copy(blanksAfter = it.blanksAfter + 1) else it }))
        typingBlock = -1 to -1
        persist()
    }

    /** The picture in [file], [aspect] as wide as high and [wide] wide where there is room, by [at] and in hand. One Undo step. */
    fun insertPicture(at: InsertPlace, file: String, aspect: Float, wide: Float): Boolean {
        letGo()
        val s = stack ?: return false
        val p = s.current.pages.firstOrNull { it.index == at.page } ?: return false
        if (aspect <= 0f) return false
        val w = minOf(wide, p.width * 0.8f, p.height * 0.4f * aspect)
        val id = maxOf(DocImage.NEW, (p.images.maxOfOrNull { it.id } ?: 0) + 1)
        stack = s.push(s.current.withNewImage(at.page, DocImage(id, DocInsert.free(p, at, w, w / aspect), replacement = file)))
        typingBlock = -1 to -1
        persist()
        return selectImage(at.page, id)
    }

    /** The table the cursor's cell [blockId] is in, and the cell. */
    fun cellOf(page: Int, blockId: Int): Pair<DocTable, DocCell>? = model?.pages?.firstOrNull { it.index == page }?.tables?.firstNotNullOfOrNull { t ->
        t.cells.firstOrNull { it.blockId == blockId }?.let { t to it }
    }

    /** Adds a row under, or a column right of, the cell [blockId], or takes its row, column or table out. One Undo step. */
    fun changeTable(page: Int, blockId: Int, op: TableOp): Boolean {
        val (t, c) = cellOf(page, blockId) ?: return false
        if (!t.allows(op)) return false
        letGo()
        val s = stack ?: return false
        val at = when (op) { TableOp.ADD_ROW -> c.row + c.rowSpan - 1; TableOp.ADD_COLUMN -> c.col + c.colSpan - 1; TableOp.DELETE_ROW -> c.row; TableOp.DELETE_COLUMN -> c.col; TableOp.DELETE_TABLE -> 0 }
        stack = s.push(s.current.withBlock(page, (s.current.pages.first { it.index == page }.tables.first { it.id == t.id }).copy(change = TableChange(op, at))))
        typingBlock = -1 to -1
        persist()
        return true
    }

    /** What a write said, for the save step to show (called from the writer's thread). */
    fun reported(report: DocSaver.Report) {
        mentions = report.mentions
        stops = report.stops
        newPages = report.newPages.size
    }

    // ---- focus -------------------------------------------------------------------------------------------------

    /** Puts the cursor in block [blockId] of [page] at character [offset] (the end when null); the one before is let go first. */
    fun focusBlock(page: Int, blockId: Int, offset: Int? = null, selection: TextRange? = null) {
        val block = model?.textBlock(page, blockId) ?: return
        picture = null
        selected = null
        if (focus?.page == page && focus?.blockId == blockId) {
            val f = focus!!
            f.clearBorrowedSelection()
            if (selection != null) f.field.edit { this.selection = selection.coerceIn(length) }
            else if (offset != null) f.field.edit { this.selection = TextRange(offset.coerceIn(0, length)) }
            return
        }
        letGo()
        val text = block.text
        focus = RichBlockState(page, blockId, text, selection ?: TextRange((offset ?: text.length).coerceIn(0, text.length)))
    }

    /** The cursor is put away: [letGo], and text that no longer fits on its page moves on. */
    fun blur() {
        if (focus == null) return
        letGo()
        flowOn()
    }

    /** Lets go of the block: an empty new block that nothing was typed in goes away; the steps are kept. */
    private fun letGo() {
        val f = focus ?: return
        focus = null
        val m = model ?: return
        val o = original ?: return
        val block = m.textBlock(f.page, f.blockId)
        if (block != null && block.dirty && block.text.isBlank() && o.textBlock(f.page, f.blockId) == null) {
            stack = stack?.replace(m.withoutBlock(f.page, f.blockId))
        }
        typingBlock = -1 to -1
        persist()
    }

    /** The field's text changed to [text]: the block's runs follow; typing within a second and a word is one Undo step. */
    fun typed(page: Int, blockId: Int, text: String) {
        val s = stack ?: return
        val block = s.current.textBlock(page, blockId) ?: return
        val f = focus?.takeIf { it.page == page && it.blockId == blockId }
        // Where the cursor is in this very text: it tells apart two places where the same key gives the same text.
        val cursor = f?.field?.takeIf { it.text.contentEquals(text) && it.selection.collapsed }?.selection?.end ?: -1
        // Enter in an empty item ends its list: the item becomes plain text and the new line is taken out of the field again.
        RichFormat.endedItem(block.paragraphs, text, cursor)?.let { item ->
            val at = RichFormat.startOf(block.paragraphs, item)
            stack = s.push(s.current.withBlock(page, block.edited(RichFormat.endList(block.paragraphs, item))))
            typingBlock = -1 to -1
            f?.field?.edit { if (toString() == text) { replace(at, at + 1, ""); selection = TextRange(at) } }
            persist()
            return
        }
        val grown = text.length - block.text.length
        val at = commonStart(block.text, text)
        // A style chosen with nothing selected belongs to the letters typed where the cursor was then.
        val chosen = f?.pending?.takeIf { grown > 0 && f.pendingAt in (at - grown)..at }
        // Typing where a whole paragraph was deleted goes on in that paragraph's style, not in plain letters (F921).
        val from = block.paragraphs.ifEmpty {
            original?.textBlock(page, blockId)?.paragraphs?.firstOrNull()?.takeIf { text.isNotEmpty() }?.let { p ->
                listOf(p.copy(runs = listOf(DocRun("", (p.runs.firstOrNull { it.text.isNotBlank() } ?: p.runs.firstOrNull())?.style ?: RunStyle.PLAIN))))
            }.orEmpty()
        }
        val paragraphs = RichText.edit(from, text, chosen, cursor)
        if (chosen != null) f.setPending(null, -1)
        if (paragraphs == block.paragraphs) return
        val next = s.current.withBlock(page, block.edited(paragraphs))
        val now = clock()
        val inserted = text.length > block.text.length && RichText.boundary(text.substring(commonStart(block.text, text), text.length - commonEnd(block.text, text, commonStart(block.text, text))))
        val same = typingBlock == (page to blockId) && now - typedAt < COALESCE_MS && !inserted && s.canUndo
        stack = if (same) s.replace(next) else s.push(next)
        typingBlock = page to blockId
        typedAt = now
        persist()
    }

    private fun commonStart(a: String, b: String): Int { var i = 0; while (i < minOf(a.length, b.length) && a[i] == b[i]) i++; return i }
    private fun commonEnd(a: String, b: String, start: Int): Int { var i = 0; while (i < minOf(a.length, b.length) - start && a[a.length - 1 - i] == b[b.length - 1 - i]) i++; return i }

    /** Deletes the whole block (an extracted one is cut on save; a new one is simply dropped). */
    fun delete(page: Int, blockId: Int) {
        val s = stack ?: return
        val o = original ?: return
        val block = s.current.textBlock(page, blockId) ?: return
        if (focus?.blockId == blockId && focus?.page == page) focus = null
        val next = if (o.textBlock(page, blockId) == null) s.current.withoutBlock(page, blockId)
        else s.current.withBlock(page, block.edited(emptyList()))
        stack = s.push(next)
        typingBlock = -1 to -1
        persist()
    }

    /** A new, empty block at [x],[y] on [page] (display points), as wide as [width], and the cursor in it. Not an Undo step by itself. */
    fun newBlock(page: Int, x: Float, y: Float, width: Float, style: RunStyle): Int? {
        picture = null
        selected = null
        // Lets go of the block before first: an empty one goes away and must not come back with this step (F920).
        letGo()
        val s = stack ?: return null
        val doc = s.current.pages.firstOrNull { it.index == page } ?: return null
        val id = (s.current.pages.flatMap { p -> p.blocks.map { it.id } + p.editBlocks.map { it.id } }.maxOrNull() ?: 0) + 1
        val high = style.size * 1.2f
        val region = DocRect(x, y, (x + width).coerceAtMost(doc.width), y + high)
        val paragraph = DocParagraph(listOf(DocRun("", style)), region, DocAlign.LEFT)
        val block = TextBlock(id, region, column = 0, order = (doc.blocks.maxOfOrNull { it.order } ?: 0) + 1, paragraphs = listOf(paragraph), dirty = true)
        stack = s.replace(s.current.withNewBlock(page, block))
        focus = RichBlockState(page, id, "", TextRange(0))
        return id
    }

    // ---- formatting (R4) ---------------------------------------------------------------------------------------

    /**
     * The formatting bar's [op] on the focused block: character formats on the selection (with nothing selected, they
     * become the typing style at the cursor, not an Undo step); align, lists, spacing and indent on the paragraphs touched. One Undo step.
     */
    fun format(op: FormatOp) {
        val f = focus ?: return
        val s = stack ?: return
        val block = s.current.textBlock(f.page, f.blockId) ?: return
        val sel = f.borrowedSelection ?: f.field.selection
        // A font chosen with nothing selected is for the paragraph the cursor is in: as a typing style it would show nothing.
        val whole = if (op is FormatOp.Font && sel.collapsed) RichFormat.paragraphRange(block.paragraphs, sel.min)?.takeIf { !it.isEmpty() } else null
        val from = whole?.first ?: sel.min; val to = whole?.let { it.last + 1 } ?: sel.max
        val characters = !op.ofParagraphs
        val state = RichFormat.stateOf(block.paragraphs, sel, f.pendingAtCursor())
        if (characters && from == to) {
            val base = f.pendingAtCursor() ?: RichFormat.styleAt(block.paragraphs, from)
            f.setPending(RichFormat.apply(op, base, RichFormat.toggleTarget(op, state)), from)
            return
        }
        val paragraphs = when (op) {
            is FormatOp.Align -> RichFormat.align(block.paragraphs, from, to, op.align)
            is FormatOp.ListOf -> RichFormat.list(block.paragraphs, from, to, op.style, onPage(f.page, block))
            is FormatOp.Spacing -> RichFormat.spacing(block.paragraphs, from, to, op.times, roomsOf(block), onPage(f.page, block))
            is FormatOp.Indent -> RichFormat.indent(block.paragraphs, from, to, op.more, roomsOf(block))
            else -> { val on = RichFormat.toggleTarget(op, state); RichFormat.restyle(block.paragraphs, from, to) { RichFormat.apply(op, it, on) } }
        }
        if (whole != null) f.setPending(f.pendingAtCursor()?.let { RichFormat.apply(op, it, true) }, sel.min)
        if (paragraphs == block.paragraphs) return
        val next = s.current.withBlock(f.page, block.edited(paragraphs))
        // A− or A+ pressed several times in a row on the same letters is one Undo step (F923).
        val now = clock()
        val isSize = op is FormatOp.SizeBy || op is FormatOp.SizeTo
        val again = isSize && sized?.let { it.model === s.current && it.selection == sel && now - it.at < COALESCE_MS } == true && s.canUndo
        stack = if (again) s.replace(next) else s.push(next)
        sized = if (isSize) Sized(next, sel, now) else null
        typingBlock = -1 to -1
        persist()
    }

    /** Each paragraph of [block] as it is on [page] itself; null for one that is not there. */
    private fun onPage(page: Int, block: TextBlock): List<DocParagraph?> {
        val own = original?.textBlock(page, block.id)?.paragraphs.orEmpty()
        return block.paragraphs.map { p -> own.firstOrNull { p.samePlace(it) } }
    }

    private fun roomsOf(block: TextBlock): List<Float> = RichFormat.roomOf(block).let { room -> block.paragraphs.map { room } }

    /** What the format bar shows for the block in hand. */
    fun formatState(f: RichBlockState, block: TextBlock, own: List<RunStyle>): FormatState =
        RichFormat.stateOf(block.paragraphs, f.borrowedSelection ?: f.field.selection, f.pendingAtCursor(), own, roomsOf(block))

    /** The last step, when it changed a size: the model it made, on which letters and when. */
    private class Sized(val model: DocModel, val selection: TextRange, val at: Long, val range: DocSelection? = null)
    private var sized: Sized? = null

    /**
     * The styles block [blockId] of [page] has in the PDF itself, for "Same as PDF"; for a block added here, those of the
     * PDF's text nearest to it.
     */
    fun ownStyles(page: Int, blockId: Int): List<RunStyle> {
        fun stylesOf(b: TextBlock) = b.paragraphs.flatMap { it.runs }.filter { it.text.isNotBlank() }.map { it.style }.distinct()
        original?.textBlock(page, blockId)?.let(::stylesOf)?.ifEmpty { null }?.let { return it }
        val at = model?.textBlock(page, blockId)?.region ?: return emptyList()
        return original?.pages?.firstOrNull { it.index == page }?.editBlocks.orEmpty().map { it to stylesOf(it) }.filter { it.second.isNotEmpty() }
            .minByOrNull { (b, _) -> val dx = b.region.centreX - at.centreX; val dy = b.region.centreY - at.centreY; dx * dx + dy * dy }?.second.orEmpty()
    }

    /** The text blocks of [page] in reading order, OCR text left out except on a scan (R6), and blocks deleted or joined into another (F919). */
    private fun readingOrder(m: DocModel, page: Int): List<TextBlock> {
        return DocRange.order(m.pages.firstOrNull { it.index == page } ?: return emptyList())
    }

    /** Whether the scan note is still to show: true once, for the first block tapped on a scanned page (R6). */
    var scanNoteShown: Boolean by mutableStateOf(false)
        private set

    fun scanNoteDue(page: Int, blockId: Int, context: android.content.Context? = null): Boolean {
        if (scanNoteShown) return false
        val p = model?.pages?.firstOrNull { it.index == page } ?: return false
        val block = p.editBlocks.firstOrNull { it.id == blockId } ?: return false
        if (block.kind != com.example.scanpro.imaging.doc.BlockKind.OCR || !com.example.scanpro.imaging.doc.DocScanPatch.editable(p)) return false
        scanNoteShown = true
        // Once ever: the first-run hint storage remembers it across sessions (R7).
        if (context != null) {
            if (!com.example.scanpro.data.FirstRunHints.isUnseen(context, com.example.scanpro.data.FirstRunHints.DOC_SCAN_NOTE)) return false
            com.example.scanpro.data.FirstRunHints.markSeen(context, com.example.scanpro.data.FirstRunHints.DOC_SCAN_NOTE)
        }
        return true
    }

    fun hasNext(page: Int, blockId: Int): Boolean {
        val all = readingOrder(model ?: return false, page)
        val i = all.indexOfFirst { it.id == blockId }
        return i >= 0 && i < all.lastIndex && joinable(all[i], all[i + 1])
    }

    /**
     * "Split here": block [blockId] cut at character [offset] into two, the second a new block just below with the cursor
     * at its start, for a paragraph that was wrongly read as one. One Undo step.
     */
    fun split(page: Int, blockId: Int, offset: Int): Boolean {
        val s = stack ?: return false
        val a = s.current.textBlock(page, blockId) ?: return false
        if (a.kind == com.example.scanpro.imaging.doc.BlockKind.CELL) return false
        val (head, tail) = RichFormat.split(a.paragraphs, offset) ?: return false
        letGo()
        val total = a.text.length.coerceAtLeast(1)
        val cutAt = a.region.top + a.region.height * (offset.toFloat() / total).coerceIn(0.1f, 0.9f)
        val id = (s.current.pages.flatMap { p -> p.blocks.map { it.id } + p.editBlocks.map { it.id } }.maxOrNull() ?: 0) + 1
        // The second goes on a line below the first (F917). [ends]: about where the first now ends; the layout corrects it by
        // as much as the first really ends higher or lower, so the two never lie over each other.
        val starts = a.baseline.takeIf { it.isFinite() } ?: (a.region.top + DocLayout.firstSize(a.paragraphs.first()) * 0.8f)
        val step = DocLayout.step(head.last(), DocLayout.firstSize(tail.first()))
        val ends = endOfHead(a, head) ?: starts
        val band = a.band ?: a.region
        val first = a.edited(head).copy(region = a.region.copy(bottom = cutAt), band = band, baseline = starts, lastBaseline = ends)
        val second = TextBlock(
            id, a.region.copy(top = cutAt), a.column, a.order, tail, a.kind, a.atTop, dirty = true, band = band,
            baseline = ends + step, lastBaseline = a.lastBaseline, roomRight = a.roomRight
        )
        val model = s.current.withBlock(page, first).withNewBlock(page, second)
        stack = s.push(model)
        focus = RichBlockState(page, id, second.text, TextRange(0))
        typingBlock = -1 to -1
        persist()
        return true
    }

    /** The baseline block [a] was on where [head], what stays of it, now ends; null when its lines are not known. */
    private fun endOfHead(a: TextBlock, head: List<DocParagraph>): Float? {
        val p = head.last()
        val own = a.paragraphs.getOrNull(head.size - 1) ?: return null
        val line = own.places.lastOrNull { it.start < p.text.length.coerceAtLeast(1) }?.baseline
        return (line ?: own.lastBaseline).takeIf { it.isFinite() }
    }

    /** "Join with next": the next block in reading order taken into block [blockId], the cursor where they meet. One Undo step. */
    fun joinWithNext(page: Int, blockId: Int): Boolean {
        val m = model ?: return false
        val all = readingOrder(m, page)
        val i = all.indexOfFirst { it.id == blockId }
        if (i < 0 || i >= all.lastIndex) return false
        return join(page, all[i].id, all[i + 1].id, space = true)
    }

    /**
     * Backspace with the cursor at the start of block [blockId]: a list item first loses its bullet or number, otherwise the
     * block joins the one before it. False when there is nothing before.
     */
    fun backspaceAtStart(page: Int, blockId: Int): Boolean {
        val m = model ?: return false
        val block = m.textBlock(page, blockId) ?: return false
        if (block.paragraphs.firstOrNull()?.list.let { it != null && it != com.example.scanpro.imaging.PdfTextEditor.ListStyle.NONE }) {
            val f = focus
            if (f != null) { f.field.edit { selection = TextRange(0) }; format(FormatOp.ListOf(block.paragraphs.first().list)) }
            return true
        }
        val all = readingOrder(m, page)
        val i = all.indexOfFirst { it.id == blockId }
        // The first text of a page: the cursor goes on to the end of the page before, as up a document (F1033).
        if (i == 0 && block.kind != BlockKind.HEADER_FOOTER && original?.textBlock(page, blockId) != null) return step(page, blockId, -1, otherPage = true)
        if (i <= 0) return false
        // Text added by a tap has no place in the reading order: the block before it there is the last one on the page, not
        // one it follows (F920). One made by Split has the order of the block it was cut from.
        if (original?.textBlock(page, blockId) == null && all[i - 1].order != block.order) return false
        return join(page, all[i - 1].id, blockId, space = false)
    }

    /** Delete with the cursor at the end of block [blockId]: the block after it joins on, as in a word processor (F1033). */
    fun deleteAtEnd(page: Int, blockId: Int): Boolean {
        val all = readingOrder(model ?: return false, page)
        val i = all.indexOfFirst { it.id == blockId }
        if (i < 0 || i >= all.lastIndex || original?.textBlock(page, all[i + 1].id) == null && all[i + 1].order != all[i].order) return false
        return join(page, blockId, all[i + 1].id, space = false)
    }

    /**
     * The cursor goes on from block [blockId] into the one before (-1, at its end) or after (1, at its start), over the page's
     * edge too (F1033). [otherPage]: only when that is on another page. False when there is none.
     */
    fun step(page: Int, blockId: Int, by: Int, otherPage: Boolean = false): Boolean {
        val m = model ?: return false
        val here = readingOrder(m, page)
        val i = here.indexOfFirst { it.id == blockId }.takeIf { it >= 0 } ?: return false
        val running = here[i].kind == BlockKind.HEADER_FOOTER
        fun next(list: List<TextBlock>) = list.firstOrNull { (it.kind == BlockKind.HEADER_FOOTER) == running }
        val near = next(if (by < 0) here.subList(0, i).asReversed() else here.subList(i + 1, here.size))
        if (near != null) { if (otherPage) return false; focusBlock(page, near.id, if (by < 0) null else 0); return true }
        if (running) return false
        val pages = m.pages.map { it.index }.filter { if (by < 0) it < page else it > page }.let { if (by < 0) it.sortedDescending() else it.sorted() }
        for (p in pages) {
            val to = next(readingOrder(m, p).let { if (by < 0) it.asReversed() else it }) ?: continue
            focusBlock(p, to.id, if (by < 0) null else 0)
            return true
        }
        return false
    }

    // ---- text over several blocks (F1031) ------------------------------------------------------------------------

    /** Selects [selection]; what was being typed in or held is let go first. */
    fun select(selection: DocSelection?, letGo: Boolean = true) {
        if (focus != null && letGo) letGo()
        picture = null
        selected = selection?.let { s -> model?.let { it to s } }
    }

    fun selectAll() = select(model?.let(DocRange::all))

    fun parts(): List<DocPart> { val m = model ?: return emptyList(); return DocRange.parts(m, range ?: return emptyList()) }

    /**
     * Takes the selected text out, in one Undo step. What is left of the first and the last block becomes one paragraph, where
     * the two may be one, and the cursor is there.
     */
    fun deleteRange() {
        val s = stack ?: return
        val o = original ?: return
        val parts = parts().ifEmpty { return }
        val changed = HashMap<Int, HashMap<Int, TextBlock?>>()
        fun put(page: Int, b: TextBlock, left: List<DocParagraph>) {
            changed.getOrPut(page) { HashMap() }[b.id] = if (left.isEmpty() && o.textBlock(page, b.id) == null) null else b.edited(left)
        }
        fun rest(p: DocPart): List<DocParagraph> = if (p.whole) emptyList() else RichText.edit(p.block.paragraphs, p.block.text.removeRange(p.from, p.to), null, p.from)
        for (p in parts) put(p.page, p.block, rest(p))
        val first = parts.first(); val last = parts.last()
        val head = rest(first); val tail = rest(last)
        var at = first.from
        if (parts.size > 1 && first.page == last.page && first.block.column == last.block.column && first.from > 0 && tail.isNotEmpty() && joinable(first.block, last.block)) {
            val (joined, meet) = RichFormat.join(head, tail, space = false)
            changed.getValue(first.page)[first.block.id] = first.block.edited(joined).copy(region = first.block.region.union(last.block.region))
            put(last.page, last.block, emptyList())
            at = meet
        }
        selected = null
        stack = s.push(s.current.withBlocks(changed))
        typingBlock = -1 to -1
        val goOn = if (first.whole) last.takeIf { it !== first && tail.isNotEmpty() }?.let { Triple(it.page, it.block.id, 0) } else Triple(first.page, first.block.id, at)
        if (goOn != null) focusBlock(goOn.first, goOn.second, goOn.third)
        persist()
    }

    /** What the format bar shows for the selected text: a button is on when all of it is so. */
    fun rangeState(parts: List<DocPart> = parts()): FormatState? {
        val (paragraphs, from, to) = asOne(parts) ?: return null
        return RichFormat.stateOf(paragraphs, TextRange(from, to), null, ownStyles(parts.first().page, parts.first().block.id), parts.flatMap { roomsOf(it.block) })
    }

    /** The blocks of [parts] as one list of paragraphs, and where in its text the selection starts and ends. */
    private fun asOne(parts: List<DocPart>): Triple<List<DocParagraph>, Int, Int>? {
        if (parts.isEmpty()) return null
        val before = parts.dropLast(1).sumOf { it.block.text.length + 1 }
        return Triple(parts.flatMap { it.block.paragraphs }, parts.first().from, before + parts.last().to)
    }

    /** The formatting bar's [op] on all of the selected text, in one Undo step; it stays selected. A numbered list counts on over the blocks. */
    fun formatRange(op: FormatOp) {
        val s = stack ?: return
        val selection = range ?: return
        val parts = parts()
        val (all, from, to) = asOne(parts) ?: return
        val state = RichFormat.stateOf(all, TextRange(from, to), null)
        val now: List<DocParagraph> = when (op) {
            is FormatOp.Align -> RichFormat.align(all, from, to, op.align)
            is FormatOp.ListOf -> RichFormat.list(all, from, to, op.style, parts.flatMap { onPage(it.page, it.block) })
            is FormatOp.Spacing -> RichFormat.spacing(all, from, to, op.times, parts.flatMap { roomsOf(it.block) }, parts.flatMap { onPage(it.page, it.block) })
            is FormatOp.Indent -> RichFormat.indent(all, from, to, op.more, parts.flatMap { roomsOf(it.block) })
            // "Same as PDF" is another font for each block.
            is FormatOp.Font -> parts.flatMap { p -> op.copy(own = ownStyles(p.page, p.block.id)).let { o -> RichFormat.restyle(p.block.paragraphs, p.from, p.to) { RichFormat.apply(o, it, true) } } }
            else -> { val on = RichFormat.toggleTarget(op, state); RichFormat.restyle(all, from, to) { RichFormat.apply(op, it, on) } }
        }
        var k = 0
        val changed = HashMap<Int, HashMap<Int, TextBlock?>>()
        for (p in parts) {
            val own = now.subList(k, k + p.block.paragraphs.size)
            k += own.size
            if (own != p.block.paragraphs) changed.getOrPut(p.page) { HashMap() }[p.block.id] = p.block.edited(own.toList())
        }
        if (changed.isEmpty()) return
        val next = s.current.withBlocks(changed)
        val time = clock()
        val isSize = op is FormatOp.SizeBy || op is FormatOp.SizeTo
        val again = isSize && sized?.let { it.model === s.current && it.range == selection && time - it.at < COALESCE_MS } == true && s.canUndo
        stack = if (again) s.replace(next) else s.push(next)
        sized = if (isSize) Sized(next, TextRange.Zero, time, selection) else null
        selected = next to selection
        typingBlock = -1 to -1
        persist()
    }

    // ---- find and replace (F1032) ----------------------------------------------------------------------------------

    /**
     * [with] in place of each of [matches], in the look of the first letter it takes the place of: one Undo step however many.
     * Returns how many were replaced.
     */
    fun replace(matches: List<DocMatch>, with: String): Int {
        val s = stack ?: return 0
        if (focus != null) letGo()
        var done = 0
        val changed = HashMap<Int, HashMap<Int, TextBlock?>>()
        for ((place, found) in matches.groupBy { it.page to it.block }) {
            val block = s.current.textBlock(place.first, place.second) ?: continue
            var paragraphs = block.paragraphs
            // From the last to the first, so the places before stay right.
            for (m in found.sortedByDescending { it.from }) {
                val text = paragraphs.joinToString("\n") { it.text }
                if (m.to > text.length || '\n' in text.substring(m.from, m.to)) continue
                paragraphs = RichText.edit(paragraphs, text.replaceRange(m.from, m.to, with), RichFormat.styleAt(paragraphs, m.from + 1), m.from + with.length)
                done++
            }
            if (paragraphs != block.paragraphs) changed.getOrPut(place.first) { HashMap() }[place.second] = block.edited(paragraphs)
        }
        if (changed.isEmpty()) return 0
        stack = s.push(s.current.withBlocks(changed))
        typingBlock = -1 to -1
        persist()
        return done
    }

    /** A table's cells, and a running head or foot with the page's text, are never made one block: each is saved in its own way (F914). */
    private fun joinable(a: TextBlock, b: TextBlock): Boolean {
        if (a.kind == BlockKind.CELL || b.kind == BlockKind.CELL) return false
        return (a.kind == BlockKind.HEADER_FOOTER) == (b.kind == BlockKind.HEADER_FOOTER)
    }

    private fun join(page: Int, firstId: Int, secondId: Int, space: Boolean): Boolean {
        val s = stack ?: return false
        val o = original ?: return false
        val a = s.current.textBlock(page, firstId) ?: return false
        val b = s.current.textBlock(page, secondId) ?: return false
        if (!joinable(a, b)) return false
        val (paragraphs, at) = RichFormat.join(a.paragraphs, b.paragraphs, space)
        val merged = a.edited(paragraphs).copy(region = a.region.union(b.region))
        var model = s.current.withBlock(page, merged)
        model = if (o.textBlock(page, secondId) == null) model.withoutBlock(page, secondId) else model.withBlock(page, b.edited(emptyList()))
        focus = null
        stack = s.push(model)
        focus = RichBlockState(page, firstId, merged.text, TextRange(at.coerceIn(0, merged.text.length)))
        typingBlock = -1 to -1
        persist()
        return true
    }

    // ---- pictures ----------------------------------------------------------------------------------------------

    /** Takes picture [id] of [page] in hand (the block being typed in is let go first); one that is locked or deleted cannot be. */
    fun selectImage(page: Int, id: Int): Boolean {
        val image = model?.image(page, id)?.takeIf { it.lock == null && !it.deleted } ?: return false
        letGo()
        selected = null
        picture = page to image.id
        return true
    }

    /** Lets go of the picture in hand. */
    fun dropImage() { picture = null }

    /** The picture was moved or resized to [rect] (display points): one Undo step each time the finger lifts. */
    fun placeImage(page: Int, id: Int, rect: DocRect) = changeImage(page, id) { if (it.rect == rect) null else it.copy(rect = rect) }

    /** The picture is replaced by the one in [file], drawn in [rect] (its own proportions, inside the old picture's box). */
    fun replaceImage(page: Int, id: Int, file: String, rect: DocRect) = changeImage(page, id) { it.copy(replacement = file, rect = rect) }

    /** Takes the picture off the page (cut out of the file on save). */
    fun deleteImage(page: Int, id: Int) {
        changeImage(page, id) { it.copy(deleted = true) }
        if (picture == page to id) picture = null
    }

    private fun changeImage(page: Int, id: Int, change: (com.example.scanpro.imaging.doc.DocImage) -> com.example.scanpro.imaging.doc.DocImage?) {
        val s = stack ?: return
        val image = s.current.image(page, id)?.takeIf { it.lock == null && !it.deleted } ?: return
        val next = change(image) ?: return
        stack = s.push(s.current.withImage(page, next))
        typingBlock = -1 to -1
        persist()
    }

    // ---- Undo and Redo -----------------------------------------------------------------------------------------

    fun undo() { stack = stack?.undo(); afterStep() }
    fun redo() { stack = stack?.redo(); afterStep() }
    fun replaceStack(next: UndoStack<DocModel>) { stack = next; afterStep() }

    private fun afterStep() {
        typingBlock = -1 to -1
        settled = model
        val f = focus
        if (f != null && model?.textBlock(f.page, f.blockId) == null) focus = null
        // A picture a step took off the page (or put back as it was before it was there) is no longer in hand.
        picture?.let { (page, id) -> if (model?.image(page, id)?.let { it.lock == null && !it.deleted } != true) picture = null }
        persist()
    }

    @Volatile private var latest: Triple<File, String, DocSnapshot>? = null
    private val writeLock = Any()

    /** A write of [latest] is on its way and has not begun: what changes until then goes with it. */
    private val writeDue = AtomicBoolean(false)

    private fun persist() {
        val file = stateFile ?: return
        val uri = source ?: return
        latest = Triple(file, uri, snapshot() ?: return)
        if (!writeDue.compareAndSet(false, true)) return
        viewModelScope.launch(Dispatchers.IO) {
            // Every step there is to undo is written each time, up to a hundred: not after each letter, but as often as a
            // letter more or less matters should the app be ended (F887).
            delay(WRITE_AFTER_MS)
            writeDue.set(false)
            writeLatest()
        }
    }

    /** Writes whatever is newest when this runs, so an older one is never the last. */
    private fun writeLatest(): Unit = synchronized(writeLock) {
        // Read under the lock: once clear() has run there is nothing to write.
        val (f, u, snap) = latest ?: return
        runCatching {
            f.parentFile?.mkdirs()
            // Written whole beside the file, then put in its place: a write cut short never leaves half a file.
            val part = File(f.path + PART)
            part.writeText(org.json.JSONObject().put("source", u).put("snapshot", snap.encode()).toString())
            if (!part.renameTo(f)) { part.copyTo(f, overwrite = true); part.delete() }
        }
        Unit
    }

    /** The screen went with a write still to come (Android let it go in the background): it is made now. */
    override fun onCleared() {
        if (writeDue.getAndSet(false)) Thread { writeLatest() }.start()
    }

    internal companion object {
        const val STEPS = 100
        const val COALESCE_MS = 1000L

        /** How long after a change the steps are written to the phone. */
        private const val WRITE_AFTER_MS = 500L
        /** Where the steps are kept, under the cache folder. */
        const val STATE_PATH = "pdfedit_doc/state.json"
        private const val PART = ".part"
    }
}

private fun TextRange.coerceIn(length: Int) = TextRange(start.coerceIn(0, length), end.coerceIn(0, length))
