package com.example.scanpro.feature.tools.edit

import com.example.scanpro.imaging.PdfAnnotateTools.PageAnnotation
import com.example.scanpro.imaging.PdfLimits
import com.example.scanpro.imaging.PdfTextEditor
import com.example.scanpro.imaging.SignPlacement
import com.example.scanpro.imaging.doc.changedBlocks
import com.example.scanpro.imaging.doc.changedImages
import com.example.scanpro.imaging.doc.rebuiltPages
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * The one Edit PDF screen (P2-1): a mode bar over the existing editors. Edit text and Add text share the text editor;
 * Mark up is the Annotate editor; Image or stamp is the Add image page; Sign places a signature, initials or a date
 * (W2-C). Watermark stays a tool of its own.
 */
internal enum class EditMode {
    EDIT_TEXT, ADD_TEXT, MARK_UP, IMAGE, SIGN;

    /** The editor that holds this mode's changes. */
    val editor: EditorKind
        get() = when (this) {
            // The Word-like document editor (R3); the old line editor still opens for Add text and "Move or resize line…".
            EDIT_TEXT -> EditorKind.DOC
            ADD_TEXT -> EditorKind.TEXT
            MARK_UP -> EditorKind.MARK_UP
            IMAGE -> EditorKind.IMAGE
            SIGN -> EditorKind.SIGN
        }
}

internal enum class EditorKind { TEXT, MARK_UP, IMAGE, SIGN, DOC }

/** The mode each old tile opens the screen in (tool ids unchanged): Edit PDF, Annotate PDF, Add image or stamp. */
internal fun editModeForTool(toolId: String): EditMode? = when (toolId) {
    "edit_pdf" -> EditMode.EDIT_TEXT
    "annotate" -> EditMode.MARK_UP
    "add_image", "stamp_watermark" -> EditMode.IMAGE
    "sign" -> EditMode.SIGN
    else -> null
}

/**
 * A finished stretch of work in one editor: its changes were written from [base] into the working copy [result] (both
 * paths or uri strings) when the person moved to another mode or added a picture. [snapshot] holds that editor's
 * changes and their Undo steps, so Undo can step back into it one change at a time (P2-1 step 3).
 */
internal data class EditSegment(
    val kind: EditorKind,
    val base: String,
    val result: String,
    val snapshot: String,
    /** What the engine said when it wrote [result] (a change left out, old words still in the file); shown with the saved copy. */
    val notes: String = ""
)

/**
 * Where an Edit PDF session stands. Changes are applied to a working copy in app-private storage each time the person
 * leaves a mode with changes (the "working copy" choice of P2-1 step 1, see `ARCHITECTURE.md`); the open mode's own
 * changes stay in its editor until then. [source] is the PDF the session started from; it is never written to here.
 */
