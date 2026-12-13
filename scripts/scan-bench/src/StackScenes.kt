// T120 (F423): synthetic scenes of stacked sheets, where the detector must prefer the top sheet.
import java.awt.*

/** A second sheet partly underneath the top sheet (visible at the bottom and right). */
fun underSheet(offset: Double = 30.0): (Graphics2D) -> Unit = { g ->
    val xs = intArrayOf((A4[0].x + offset).toInt(), (A4[1].x + offset).toInt(), (A4[2].x + offset).toInt(), (A4[3].x + offset).toInt())
    val ys = intArrayOf((A4[0].y + offset).toInt(), (A4[1].y + offset).toInt(), (A4[2].y + offset).toInt(), (A4[3].y + offset).toInt())
    g.color = Color(240, 238, 232); g.fillPolygon(xs, ys, 4)
    g.color = Color(60, 60, 64); for (r in 0 until 14) g.fillRect(xs[0] + 70, ys[0] + 60 + r * 36, 200 + (r * 47 % 140), 8)
}

/** A large blue folder behind the top sheet. */
fun folder(): (Graphics2D) -> Unit = { g ->
    g.color = Color(60, 90, 160)
    g.fillRect(300, 60, 680, 840)
    g.color = Color(50, 75, 135); g.fillRect(300, 60, 680, 50)
}

/** A patterned rug background (stripes). */
fun rug(): (Graphics2D) -> Unit = { g ->
    g.color = Color(165, 100, 60); g.fillRect(0, 0, W, H)
    g.color = Color(140, 80, 45)
    var y = 0; while (y < H) { g.fillRect(0, y, W, 20); y += 60 }
    g.color = Color(190, 130, 85)
    y = 30; while (y < H) { g.fillRect(0, y, W, 10); y += 60 }
}

fun stackScenes(): List<Scene> = listOf(
    // Sheet on a larger blue folder with an under-sheet peeking out.
    scene("t_stack_on_folder", Desk.WOOD, A4, objects = listOf(folder(), underSheet())),
    // Three white sheets fanned on a grey desk (top sheet is A4).
    scene("t_stack_fanned_white", Desk.GREY, A4, objects = listOf(
        underSheet(50.0),
        { g -> val xs = intArrayOf(430, 960, 950, 440); val ys = intArrayOf(140, 160, 890, 880)
          g.color = Color(236, 234, 228); g.fillPolygon(xs, ys, 4)
          g.color = Color(60, 60, 64); for (r in 0 until 10) g.fillRect(470, 200 + r * 40, 180 + (r * 31 % 120), 8) }
    )),
    // Sheet on another sheet on a patterned rug.
    scene("t_stack_on_rug", Desk.WOOD, A4, objects = listOf(rug(), underSheet(35.0))),
    // Under-sheet shows at top-left only (offset is negative).
    scene("t_stack_offset_top_left", Desk.WOOD, A4, objects = listOf(
        { g -> val xs = intArrayOf((A4[0].x - 25).toInt(), (A4[1].x - 25).toInt(), (A4[2].x - 25).toInt(), (A4[3].x - 25).toInt())
               val ys = intArrayOf((A4[0].y - 25).toInt(), (A4[1].y - 25).toInt(), (A4[2].y - 25).toInt(), (A4[3].y - 25).toInt())
          g.color = Color(238, 236, 230); g.fillPolygon(xs, ys, 4)
          g.color = Color(55, 55, 60); for (r in 0 until 12) g.fillRect(xs[0] + 60, ys[0] + 50 + r * 38, 190 + (r * 41 % 130), 8) }
    )),
)
