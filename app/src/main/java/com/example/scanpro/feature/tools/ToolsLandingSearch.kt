package com.example.scanpro.feature.tools

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import com.example.scanpro.core.designsystem.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import android.content.res.Resources
import androidx.compose.ui.platform.LocalResources

internal class SearchHit(val tool: PdfToolCard, val sectionTitle: Int)

private val WORD_BREAK = Regex("[^\\p{L}\\p{M}\\p{N}]+")

/**
 * Whether a typed [word] starts one of the words of [text]. Matching anywhere inside a word made "word" find
 * Protect and Unlock ("pass**word**"); a word start still finds "smaller" from "smal" and "password" from "pass".
 */
internal fun toolSearchMatches(word: String, text: String): Boolean =
    text.split(WORD_BREAK).any { it.startsWith(word) }

private val SPACES_REGEX = Regex("\\s+")

/** One tool's searchable text, lower case: its [name] (title and label) and the [rest] (section and keywords). */
internal class ToolSearchText(val name: String, val rest: String)

/**
 * Words that say nothing about the tool. People type phrases ("combine photos into pdf", "how to compress"), and with
 * every word required one filler word used to leave no result at all (E10). "pdf" counts as filler only next to other
 * words: almost every tool works on a PDF.
 */
private val SEARCH_FILLER = setOf(
    "a", "an", "the", "to", "into", "in", "on", "of", "for", "from", "with", "and", "or", "my", "me", "i", "it", "this",
    "that", "how", "do", "can", "want", "make", "file", "files", "pdf", "pdfs", "please"
)

/**
 * The indices of [texts] that match the typed [words], best first (E10). Filler words are dropped. Tools whose name holds
 * every word come first, then tools whose name, section or keywords hold every word. Within each, tools that hold a
 * typed word whole come before those where it only starts a longer word ("word" puts Office to PDF before the
 * "words" of Edit PDF). When nothing holds every word, the tools that match the most words are offered instead of an
 * empty list.
 */
internal fun rankToolSearch(words: List<String>, texts: List<ToolSearchText>, strict: Boolean = false): List<Int> {
    val meaningful = words.filter { it !in SEARCH_FILLER }.ifEmpty { words }
    if (meaningful.isEmpty()) return emptyList()
    fun inName(word: String, t: ToolSearchText) = toolSearchMatches(word, t.name)
    fun anywhere(word: String, t: ToolSearchText) = toolSearchMatches(word, t.name) || toolSearchMatches(word, t.rest)
    fun whole(word: String, t: ToolSearchText) = (t.name.split(WORD_BREAK) + t.rest.split(WORD_BREAK)).any { it == word }
    val full = texts.indices.mapNotNull { i ->
        val t = texts[i]
        val partial = meaningful.count { !whole(it, t) }
        when {
            meaningful.all { inName(it, t) } -> Triple(0, partial, i)
            meaningful.all { anywhere(it, t) } -> Triple(1, partial, i)
            else -> null
        }
    }.sortedWith(compareBy({ it.first }, { it.second })).map { it.third }
    // [strict] (the app-wide search): no "closest" tools when none holds every word; the words are probably a file's.
    if (full.isNotEmpty() || strict) return full
    return texts.indices
        .map { i -> i to meaningful.count { anywhere(it, texts[i]) } }
        .filter { it.second > 0 }
        .sortedByDescending { it.second }
        .map { it.first }
}

/** Every tool whose name, category or keywords contain every word typed; best (name-first) matches first. */
@Composable
internal fun rememberSearchHits(query: String): List<SearchHit> {
    val resources = LocalResources.current
    return remember(query, resources) { searchTools(query, resources) }
}

/** The search itself: every tool of both tabs, Advanced and the search-only ones included, under its own name. */
internal fun searchTools(query: String, resources: Resources): List<SearchHit> {
    run {
        val words = query.trim().lowercase().split(SPACES_REGEX).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        val all = TOOL_SECTIONS.flatMap { section -> section.tools.map { SearchHit(it, section.title) } } +
            SearchHit(VIEWER_TOOL, R.string.tools_section_convert)
        val texts = all.map { hit ->
            ToolSearchText(
                name = resources.getString(hit.tool.title).lowercase() + " " + resources.getString(hit.tool.label).lowercase(),
                rest = resources.getString(hit.sectionTitle).lowercase() + " " + TOOL_KEYWORDS[hit.tool.id].orEmpty()
            )
        }
        return rankToolSearch(words, texts).map { all[it] }
    }
}

/** The search box that heads the landing: filled, pill-shaped, and quiet until it is used. */
@Composable
internal fun ToolSearchField(query: String, onQueryChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val focus = LocalFocusManager.current
    TextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier.widthIn(max = 488.dp).fillMaxWidth(),
        singleLine = true,
        shape = RoundedCornerShape(28.dp),
        placeholder = { Text(stringResource(R.string.tools_search_placeholder)) },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.tools_search_clear))
                }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent
        )
    )
}

/** All / Edit / Convert / Secure / Image Tools: one tap narrows the landing to a single short list. */
@Composable
internal fun ToolCategoryChips(selected: String, onSelect: (String) -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FilterChip(border = null, selected = selected == ALL_CATEGORIES, onClick = { onSelect(ALL_CATEGORIES) }, label = { Text(stringResource(R.string.tools_category_all)) })
        TOOL_SECTIONS.filter { it.id != IMAGE_SECTION_ID && it.tiles.isNotEmpty() }.forEach { section ->
            FilterChip(border = null, selected = selected == section.id, onClick = { onSelect(section.id) }, label = { Text(stringResource(section.title)) })
        }
    }
}

internal const val ALL_CATEGORIES = "all"
