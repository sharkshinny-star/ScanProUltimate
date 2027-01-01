package com.example.scanpro.feature.tools.edit.doc

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import com.example.scanpro.imaging.PdfTextEditor
import com.example.scanpro.imaging.doc.DocParagraph
import com.example.scanpro.imaging.doc.DocRect
import com.example.scanpro.imaging.doc.DocRun
import com.example.scanpro.imaging.doc.RunStyle

/**
 * The one block being typed in (plan §3 "Field to model"): a text field over the block's text, paragraphs joined by a
 * new line. [RichText.edit] maps each change of the field's text back onto the block's styled runs, so the model
 * is always the field's text in the right styles (R3 types one style per run; formatting arrives in R4).
 */
internal class RichBlockState(val page: Int, val blockId: Int, text: String, selection: TextRange = TextRange(text.length)) {
    val field = TextFieldState(text, selection)

    /** A style chosen with nothing selected (Word's "typing style"): applies to what is typed at [pendingAt], until the cursor moves. */
    var pending: RunStyle? by mutableStateOf(null)
        private set
    var pendingAt: Int = -1
        private set

    fun setPending(style: RunStyle?, at: Int) { pending = style; pendingAt = at }

    /** The pending style while the cursor is still where it was chosen. */
    fun pendingAtCursor(): RunStyle? = pending?.takeIf { field.selection.collapsed && field.selection.start == pendingAt }

    /** Selection saved while the format bar's size field borrows focus, so Compose collapsing it on blur does not lose it. */
    var borrowedSelection: TextRange? by mutableStateOf(null)
        private set

    fun borrowSelection() { borrowedSelection = field.selection }

    fun restoreSelection() {
        borrowedSelection?.let { saved ->
            borrowedSelection = null
            field.edit { selection = saved.coerceIn(length) }
        }
    }

    fun clearBorrowedSelection() { borrowedSelection = null }

    /** Incremented when focus should return to this block's text field (e.g. after typing a font size). */
    var focusTick by mutableIntStateOf(0)
        private set

    fun requestFocus() { focusTick++ }
}

private fun TextRange.coerceIn(length: Int) = TextRange(start.coerceIn(0, length), end.coerceIn(0, length))

/** Text typed into a block, written back onto its paragraphs. Pure Kotlin: tested without a screen. */
internal object RichText {
    private class Chars(val text: String, val styles: List<RunStyle>, val links: List<String?>, val origin: IntArray)

    private fun flatten(paragraphs: List<DocParagraph>): Chars {
        val text = StringBuilder()
        val styles = ArrayList<RunStyle>()
        val links = ArrayList<String?>()
        val origin = ArrayList<Int>()
        paragraphs.forEachIndexed { i, p ->
            if (i > 0) {
                text.append('\n')
                styles += styles.lastOrNull() ?: RunStyle.PLAIN
                links += null
                origin += i - 1
            }
            for (r in p.runs) for (c in r.text) { text.append(c); styles += r.style; links += r.link; origin += i }
        }
        return Chars(text.toString(), styles, links, origin.toIntArray())
    }

