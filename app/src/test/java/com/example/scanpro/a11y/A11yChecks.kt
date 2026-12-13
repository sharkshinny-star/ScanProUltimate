package com.example.scanpro.a11y

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.text.TextLayoutResult

/** One accessibility defect found in a semantics tree. */
internal data class A11yFinding(val rule: String, val where: String) {
    override fun toString() = "$rule: $where"
}

/**
 * Scans the merged semantics trees of everything on screen (the activity and every dialog) for what TalkBack and a
 * large font need (R132): a name for every control, a 48 dp touch target, text that is not cut off, nothing pushed off
 * the screen sideways, and at least one heading.
 */
internal object A11yChecks {
    private const val MIN_TARGET_DP = 48f

    fun findings(rule: ComposeTestRule, checkText: Boolean = false, requireHeading: Boolean = true): List<A11yFinding> {
        val out = ArrayList<A11yFinding>()
        val roots = rule.onAllNodes(isRoot()).fetchSemanticsNodes()
        var headings = 0
        for (root in roots) {
            val width = root.boundsInRoot.right
            walk(root, scrolledSideways = false) { node, sideways ->
                val config = node.config
                if (config.getOrNull(SemanticsProperties.Heading) != null) headings++
                if (config.getOrNull(SemanticsProperties.InvisibleToUser) != null) return@walk
                val clickable = config.contains(SemanticsActions.OnClick)
                if (clickable) {
                    if (label(node).isBlank()) out += A11yFinding("unlabelled control", describe(node))
                    val density = node.layoutInfo.density.density
                    val touch = node.touchBoundsInRoot
                    if (touch.width > 0f && touch.height > 0f && (touch.width < MIN_TARGET_DP * density - 1f || touch.height < MIN_TARGET_DP * density - 1f)) {
                        out += A11yFinding("target under 48 dp", "${describe(node)} (${(touch.width / density).toInt()} x ${(touch.height / density).toInt()} dp)")
                    }
                }
                if (!sideways && node.boundsInRoot.right > width + 2f && node.boundsInRoot.left < width) {
                    out += A11yFinding("pushed off the screen sideways", describe(node))
                }
                if (checkText && config.contains(SemanticsActions.GetTextLayoutResult)) {
                    val results = ArrayList<TextLayoutResult>()
                    config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
                    val layout = results.firstOrNull()
                    // Text that wants to wrap in full (no line limit) but whose box is too small for it. A single line
                    // that ends in an ellipsis by design (a title with maxLines) is not counted here.
                    // Width is judged by the lines themselves (F545): didOverflowWidth is also true for text in a
                    // horizontally scrolling row (chips, tabs), laid out against a very wide limit and then given its
                    // own width, although every glyph is inside the box.
                    if (layout != null && node.boundsInRoot.width > 0f && layout.layoutInput.maxLines == Int.MAX_VALUE &&
                        (layout.didOverflowHeight || linesStickOut(layout))
                    ) out += A11yFinding("text cut off", describe(node))
                }
            }
        }
        if (requireHeading && headings == 0) out += A11yFinding("no heading", "the screen has no node marked as a heading")
        return out.distinct()
    }

    /**
     * Focus order (R277): the clickable nodes in the order the semantics tree lists them (what a keyboard or switch user
     * and TalkBack's linear navigation start from) against the order they are drawn in (rows top to bottom, then
     * left to right; the raised Scan button may overlap the content above it by up to the tolerance). Returns the labels in tree order when the two differ by more than a [rowTolerancePx] row, else empty.
     */
    fun focusOrderDiffers(rule: ComposeTestRule, rowTolerancePx: Float = 64f): List<String> {
        val out = ArrayList<String>()
        for (root in rule.onAllNodes(isRoot()).fetchSemanticsNodes()) {
            val treeOrder = ArrayList<SemanticsNode>()
            fun visit(n: SemanticsNode) {
                val group = n.config.getOrNull(SemanticsProperties.IsTraversalGroup) == true
                if (n.config.getOrNull(SemanticsProperties.InvisibleToUser) == null && n.boundsInRoot.width > 0f &&
                    (group && n.parent != null || n.config.contains(SemanticsActions.OnClick))
                ) treeOrder += n
                // A traversal group is read as one unit (a card and its menu before the next card): compared as a whole.
                if (group && n.parent != null) return
                // Siblings are visited by traversalIndex first (a stable sort keeps placement order for equal indices).
                n.children.sortedBy { it.config.getOrNull(SemanticsProperties.TraversalIndex) ?: 0f }.forEach(::visit)
            }
            visit(root)
            // A node that starts a row below the previous one by more than the tolerance must not come earlier in the tree.
            for (i in 1 until treeOrder.size) {
                val a = treeOrder[i - 1].boundsInRoot
                val b = treeOrder[i].boundsInRoot
                if (b.top < a.top - rowTolerancePx) {
                    out += "${describeBasic(treeOrder[i])} comes after ${describeBasic(treeOrder[i - 1])} but is drawn above it"
                }
            }
        }
        return out
    }

    private fun walk(node: SemanticsNode, scrolledSideways: Boolean, visit: (SemanticsNode, Boolean) -> Unit) {
        val sideways = scrolledSideways || node.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange) != null
        visit(node, sideways)
        node.children.forEach { walk(it, sideways, visit) }
    }

    /** What a screen reader would say for the node: its description, else its text. */
    private fun label(node: SemanticsNode): String {
        val config = node.config
        val description = config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ").orEmpty()
        if (description.isNotBlank()) return description
        val text = config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }.orEmpty()
        if (text.isNotBlank()) return text
        // A text field that holds words reads them out.
        return config.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty()
    }

    private fun describe(node: SemanticsNode): String {
        val density = node.layoutInfo.density.density
        val size = "${(node.boundsInRoot.width / density).toInt()}x${(node.boundsInRoot.height / density).toInt()}dp"
        val keys = node.config.map { it.key.name }.filter { it != "OnClick" }.joinToString(",")
        val near = node.parent?.children?.map { it.config.getOrNull(SemanticsProperties.Text)?.joinToString { t -> t.text } ?: "" }?.filter { it.isNotBlank() }?.take(3)?.joinToString("|").orEmpty()
        return describeBasic(node) + " $size {$keys} near<$near>"
    }

    private fun describeBasic(node: SemanticsNode): String {
        val role = node.config.getOrNull(SemanticsProperties.Role)?.let(Role::toString).orEmpty()
        val tag = node.config.getOrNull(SemanticsProperties.TestTag).orEmpty()
        val text = label(node).take(40)
        return "[$role${if (tag.isNotEmpty()) " #$tag" else ""}] \"$text\" at ${node.boundsInRoot.left.toInt()},${node.boundsInRoot.top.toInt()}"
    }
}

/**
 * True when the text's lines are wider than the text's own box. Measured as the span from the leftmost line start to
 * the rightmost line end, not against line positions: centred text in a wrap-content box reports its lines as if
 * centred in the wider layout limit (an "Unlock" label at 218..484 px in a 267 px box), yet draws in full.
 */
internal fun linesStickOut(layout: TextLayoutResult): Boolean {
    if (layout.lineCount == 0) return false
    val left = (0 until layout.lineCount).minOf { layout.getLineLeft(it) }
    val right = (0 until layout.lineCount).maxOf { layout.getLineRight(it) }
    return right - left > layout.size.width + 1f
}
