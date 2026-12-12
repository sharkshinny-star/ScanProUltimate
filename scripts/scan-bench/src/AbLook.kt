import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ScanMode
import com.example.scanpro.imaging.MatFilters
import org.opencv.core.Mat
import org.opencv.core.MatOfInt
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc
import java.io.File

/**
 * T88 blind A/B kit, ScanPro side: `look photos=<folder> dir=<out>` writes ScanPro's default look of every labelled photo as
 * `<out>/<photo name without extension>.jpg` plus `<out>/look.json` (scene, and whether the page was found or the whole
 * photo is shown). The look is what a new scan gets: the detector's outline (the labels are not used for the crop), the
 * perspective cut, then the scene's default filter with the default adjustments (Enhance on). `scripts/ab-kit/ab_kit.py`
 * takes it from there. `look selftest` checks the path on a synthetic photo.
 */
object AbLook {
    private const val LONG_SIDE = 1600.0

    /** The scene's default filter, as `ScanMode.defaultFilter` in `Models.kt`. */
    fun defaultFilterFor(scene: String): PageFilter = when {
        scene == "whiteboard" -> PageFilter.WHITEBOARD
        scene.startsWith("id") -> PageFilter.ORIGINAL
        else -> PageFilter.AUTO
    }

    /** One photo: the outline found (or null), the look. Returns the image (BGR) and whether the page was found. */
    fun lookOf(bgr: Mat, scene: String): Pair<Mat, Boolean> {
        val mode = if (scene.startsWith("id")) ScanMode.ID_CARD else ScanMode.DOCUMENT
        val analysed = RealBench.scaledForAnalysis(bgr)
        val det = RealBench.detect(analysed, mode)
        val found = det.usable && det.corners != null
        val page: Mat = if (found) {
            val shares = det.corners!!.map { P(it.x / analysed.cols(), it.y / analysed.rows()) }
            RealBench.cutOut(bgr, shares)
        } else {
            val rgb = Mat(); Imgproc.cvtColor(bgr, rgb, Imgproc.COLOR_BGR2RGB); rgb
        }
        val styled = MatFilters.look(page.clone(), defaultFilterFor(scene), PageAdjustments())
        val out = Mat(); Imgproc.cvtColor(styled, out, Imgproc.COLOR_RGB2BGR)
        val long = maxOf(out.cols(), out.rows())
        val result = if (long > LONG_SIDE) {
            val s = LONG_SIDE / long; val r = Mat()
            Imgproc.resize(out, r, org.opencv.core.Size(out.cols() * s, out.rows() * s), 0.0, 0.0, Imgproc.INTER_AREA); out.release(); r
        } else out
        listOf(page, styled, analysed).forEach { if (it !== result) it.release() }
        return result to found
    }

    fun run(args: Array<String>) {
        if ("selftest" in args) { selftest(); return }
        val folder = args.firstOrNull { it.startsWith("photos=") }?.removePrefix("photos=")
            ?: error("usage: look photos=<folder> dir=<out> [labels=<labels.json>]   |   look selftest")
        val dir = File(args.firstOrNull { it.startsWith("dir=") }?.removePrefix("dir=") ?: error("look needs dir=<out folder>")).apply { mkdirs() }
        val labels = args.firstOrNull { it.startsWith("labels=") }?.removePrefix("labels=")?.let { File(it) } ?: File(folder, "labels.json")
        val manifest = StringBuilder("{\"photos\":[")
        RealBench.parseLabels(labels.readText()).forEachIndexed { i, label ->
            val src = File(folder, label.file)
            require(src.isFile) { "photo not found: ${label.file}" }
            val bgr = RealBench.loadUpright(src)
            require(!bgr.empty()) { "photo cannot be read: ${label.file}" }
            val (img, found) = lookOf(bgr, label.scene)
            val stem = label.file.substringBeforeLast('.')
            Imgcodecs.imwrite(File(dir, "$stem.jpg").path, img, MatOfInt(Imgcodecs.IMWRITE_JPEG_QUALITY, 92))
            img.release(); bgr.release()
            if (i > 0) manifest.append(',')
            manifest.append("{\"file\":\"${label.file.replace("\"", "\\\"")}\",\"stem\":\"${stem.replace("\"", "\\\"")}\",\"scene\":\"${label.scene}\",\"pageFound\":$found}")
            println("look: ${label.scene} ${if (found) "page found" else "whole photo"}")
        }
        manifest.append("]}")
        File(dir, "look.json").writeText(manifest.toString())
    }

    private fun selftest() {
        val photo = RealBenchSelfTest.upright()
        val (img, found) = lookOf(photo, "document")
        check(!img.empty() && img.channels() == 3) { "selftest failed: look image" }
        println("ok: look of a synthetic photo (page found: $found, ${img.cols()}x${img.rows()})")
        check(defaultFilterFor("whiteboard") == PageFilter.WHITEBOARD && defaultFilterFor("id_card") == PageFilter.ORIGINAL && defaultFilterFor("receipt") == PageFilter.AUTO) { "selftest failed: default filters" }
        println("ok: default filter per scene")
    }
}
