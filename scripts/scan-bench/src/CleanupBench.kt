import com.example.scanpro.imaging.MatFilters
import com.example.scanpro.model.PageAdjustments
import org.opencv.core.Mat
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc
import java.io.File

/**
 * `cleanup in=<folder> out=<folder>`: the "Remove shadows" and "Remove fingers" switches on every picture of a folder,
 * written as <name>_shadows.png and <name>_fingers.png, with how much of the picture each one changed.
 */
object CleanupBench {
    fun run(args: Array<String>) {
        fun arg(key: String) = args.first { it.startsWith("$key=") }.substringAfter('=')
        val out = File(arg("out")).apply { mkdirs() }
        File(arg("in")).listFiles()!!.filter { it.extension in listOf("png", "jpg") }.sortedBy { it.name }.forEach { file ->
            val rgb = Imgcodecs.imread(file.path); Imgproc.cvtColor(rgb, rgb, Imgproc.COLOR_BGR2RGB)
            val picture = com.example.scanpro.imaging.AutoEnhance.looksLikePicture(rgb)
            val changed = listOf("shadows" to PageAdjustments(removeShadows = true), "fingers" to PageAdjustments(removeFingers = true)).map { (name, adjustments) ->
                val done = MatFilters.cleanUp(rgb.clone(), adjustments)
                val share = changedShare(rgb, done)
                Imgproc.cvtColor(done, done, Imgproc.COLOR_RGB2BGR)
                Imgcodecs.imwrite(File(out, "${file.nameWithoutExtension}_$name.png").path, done); done.release()
                share
            }
            println("%-34s %-7s shadows %5.1f%% fingers %5.2f%%".format(file.nameWithoutExtension, if (picture) "picture" else "page", changed[0], changed[1]))
            rgb.release()
        }
    }

    private fun changedShare(a: Mat, b: Mat): Double {
        val diff = Mat(); org.opencv.core.Core.absdiff(a, b, diff)
        val gray = Mat(); Imgproc.cvtColor(diff, gray, Imgproc.COLOR_RGB2GRAY)
        Imgproc.threshold(gray, gray, 8.0, 255.0, Imgproc.THRESH_BINARY)
        return (100.0 * org.opencv.core.Core.countNonZero(gray) / gray.total()).also { diff.release(); gray.release() }
    }
}
