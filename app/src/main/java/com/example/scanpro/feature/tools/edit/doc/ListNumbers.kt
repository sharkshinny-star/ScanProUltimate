package com.example.scanpro.feature.tools.edit.doc

import com.example.scanpro.imaging.PdfTextEditor.ListStyle
import com.example.scanpro.imaging.doc.DocParagraph

/**
 * The numbers and letters of a page's lists after a paragraph was added, taken out or made an item (F950). A list goes
 * on as it is printed: Enter in "c." gives "d." and the items after it move on; "(ii)", "B)" and "2.3" count in their own
 * way; a list that starts at 5 still does. Lines between two items (a wrapped line, a note) do not start the count again.
 */
internal object ListNumbers {
    private enum class Kind { NUMBER, LETTER, ROMAN }

    /** A marker taken apart: "(ii)" is [before] "(", Roman 2 and [after] ")"; "2.3." is "2.", 3 and ".". */
    private data class Form(val before: String, val kind: Kind, val upper: Boolean, val after: String)
    private data class Mark(val form: Form, val value: Int)

    private val MARKER = Regex("""^(\(?(?:\d{1,3}\.)*)(\d{1,3}|[a-z]{1,5}|[A-Z]{1,5})([.)]?)$""")
    private val PLAIN = Form("", Kind.NUMBER, false, ".")
    private const val ROMAN_DIGITS = "ivxlcdm"

    private fun write(m: Mark): String {
        val f = m.form
        val text = when (f.kind) { Kind.NUMBER -> m.value.toString(); Kind.LETTER -> letters(m.value); Kind.ROMAN -> roman(m.value) }
        return f.before + (if (f.upper) text.uppercase() else text) + f.after
    }

    /** 1 is "a", 26 "z", 27 "aa", as word processors count. */
    private fun letters(n: Int): String = ('a' + (n - 1) % 26).toString().repeat((n - 1) / 26 + 1)

    private fun roman(n: Int): String {
        val parts = listOf(1000 to "m", 900 to "cm", 500 to "d", 400 to "cd", 100 to "c", 90 to "xc", 50 to "l", 40 to "xl", 10 to "x", 9 to "ix", 5 to "v", 4 to "iv", 1 to "i")
        var left = n
        return buildString { for ((value, text) in parts) while (left >= value) { append(text); left -= value } }
    }

    /** What [marker] can stand for: "i." is the first of a Roman list or the ninth of a lettered one. */
    private fun read(marker: String): List<Mark> {
        val (before, text, after) = MARKER.find(marker.trim())?.destructured ?: return emptyList()
        if (text[0].isDigit()) return listOf(Mark(Form(before, Kind.NUMBER, false, after), text.toInt()))
        val upper = text[0].isUpperCase()
        val low = text.lowercase()
        val out = ArrayList<Mark>()
        if (low.all { it == low[0] }) out += Mark(Form(before, Kind.LETTER, upper, after), (low.length - 1) * 26 + (low[0] - 'a') + 1)
        if (low.all { it in ROMAN_DIGITS }) (1..399).firstOrNull { roman(it) == low }?.let { out += Mark(Form(before, Kind.ROMAN, upper, after), it) }
        return out
    }

    private class Series(val form: Form, val start: Int) { var last = start }

    /** The list each paragraph of [paragraphs] belongs to: an item goes on with the last list whose next marker it has. */
    private fun series(paragraphs: List<DocParagraph>): List<Series?> {
        val open = HashMap<Form, Series>()
        val marks = paragraphs.map { if (it.list == ListStyle.NUMBER) read(it.listMarker) else emptyList() }
        return marks.mapIndexed { i, can ->
            if (can.isEmpty()) return@mapIndexed null
            can.firstOrNull { m -> open[m.form]?.last == m.value - 1 }?.let { m -> return@mapIndexed open.getValue(m.form).also { it.last = m.value } }
            // A new list. A letter that is also a Roman number: what comes next decides, else "i" is Roman and the rest letters.
            val next = marks.drop(i + 1).firstOrNull { it.isNotEmpty() }.orEmpty()
            val m = can.firstOrNull { c -> next.any { it.form == c.form && it.value == c.value + 1 } }
                ?: can.firstOrNull { it.form.kind == Kind.ROMAN && it.value == 1 } ?: can.first()
            Series(m.form, m.value).also { open[m.form] = it }
        }
    }

    /**
     * [now], its numbered items counted again. [origin] gives for each the paragraph of [before] it was, or was split off from.
     * An item with no marker yet joins the numbered item just above it (or below it), else it starts a list at 1.
     */
    fun after(before: List<DocParagraph>, now: List<DocParagraph>, origin: List<Int>): List<DocParagraph> {
        if (now.none { it.list == ListStyle.NUMBER }) return now
        val was = series(before)
        val lists = arrayOfNulls<Series>(now.size)
        for ((i, p) in now.withIndex()) if (p.list == ListStyle.NUMBER && p.listMarker.isNotEmpty()) lists[i] = was.getOrNull(origin[i])
        for ((i, p) in now.withIndex()) if (p.list == ListStyle.NUMBER && p.listMarker.isEmpty() && lists[i] == null) {
            val above = lists.getOrNull(i - 1)
            // Items made together from here on, up to one that is numbered already.
            var end = i
            while (end < now.size && now[end].list == ListStyle.NUMBER && lists[end] == null && now[end].listMarker.isEmpty()) end++
            val series = above ?: lists.getOrNull(end)?.takeIf { end < now.size } ?: Series(PLAIN, 1)
            for (k in i until end) lists[k] = series
        }
        val counts = java.util.IdentityHashMap<Series, Int>()
        return now.mapIndexed { i, p ->
            val s = lists[i] ?: return@mapIndexed p
            val value = counts[s]?.plus(1) ?: s.start
            counts[s] = value
            val marker = write(Mark(s.form, value))
            if (marker == p.listMarker) p else p.copy(listMarker = marker)
        }
    }

    /** [now] is [before] with some paragraphs changed in place. */
    fun after(before: List<DocParagraph>, now: List<DocParagraph>): List<DocParagraph> = after(before, now, now.indices.toList())
}
