import com.example.scanpro.imaging.MatFilters
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc
import java.io.File

/**
 * `enlarge in=<folder> [out=<folder>]`: each picture made small (by 2 and by 4) and enlarged again, against the picture
 * itself: PSNR (higher is closer) and how much of its edge strength is back, for the plain scaling and for the app's own.
 */
object EnlargeBench {
    fun run(args: Array<String>) {
        fun arg(key: String) = args.firstOrNull { it.startsWith("$key=") }?.substringAfter('=')
        val out = arg("out")?.let { File(it).apply { mkdirs() } }
        val sums = HashMap<String, DoubleArray>(); var n = 0
        File(arg("in")!!).listFiles()!!.filter { it.extension in listOf("png", "jpg") }.sortedBy { it.name }.forEach { file ->
            val read = Imgcodecs.imread(file.path)
            val whole = Mat(read, org.opencv.core.Rect(0, 0, read.cols() / 4 * 4, read.rows() / 4 * 4)).clone(); read.release()
            n++
            for (scale in listOf(2, 4)) {
                val small = Mat()
                Imgproc.resize(whole, small, Size(whole.cols() / scale.toDouble(), whole.rows() / scale.toDouble()), 0.0, 0.0, Imgproc.INTER_AREA)
                fun score(name: String, made: Mat) {
                    val s = sums.getOrPut("x$scale $name") { DoubleArray(2) }
                    s[0] += Core.PSNR(whole, made); s[1] += edges(made) / edges(whole)
                    if (out != null) Imgcodecs.imwrite(File(out, "${file.nameWithoutExtension}_x${scale}_$name.png").path, made)
                    made.release()
                }
                for ((name, how) in listOf("linear" to Imgproc.INTER_LINEAR, "lanczos" to Imgproc.INTER_LANCZOS4)) {
                    val m = Mat(); Imgproc.resize(small, m, whole.size(), 0.0, 0.0, how); score(name, m)
                }
                for (a in listOf(0.6, 0.9, 1.3)) score("app$a", MatFilters.enlarge(small, scale, a))
                small.release()
            }
            whole.release()
        }
        sums.toSortedMap().forEach { (k, v) -> println("%-14s PSNR %.2f  edges %.0f%%".format(k, v[0] / n, 100 * v[1] / n)) }
    }

    private fun edges(m: Mat): Double {
        val g = Mat(); val x = Mat(); val y = Mat(); val mag = Mat()
        Imgproc.cvtColor(m, g, Imgproc.COLOR_BGR2GRAY)
        Imgproc.Sobel(g, x, CvType.CV_32F, 1, 0); Imgproc.Sobel(g, y, CvType.CV_32F, 0, 1); Core.magnitude(x, y, mag)
        return Core.mean(mag).`val`[0].also { listOf(g, x, y, mag).forEach(Mat::release) }
    }
}
