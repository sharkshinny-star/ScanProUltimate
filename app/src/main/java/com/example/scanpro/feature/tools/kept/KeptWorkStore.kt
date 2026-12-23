package com.example.scanpro.feature.tools.kept

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.example.scanpro.feature.tools.WORKING_COPY_DIR
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Which editor a piece of kept work belongs to. */
internal enum class KeptKind { EDIT, ORGANISE, FORM, FILL_SCAN, IMAGES }

/** One piece of unfinished work, as the "Continue editing" card shows it. */
internal data class KeptWork(
    val id: String,
    val kind: KeptKind,
    /** The tool it was started from (Sign and Mark up open the same editor in their own mode). */
    val tool: String,
    /** The PDF it changes; blank for the pictures of a new PDF, which are kept with it. */
    val uri: String,
    val name: String?,
    /** Pages changed, or 0 when that is not known. */
    val pages: Int,
    val updated: Long,
    /** The size and date of the PDF when the work began, to notice that it was changed since. */
    val mark: String?,
    /** Edit PDF: a working copy with changes in it is kept too, so the work can go on when the PDF is gone. */
    val hasCopy: Boolean = false,
    /** For the screen only, never written: [name] is that of a scan in a closed locked folder ([PrivateNames]). */
    val isPrivate: Boolean = false
)

/** What an editor hands over to be kept; both are worked out on the writer's thread. */
internal class WorkDraft(val pages: () -> Int, val payload: () -> JSONObject)

/** Which question about one kept work is on screen. */
internal enum class KeptQuestion { REMOVE, CHANGED, GONE }

/** How the PDF that kept work belongs to is found when the person goes on with it. */
internal enum class OriginalState { SAME, CHANGED, GONE }

/**
 * Unfinished work of the tools, kept privately on the phone while it is edited, so nothing is lost when the app is closed
 * without a question being possible: one folder for each in `filesDir/kept_edits`, holding `work.json` and the files the
 * editor needs (Edit PDF's working copies and stamps, the arranged pictures).
 *
 * It goes only when the work was saved, left without saving, or removed by the person. Work on the unlocked copy of a
 * protected PDF never comes here (see [mayBeKept]). The folder is app-private, behind the app lock, left out of backup and
 * phone transfer, and never listed in Files or the recent files.
 */
@Singleton
class KeptWorkStore internal constructor(private val context: Context, private val dirOf: () -> File) {
    @Inject constructor(@ApplicationContext context: Context) : this(context, { File(context.filesDir, KEPT_DIR) })

    private val dir by lazy { dirOf() }