internal data class EditSessionState(
    val source: String,
    val mode: EditMode,
    val segments: List<EditSegment> = emptyList(),
    /**
     * True when [source] is the unlocked copy of a password-protected PDF. The password is kept in memory only, so a
     * session restored after the app was ended can no longer lock a saved copy again, and Save refuses rather than write
     * an open copy of a protected file.
     */
    val locked: Boolean = false,
    /** Edit text is on the old line editor ("Move or resize line…"), not the document editor. Retire after device check R355–R358. */
    val lines: Boolean = false,
    /**
     * [source]'s limits on printing, copying and editing, read when the session opened: the editors work on their own
     * copies, so [source] can be gone by the time a copy is saved. Null until they are read.
     */
    val limits: PdfLimits? = null,
    /**
     * Only Save a copy is offered: the finished stretches were written into copies of a PDF that [source] is not known to
     * be any more, so saving over it would put the old document in the place of another, or of a newer version (F787).
     */
    val copyOnly: Boolean = false
) {
    /** The editor open now: [EditMode.editor], except that Edit text is the old line editor while [lines] is set. */
    val editor: EditorKind get() = if (mode == EditMode.EDIT_TEXT && lines) EditorKind.TEXT else mode.editor

    /** The PDF the open editor works on: the newest working copy, or the source. */
    val base: String get() = segments.lastOrNull()?.result ?: source

    /** True when earlier modes changed the PDF, so there is something to save even with no change in this mode. */
    val applied: Boolean get() = segments.isNotEmpty()

    /** A new working copy [result] made from [base] by the [kind] editor, whose changes were [snapshot]. */
    fun afterApply(kind: EditorKind, result: String, snapshot: String, next: EditMode = mode, notes: String = "", lines: Boolean = false): EditSessionState =
        copy(segments = segments + EditSegment(kind, base, result, snapshot, notes), mode = next, lines = lines)

    /** What the engine said about the copies made so far, to go with the saved file. */
    val notes: String get() = segments.map { it.notes }.filter { it.isNotBlank() }.distinct().joinToString(" ")

    /**
     * Undo with nothing left to undo in the open editor: the newest segment is taken back. Returns the state after
     * it (in that segment's mode, on its base) and the segment, whose working copy the caller deletes and whose
     * snapshot it gives back to the editor; null when there is nothing to step back into.
     */
    fun stepBack(): Pair<EditSessionState, EditSegment>? {
        val last = segments.lastOrNull()?.takeUnless { it.snapshot == ON_COPY } ?: return null
        val mode = when (last.kind) {
            EditorKind.TEXT -> if (mode == EditMode.ADD_TEXT) EditMode.ADD_TEXT else EditMode.EDIT_TEXT
            EditorKind.DOC -> EditMode.EDIT_TEXT
            EditorKind.MARK_UP -> EditMode.MARK_UP
            EditorKind.IMAGE -> EditMode.IMAGE
            EditorKind.SIGN -> EditMode.SIGN
        }
        return copy(segments = segments.dropLast(1), mode = mode, lines = last.kind == EditorKind.TEXT && mode == EditMode.EDIT_TEXT) to last
    }

    /** Whether [stepBack] can take something back. */
    val canStepBack: Boolean get() = segments.lastOrNull()?.let { it.snapshot != ON_COPY } == true

    /** The same work on [uri]: the person chose the PDF again after it was moved. */
    fun onSource(uri: String): EditSessionState =
        copy(source = uri, segments = segments.map { if (it.base == source) it.copy(base = uri) else it })

    /** The session goes on with [source] as it is now; [same] is false when that may not be the PDF its copies were made from. */
    fun fromFile(same: Boolean): EditSessionState = if (same || segments.isEmpty()) this else copy(copyOnly = true)

    /**
     * The PDF is gone: the session goes on from [copy], a copy of its newest working copy. What was applied so far counts as
     * one change that cannot be taken back, since the pages before it are not there any more.
     */
    fun onCopy(copy: String): EditSessionState =
        copy(source = copy, segments = listOf(EditSegment(EditorKind.IMAGE, copy, segments.last().result, ON_COPY, notes)))

    fun encode(): String = JSONObject()
        .put("source", source)
        .put("mode", mode.name)
        .put("locked", locked)
        .put("lines", lines)
        .put("copyOnly", copyOnly)
        .also { o -> limits?.let { o.put("limits", JSONObject().putOpt("flags", it.flags).put("unknown", it.unknown)) } }
        .put("segments", JSONArray().also { arr ->
            segments.forEach { s ->
                arr.put(
                    JSONObject().put("kind", s.kind.name).put("base", s.base).put("result", s.result)
                        .put("snapshot", s.snapshot).put("notes", s.notes)
                )
            }
        })
        .toString()

    companion object {
        /** The snapshot of the one segment [onCopy] leaves. */
        private const val ON_COPY = "on_copy"

        fun decode(json: String): EditSessionState? = runCatching {
            val o = JSONObject(json)
            val arr = o.getJSONArray("segments")
            EditSessionState(
                source = o.getString("source"),
                mode = EditMode.valueOf(o.getString("mode")),
                segments = (0 until arr.length()).map { i ->
                    val s = arr.getJSONObject(i)
                    EditSegment(
                        EditorKind.valueOf(s.getString("kind")), s.getString("base"), s.getString("result"),
                        s.getString("snapshot"), s.optString("notes", "")
                    )
                },
                locked = o.optBoolean("locked", false),
                lines = o.optBoolean("lines", false),
                limits = o.optJSONObject("limits")?.let {
                    PdfLimits(flags = if (it.has("flags")) it.getInt("flags") else null, unknown = it.optBoolean("unknown"))
                },
                copyOnly = o.optBoolean("copyOnly", false)
            )
        }.getOrNull()
    }
}

