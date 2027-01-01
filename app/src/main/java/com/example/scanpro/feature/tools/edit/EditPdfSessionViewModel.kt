package com.example.scanpro.feature.tools.edit

import android.content.Context
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.scanpro.R
import com.example.scanpro.core.text.takeWhole
import com.example.scanpro.data.SignatureLibrary
import com.example.scanpro.imaging.PdfAddImageTools
import com.example.scanpro.imaging.PdfLimits
import com.example.scanpro.imaging.PdfSecurity
import com.example.scanpro.imaging.PdfToolsEngine
import com.example.scanpro.imaging.SignPdfEngine
import com.example.scanpro.imaging.PdfAnnotateTools
import com.example.scanpro.imaging.PdfTextEditTool
import com.example.scanpro.feature.tools.edit.doc.DocSnapshot
import com.example.scanpro.feature.tools.kept.KeptWorkStore
import com.example.scanpro.imaging.doc.DocEditTool
import com.example.scanpro.imaging.doc.DocSaver
import com.example.scanpro.imaging.SignPlacement
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import org.json.JSONObject
import java.util.UUID
import javax.inject.Inject
import com.example.scanpro.imaging.PdfToolResult
import kotlinx.coroutines.ExperimentalCoroutinesApi

/** The file name, without .pdf, of a working copy that stands in for the PDF called [name]; never cut in the middle of an emoji. */
internal fun workingCopyTitle(name: String?): String =
    name.orEmpty().removeSuffix(".pdf").replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim('.', ' ').takeWhole(80).ifBlank { "PDF" }

/** Changes of the open editor that have not been written into a working copy yet. */
internal sealed interface PendingEdits {
    val isEmpty: Boolean

    data class Text(val snapshot: TextSnapshot) : PendingEdits {
        override val isEmpty: Boolean get() = snapshot.edits.isEmpty()
    }

    data class MarkUp(val snapshot: MarkUpSnapshot) : PendingEdits {
        override val isEmpty: Boolean get() = snapshot.annotations.isEmpty()
    }

    /**
     * The document editor's text (R3): [snapshot] holds the model and its Undo steps; [scrubMentions] is the save step's
     * switch; [onReport] is told what the write found (text that could not move, mentions left) for the save step to show.
     */
    data class Doc(val snapshot: DocSnapshot, val scrubMentions: Boolean, val onReport: (DocSaver.Report) -> Unit) : PendingEdits {
        override val isEmpty: Boolean get() = snapshot.isEmpty
    }

    /** Signatures, initials and dates placed in Sign mode (W2-C). */
    data class Sign(val snapshot: SignSnapshot) : PendingEdits {
        override val isEmpty: Boolean get() = snapshot.placements.isEmpty()
    }
}

/**
 * Holds an Edit PDF session (P2-1) outside the screen: which mode is open and the working copies made so far, in a
 * private folder (`pdfedit_session_<id>`). It lies in the folder of its kept work ([KeptWorkStore]), so the work can be
 * gone on with after the app was closed; for a protected PDF it lies in the cache instead, is deleted with this view model
 * and swept by `CacheCleaner` an hour after its last change, since it holds an unlocked copy. The folder's name is in the saved state and the session itself in a small file there, so the
 * system ending the app in the background loses nothing. The PDF the session started from is only ever read.
 */
