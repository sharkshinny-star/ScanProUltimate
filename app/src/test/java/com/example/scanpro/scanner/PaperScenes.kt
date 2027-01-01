package com.example.scanpro.scanner

import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/** Drawn scenes like the two of the owner's that the page finder got wrong (F986). The photos themselves are private and not here. */
internal object PaperScenes {
    class Scene(val rgb: Mat, val page: List<Point>)

    private fun fill(m: Mat, grey: Double, vararg p: Point) = fill(m, Scalar(grey, grey, grey), *p)
    private fun fill(m: Mat, colour: Scalar, vararg p: Point) {
        val shape = MatOfPoint(*p); Imgproc.fillConvexPoly(m, shape, colour, Imgproc.LINE_AA); shape.release()
    }

    private fun text(m: Mat, page: List<Point>, from: Double, to: Double, ink: Double) {
        val (tl, tr, br, bl) = page
        fun at(u: Double, v: Double) = Point((tl.x + (tr.x - tl.x) * u) * (1 - v) + (bl.x + (br.x - bl.x) * u) * v, (tl.y + (tr.y - tl.y) * u) * (1 - v) + (bl.y + (br.y - bl.y) * u) * v)
        var v = from; var row = 0
        while (v < to) {
            var u = 0.12
            while (u < 0.86) {
                val len = 0.03 + 0.02 * ((row * 7 + (u * 100).toInt()) % 3)
                Imgproc.line(m, at(u, v), at(u + len, v), Scalar(ink, ink, ink), 4, Imgproc.LINE_AA); u += len + 0.02
            }
            v += 0.03; row++
        }
    }

    private fun finish(m: Mat): Mat {
        val noise = Mat(m.size(), CvType.CV_16SC3); Core.setRNGSeed(7); Core.randn(noise, 0.0, 3.0)
        val wide = Mat(); m.convertTo(wide, CvType.CV_16SC3); Core.add(wide, noise, wide); wide.convertTo(m, CvType.CV_8UC3)
        noise.release(); wide.release()
        Imgproc.GaussianBlur(m, m, Size(3.0, 3.0), 0.0)
        return m
    }

    /** A white page whose lower [band] is printed in a deep colour, on a desk covered with other pale papers. */
    fun twoTonePage(band: Double = 0.7): Scene {
        val m = Mat(1440, 1080, CvType.CV_8UC3, Scalar(150.0, 140.0, 130.0))
        fill(m, 214.0, Point(-20.0, -20.0), Point(620.0, -20.0), Point(500.0, 900.0), Point(-20.0, 1000.0))
        fill(m, 205.0, Point(560.0, -20.0), Point(1100.0, -20.0), Point(1100.0, 560.0), Point(600.0, 620.0))
        fill(m, 75.0, Point(960.0, 560.0), Point(1100.0, 540.0), Point(1100.0, 1460.0), Point(940.0, 1460.0))
        val page = listOf(Point(215.0, 300.0), Point(880.0, 290.0), Point(1000.0, 1255.0), Point(105.0, 1245.0))
        fill(m, 232.0, *page.toTypedArray())
        val (tl, tr, br, bl) = page; val v = 1 - band
        fill(m, Scalar(40.0, 60.0, 130.0), Point(tl.x + (bl.x - tl.x) * v, tl.y + (bl.y - tl.y) * v), Point(tr.x + (br.x - tr.x) * v, tr.y + (br.y - tr.y) * v), br, bl)
        text(m, page, 0.08, v - 0.06, 60.0); text(m, page, v + 0.08, 0.95, 235.0)
        return Scene(finish(m), page)
    }

    /** A white page on a pile of white papers that reaches the frame's border, a dark cloth beside it. */
    fun sheetOnPile(): Scene {
        val m = Mat(1440, 1080, CvType.CV_8UC3, Scalar(70.0, 75.0, 90.0))
        fill(m, 196.0, Point(-20.0, -20.0), Point(700.0, -20.0), Point(985.0, 190.0), Point(1060.0, 1460.0), Point(-20.0, 1460.0))
        fill(m, 206.0, Point(-20.0, 60.0), Point(300.0, 40.0), Point(360.0, 1400.0), Point(-20.0, 1400.0))
        val page = listOf(Point(135.0, 190.0), Point(965.0, 198.0), Point(970.0, 1370.0), Point(142.0, 1350.0))
        // The thin shadow a sheet casts on the ones under it.
        fill(m, 168.0, *page.map { Point(it.x + (if (it.x < 500) -4 else 4), it.y + (if (it.y < 700) -3 else 5)) }.toTypedArray())
        fill(m, 226.0, *page.toTypedArray())
        text(m, page, 0.08, 0.93, 70.0)
        return Scene(finish(m), page)
    }
}