/** The text editor's changes and its Undo steps, as kept in a segment. */
internal data class TextSnapshot(val edits: List<PdfTextEditor.Edit>, val history: List<List<PdfTextEditor.Edit>>) {
    fun encode(): String = JSONObject()
        .put("edits", encodeEdits(edits))
        .put("history", JSONArray().also { arr -> history.forEach { arr.put(encodeEdits(it)) } })
        .toString()

    companion object {
        fun decode(json: String): TextSnapshot? = runCatching {
            val o = JSONObject(json)
            val history = o.getJSONArray("history")
            TextSnapshot(decodeEdits(o.getJSONArray("edits")), (0 until history.length()).map { decodeEdits(history.getJSONArray(it)) })
        }.getOrNull()

        /** The type of each of [PdfTextEditor.Edit.flat]'s fields: Int, String, Boolean or Float. */
        private const val FIELD_TYPES = "IISSBBFIFFSBFFBBIFFBSSFFFFIS"

        private fun encodeEdits(edits: List<PdfTextEditor.Edit>) = JSONArray().also { arr ->
            edits.forEach { edit -> arr.put(JSONArray().also { f -> edit.flat().forEach { v -> f.put(if (v is Float) v.toDouble() else v) } }) }
        }

        private fun decodeEdits(arr: JSONArray): List<PdfTextEditor.Edit> = (0 until arr.length()).map { i ->
            val f = arr.getJSONArray(i)
            editOf(FIELD_TYPES.mapIndexed { k, type ->
                when {
                    // Saved before paragraphs were edited as one block: no joined lines.
                    k >= f.length() && type == 'S' -> ""
                    type == 'I' -> f.getInt(k)
                    type == 'S' -> f.getString(k)
                    type == 'B' -> f.getBoolean(k)
                    else -> f.getDouble(k).toFloat()
                }
            })
        }
    }
}

/** The Mark up editor's annotations and its Undo steps, as kept in a segment. */
internal data class MarkUpSnapshot(val annotations: List<PageAnnotation>, val undo: List<List<PageAnnotation>>) {
    fun encode(): String = JSONObject()
        .put("annotations", encodeList(annotations))
        .put("undo", JSONArray().also { arr -> undo.forEach { arr.put(encodeList(it)) } })
        .toString()

    companion object {
        fun decode(json: String): MarkUpSnapshot? = runCatching {
            val o = JSONObject(json)
            val undo = o.getJSONArray("undo")
            MarkUpSnapshot(decodeList(o.getJSONArray("annotations")), (0 until undo.length()).map { decodeList(undo.getJSONArray(it)) })
        }.getOrNull()

        private fun encodeList(list: List<PageAnnotation>) = JSONArray().also { arr ->
            list.forEach { arr.put(JSONArray().put(AnnotatePdfViewModel.encode(it)).put(it.text)) }
        }

        private fun decodeList(arr: JSONArray): List<PageAnnotation> = (0 until arr.length()).mapNotNull { i ->
            val pair = arr.getJSONArray(i)
            AnnotatePdfViewModel.decode(pair.getString(0), pair.getString(1))
        }
    }
}

/**
 * The Sign mode's stamps and their Undo steps, as kept in a segment (W2-C). A stamp is a [SignPlacement] (page, picture
 * file in the session's own folder, centre and width as fractions of the page); the pictures stay until the session ends,
 * so Undo can step back into this segment.
 */
