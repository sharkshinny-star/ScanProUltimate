package com.example.scanpro.feature.tools.pages

import com.example.scanpro.feature.tools.edit.target
import android.content.Context
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.scanpro.imaging.PdfBookmarkTools
import com.example.scanpro.imaging.PdfBookmarkTools.Bookmark
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File

/** What the Bookmarks editor (N5) shows. [uri] null means the editor is closed. */
data class BookmarksUiState(
    val uri: Uri? = null,
    val loading: Boolean = false,
    val failed: Boolean = false,
    val pageCount: Int = 0,
    val bookmarks: List<Bookmark> = emptyList(),
    /** Index into [bookmarks] of the one selected, or -1. */
    val selected: Int = -1,
    /** True once the list differs from the file's own bookmarks. */
    val edited: Boolean = false,
    /** True while the text is read for headings. */
    val suggesting: Boolean = false,
    /** Headings found, shown for review; null when no review is open. */
    val suggestions: List<Bookmark>? = null
)

/**
 * Holds a Bookmarks editor session outside the screen; the list and the file are kept in the saved state, so turning
 * the phone or the system closing the app in the background loses no edits.
 */
@HiltViewModel
class BookmarksEditorViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val saved: SavedStateHandle
) : ViewModel() {
    private val _state = MutableStateFlow(BookmarksUiState())
    val state: StateFlow<BookmarksUiState> = _state.asStateFlow()
    private var job: Job? = null

    /** The last write of a large edited list to [spillFile], so a newer one replaces it. */
    private var spillJob: Job? = null

    init {
        saved.get<Uri>(KEY_URI)?.let { uri ->
            val edited = saved.get<Boolean>(KEY_EDITED) ?: false
            val spilled = saved.get<String>(KEY_FILE)
            if (spilled == null) {
                val restored = decode(saved.get<ArrayList<String>>(KEY_ITEMS).orEmpty(), saved.get<ArrayList<String>>(KEY_TITLES).orEmpty())
                _state.value = BookmarksUiState(uri = uri, bookmarks = restored, edited = edited, loading = true)
                load(uri, keepList = true)
            } else {
                // A large list waits in a file (A10); it is read off the main thread, then the PDF as usual.
                _state.value = BookmarksUiState(uri = uri, edited = edited, loading = true)
                viewModelScope.launch {
                    val restored = withContext(Dispatchers.IO) { runCatching { readSpill(File(spilled), uri) }.getOrNull() }
                    if (restored != null) _state.update { if (it.uri == uri) it.copy(bookmarks = restored) else it }
                    else _state.update { if (it.uri == uri) it.copy(edited = false) else it }
                    load(uri, keepList = restored != null)
                }
            }
        }
    }

    fun open(uri: Uri) {
        // "Try again" after a save that failed reopens the same file: the edits are still here, so keep them.
        val current = _state.value
        if (current.uri == uri && !current.failed && current.edited) return
        _state.value = BookmarksUiState(uri = uri, loading = true)
        saved[KEY_URI] = uri
        persist()
        load(uri, keepList = false)
    }

    private fun load(uri: Uri, keepList: Boolean) {
        job?.cancel()
        job = viewModelScope.launch {
            // A cancelled read stops here: taken for a failure, it marked the next session of the same file as failed.
            val outline = try {
                PdfBookmarkTools.read(context, uri)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                null
            }
            _state.update { s ->
                when {
                    s.uri != uri -> s
                    outline == null -> s.copy(loading = false, failed = true)
                    keepList && s.edited -> s.copy(loading = false, failed = false, pageCount = outline.pageCount)
                    else -> s.copy(loading = false, failed = false, pageCount = outline.pageCount, bookmarks = outline.bookmarks, edited = false)
                }
            }
            persist()
        }
    }

    fun close() {
        job?.cancel()
        _state.value = BookmarksUiState()
        saved.remove<Uri>(KEY_URI)
        saved.remove<ArrayList<String>>(KEY_ITEMS)
        saved.remove<ArrayList<String>>(KEY_TITLES)
        saved.remove<Boolean>(KEY_EDITED)
        saved.remove<String>(KEY_FILE)
        spillJob?.cancel()
        spillFile().delete()
    }

    fun select(index: Int) = _state.update { it.copy(selected = if (it.selected == index) -1 else index) }

    private fun edit(change: (List<Bookmark>, Int) -> Pair<List<Bookmark>, Int>) {
        _state.update { s ->
            val (list, selected) = change(s.bookmarks, s.selected)
            if (list == s.bookmarks && selected == s.selected) s else s.copy(bookmarks = list, selected = selected, edited = true)
        }
        persist()
    }

    /** Adds a bookmark after the selected one (as its sibling), or at the end. */
    fun add(title: String, page: Int) = edit { list, sel ->
        PdfBookmarkTools.insertAfter(list, sel, Bookmark(title.trim(), page.coerceIn(0, maxOf(0, _state.value.pageCount - 1))))
    }

    /** A new title only: where the bookmark leads (a page, a web page, another file) is left as it was. */
    fun rename(index: Int, title: String) = edit { list, sel ->
        if (index !in list.indices) list to sel
        else list.toMutableList().also { it[index] = it[index].copy(title = title.trim()) } to sel
    }

    fun update(index: Int, title: String, page: Int) = edit { list, sel ->
        if (index !in list.indices) list to sel
        else list.toMutableList().also {
            // A new page drops the old height on the page: it belonged to the old page.
            val old = it[index]
            val target = page.coerceIn(0, maxOf(0, _state.value.pageCount - 1))
            it[index] = old.copy(title = title.trim(), page = target, top = if (target == old.page) old.top else null)
        } to sel
    }

    fun moveUp() = edit { list, sel -> PdfBookmarkTools.moveUp(list, sel) }
    fun moveDown() = edit { list, sel -> PdfBookmarkTools.moveDown(list, sel) }
    fun indent() = edit { list, sel -> PdfBookmarkTools.indent(list, sel) to sel }
    fun outdent() = edit { list, sel -> PdfBookmarkTools.outdent(list, sel) to sel }
    fun delete() = edit { list, sel -> PdfBookmarkTools.delete(list, sel) to -1 }
    /** A drag of the row at [index]: [rows] places up (negative) or down, then [indentSteps] levels deeper (negative: out). */
    fun drag(index: Int, rows: Int, indentSteps: Int) = edit { list, _ -> BookmarkDrag.apply(list, index, rows, indentSteps) }

    fun suggestHeadings() {
        val uri = _state.value.uri ?: return
        if (_state.value.suggesting) return
        _state.update { it.copy(suggesting = true) }
        job = viewModelScope.launch {
            // A cancelled search stops here too: taken for "none found", it opened an empty review in the next session.
            val found = try {
                PdfBookmarkTools.suggestHeadings(context, uri)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                emptyList<Bookmark>()
            }
            _state.update { if (it.uri == uri) it.copy(suggesting = false, suggestions = found) else it }
        }
    }

    fun dismissSuggestions() = _state.update { it.copy(suggestions = null) }

    /** Applies the headings kept in the review: in place of the list ([replace]) or after it. */
    fun applySuggestions(kept: List<Bookmark>, replace: Boolean) {
        _state.update { s ->
            val list = PdfBookmarkTools.normalise(if (replace) kept else s.bookmarks + kept)
            s.copy(bookmarks = list, suggestions = null, selected = -1, edited = true)
        }
        persist()
    }

    /**
     * Keeps the edits for a restart after process death. The saved state goes through a Binder transaction of at most
     * about 1 MB shared with the whole activity, so a long outline (a manual with thousands of bookmarks) put in it
     * crashed the app with TransactionTooLargeException when it went to the background (A10). An untouched list is not
     * saved at all (it is read from the PDF again); a short edited one stays in the saved state; a long one is written
     * to a file in the app's cache, off the main thread, and only the file's name is saved.
     */
    private fun persist() {
        val s = _state.value
        saved[KEY_EDITED] = s.edited
        val items = if (s.edited) s.bookmarks.map { b -> listOf(b.level, b.page, b.top ?: "", b.bold, b.italic, b.sourceIndex).joinToString("\t") } else emptyList()
        val titles = if (s.edited) s.bookmarks.map { it.title } else emptyList()
        if (items.sumOf { it.length } + titles.sumOf { it.length } <= SAVED_STATE_CHARS) {
            saved[KEY_ITEMS] = ArrayList(items)
            saved[KEY_TITLES] = ArrayList(titles)
            if (saved.remove<String>(KEY_FILE) != null) { spillJob?.cancel(); spillFile().delete() }
            return
        }
        saved.remove<ArrayList<String>>(KEY_ITEMS)
        saved.remove<ArrayList<String>>(KEY_TITLES)
        val file = spillFile()
        saved[KEY_FILE] = file.absolutePath
        spillJob?.cancel()
        spillJob = viewModelScope.launch(Dispatchers.IO) { runCatching { writeSpill(file, s.uri, items, titles) } }
    }

    private fun spillFile(): File = File(File(context.cacheDir, "bookmarks-edit").apply { mkdirs() }, "outline.bin")

    /**
     * The file starts with the PDF it belongs to (T55-10): the name is shared, so a file left by an earlier session
     * that was killed must never be read back as this PDF's edits.
     */
    private fun writeSpill(file: File, uri: Uri?, items: List<String>, titles: List<String>) {
        val temp = File(file.parentFile, file.name + ".part")
        DataOutputStream(temp.outputStream().buffered()).use { out ->
            out.writeInt(SPILL_MAGIC)
            out.writeUTF(uri?.toString().orEmpty())
            out.writeInt(items.size)
            items.forEachIndexed { i, item -> out.writeUTF(item); out.writeUTF(titles.getOrElse(i) { "" }) }
        }
        if (!temp.renameTo(file)) { file.delete(); temp.renameTo(file) }
    }

    /** The list in [file], or null when the file was written for another PDF (or before files named their PDF). */
    private fun readSpill(file: File, uri: Uri): List<Bookmark>? = DataInputStream(file.inputStream().buffered()).use { input ->
        if (input.readInt() != SPILL_MAGIC || input.readUTF() != uri.toString()) return@use null
        val count = input.readInt().coerceIn(0, 1_000_000)
        val items = ArrayList<String>(count)
        val titles = ArrayList<String>(count)
        repeat(count) { items += input.readUTF(); titles += input.readUTF() }
        decode(items, titles)
    }

    private fun decode(items: List<String>, titles: List<String>): List<Bookmark> = items.mapIndexedNotNull { i, s ->
        val p = s.split('\t')
        if (p.size < 6) return@mapIndexedNotNull null
        Bookmark(
            title = titles.getOrElse(i) { "" },
            page = p[1].toIntOrNull() ?: 0,
            level = p[0].toIntOrNull() ?: 0,
            top = p[2].toFloatOrNull(),
            bold = p[3].toBoolean(),
            italic = p[4].toBoolean(),
            sourceIndex = p[5].toIntOrNull() ?: -1
        )
    }

    private companion object {
        const val KEY_URI = "bookmarks_uri"
        const val KEY_ITEMS = "bookmarks_items"
        const val KEY_TITLES = "bookmarks_titles"
        const val KEY_EDITED = "bookmarks_edited"
        const val KEY_FILE = "bookmarks_file"
        /** First four bytes of a spill file that names its PDF; never a valid count, so older files are refused. */
        const val SPILL_MAGIC = -0x5350424C
        /** Larger edited lists go to a file: well under the Binder limit, which the whole activity's state shares. */
        const val SAVED_STATE_CHARS = 32_000
    }
}
