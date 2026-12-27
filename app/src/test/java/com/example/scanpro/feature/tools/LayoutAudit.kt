package com.example.scanpro.feature.tools

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.text.TextLayoutResult

/**
 * Checks the layout of whatever [rule] shows, on any screen, and lists every defect in words. What it looks for:
 *
 * - choice cards and chips that share a row are equally tall, start at the same height and have equal gaps (1 dp);
 * - no text is cut, ellipsised or broken in the middle of a word ([mayShorten] names the texts that may be, e.g. a
 *   file's name);
 * - no text lies over another text or over a control it does not belong to;
 * - everything is inside the screen's width, unless it sits in a row that scrolls sideways;
 * - every target can be touched on at least 48 dp;
 * - a page that goes on below its bar says so ([moreBelowFade]), and at its end the last line clears the bar.
 */
internal class LayoutAudit(private val rule: ComposeTestRule, private val mayShorten: (String) -> Boolean = { false }) {
    private val density get() = rule.density.density

    private fun SemanticsNode.box(): Rect = positionInRoot.let { Rect(it.x / density, it.y / density, (it.x + size.width) / density, (it.y + size.height) / density) }
    private fun SemanticsNode.visible(): Rect = boundsInRoot.let { Rect(it.left / density, it.top / density, it.right / density, it.bottom / density) }

    private fun SemanticsNode.flat(): List<SemanticsNode> = listOf(this) + children.flatMap { it.flat() }
    private fun SemanticsNode.up(): Sequence<SemanticsNode> = generateSequence(parent) { it.parent }

    private fun SemanticsNode.words(): String = flat().flatMap { node ->
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
    }.distinct().joinToString(" / ").take(70).ifEmpty { "(no text)" }

    private val SemanticsNode.clickable get() = config.getOrNull(SemanticsActions.OnClick) != null
    private val SemanticsNode.isField get() = config.getOrNull(SemanticsActions.SetText) != null
    private val SemanticsNode.isChoice get() = clickable && (config.getOrNull(SemanticsProperties.Selected) != null || config.getOrNull(SemanticsProperties.Role) in setOf(Role.RadioButton, Role.Checkbox, Role.Tab))

    private fun roots() = rule.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes()

    /** Every defect of the screen as it stands; empty when it is in order. */
    fun defects(): List<String> {
        rule.waitForIdle()
        return roots().flatMap { root ->
            val nodes = root.flat()
            val width = root.size.width / density
            rows(nodes) + texts(nodes, root.size.width) + overlaps(nodes) + inside(nodes, width) + targets(nodes) + moreBelow(nodes, root.size.height / density)
        }.distinct()
    }

    private fun rows(nodes: List<SemanticsNode>): List<String> {
        val found = mutableListOf<String>()
        nodes.filter { it.isChoice && it.size.height > 0 }.groupBy { n -> n.up().firstOrNull { p -> p.children.size > 1 }?.id }.values.forEach { group ->
            var rest = group.sortedBy { it.box().top }
            while (rest.isNotEmpty()) {
                val first = rest.first().box()
                val row = rest.filter { val b = it.box(); minOf(first.bottom, b.bottom) - maxOf(first.top, b.top) > minOf(first.height, b.height) / 2 }.sortedBy { it.box().left }
                rest = rest - row.toSet()
                if (row.size < 2) continue
                val boxes = row.map { it.box() }
                val name = row.joinToString(" | ") { it.words() }
                if (boxes.maxOf { it.height } - boxes.minOf { it.height } > 1f) found += "row of unequal heights ${boxes.map { it.height.toInt() }}: $name"
                if (boxes.maxOf { it.top } - boxes.minOf { it.top } > 1f) found += "row not in line ${boxes.map { it.top.toInt() }}: $name"
                val gaps = boxes.zipWithNext { a, b -> b.left - a.right }
                if (gaps.maxOf { it } - gaps.minOf { it } > 1f) found += "unequal gaps ${gaps.map { it.toInt() }}: $name"
            }
        }
        return found
    }