    // One writer, in order: a delete queued after a write always wins, and work.json is never written twice at once.
    @OptIn(ExperimentalCoroutinesApi::class)
    private val writer = Dispatchers.IO.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + writer)

    private val _items = MutableStateFlow<List<KeptWork>>(emptyList())
    /** Everything kept, the newest first (the work open now included). */
    internal val items: StateFlow<List<KeptWork>> = _items.asStateFlow()

    /** Work that was removed, left or handed back to the card: a late write of its editor is ignored. */
    private val closed: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private val startedAt = System.currentTimeMillis()

    init { scope.launch { load() } }

    fun folder(id: String): File = File(dir, id)

    /** False for the unlocked copy of a protected PDF: neither the copy, its text nor its password outlives the app. */
    internal fun mayBeKept(uri: String): Boolean {
        val parsed = Uri.parse(uri)
        if (parsed.scheme != "file") return true
        val path = runCatching { File(parsed.path.orEmpty()).canonicalPath }.getOrNull() ?: return false
        return !path.startsWith(File(context.cacheDir, WORKING_COPY_DIR).canonicalPath + File.separator)
    }

    /** Keeps [draft] as [id]'s newest state; null when the work is back at its start, so there is nothing to keep. */
    internal fun put(id: String, kind: KeptKind, tool: String, uri: String, name: String?, draft: WorkDraft?) {
        if (id in closed) return
        scope.launch {
            val file = File(folder(id), WORK_FILE)
            if (draft == null || !mayBeKept(uri)) {
                file.delete()
                _items.value = _items.value.filterNot { it.id == id }
                return@launch
            }
            val before = _items.value.firstOrNull { it.id == id }
            val mark = if (before != null && before.uri == uri) before.mark else markOf(uri)
            runCatching {
                val payload = draft.payload()
                val work = KeptWork(id, kind, tool, uri, name ?: before?.name, draft.pages(), System.currentTimeMillis(), mark, hasCopy(payload))
                folder(id).mkdirs()
                // Written whole beside the file, then put in its place: a write cut short never leaves half a file.
                val part = File(folder(id), "$WORK_FILE.part")
                part.writeText(encode(work, payload))
                if (!part.renameTo(file)) { part.delete(); error("not kept") }
                work
            }.onSuccess(::show)
        }
    }

    /** Deletes [id] with its files: it was saved, or the person let it go. */
    internal fun remove(id: String) {
        closed += id
        scope.launch { folder(id).deleteRecursively(); hide(id) }
    }

    /** Left without saving: out of sight at once, but kept until [remove] so Undo can bring it back ([back]). */
    internal fun leave(id: String) {
        closed += id
        // The marker makes it go at the next start, should the app be closed while Undo is on offer.
        scope.launch { runCatching { File(folder(id), LEFT_FILE).createNewFile() }; hide(id) }
    }

    internal suspend fun back(id: String): KeptWork? = withContext(writer) {
        File(folder(id), LEFT_FILE).delete()
        read(folder(id))?.first?.also { closed -= id; show(it) }
    }

    /** Its editor is gone but the work was neither saved nor let go: it stays, as a card. */
    internal fun detach(id: String) { closed += id }

    internal fun isClosed(id: String): Boolean = id in closed

    /**
     * [id] is opened again: returns what its editor kept, or null when that cannot be read. The PDF as it is now (another
     * one may have been chosen) counts as the one the work is on from here.
     */
    internal suspend fun open(id: String, uri: String): JSONObject? = withContext(writer) {
        val (work, payload) = read(folder(id)) ?: return@withContext null
        closed -= id
        _items.value = _items.value.map { if (it.id == id) work.copy(uri = uri, mark = markOf(uri)) else it }
        payload
    }

    internal suspend fun original(work: KeptWork): OriginalState = withContext(Dispatchers.IO) {
        if (work.uri.isBlank()) return@withContext OriginalState.SAME
        val now = markOf(work.uri) ?: return@withContext OriginalState.GONE
        if (sameMark(work.mark, now)) OriginalState.SAME else OriginalState.CHANGED
    }

    /** Waits for every write and delete asked for so far. */
    internal suspend fun settle() = withContext(writer) { }

    private fun show(work: KeptWork) {
        _items.value = (_items.value.filterNot { it.id == work.id } + work).sortedByDescending { it.updated }
    }

    private fun hide(id: String) { _items.value = _items.value.filterNot { it.id == id } }

    private fun load() {
        for (folder in dir.listFiles().orEmpty()) {
            when {
                !folder.isDirectory -> Unit
                File(folder, LEFT_FILE).exists() -> folder.deleteRecursively()
                // An editor that was opened and never changed anything (or whose changes were all undone).
                !File(folder, WORK_FILE).exists() -> if (startedAt - folder.lastModified() > UNCHANGED_MS) folder.deleteRecursively()
                else -> read(folder)?.first?.let(::show)
            }
        }
        // Working copies of a protected PDF from an earlier run: that session can never come back (its password is gone).
        context.cacheDir.listFiles { f -> f.isDirectory && f.name.startsWith("pdfedit_session_") && f.lastModified() < startedAt }.orEmpty().forEach { old ->
            val locked = runCatching { JSONObject(File(old, "session.json").readText()).optBoolean("locked") }.getOrDefault(false)
            if (locked) old.deleteRecursively()
        }
    }

    private fun hasCopy(payload: JSONObject): Boolean =
        payload.optString("session").let { it.isNotEmpty() && JSONObject(it).getJSONArray("segments").length() > 0 }

    private fun read(folder: File): Pair<KeptWork, JSONObject>? = runCatching {
        val o = JSONObject(File(folder, WORK_FILE).readText())
        val payload = o.getJSONObject("payload")
        KeptWork(
            folder.name, KeptKind.valueOf(o.getString("kind")), o.getString("tool"), o.getString("uri"),
            o.optString("name").ifBlank { null }, o.optInt("pages"), o.getLong("updated"), o.optString("mark").ifBlank { null },
            hasCopy(payload)
        ) to payload
    }.getOrNull()

    private fun encode(work: KeptWork, payload: JSONObject): String = JSONObject()
        .put("kind", work.kind.name).put("tool", work.tool).put("uri", work.uri).put("name", work.name.orEmpty())
        .put("pages", work.pages).put("updated", work.updated).put("mark", work.mark.orEmpty()).put("payload", payload)
        .toString()

    /** "size:date" of the PDF at [uri], with 0 for what its provider does not say; null when it cannot be opened. */
    private fun markOf(uri: String): String? = runCatching {
        if (uri.isBlank()) return@runCatching null
        val parsed = Uri.parse(uri)
        if (parsed.scheme == "file") return@runCatching File(parsed.path!!).takeIf { it.isFile }?.let { "${it.length()}:${it.lastModified()}" }
        val size = context.contentResolver.openFileDescriptor(parsed, "r")!!.use { it.statSize }.coerceAtLeast(0)
        val date = runCatching {
            context.contentResolver.query(parsed, arrayOf(OpenableColumns.DISPLAY_NAME, DocumentsContract.Document.COLUMN_LAST_MODIFIED), null, null, null)?.use { c ->
                val at = c.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                if (at >= 0 && c.moveToFirst()) c.getLong(at) else 0L
            }
        }.getOrNull() ?: 0L
        "$size:$date"
    }.getOrNull()

    internal companion object {
        const val KEPT_DIR = "kept_edits"
        const val WORK_FILE = "work.json"
        const val LEFT_FILE = ".left"
        /** How many unfinished files are kept before the person is asked to let the oldest go. */
        const val MAX_KEPT = 5
        private const val UNCHANGED_MS = 24 * 60 * 60 * 1000L

        /** Whether two marks are of the same file, as far as both say. */
        fun sameMark(before: String?, now: String): Boolean {
            val a = before?.split(':') ?: return true
            val b = now.split(':')
            return a.zip(b).all { (x, y) -> x == y || x == "0" || y == "0" }
        }
    }
}