@HiltViewModel
class EditPdfSessionViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val saved: SavedStateHandle,
    library: SignatureLibrary = SignatureLibrary(context)
) : ViewModel() {
    private val _state = MutableStateFlow<EditSessionState?>(null)
    internal val state: StateFlow<EditSessionState?> = _state.asStateFlow()

    private val _busy = MutableStateFlow(false)
    /** True while a mode's changes are written into a working copy. */
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _failure = MutableStateFlow(0)
    /** The message of a change that could not be applied (its changes stay in the editor), or 0. */
    val failure: StateFlow<Int> = _failure.asStateFlow()

    private val _notice = MutableStateFlow(0)
    /**
     * The message (a string resource, or 0) about a session that could not be kept after the app was ended, for the Tools
     * screen to show once: the session is not on screen any more, so the editor cannot show it.
     */
    val notice: StateFlow<Int> = _notice.asStateFlow()

    fun clearNotice() { _notice.value = 0 }

    private var dir: File? = saved.get<String>(KEY_DIR)?.let(::File)

    /** The id of the kept work this session writes to; null for a protected PDF, whose session never outlives the app. */
    internal val keptId: String? get() = dir?.let(::keptFolderOf)?.name

    private fun keptFolderOf(folder: File): File? = folder.parentFile?.takeIf { it.parentFile?.name == KeptWorkStore.KEPT_DIR }

    /** Sign mode's stamps before Save (W2-C); their pictures live in the session's own folder. */
    internal val sign = EditSignDraft(context, saved, viewModelScope, library) { dir?.let { File(it, "stamps") } }

    /** The mark a kept session was setting up in Image or stamp when the app closed, for that page to start with. */
    internal var markSetup: String? = null

    /** Where the picture of a mark being set up is copied to: the session's own folder. Null when the session is not kept (a protected PDF). */
    internal fun markFolder(): File? = dir?.takeIf { keptId != null }?.let { File(it, "marks") }

    /** Where a picture chosen to replace one in the PDF (Edit text) is copied to: the session's own folder, so it stays and goes with the session. */
    internal fun pictureFolder(): File? = dir?.let { File(it, "pictures") }

    init {
        val folder = dir
        if (folder != null) {
            // Read off the main thread (the file and the checks that its copies still exist are disk work); the screen
            // shows nothing until it is in, which is a moment on a phone.
            viewModelScope.launch {
                val restored = withContext(Dispatchers.IO) {
                    runCatching { File(folder, STATE_FILE).readText() }.getOrNull()?.let(EditSessionState::decode)?.takeIf { st ->
                        // A working copy the cache sweep took away cannot be edited on: start again rather than show a broken file.
                        // A session on the unlocked copy of a protected PDF cannot come back either: the password was kept in
                        // memory only, so a copy saved from it could not be locked again, and an open copy of a protected
                        // file is never written. Either way the person is told, not left with a screen that quietly vanished.
                        !st.locked && st.segments.all { fileOf(it.result)?.exists() == true }
                    }?.also {
                        // Marked as used at once: the sweep runs on another thread at start-up and the first timed touch is minutes away.
                        runCatching { folder.setLastModified(System.currentTimeMillis()) }
                    }
                }
                // A session started meanwhile owns the screen; this folder is then already being dropped.
                if (dir != folder || _state.value != null) return@launch
                if (restored != null) {
                    _state.value = restored
                } else {
                    dir = null
                    saved.remove<String>(KEY_DIR)
                    _notice.value = R.string.edit_session_err_restore
                    // Kept work is never deleted on its own: it stays on the Tools tab, for the person to go on with or remove.
                    if (keptFolderOf(folder) == null) withContext(Dispatchers.IO) { folder.deleteRecursively() }
                }
            }
        }
        // The cache sweep (CacheCleaner, also run by CleanupWorker while the app is open) removes a "pdfedit_" folder an
        // hour after it last changed. While this session lives its folder is kept fresh, so a long edit in one mode never
        // loses the working copies of the modes before it.
        viewModelScope.launch {
            while (true) {
                dir?.let { folder -> withContext(Dispatchers.IO) { if (folder.isDirectory) folder.setLastModified(System.currentTimeMillis()) } }
                delay(KEEP_FRESH_MS)
            }
        }
    }

    override fun onCleared() {
        // A session on an unlocked copy of a protected PDF can never be restored (its password goes with this view model),
        // so its copies are deleted now, not at the sweep. Any other session stays for a restore after the system ended
        // only the screen; the sweep removes it an hour after its last change.
        val folder = dir ?: return
        if (_state.value?.locked != true) return
        dir = null
        // Deleted here and now (a handful of small files): a background task could be cut off with the process and
        // leave the unlocked copy in the cache until the sweep.
        runCatching { folder.deleteRecursively() }
    }

    /**
     * Opens the screen on [source] in [mode]; the same PDF again ("Try again" after a save) keeps the work done. [locked]
     * is true when [source] is the unlocked copy of a protected PDF whose password the tools screen still holds.
     */
    internal fun start(source: Uri, mode: EditMode, locked: Boolean = false) {
        val current = _state.value
        if (current != null && current.source == source.toString()) return
        val home = if (locked) context.cacheDir else File(context.filesDir, "${KeptWorkStore.KEPT_DIR}/${UUID.randomUUID()}")
        val folder = File(home, "pdfedit_session_${UUID.randomUUID()}")
        // Work still open here is not this file's to throw away: it stays as kept work.
        dropFolder(keep = keptId != null)
        sign.clear()
        dir = folder
        saved[KEY_DIR] = folder.path
        _failure.value = 0
        update(EditSessionState(source.toString(), mode, locked = locked))
        // The unlocked copy of a protected PDF has no limits of its own; its result is locked again instead.
        if (!locked) viewModelScope.launch {
            val limits = withContext(Dispatchers.IO) { PdfSecurity.limits(context, source) }
            _state.value?.takeIf { dir == folder }?.let { update(it.copy(limits = limits)) }
        }
    }

    /** The name of the session's folder inside its kept work, for [keptPayload]. */
    internal val folderName: String get() = dir?.name.orEmpty()

    /**
     * What is kept of the session in [folder] (see [KeptWorkStore]): the state with its working copies' names, and the open
     * editor's [pending] changes, a stamp not on a page yet ([armed]) and a mark being set up ([mark]). Read again by
     * [readKept].
     */
    internal fun keptPayload(folder: String, st: EditSessionState, pending: PendingEdits?, armed: ArmedStamp? = null, mark: String? = null): JSONObject {
        val made = pending?.kindAndSnapshot()
        return JSONObject().put("dir", folder).put("session", st.encode()).apply {
            if (made != null) put("kind", made.first.name).put("snapshot", made.second)
            if (armed != null) put("armed", armed.encode())
            if (mark != null) put("mark", mark)
        }
    }

    /**
     * The session kept as [payload] in [home], on [source] when the PDF was chosen again; with [useCopy] on its newest
     * working copy, which gets the PDF's own [name], for an original that is gone. Null when a working copy is missing.
     */
    internal suspend fun readKept(home: File, payload: JSONObject, source: Uri?, useCopy: Boolean, name: String?, sameFile: Boolean = true): Pair<File, EditSessionState>? = withContext(Dispatchers.IO) {
        runCatching {
            val folder = File(home, payload.getString("dir"))
            val st = EditSessionState.decode(payload.getString("session"))?.takeIf { !it.locked } ?: return@runCatching null
            if (st.segments.any { !File(Uri.parse(it.result).path.orEmpty()).isFile }) return@runCatching null
            folder to when {
                useCopy -> {
                    val last = st.segments.last()
                    val title = workingCopyTitle(name)
                    val copy = File(File(folder, "original_${UUID.randomUUID().toString().take(8)}").apply { mkdirs() }, "$title.pdf")
                    File(Uri.parse(last.result).path!!).copyTo(copy)
                    st.onCopy(Uri.fromFile(copy).toString())
                }
                source != null -> st.onSource(source.toString()).fromFile(sameFile)
                else -> st.fromFile(sameFile)
            }
        }.getOrNull()
    }

    /** Opens a session [readKept] returned; its editor has its changes back already. */
    internal fun resume(folder: File, st: EditSessionState) {
        dropFolder(keep = keptId != null)
        dir = folder
        saved[KEY_DIR] = folder.path
        _failure.value = 0
        update(st)
    }

    /** Ends the session: its working copies are deleted, unless [keep] leaves them to the kept work they belong to. */
    fun close(keep: Boolean = false) {
        sign.clear()
        _state.value = null
        _busy.value = false
        _failure.value = 0
        dropFolder(keep && keptId != null)
    }

    fun clearFailure() { _failure.value = 0 }

    /**
     * Moves to [next]. When the open editor has [pending] changes they are first written into a new working copy, and
     * [onApplied] runs (the caller clears that editor); on failure nothing moves and the changes stay where they are.
     */
    internal fun switchMode(next: EditMode, pending: PendingEdits?, lines: Boolean = false, onApplied: () -> Unit = {}) {
        val st = _state.value ?: return
        if (_busy.value || (next == st.mode && lines == st.lines)) return
        val nextEditor = if (next == EditMode.EDIT_TEXT && lines) EditorKind.TEXT else next.editor
        if (pending == null || pending.isEmpty || nextEditor == st.editor) {
            update(st.copy(mode = next, lines = lines))
            return
        }
        apply(st, pending.kindAndSnapshot(), R.string.edit_session_err_apply, next, onApplied, lines) { base, out -> write(pending, base, out) }
    }

    /**
     * Writes [pending], in which a page's build was changed (a table or page put in, a row or column added or taken out) or whose
     * text goes on to the next page, into a new working copy and reads that again: [onRebuilt] gets it and where the new thing
     * is. [onRefused] is told when a row or column cannot be changed there; nothing has changed then.
     */
    internal fun rebuild(
        pending: PendingEdits.Doc, onRefused: (com.example.scanpro.imaging.doc.DocSaver.StopReason?) -> Unit,
        onRebuilt: (uri: String, model: com.example.scanpro.imaging.doc.DocModel, landing: com.example.scanpro.imaging.doc.DocSaver.Landing?) -> Unit
    ) {
        val st = _state.value ?: return
        val folder = dir ?: return
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            val out = File(folder, "step_${st.segments.size + 1}_${UUID.randomUUID().toString().take(8)}.pdf")
            var report: com.example.scanpro.imaging.doc.DocSaver.Report? = null
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    folder.mkdirs()
                    val made = DocEditTool.save(context, Uri.parse(st.base), pending.snapshot.current, pending.snapshot.original, pending.scrubMentions, out) { report = it; pending.onReport(it) }
                    val said = report
                    if (said?.refused != null) null
                    else {
                        // Only the pages that changed are read again.
                        val was = pending.snapshot.original.pages.associateBy { it.index }
                        val known = said?.untouched.orEmpty().mapNotNull { (now, before) -> was[before]?.let { now to it.copy(index = now) } }.toMap()
                        val model = withContext(Dispatchers.Default) { PdfToolsEngine.openPdf(out).use { com.example.scanpro.imaging.doc.DocExtractor.extractRest(it, known, DocEditTool.READ, pending.snapshot.original.bodySize) } }
                        Triple(pending.snapshot.encode(), made.warnings.orEmpty(), model)
                    }
                }.onFailure { out.delete() }
            }
            _busy.value = false
            if (_state.value == null || dir != folder) { out.delete(); return@launch }
            val done = outcome.getOrNull()
            if (done == null) {
                out.delete()
                if (outcome.isFailure) _failure.value = R.string.edit_session_err_apply
                onRefused(report?.refused.takeIf { outcome.isSuccess })
                return@launch
            }
            val uri = Uri.fromFile(out).toString()
            update(st.copy(limits = _state.value?.limits).afterApply(EditorKind.DOC, uri, done.first, st.mode, done.second, st.lines))
            onRebuilt(uri, done.third, report?.landing)
        }
    }

    /** Adds a picture or stamp (Image or stamp mode): written into a new working copy at once. */
    internal fun applyImage(options: PdfAddImageTools.Options) {
        val st = _state.value ?: return
        if (_busy.value) return
        apply(st, EditorKind.IMAGE to "", R.string.add_image_err_failed, st.mode, {}, st.lines) { base, out ->
            PdfAddImageTools.addImage(context, base, options, out)
        }
    }

    /**
     * Undo with nothing left to undo in the open editor: takes back the newest working copy and returns its segment,
     * whose snapshot the caller gives back to its editor (then undoes one change there). Null when there is none.
     */
    internal fun stepBack(): EditSegment? {
        if (_busy.value) return null
        val (next, segment) = _state.value?.stepBack() ?: return null
        update(next)
        fileOf(segment.result)?.let { file -> viewModelScope.launch(Dispatchers.IO) { file.delete() } }
        return segment
    }

    /** Writes [pending] on [base] into [out]: how a mode's changes reach a working copy, and the final save. */
    internal suspend fun write(pending: PendingEdits, base: Uri, out: File): PdfToolResult =
        when (pending) {
            is PendingEdits.Text -> PdfTextEditTool.save(context, base, pending.snapshot.edits, out)
            is PendingEdits.MarkUp -> PdfAnnotateTools.annotatePdf(
                context, base, pending.snapshot.annotations, out, context.getString(R.string.app_name)
            )
            is PendingEdits.Sign -> signStamp(base, pending.snapshot.placements, out)
            is PendingEdits.Doc -> DocEditTool.save(
                context, base, pending.snapshot.current, pending.snapshot.original, pending.scrubMentions, out, pending.onReport
            )
        }

    /**
     * Stamps [placements] on [base] with the Sign PDF tool's own engine (the geometry, the transparency and the page
     * rotation handling are the tool's, not a copy). The engine wants a file: a provider's PDF is copied first.
     */
    private suspend fun signStamp(base: Uri, placements: List<SignPlacement>, out: File): PdfToolResult {
        val copy = PdfToolsEngine.copyUriToTemp(context, base, "edit_sign_in_${UUID.randomUUID()}.pdf")
        try {
            return SignPdfEngine.stamp(copy, placements, out, context = context)
        } finally {
            copy.delete()
        }
    }

    private fun PendingEdits.kindAndSnapshot(): Pair<EditorKind, String> = when (this) {
        is PendingEdits.Text -> EditorKind.TEXT to snapshot.encode()
        is PendingEdits.MarkUp -> EditorKind.MARK_UP to snapshot.encode()
        is PendingEdits.Sign -> EditorKind.SIGN to snapshot.encode()
        is PendingEdits.Doc -> EditorKind.DOC to snapshot.encode()
    }

    private fun apply(
        st: EditSessionState,
        made: Pair<EditorKind, String>,
        @StringRes failureMessage: Int,
        next: EditMode,
        onApplied: () -> Unit,
        lines: Boolean,
        work: suspend (Uri, File) -> Any
    ) {
        val folder = dir ?: return
        _busy.value = true
        viewModelScope.launch {
            val out = File(folder, "step_${st.segments.size + 1}_${UUID.randomUUID().toString().take(8)}.pdf")
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    folder.mkdirs()
                    val result = work(Uri.parse(st.base), out)
                    check(out.length() > 0)
                    // What the engine said (a change left out, old words still in the file) goes with the saved copy.
                    (result as? PdfToolResult)?.warnings.orEmpty()
                }.onFailure { out.delete() }
            }
            _busy.value = false
            // Closed meanwhile: the copy belongs to nothing.
            if (_state.value == null || dir != folder) { out.delete(); return@launch }
            if (outcome.isFailure) { _failure.value = failureMessage; return@launch }
            // The limits may have been read while this ran; nothing else changes the state while busy.
            update(st.copy(limits = _state.value?.limits).afterApply(made.first, Uri.fromFile(out).toString(), made.second, next, outcome.getOrDefault(""), lines))
            onApplied()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val stateWriter = Dispatchers.IO.limitedParallelism(1)

    private fun update(next: EditSessionState) {
        _state.value = next
        val folder = dir ?: return
        // A protected PDF's words are not written down: that session cannot come back after the app was ended anyway.
        val json = (if (next.locked) next.copy(segments = emptyList()) else next).encode()
        // One writer at a time, in the order of the changes: two writers on the default pool could finish out of order and
        // leave an older state in session.json.
        viewModelScope.launch(stateWriter) {
            runCatching {
                folder.mkdirs()
                val temp = File(folder, "$STATE_FILE.tmp")
                temp.writeText(json)
                if (!temp.renameTo(File(folder, STATE_FILE))) { temp.copyTo(File(folder, STATE_FILE), overwrite = true); temp.delete() }
            }
        }
    }

    private fun dropFolder(keep: Boolean = false) {
        markSetup = null
        val folder = dir ?: return
        dir = null
        saved.remove<String>(KEY_DIR)
        // On the state writer, after any write still queued (R230): run on its own, the delete could finish first and the
        // pending write's mkdirs would bring the folder back.
        if (!keep) viewModelScope.launch(stateWriter) { (keptFolderOf(folder) ?: folder).deleteRecursively() }
    }

    /** The working copy behind [uri] when it is one of this session's files; never the PDF the session started from. */
    private fun fileOf(uri: String): File? {
        val folder = dir ?: return null
        val parsed = Uri.parse(uri)
        if (parsed.scheme != "file") return null
        val file = File(parsed.path ?: return null)
        return file.takeIf { it.parentFile?.canonicalPath == folder.canonicalPath }
    }

    internal companion object {
        /** How often a live session's folder is marked as used; well inside the sweep's hour. */
        const val KEEP_FRESH_MS = 10 * 60 * 1000L
        const val KEY_DIR = "pdfedit_session_dir"
        const val STATE_FILE = "session.json"
    }
}
