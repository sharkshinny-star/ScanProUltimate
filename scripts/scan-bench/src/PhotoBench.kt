import com.example.scanpro.imaging.AutoEnhance
import com.example.scanpro.imaging.MatFilters
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc
import java.io.File
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * `photo in=<folder> [out=<folder>]`: Enhance photo's looks on pictures that are not pages. For each look: how far the
 * colours turned (mean hue change in degrees, Lab, coloured pixels only), and the darkest 2 % before and after with how
 * coloured they are (a black that turns grey or blue is the fault of 2026-12-22).
 */
object PhotoBench {
    fun run(args: Array<String>) {
        fun arg(key: String) = args.firstOrNull { it.startsWith("$key=") }?.substringAfter('=')
        val out = arg("out")?.let { File(it).apply { mkdirs() } }
        File(arg("in")!!).listFiles()!!.filter { it.extension in listOf("png", "jpg") }.sortedBy { it.name }.forEach { file ->
            val rgb = Imgcodecs.imread(file.path); Imgproc.cvtColor(rgb, rgb, Imgproc.COLOR_BGR2RGB)
            val line = StringBuilder("%-34s %-7s".format(file.nameWithoutExtension, if (AutoEnhance.sheetFillsFrame(rgb)) "page" else "picture"))
            for (look in listOf(PageFilter.AUTO, PageFilter.COLOR, PageFilter.GRAY)) {
                val done = MatFilters.style(rgb.clone(), look, PageAdjustments(enhance = true), picture = !AutoEnhance.sheetFillsFrame(rgb))
                line.append(" | $look ").append(score(rgb, done))
                if (out != null) {
                    val bgr = Mat(); Imgproc.cvtColor(done, bgr, Imgproc.COLOR_RGB2BGR)
                    Imgcodecs.imwrite(File(out, "${file.nameWithoutExtension}_$look.jpg").path, bgr); bgr.release()
                }
                done.release()
            }
            println(line)
            rgb.release()
        }
    }

    private fun lab(rgb: Mat): FloatArray {
        val small = Mat(); val f = Mat(); val lab = Mat()
        val scale = min(1.0, 400.0 / max(rgb.cols(), rgb.rows()))
        Imgproc.resize(rgb, small, org.opencv.core.Size(), scale, scale, Imgproc.INTER_AREA)
        small.convertTo(f, CvType.CV_32FC3, 1 / 255.0); Imgproc.cvtColor(f, lab, Imgproc.COLOR_RGB2Lab)
        return FloatArray((lab.total() * 3).toInt()).also { lab.get(0, 0, it); small.release(); f.release(); lab.release() }
    }

    private fun score(before: Mat, after: Mat): String {
        val a = lab(before); val b = lab(after); val n = a.size / 3
        var turn = 0.0; var coloured = 0
        for (i in 0 until n) {
            val c1 = hypot(a[i * 3 + 1], a[i * 3 + 2]); val c2 = hypot(b[i * 3 + 1], b[i * 3 + 2])
            if (c1 < 12 || c2 < 4) continue
            val d = abs(Math.toDegrees((atan2(a[i * 3 + 2], a[i * 3 + 1]) - atan2(b[i * 3 + 2], b[i * 3 + 1])).toDouble()))
            turn += min(d, 360 - d); coloured++
        }
        val dark = (0 until n).sortedBy { a[it * 3] }.take(max(1, n / 50))
        fun mean(v: FloatArray) = "%.0f/%.0f".format(dark.map { v[it * 3].toDouble() }.average(), dark.map { hypot(v[it * 3 + 1], v[it * 3 + 2]).toDouble() }.average())
        return "hue %4.1f dark %s>%s".format(if (coloured == 0) 0.0 else turn / coloured, mean(a), mean(b))
    }
}