    private fun texts(nodes: List<SemanticsNode>, whole: Int): List<String> = nodes.flatMap { node ->
        if (node.isField || node.up().any { it.isField }) return@flatMap emptyList()
        val results = mutableListOf<TextLayoutResult>()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        val layout = results.firstOrNull() ?: return@flatMap emptyList()
        val text = layout.layoutInput.text.text
        val found = mutableListOf<String>()
        if (!mayShorten(text)) {
            // Not didOverflowWidth: the result read here is laid out at the width on offer, wider than the text's own box.
            val lines = 0 until layout.lineCount
            val cut = lines.any { layout.isLineEllipsized(it) } || layout.multiParagraph.didExceedMaxLines ||
                layout.multiParagraph.height > layout.size.height + 1.5f || lines.any { layout.getLineRight(it) - layout.getLineLeft(it) > layout.size.width + 1.5f }
            if (cut) found += "text cut: \"${text.take(80)}\""
        }
        for (line in 0 until layout.lineCount - 1) {
            val end = layout.getLineEnd(line)
            if (end in 1 until text.length && text[end - 1].inWord && text[end].inWord && !mayShorten(text) && avoidable(text, end, layout.size.width, whole)) {
                found += "word broken: \"${text.take(60)}\" at \"${text.substring(maxOf(0, end - 6), end)}-${text.substring(end, minOf(text.length, end + 6))}\""
            }
        }
        // Cut by a parent that is too small for it: what is missing on screen although no scrolling page hides it.
        val scrolls = node.up().any { it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null || it.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange) != null }
        if (!scrolls && text.isNotBlank()) {
            val all = node.box()
            val seen = node.visible()
            if (all.height - seen.height > 1.5f || all.width - seen.width > 1.5f) found += "text hidden by its frame ${all.width.toInt()}x${all.height.toInt()} shows ${seen.width.toInt()}x${seen.height.toInt()}: \"${text.take(60)}\""
        }
        found
    }

    /**
     * A word broken over two lines is a fault, but not when nothing could keep it whole: some words of Tamil and its
     * neighbours are wider than any column of a phone in the largest text. Then only a column under 45 % of the
     * screen's width is one (its neighbour should have stood under it).
     */
    private fun avoidable(text: String, at: Int, column: Int, window: Int): Boolean {
        val word = text.substring(0, at).takeLastWhile { it.inWord } + text.substring(at).takeWhile { it.inWord }
        return rule.density.fontScale <= 1.3f || word.all { it.code < 0x250 } || column < window * 0.45f
    }

    private val Char.inWord get() = isLetterOrDigit() || category in setOf(CharCategory.NON_SPACING_MARK, CharCategory.COMBINING_SPACING_MARK)

    private fun overlaps(nodes: List<SemanticsNode>): List<String> {
        val found = mutableListOf<String>()
        fun SemanticsNode.isText() = config.getOrNull(SemanticsProperties.Text)?.any { it.text.isNotBlank() } == true
        // The dimmed area behind a sheet is one big button over the whole window: not a thing that lies in the way.
        val whole = nodes.first().box()
        fun SemanticsNode.isScrim() = clickable && !isText() && box().let { it.width >= whole.width * 0.95f && it.height >= whole.height * 0.95f }
        val shown = nodes.filterNot { it.isScrim() }.filter { (it.isText() || it.clickable) && it.visible().let { b -> b.width > 1f && b.height > 1f } }
        shown.forEachIndexed { i, a ->
            shown.drop(i + 1).forEach { b ->
                if (!a.isText() && !b.isText()) return@forEach
                if (a.up().any { it.id == b.id } || b.up().any { it.id == a.id }) return@forEach
                val x = a.visible().intersect(b.visible())
                // A field's label stands on its edge, half its line above it; only the empty top of that line meets the text above.
                val slack = if (a.isField || b.isField || a.up().any { it.isField } || b.up().any { it.isField }) 8f * rule.density.fontScale else 2f
                if (x.width > 2f && x.height > slack) found += "overlap ${x.width.toInt()}x${x.height.toInt()}: \"${a.words()}\" and \"${b.words()}\""
            }
        }
        return found
    }

    private fun inside(nodes: List<SemanticsNode>, width: Float): List<String> = nodes.filter { node ->
        (node.clickable || node.config.getOrNull(SemanticsProperties.Text) != null) && node.size.width > 0 &&
            node.up().none { it.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange) != null } &&
            node.box().let { it.left < -0.5f || it.right > width + 0.5f }
    }.map { "outside the width ${it.box().left.toInt()}..${it.box().right.toInt()}: ${it.words()}" }

    private fun targets(nodes: List<SemanticsNode>): List<String> = nodes.filter { it.clickable && it.size.height > 0 && it.size.width > 0 }.mapNotNull { node ->
        val touch = node.touchBoundsInRoot
        val whole = node.box()
        val clipped = node.visible().let { whole.height - it.height > 0.5f || whole.width - it.width > 0.5f }
        when {
            !clipped && (touch.height / density < 47.5f || touch.width / density < 47.5f) ->
                "target ${(touch.width / density).toInt()}x${(touch.height / density).toInt()} dp: ${node.words()}"
            else -> null
        }
    }

    private fun moreBelow(nodes: List<SemanticsNode>, height: Float): List<String> = nodes.mapNotNull { node ->
        val range = node.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) ?: return@mapNotNull null
        val more = range.maxValue() - range.value() > 1f
        // A list that runs to the foot of the screen is cut by the screen itself, which everybody reads as "scroll".
        val aboveABar = node.box().bottom < height - 40f
        if (more && aboveABar && node.config.getOrNull(MoreBelowKey) != true) "goes on below its edge without a sign: starts with ${node.words()}" else null
    }

    /** Scrolls every page on screen to its end and checks that its last line stands clear of what is below. */
    fun endDefects(): List<String> {
        fun pages() = roots().flatMap { it.flat() }.filter { it.config.getOrNull(MoreBelowKey) != null }
        // Again while there is more: pictures read in the background can make a page longer after it was scrolled.
        for (round in 0 until 20) {
            pages().forEach { page -> rule.runOnUiThread { page.config.getOrNull(SemanticsActions.ScrollBy)?.action?.invoke(0f, 100_000f) } }
            rule.waitForIdle()
            if (pages().none { it.config.getOrNull(MoreBelowKey) == true }) break
            Thread.sleep(50)
        }
        return pages().mapNotNull { page ->
            // A list keeps what it has scrolled away among its nodes, where it last stood: for a list only the sign counts.
            val list = page.config.getOrNull(SemanticsActions.ScrollToIndex) != null
            if (list && page.config.getOrNull(MoreBelowKey) != true) return@mapNotNull null
            val last = page.flat().drop(1).filter { it.box().top < page.box().bottom }.filter { it.clickable || it.config.getOrNull(SemanticsProperties.Text) != null }.maxByOrNull { it.box().bottom } ?: return@mapNotNull null
            val room = page.box().bottom - last.box().bottom
            if (page.config.getOrNull(MoreBelowKey) == true) "still more below after scrolling to the end" else if (room < 7.5f) "last line ${room.toInt()} dp from the bar: ${last.words()}" else null
        }
    }
}
