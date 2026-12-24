// Book-fold scenes (group `f_`, run with `fold`): the guard for Document mode's cut at an open book's fold (`BookFoldCut`).
// `f_keep_` scenes are flat pages (or two sheets) with something a fold could be taken for: nothing may be cut off, and the
// truth is the whole page. `f_cut_` scenes are an open book seen over one page with a strip of the facing page: the truth is
// the page that was meant. Each scene also has its "whole" outline (`foldWholes`): what an outline looks like before the
// cut (the page for `f_keep_`, the page and the strip for `f_cut_`), on which the bench calls the finder directly, so the
// rule is checked even where the detector's own outline never takes the strip in.
import java.awt.*
import java.awt.geom.Path2D

private val INK = Color(42, 42, 48)
private val PAPER = Color(244, 243, 238)

private fun mix(a: P, b: P, t: Double) = P(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
/** A point of the quad [q] (TL, TR, BR, BL): [u] across from its left side, [v] down from its top. */
private fun inQuad(q: List<P>, u: Double, v: Double) = mix(mix(q[0], q[1], u), mix(q[3], q[2], u), v)
private fun part(q: List<P>, u0: Double, u1: Double, v0: Double = 0.0, v1: Double = 1.0) = listOf(inQuad(q, u0, v0), inQuad(q, u1, v0), inQuad(q, u1, v1), inQuad(q, u0, v1))
private fun fill(g: Graphics2D, q: List<P>, paint: Paint) { g.paint = paint; g.fill(path(q)) }
private fun stroke(g: Graphics2D, a: P, b: P, colour: Color, width: Float) {
    g.color = colour; g.stroke = BasicStroke(width); g.drawLine(a.x.toInt(), a.y.toInt(), b.x.toInt(), b.y.toInt())
}

/** Lines of words (bars with gaps) between [u0] and [u1] of the quad, ragged at the end; [seed] varies their lengths. */
private fun words(g: Graphics2D, q: List<P>, u0: Double, u1: Double, v0: Double = 0.07, v1: Double = 0.94, lines: Int = 22, seed: Int = 1, colour: Color = INK) {
    g.color = colour
    for (r in 0 until lines) {
        val v = v0 + (v1 - v0) * r / (lines - 1)
        val end = u0 + (u1 - u0) * (0.62 + ((r * 37 + seed * 11) % 38) / 100.0)
        var u = u0; var w = 0
        while (u < end) {
            val len = (u1 - u0) * (0.06 + ((r * 13 + w * 29 + seed * 7) % 9) / 100.0)
            val a = inQuad(q, u, v); val b = inQuad(q, minOf(end, u + len), v)
            g.stroke = BasicStroke(7f); g.drawLine(a.x.toInt(), a.y.toInt(), b.x.toInt(), b.y.toInt())
            u += len + (u1 - u0) * 0.025; w++
        }
    }
}

/** A flat sheet [q] with [draw] printed on it. */
private fun sheet(q: List<P>, colour: Color = PAPER, draw: (Graphics2D) -> Unit = {}): (Graphics2D) -> Unit = { g ->
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
    // A soft drop shadow, as under the bench's other pages.
    fill(g, q.map { P(it.x + 5, it.y + 7) }, Color(0, 0, 0, 70))
    fill(g, q, colour); draw(g)
}

/**
 * An open book seen over one page. [page] is the page that is meant; the facing page shows as a strip [strip] px wide
 * on its left (or right) side. As in the photos the rule was made from (DocScanner dev D21 and D22): the strip rises
 * out of the gutter, so its paper is dark at the fold and brightens away from it; its outer edge is nearer the camera,
 * so its top and bottom edges leave the line of the page's edges by [lift] px; the fold itself is a thin dark line; the
 * strip carries the ends of the facing page's lines, and the page's own text starts a margin away from the fold.
 * [offFrame]: the strip runs out of the frame (the frame cuts the facing page off), and only its shaded part is seen.
 */
fun openBook(page: List<P>, left: Boolean, strip: Double, lift: Double, offFrame: Boolean = false): (Graphics2D) -> Unit = { g ->
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
    val foldTop = if (left) page[0] else page[1]; val foldBottom = if (left) page[3] else page[2]
    val farTop = if (left) page[1] else page[0]; val farBottom = if (left) page[2] else page[3]
    fun beyond(fold: P, far: P, by: Double): P { val d = Math.hypot(fold.x - far.x, fold.y - far.y); return P(fold.x + (fold.x - far.x) / d * by, fold.y + (fold.y - far.y) / d * by) }
    val outerTop = beyond(foldTop, farTop, strip).let { P(it.x, it.y - lift) }
    val outerBottom = beyond(foldBottom, farBottom, strip).let { P(it.x, it.y + lift) }
    val stripQuad = if (left) listOf(outerTop, foldTop, foldBottom, outerBottom) else listOf(foldTop, outerTop, outerBottom, foldBottom)
    fill(g, stripQuad.map { P(it.x + 5, it.y + 8) }, Color(0, 0, 0, 60)); fill(g, page.map { P(it.x + 5, it.y + 8) }, Color(0, 0, 0, 60))
    // The strip: dark in the gutter, brightening away from the fold. Off the frame only the first, darker part is in the picture.
    val foldX = ((foldTop.x + foldBottom.x) / 2).toFloat(); val outerX = ((outerTop.x + outerBottom.x) / 2).toFloat()
    val reach = if (offFrame) (outerX - foldX) * 1.9f else (outerX - foldX) * 0.72f
    g.paint = LinearGradientPaint(foldX, 0f, foldX + reach, 0f, floatArrayOf(0f, 0.15f, 1f), arrayOf(if (offFrame) Color(172, 171, 167) else Color(150, 149, 145), if (offFrame) Color(184, 183, 179) else Color(164, 163, 159), PAPER))
    g.fill(path(stripQuad))
    // The ends of the facing page's lines: on the outer part of the strip, stopping short of the fold.
    val (s0, s1) = if (left) 0.0 to 0.62 else 0.38 to 1.0
    g.color = INK
    for (r in 0 until 20) {
        if (r % 7 == 5) continue
        val v = 0.08 + 0.84 * r / 19
        val cut = 0.1 + ((r * 31) % 40) / 100.0
        val a = inQuad(stripQuad, if (left) s0 else s0 + (s1 - s0) * cut, v); val b = inQuad(stripQuad, if (left) s1 - (s1 - s0) * cut else s1, v)
        g.stroke = BasicStroke(7f); g.drawLine(a.x.toInt(), a.y.toInt(), b.x.toInt(), b.y.toInt())
    }
    // The page that is meant, a little shaded next to the fold, its text a margin away from it.
    fill(g, page, PAPER)
    val shadeTo = foldX + (if (left) 16f else -16f)
    g.paint = LinearGradientPaint(foldX, 0f, shadeTo, 0f, floatArrayOf(0f, 1f), arrayOf(Color(0, 0, 0, 46), Color(0, 0, 0, 0)))
    g.fill(path(if (left) part(page, 0.0, 0.05) else part(page, 0.95, 1.0)))
    words(g, page, if (left) 0.1 else 0.07, if (left) 0.93 else 0.9, seed = 3)
    stroke(g, foldTop, foldBottom, Color(92, 90, 88), 2.6f)
}

/** The outline round both leaves of [openBook]: what the detector's outline is before the cut. [offFrame]: where the strip's edges meet the frame's border. */
fun openBookWhole(page: List<P>, left: Boolean, strip: Double, lift: Double, offFrame: Boolean = false): List<P> {
    fun outer(fold: P, far: P, rise: Double): P {
        val d = Math.hypot(fold.x - far.x, fold.y - far.y)
        val o = P(fold.x + (fold.x - far.x) / d * strip, fold.y + (fold.y - far.y) / d * strip + rise)
        val border = if (left) 0.0 else W - 1.0
        return if (offFrame && (if (left) o.x < border else o.x > border)) P(border, fold.y + (o.y - fold.y) * (border - fold.x) / (o.x - fold.x)) else o
    }
    return if (left) listOf(outer(page[0], page[1], -lift), page[1], page[2], outer(page[3], page[2], lift))
    else listOf(page[0], outer(page[1], page[0], -lift), outer(page[2], page[3], lift), page[3])
}

private val FLAT = quad(370.0, 100.0, 910.0, 110.0, 900.0, 860.0, 380.0, 850.0)
private val BOOK_RIGHT_PAGE = quad(440.0, 112.0, 952.0, 120.0, 944.0, 852.0, 448.0, 846.0)
private val BOOK_LEFT_PAGE = quad(328.0, 120.0, 840.0, 112.0, 832.0, 846.0, 336.0, 852.0)
private val BOOK_AT_FRAME = quad(64.0, 150.0, 600.0, 196.0, 596.0, 880.0, 70.0, 900.0)
private val SHEET_AT_FRAME = quad(0.0, 120.0, 560.0, 128.0, 552.0, 860.0, 0.0, 852.0)
private val NARROW_SHEET = quad(262.0, 108.0, 356.0, 104.0, 362.0, 846.0, 270.0, 852.0)
private val TWO_SHEETS = listOf(NARROW_SHEET[0], FLAT[1], FLAT[2], NARROW_SHEET[3])

private class FoldScene(val name: String, val desk: Desk, val truth: List<P>, val whole: List<P>, val draw: List<(Graphics2D) -> Unit>)

private val FOLD_SCENES: List<FoldScene> = listOf(
    // --- must not be cut -------------------------------------------------------------------------------------------------
    // A full-height printed rule 12 % in, notes left of it, text right of it.
    FoldScene("f_keep_vertical_rule", Desk.WOOD, FLAT, FLAT, listOf(sheet(FLAT) { g ->
        words(g, FLAT, 0.02, 0.1, lines = 9, seed = 5); words(g, FLAT, 0.16, 0.94, seed = 2)
        stroke(g, inQuad(FLAT, 0.12, 0.0), inQuad(FLAT, 0.12, 1.0), Color(40, 40, 46), 3f) })),
    // Two columns with a thin rule between them.
    FoldScene("f_keep_two_columns", Desk.WOOD, FLAT, FLAT, listOf(sheet(FLAT) { g ->
        words(g, FLAT, 0.07, 0.46, seed = 1); words(g, FLAT, 0.54, 0.93, seed = 4)
        stroke(g, inQuad(FLAT, 0.5, 0.04), inQuad(FLAT, 0.5, 0.96), Color(70, 70, 76), 2f) })),
    // A narrow first column (18 %) and a wide second one, a rule between them over the whole height.
    FoldScene("f_keep_narrow_column", Desk.GREY, FLAT, FLAT, listOf(sheet(FLAT) { g ->
        words(g, FLAT, 0.03, 0.15, seed = 6); words(g, FLAT, 0.23, 0.94, seed = 2)
        stroke(g, inQuad(FLAT, 0.18, 0.0), inQuad(FLAT, 0.18, 1.0), Color(60, 60, 66), 2f) })),
    // A tinted side column with text, as on a CV or a brochure.
    FoldScene("f_keep_tinted_sidebar", Desk.WOOD, FLAT, FLAT, listOf(sheet(FLAT) { g ->
        fill(g, part(FLAT, 0.0, 0.2), Color(196, 206, 220)); words(g, FLAT, 0.03, 0.17, seed = 8); words(g, FLAT, 0.27, 0.94, seed = 2) })),
    // The same band, darker, with a rule along it.
    FoldScene("f_keep_dark_sidebar_rule", Desk.GREY, FLAT, FLAT, listOf(sheet(FLAT) { g ->
        fill(g, part(FLAT, 0.0, 0.14), Color(168, 174, 184)); words(g, FLAT, 0.21, 0.94, seed = 2)
        stroke(g, inQuad(FLAT, 0.14, 0.0), inQuad(FLAT, 0.14, 1.0), Color(50, 50, 56), 2.5f) })),
    // A ruled table over the whole page.
    FoldScene("f_keep_table", Desk.WOOD, FLAT, FLAT, listOf(sheet(FLAT) { g ->
        val cols = listOf(0.05, 0.16, 0.42, 0.7, 0.95)
        for (c in cols) stroke(g, inQuad(FLAT, c, 0.04), inQuad(FLAT, c, 0.96), INK, 2f)
        for (r in 0..16) stroke(g, inQuad(FLAT, 0.05, 0.04 + 0.92 * r / 16), inQuad(FLAT, 0.95, 0.04 + 0.92 * r / 16), INK, 2f)
        for (i in 0 until cols.size - 1) words(g, FLAT, cols[i] + 0.012, cols[i + 1] - 0.02, 0.068, 0.932, lines = 16, seed = i + 2) })),
    // A column of dark shaded boxes near the right edge, as on a tax form.
    FoldScene("f_keep_dark_box_column", Desk.GREY, FLAT, FLAT, listOf(sheet(FLAT) { g ->
        words(g, FLAT, 0.06, 0.74, seed = 2)
        for (r in 0 until 9) fill(g, part(FLAT, 0.8, 0.88, 0.05 + r * 0.1, 0.13 + r * 0.1), Color(70, 70, 78))
        stroke(g, inQuad(FLAT, 0.79, 0.02), inQuad(FLAT, 0.79, 0.98), INK, 2f); stroke(g, inQuad(FLAT, 0.89, 0.02), inQuad(FLAT, 0.89, 0.98), INK, 2f)
        words(g, FLAT, 0.905, 0.985, lines = 12, seed = 9) })),
    // Two separate sheets side by side, the dark desk between them. The detector outlines both (2026-12-24), so that is
    // the truth here: which sheet was meant is the user's choice in the crop screen, not a fold's.
    FoldScene("f_keep_two_sheets_gap", Desk.DARK, TWO_SHEETS, TWO_SHEETS, listOf(
        sheet(NARROW_SHEET) { g -> words(g, NARROW_SHEET, 0.1, 0.9, lines = 18, seed = 7) }, sheet(FLAT) { g -> words(g, FLAT, 0.08, 0.93, seed = 2) })),
    // A sheet folded once and opened flat again: a thin crease 17 % in, the narrow part a little darker.
    FoldScene("f_keep_folded_crease", Desk.WOOD, FLAT, FLAT, listOf(sheet(FLAT) { g ->
        fill(g, part(FLAT, 0.0, 0.17), Color(232, 231, 226)); words(g, FLAT, 0.07, 0.93, seed = 2)
        stroke(g, inQuad(FLAT, 0.17, 0.0), inQuad(FLAT, 0.17, 1.0), Color(176, 175, 170), 2f) })),
    // The same crease in the page's margin, no text across it.
    FoldScene("f_keep_crease_in_margin", Desk.WOOD, FLAT, FLAT, listOf(sheet(FLAT) { g ->
        fill(g, part(FLAT, 0.0, 0.09), Color(228, 227, 222)); words(g, FLAT, 0.15, 0.93, seed = 2)
        stroke(g, inQuad(FLAT, 0.09, 0.0), inQuad(FLAT, 0.09, 1.0), Color(150, 149, 145), 2.5f) })),
    // A thin soft shadow (a cable, a pen held over the page) down the page's margin.
    FoldScene("f_keep_shadow_band", Desk.WOOD, FLAT, FLAT, listOf(sheet(FLAT) { g -> words(g, FLAT, 0.16, 0.93, seed = 2) }, { g ->
        for (k in 0 until 9) stroke(g, inQuad(FLAT, 0.085, -0.05), inQuad(FLAT, 0.085, 1.05), Color(0, 0, 0, 14), 30f - k * 3.2f) })),
    // A soft shadow over the page's edge (darker towards the edge) beside a margin rule: the T96 review's case.
    FoldScene("f_keep_edge_shadow_rule", Desk.WOOD, FLAT, FLAT, listOf(sheet(FLAT) { g ->
        words(g, FLAT, 0.17, 0.93, seed = 2); stroke(g, inQuad(FLAT, 0.11, 0.0), inQuad(FLAT, 0.11, 1.0), Color(60, 60, 64), 2f) }, { g ->
        val x = FLAT[0].x.toFloat()
        g.paint = LinearGradientPaint(x - 40f, 0f, x + 62f, 0f, floatArrayOf(0f, 1f), arrayOf(Color(0, 0, 0, 120), Color(0, 0, 0, 0))); g.fillRect((x - 40).toInt(), 0, 102, H) })),
    // A page that runs out of the frame, a rule 9 % in from the frame's edge and a darker band beyond it.
    FoldScene("f_keep_rule_at_frame_edge", Desk.WOOD, SHEET_AT_FRAME, SHEET_AT_FRAME, listOf(sheet(SHEET_AT_FRAME) { g ->
        fill(g, part(SHEET_AT_FRAME, 0.0, 0.09), Color(176, 180, 186)); words(g, SHEET_AT_FRAME, 0.15, 0.93, seed = 2)
        stroke(g, inQuad(SHEET_AT_FRAME, 0.09, 0.0), inQuad(SHEET_AT_FRAME, 0.09, 1.0), Color(50, 50, 56), 2.5f) })),
    // --- must be cut at the fold ---------------------------------------------------------------------------------------
    FoldScene("f_cut_book_strip_left", Desk.WOOD, BOOK_RIGHT_PAGE, openBookWhole(BOOK_RIGHT_PAGE, true, 62.0, 11.0), listOf(openBook(BOOK_RIGHT_PAGE, true, 62.0, 11.0))),
    FoldScene("f_cut_book_strip_right", Desk.WOOD, BOOK_LEFT_PAGE, openBookWhole(BOOK_LEFT_PAGE, false, 62.0, 11.0), listOf(openBook(BOOK_LEFT_PAGE, false, 62.0, 11.0))),
    FoldScene("f_cut_book_strip_dark_desk", Desk.DARK, BOOK_RIGHT_PAGE, openBookWhole(BOOK_RIGHT_PAGE, true, 48.0, 8.0), listOf(openBook(BOOK_RIGHT_PAGE, true, 48.0, 8.0))),
    FoldScene("f_cut_book_strip_off_frame", Desk.WOOD, BOOK_AT_FRAME, openBookWhole(BOOK_AT_FRAME, true, 90.0, 26.0, offFrame = true), listOf(openBook(BOOK_AT_FRAME, true, 90.0, 26.0, offFrame = true))),
)

/** The scenes, and each scene's outline before any cut (see the file's header). */
val foldWholes: Map<String, List<P>> = FOLD_SCENES.associate { it.name to it.whole }
fun foldScenes(): List<Scene> = FOLD_SCENES.map { s -> scene(s.name, s.desk, s.truth, noPage = true, objects = s.draw) }
