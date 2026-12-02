package com.example.scanpro.feature.tools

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

    init {
        saved.get<Uri>(KEY_URI)?.let { uri ->
            val restored = decode(saved.get<ArrayList<String>>(KEY_ITEMS).orEmpty(), saved.get<ArrayList<String>>(KEY_TITLES).orEmpty())
            _state.value = BookmarksUiState(uri = uri, bookmarks = restored, edited = saved.get<Boolean>(KEY_EDITED) ?: false, loading = true)
            load(uri, keepList = true)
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

    private fun persist() {
        val s = _state.value
        saved[KEY_ITEMS] = ArrayList(s.bookmarks.map { b -> listOf(b.level, b.page, b.top ?: "", b.bold, b.italic, b.sourceIndex).joinToString("\t") })
        saved[KEY_TITLES] = ArrayList(s.bookmarks.map { it.title })
        saved[KEY_EDITED] = s.edited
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
    }
}
