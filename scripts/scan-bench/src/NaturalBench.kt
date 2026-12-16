import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ScanMode
import com.example.scanpro.imaging.MatFilters
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfDouble
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import java.io.File

/**
 * `natural`: how natural the default looks are on real photos (F639 follow-up, 2026-12-16). The `enhance` mode scores
 * contrast, which rewards harsher output; this mode scores what harsh output costs. Each photo is cut out by the app's
 * detector, shrunk to 1,600 px and run through Auto and Colour with Enhance off and on. Per group, means of:
 *
 * - ink: the darkest 1 % of tones (0 = crushed to pure black);
 * - weight: share of pixels darker than mid-grey, per cent (stroke weight; compare off with on, not groups);
 * - grain: σ of the high-pass on bright paper (lower is cleaner);
 * - clip: pixels at pure white or pure black, per cent;
 * - edges: variance of the Laplacian (higher is harder; it also rises with contrast);
 * - colour: mean saturation (0-255) of the ink pixels, on photos whose ink is coloured in the photo (coloured pens and
 *   print): a pen crushed towards black loses it.
 *
 * Desktop JVM, not a device claim; there is no ground truth, so read the numbers against each other. Photos:
 * `datasets/docscanner/dev` and `datasets/owner` when present (`photos=<folder>` adds or replaces them, `n=` photos per
 * folder, default 25, evenly spaced).
 */
object NaturalBench {
    private class Score(val ink: Double, val weight: Double, val grain: Double, val clip: Double, val edges: Double, val colour: Double?)

    private fun grey(rgb: Mat): Mat = Mat().also { Imgproc.cvtColor(rgb, it, Imgproc.COLOR_RGB2GRAY) }

    private fun percentile(g: Mat, p: Double): Double {
        val h = IntArray(256); val b = ByteArray(g.total().toInt()); g.get(0, 0, b); b.forEach { h[it.toInt() and 255]++ }
        var seen = 0; val target = b.size * p
        for (v in 0..255) { seen += h[v]; if (seen >= target) return v.toDouble() }
        return 255.0
    }

    private fun share(g: Mat, limit: Double, type: Int): Double {
        val m = Mat()
        try { Imgproc.threshold(g, m, limit, 255.0, type); return Core.countNonZero(m) * 100.0 / g.total() } finally { m.release() }
    }

    private fun grain(g: Mat): Double {
        val blur = Mat(); val diff = Mat(); val paper = Mat(); val mean = MatOfDouble(); val sd = MatOfDouble()
        try {
            Imgproc.GaussianBlur(g, blur, Size(5.0, 5.0), 0.0)
            Core.subtract(g, blur, diff, Mat(), CvType.CV_32F)
            Imgproc.threshold(g, paper, 200.0, 255.0, Imgproc.THRESH_BINARY)
            if (Core.countNonZero(paper) == 0) return 0.0
            Core.meanStdDev(diff, mean, sd, paper)
            return sd[0, 0][0]
        } finally { listOf(blur, diff, paper, mean, sd).forEach(Mat::release) }
    }

    private fun edges(g: Mat): Double {
        val lap = Mat(); val mean = MatOfDouble(); val sd = MatOfDouble()
        try { Imgproc.Laplacian(g, lap, CvType.CV_64F); Core.meanStdDev(lap, mean, sd); return sd[0, 0][0].let { it * it } } finally { listOf(lap, mean, sd).forEach(Mat::release) }
    }

    /** Mean saturation of [rgb] on the pixels of [mask]. */
    private fun saturation(rgb: Mat, mask: Mat): Double {
        val hsv = Mat()
        try { Imgproc.cvtColor(rgb, hsv, Imgproc.COLOR_RGB2HSV); return Core.mean(hsv, mask).`val`[1] } finally { hsv.release() }
    }

    private fun score(look: Mat, photo: Mat): Score {
        val g = grey(look); val ink = Mat()
        try {
            Imgproc.threshold(g, ink, 110.0, 255.0, Imgproc.THRESH_BINARY_INV)
            val before = if (Core.countNonZero(ink) > 200) saturation(photo, ink) else 0.0
            val colour = if (before >= 40.0) saturation(look, ink) else null
            val clip = share(g, 0.0, Imgproc.THRESH_BINARY_INV) + share(g, 254.0, Imgproc.THRESH_BINARY)
            return Score(percentile(g, 0.01), share(g, 127.0, Imgproc.THRESH_BINARY_INV), grain(g), clip, edges(g), colour)
        } finally { g.release(); ink.release() }
    }

    fun run(args: Array<String>) {
        val given = args.filter { it.startsWith("photos=") }.map { File(it.removePrefix("photos=")) }
        val folders = given.ifEmpty { listOf(File("datasets/docscanner/dev"), File("datasets/owner")).filter { it.isDirectory } }
        val perFolder = args.firstOrNull { it.startsWith("n=") }?.removePrefix("n=")?.toInt() ?: 25
        println("== natural: default looks on real photos, Enhance off and on (lower grain and clip are better; ink 0 is crushed)")
        if (folders.isEmpty()) { println("no photos: fetch the DocScanner set or pass photos=<folder>"); return }
        val rows = linkedMapOf<String, MutableList<Score>>()
        var photos = 0
        for (folder in folders) {
            val files = folder.walkTopDown().filter { it.isFile && it.extension.lowercase() in setOf("jpg", "jpeg", "png") }.sortedBy { it.path }.toList()
            val step = maxOf(1, files.size / perFolder)
            for (f in files.filterIndexed { i, _ -> i % step == 0 }) {
                val bgr = RealBench.loadUpright(f)
                if (bgr.empty()) continue
                val analysed = RealBench.scaledForAnalysis(bgr)
                val det = RealBench.detect(analysed, ScanMode.DOCUMENT)
                val page: Mat = if (det.usable && det.corners != null) {
                    RealBench.cutOut(bgr, det.corners!!.map { P(it.x / analysed.cols(), it.y / analysed.rows()) })
                } else Mat().also { Imgproc.cvtColor(bgr, it, Imgproc.COLOR_BGR2RGB) }
                val scale = 1600.0 / maxOf(page.cols(), page.rows())
                val small = if (scale < 1) Mat().also { Imgproc.resize(page, it, Size(page.cols() * scale, page.rows() * scale), 0.0, 0.0, Imgproc.INTER_AREA) } else page.clone()
                val group = if (folder.name == "owner") "owner" else f.parentFile.name
                for (filter in listOf(PageFilter.AUTO, PageFilter.COLOR)) for (enhance in listOf(false, true)) {
                    val look = MatFilters.look(small.clone(), filter, PageAdjustments().copy(enhance = enhance))
                    rows.getOrPut("%-14s %-5s %-3s".format(group.take(14), filter, if (enhance) "on" else "off")) { mutableListOf() } += score(look, small)
                    look.release()
                }
                photos++
                listOf(bgr, analysed, page, small).forEach(Mat::release)
            }
        }
        println("photos: $photos")
        println("group          filter enh |  ink | weight | grain |  clip |  edges | colour |  n")
        for ((key, scores) in rows.toSortedMap()) {
            fun mean(f: (Score) -> Double) = scores.map(f).average()
            val coloured = scores.mapNotNull { it.colour }
            val colour = if (coloured.isEmpty()) "     -" else "%6.0f".format(coloured.average())
            println("%s | %4.0f | %6.1f | %5.2f | %5.1f | %6.0f | %s | %2d".format(key, mean { it.ink }, mean { it.weight }, mean { it.grain }, mean { it.clip }, mean { it.edges }, colour, scores.size))
        }
    }
}