    /**
     * [paragraphs] after their joined text ("\n" between paragraphs) became [newText]. The change is found as the common
     * start and end of the two texts; new letters take the style of the letter before them (or after, at the start);
     * a paragraph keeps its place, indents and spacing, and one split off by Enter starts like the one it came from,
     * with no extracted baseline. A paragraph whose text is unchanged is returned as the very same object.
     */
    fun edit(paragraphs: List<DocParagraph>, newText: String, insertStyle: RunStyle? = null, cursor: Int = -1): List<DocParagraph> {
        if (paragraphs.isEmpty()) {
            return if (newText.isEmpty()) paragraphs
            else newText.split('\n').map { DocParagraph(listOf(DocRun(it, RunStyle.PLAIN)), DocRect(0f, 0f, 0f, 0f)) }
        }
        val old = flatten(paragraphs)
        if (old.text == newText) return paragraphs
        var p = 0
        val max = minOf(old.text.length, newText.length)
        while (p < max && old.text[p] == newText[p]) p++
        var s = 0
        while (s < max - p && old.text[old.text.length - 1 - s] == newText[newText.length - 1 - s]) s++
        // Never cut between the two halves of an emoji (any letter written as a surrogate pair): they must stay in one run.
        if (p > 0 && old.text[p - 1].isHighSurrogate()) p--
        if (s > 0 && old.text[old.text.length - s].isLowSurrogate()) s--
        var delEnd = old.text.length - s
        var ins = newText.substring(p, newText.length - s)
        // An Enter (or a doubled letter) is the same text whichever of two equal places it went. The cursor says which it was:
        // what was typed ends there. Without a cursor an Enter goes to the end of the line before the empty ones.
        val grown = newText.length - old.text.length
        val typedAt = cursor - grown
        if (delEnd == p && grown > 0 && cursor in grown..newText.length && newText.startsWith(old.text.substring(0, typedAt)) && newText.endsWith(old.text.substring(typedAt)) &&
            !(typedAt in 1 until old.text.length && old.text[typedAt].isLowSurrogate())
        ) {
            p = typedAt; delEnd = typedAt; ins = newText.substring(typedAt, cursor)
        } else while (delEnd == p && p > 0 && ins.endsWith('\n') && newText[p - 1] == '\n') {
            ins = "\n" + ins.dropLast(1)
            p--; delEnd--
        }
        // Letters taken off are the ones where the cursor now is: of two alike the other took their place, and a letter kept
        // from a heading came back in the look of the text above it (F899).
        if (grown < 0 && cursor in 0..newText.length && old.text.getOrNull(typedAt)?.isLowSurrogate() != true &&
            old.text.startsWith(newText.substring(0, cursor)) && old.text.substring(typedAt) == newText.substring(cursor)
        ) {
            p = cursor; delEnd = typedAt; ins = ""
        }
        val n = newText.length
        val styles = ArrayList<RunStyle>(n)
        val links = ArrayList<String?>(n)
        val origin = IntArray(n)
        for (k in 0 until p) { styles += old.styles[k]; links += old.links[k]; origin[k] = old.origin[k] }
        val styleAt = insertStyle ?: typedStyle(old, p, delEnd) ?: paragraphs.first().runs.firstOrNull()?.style ?: RunStyle.PLAIN
        val linkAt = if (p > 0) old.links.getOrNull(p - 1) else null
        // At the very end that is the last paragraph, also when it is empty: a new last list item was given the marker and the
        // look of the item before it with the first letter typed (F950).
        val insOrigin = old.origin.getOrNull(p) ?: paragraphs.lastIndex
        val emptyLast = if (delEnd == old.text.length) insOrigin else paragraphs.lastIndex
        for (k in ins.indices) { styles += styleAt; links += linkAt; origin[p + k] = insOrigin }
        for (k in delEnd until old.text.length) { styles += old.styles[k]; links += old.links[k]; origin[styles.size - 1] = old.origin[k] }
        val used = HashSet<Int>()
        val out = ArrayList<DocParagraph>()
        val cameFrom = ArrayList<Int>()
        var start = 0
        while (start <= n) {
            val end = newText.indexOf('\n', start).let { if (it < 0) n else it }
            val from = if (n == 0) 0 else if (start == n) emptyLast else origin[start]
            val source = paragraphs[from.coerceIn(0, paragraphs.lastIndex)]
            val first = used.add(from)
            cameFrom += from.coerceIn(0, paragraphs.lastIndex)
            val text = newText.substring(start, end)
            if (first && text == source.text) out += source
            else {
                val runs = ArrayList<DocRun>()
                var k = start
                while (k < end) {
                    var j = k + 1
                    while (j < end && styles[j] == styles[k] && links[j] == links[k]) j++
                    runs += DocRun(newText.substring(k, j), styles[k], links[k])
                    k = j
                }
                if (runs.isEmpty()) runs += DocRun("", styles.getOrNull(start - 1) ?: source.runs.lastOrNull()?.style ?: RunStyle.PLAIN)
                out += if (first) source.copy(runs = runs)
                else source.unplaced().copy(runs = runs)
            }
            if (end >= n) break
            start = end + 1
        }
        return if (out.size != paragraphs.size) ListNumbers.after(paragraphs, out, cameFrom) else out
    }

    /**
     * The look of what is typed at [at] in place of the letters up to [end]: as the letter before it, or after it at the start.
     * Behind a raised or lowered letter ("m2", "15th") the text goes on as the words do, there being no button to end it with.
     */
    private fun typedStyle(old: Chars, at: Int, end: Int): RunStyle? {
        val before = old.styles.getOrNull(at - 1) ?: return old.styles.getOrNull(at)
        if (end > at || before.script == PdfTextEditor.Script.NONE || old.styles.getOrNull(at)?.script == before.script) return before
        val words = (at - 1 downTo 0).firstOrNull { old.styles[it].script == PdfTextEditor.Script.NONE } ?: (at until old.styles.size).firstOrNull { old.styles[it].script == PdfTextEditor.Script.NONE }
        return words?.let { old.styles[it] } ?: before
    }

    /** Where what changed from [old] to [new] ends in [new]: where the cursor goes after Undo or Redo (F923). Never inside an emoji. */
    fun changeEnd(old: String, new: String): Int {
        val max = minOf(old.length, new.length)
        var p = 0
        while (p < max && old[p] == new[p]) p++
        var s = 0
        while (s < max - p && old[old.length - 1 - s] == new[new.length - 1 - s]) s++
        val end = new.length - s
        return if (end in 1 until new.length && new[end - 1].isHighSurrogate() && new[end].isLowSurrogate()) end + 1 else end
    }

    /** True when typing [typed] starts a new Undo step: a word or paragraph boundary. */
    fun boundary(typed: String): Boolean = typed.any { it.isWhitespace() }
}