internal data class SignSnapshot(val placements: List<SignPlacement>, val history: List<List<SignPlacement>>) {
    fun encode(): String = JSONObject()
        .put("placements", encodeList(placements))
        .put("history", JSONArray().also { arr -> history.forEach { arr.put(encodeList(it)) } })
        .toString()

    companion object {
        fun decode(json: String): SignSnapshot? = runCatching {
            val o = JSONObject(json)
            val history = o.getJSONArray("history")
            SignSnapshot(decodeList(o.getJSONArray("placements")), (0 until history.length()).map { decodeList(history.getJSONArray(it)) })
        }.getOrNull()

        private fun encodeList(list: List<SignPlacement>) = JSONArray().also { arr ->
            list.forEach { p ->
                arr.put(
                    JSONArray().put(p.pageIndex).put(p.imageFile.path).put(p.centerX.toDouble()).put(p.centerY.toDouble())
                        .put(p.widthFraction.toDouble()).put(p.rotationDegrees.toDouble())
                        // Match PDF text (E7): written as real text when saved, so it must survive a restart too.
                        .put(p.text ?: JSONObject.NULL).put(p.textArgb).put(p.textBold)
                )
            }
        }

        private fun decodeList(arr: JSONArray): List<SignPlacement> = (0 until arr.length()).map { i ->
            val f = arr.getJSONArray(i)
            SignPlacement(
                f.getInt(0), File(f.getString(1)), f.getDouble(2).toFloat(), f.getDouble(3).toFloat(),
                f.getDouble(4).toFloat(), f.getDouble(5).toFloat(),
                if (f.length() > 6 && !f.isNull(6)) f.getString(6) else null,
                if (f.length() > 7) f.getInt(7) else 0xFF111111.toInt(),
                f.length() > 8 && f.getBoolean(8)
            )
        }
    }
}

/**
 * How many pages the session and the open editor's [pending] changes touch, for "You changed 2 pages of Report.pdf";
 * 0 when that is not known (a picture or stamp may be on every page).
 */
internal fun changedPagesOf(state: EditSessionState, pending: PendingEdits?): Int {
    val pages = HashSet<Int>()
    for (segment in state.segments) pages += segment.changedPages() ?: return 0
    when (pending) {
        is PendingEdits.Text -> pending.snapshot.edits.mapTo(pages) { it.page }
        is PendingEdits.MarkUp -> pending.snapshot.annotations.mapTo(pages) { it.page }
        is PendingEdits.Sign -> pending.snapshot.placements.mapTo(pages) { it.pageIndex }
        is PendingEdits.Doc -> {
            pending.snapshot.current.changedBlocks(pending.snapshot.original).mapTo(pages) { it.first }
            pending.snapshot.current.changedImages(pending.snapshot.original).mapTo(pages) { it.first }
            pages += pending.snapshot.current.rebuiltPages()
        }
        null -> Unit
    }
    return pages.size
}

private fun EditSegment.changedPages(): Set<Int>? = when (kind) {
    EditorKind.TEXT -> TextSnapshot.decode(snapshot)?.edits?.mapTo(HashSet()) { it.page }
    EditorKind.MARK_UP -> MarkUpSnapshot.decode(snapshot)?.annotations?.mapTo(HashSet()) { it.page }
    EditorKind.SIGN -> SignSnapshot.decode(snapshot)?.placements?.mapTo(HashSet()) { it.pageIndex }
    // The document editor's steps hold only the changed blocks, each with its page.
    EditorKind.DOC -> runCatching {
        val o = JSONObject(snapshot)
        val blocks = o.getJSONArray("steps").getJSONArray(o.getInt("index"))
        // Since steps of version 4 a block is its place in a list of its own.
        val shared = o.optJSONArray("blocks")
        (0 until blocks.length()).mapTo(HashSet()) { k -> ((blocks.opt(k) as? Int)?.let { shared!!.getJSONObject(it) } ?: blocks.getJSONObject(k)).getInt("page") }
    }.getOrNull()
    EditorKind.IMAGE -> null
}
