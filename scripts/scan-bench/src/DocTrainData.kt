import com.example.scanpro.scanner.DocumentEdgeDetector
import com.example.scanpro.scanner.MlPreprocess
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.GradientPaint
import java.awt.Graphics2D
import java.awt.LinearGradientPaint
import java.awt.RadialGradientPaint
import java.awt.RenderingHints
import java.awt.geom.Path2D
import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt
import java.util.Random
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Rich, diverse procedural document & hard-clutter dataset generator.
 * Separates train seeds from validation seeds and covers A4/Letter sheets, receipts,
 * rounded ID cards, book spreads, curved sheets, dark docs, finger occlusions,
 * harsh full-side cast shadows, specular glare, warm/cool lighting, noisy/dim frames,
 * and adversarial clutter negatives (silver/dark laptops, tablets showing text, keyboards).
 */
object DocTrainData {
    const val GEN_W = 480
    const val GEN_H = 360

    class Sample(
        val input: FloatArray,
        val target: FloatArray,
        val hasDocument: Boolean,
        val truth: List<P> // in normalized [0..1] coordinates
    )

    private enum class Surface { WOOD_OAK, WOOD_DARK, MARBLE, DARK_MAT, GREY_DESK, WHITE_DESK, CREAM_DESK, GREEN_DESK, GRID_MAT, FABRIC_STRIPE }
    private enum class DocKind { SHEET, DARK_BORDER_SHEET, RECEIPT, CARD, SPREAD, CURVED, FAINT_SHEET, DARK_DOC }
    private enum class NegKind { BARE, DARK_LAPTOP, SILVER_LAPTOP, TABLET_DOC, KEYBOARD, NOTEBOOK_COVER, CLUTTER_MIX }

    fun generateBatch(count: Int, seedBase: Long, negativeRatio: Double = 0.22, colourDropRate: Double = 0.35): List<Sample> {
        val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 12)
        val pool = Executors.newFixedThreadPool(threads)
        return try {
            val tasks = (0 until count).map { i ->
                Callable {
                    generateOne(
                        seed = seedBase + i * 7919L + 13L,
                        forceNeg = (i % 100) < (negativeRatio * 100).toInt(),
                        colourDropRate = colourDropRate
                    )
                }
            }
            pool.invokeAll(tasks).map { it.get() }
        } finally {
            pool.shutdown()
        }
    }

    /** Generates a full `1280x960` BGR scene + normalized truth quad for candidate scorer training/eval. */
    fun generateHiResScene(seed: Long, negative: Boolean): Scene {
        val rng = Random(seed)
        val (bgr, truth, hasDoc) = renderScene(W, H, rng, negative)
        val gray = Mat()
        Imgproc.cvtColor(bgr, gray, Imgproc.COLOR_BGR2GRAY)
        val name = if (hasDoc) "syn_pos_$seed" else "syn_neg_$seed"
        val pts = truth.map { P(it.x * W, it.y * H) }
        return Scene(name, gray, bgr, pts)
    }

    private fun generateOne(seed: Long, forceNeg: Boolean, colourDropRate: Double): Sample {
        val rng = Random(seed)
        val (bgr, truthNorm, hasDoc) = renderScene(GEN_W, GEN_H, rng, forceNeg)
        val gray = Mat()
        val rgba = Mat()
        var planes: Mat? = null
        val maskFull = Mat.zeros(GEN_H, GEN_W, CvType.CV_32F)
        val bndFull = Mat.zeros(GEN_H, GEN_W, CvType.CV_32F)
        val maskSmall = Mat()
        val bndSmall = Mat()
        try {
            Imgproc.cvtColor(bgr, gray, Imgproc.COLOR_BGR2GRAY)
            if (rng.nextDouble() >= colourDropRate) {
                Imgproc.cvtColor(bgr, rgba, Imgproc.COLOR_BGR2RGBA)
                planes = DocumentEdgeDetector.colourPlanes(rgba)
            }
            val input = MlPreprocess.buildInput(gray, planes)

            val target = FloatArray(MlPreprocess.OUTPUT_FLOATS)
            if (hasDoc) {
                val polyPts = truthNorm.map { Point(it.x * GEN_W, it.y * GEN_H) }
                Imgproc.fillPoly(maskFull, listOf(MatOfPoint(*polyPts.toTypedArray())), Scalar(1.0), Imgproc.LINE_AA)
                Imgproc.polylines(bndFull, listOf(MatOfPoint(*polyPts.toTypedArray())), true, Scalar(1.0), max(3, GEN_W / 140), Imgproc.LINE_AA)
                Imgproc.GaussianBlur(bndFull, bndFull, Size(5.0, 5.0), 1.1)
                Core.normalize(bndFull, bndFull, 0.0, 1.0, Core.NORM_MINMAX)

                Imgproc.resize(maskFull, maskSmall, Size(MlPreprocess.MODEL_W.toDouble(), MlPreprocess.MODEL_H.toDouble()), 0.0, 0.0, Imgproc.INTER_AREA)
                Imgproc.resize(bndFull, bndSmall, Size(MlPreprocess.MODEL_W.toDouble(), MlPreprocess.MODEL_H.toDouble()), 0.0, 0.0, Imgproc.INTER_AREA)

                val mArr = FloatArray(MlPreprocess.MODEL_W * MlPreprocess.MODEL_H)
                val bArr = FloatArray(MlPreprocess.MODEL_W * MlPreprocess.MODEL_H)
                maskSmall.get(0, 0, mArr)
                bndSmall.get(0, 0, bArr)
                for (k in mArr.indices) {
                    target[k * 2] = mArr[k].coerceIn(0f, 1f)
                    target[k * 2 + 1] = bArr[k].coerceIn(0f, 1f)
                }
            }
            return Sample(input, target, hasDoc, truthNorm)
        } finally {
            bgr.release()
            gray.release()
            rgba.release()
            planes?.release()
            maskFull.release()
            bndFull.release()
            maskSmall.release()
            bndSmall.release()
        }
    }

    private fun renderScene(w: Int, h: Int, rng: Random, forceNeg: Boolean): Triple<Mat, List<P>, Boolean> {
        var img = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        val g = img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)

        val surface = Surface.entries[rng.nextInt(Surface.entries.size)]
        drawSurface(g, w, h, surface, rng)

        // Subtle overhead/vignette radial illumination variation on background
        val lightX = w * (0.2f + rng.nextFloat() * 0.6f)
        val lightY = h * (0.2f + rng.nextFloat() * 0.6f)
        val rad = max(w, h) * (0.7f + rng.nextFloat() * 0.5f)
        val vignetteAlpha = rng.nextInt(55)
        g.paint = RadialGradientPaint(
            lightX, lightY, rad,
            floatArrayOf(0f, 1f),
            arrayOf(Color(255, 255, 250, rng.nextInt(25)), Color(0, 0, 10, vignetteAlpha))
        )
        g.fillRect(0, 0, w, h)

        if (forceNeg) {
            val negKinds = listOf(
                NegKind.BARE, NegKind.DARK_LAPTOP, NegKind.SILVER_LAPTOP,
                NegKind.TABLET_DOC, NegKind.TABLET_DOC,
                NegKind.KEYBOARD, NegKind.NOTEBOOK_COVER, NegKind.CLUTTER_MIX
            )
            val negKind = negKinds[rng.nextInt(negKinds.size)]
            drawNegativeClutter(g, w, h, negKind, rng)
            g.dispose()
            val bgr = bufToMatRgb(img)
            applyGlobalPhotoDegradation(bgr, w, h, rng)
            return Triple(bgr, listOf(P(0.0, 0.0), P(1.0, 0.0), P(1.0, 1.0), P(0.0, 1.0)), false)
        }

        // Optional background desk distractors (phone, pen edge, coaster) away from or partially near doc
        if (rng.nextDouble() < 0.25) {
            drawDeskDistractor(g, w, h, rng)
        }
        g.dispose()

        val docKind = when (val roll = rng.nextDouble()) {
            in 0.0..0.30 -> DocKind.SHEET
            in 0.30..0.40 -> DocKind.DARK_BORDER_SHEET
            in 0.40..0.52 -> DocKind.RECEIPT
            in 0.52..0.67 -> DocKind.CARD
            in 0.67..0.77 -> DocKind.SPREAD
            in 0.77..0.86 -> DocKind.CURVED
            in 0.86..0.94 -> DocKind.FAINT_SHEET
            else -> DocKind.DARK_DOC
        }

        val quadPx = randomQuad(w, h, docKind, rng)
        var bgr = bufToMatRgb(img)

        // Drop shadow under document
        run {
            val shadowMask = Mat.zeros(h, w, CvType.CV_32F)
            val offX = (rng.nextDouble() * 14.0 - 4.0) * (w / 1280.0)
            val offY = (rng.nextDouble() * 14.0 + 4.0) * (w / 1280.0)
            val sPts = quadPx.map { Point(it.x + offX, it.y + offY) }
            val alpha = 0.25 + rng.nextDouble() * 0.28
            Imgproc.fillPoly(shadowMask, listOf(MatOfPoint(*sPts.toTypedArray())), Scalar(alpha), Imgproc.LINE_AA)
            val blurK = (rng.nextDouble() * 8.0 + 4.0) * (w / 1280.0)
            Imgproc.GaussianBlur(shadowMask, shadowMask, Size(0.0, 0.0), blurK.coerceAtLeast(1.5))
            val f = Mat(); bgr.convertTo(f, CvType.CV_32FC3)
            val inv = Mat(); Core.subtract(Mat.ones(h, w, CvType.CV_32F), shadowMask, inv)
            val inv3 = Mat(); Core.merge(listOf(inv, inv, inv), inv3)
            Core.multiply(f, inv3, f); f.convertTo(bgr, CvType.CV_8UC3)
            shadowMask.release(); f.release(); inv.release(); inv3.release()
        }

        // Render flat document texture
        val (fw, fh) = when (docKind) {
            DocKind.CARD -> 428 to 270
            DocKind.RECEIPT -> 220 to 680
            DocKind.SPREAD -> 640 to 460
            else -> 440 to 620
        }
        val flat = BufferedImage(fw, fh, BufferedImage.TYPE_INT_RGB)
        val pg = flat.createGraphics()
        pg.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        pg.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)

        val pageBg = pickPageColor(docKind, surface, rng)
        when (docKind) {
            DocKind.CARD -> drawIdCardTexture(pg, fw, fh, pageBg, rng)
            DocKind.DARK_DOC -> drawDarkDocTexture(pg, fw, fh, rng)
            DocKind.FAINT_SHEET -> drawSheetTexture(pg, fw, fh, pageBg, faint = true, spread = false, receipt = false, forceBorder = false, rng = rng)
            DocKind.RECEIPT -> drawSheetTexture(pg, fw, fh, pageBg, faint = rng.nextBoolean(), spread = false, receipt = true, forceBorder = false, rng = rng)
            DocKind.SPREAD -> drawSheetTexture(pg, fw, fh, pageBg, faint = false, spread = true, receipt = false, forceBorder = false, rng = rng)
            DocKind.DARK_BORDER_SHEET -> drawSheetTexture(pg, fw, fh, pageBg, faint = false, spread = false, receipt = false, forceBorder = true, rng = rng)
            else -> drawSheetTexture(pg, fw, fh, pageBg, faint = false, spread = false, receipt = false, forceBorder = false, rng = rng)
        }
        pg.dispose()

        val srcPts = MatOfPoint2f(Point(0.0, 0.0), Point(fw.toDouble(), 0.0), Point(fw.toDouble(), fh.toDouble()), Point(0.0, fh.toDouble()))
        val dstPts = MatOfPoint2f(*quadPx.map { Point(it.x, it.y) }.toTypedArray())
        val homography = Imgproc.getPerspectiveTransform(srcPts, dstPts)
        val flatMat = bufToMatRgb(flat)
        val warped = Mat()
        Imgproc.warpPerspective(flatMat, warped, homography, Size(w.toDouble(), h.toDouble()), Imgproc.INTER_LINEAR)

        // Build exact page alpha mask (rounded for card, slightly bowed for curved)
        val pMask = Mat.zeros(h, w, CvType.CV_8U)
        var effectiveQuad = quadPx
        if (docKind == DocKind.CARD) {
            val flatMask = BufferedImage(fw, fh, BufferedImage.TYPE_INT_RGB)
            val mg = flatMask.createGraphics()
            mg.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            mg.color = Color.WHITE
            mg.fillRoundRect(0, 0, fw, fh, 34, 34)
            mg.dispose()
            val fm = bufToMatRgb(flatMask)
            val wm = Mat()
            Imgproc.warpPerspective(fm, wm, homography, Size(w.toDouble(), h.toDouble()), Imgproc.INTER_LINEAR)
            Imgproc.cvtColor(wm, pMask, Imgproc.COLOR_BGR2GRAY)
            fm.release(); wm.release()
        } else if (docKind == DocKind.CURVED) {
            val bowFactor = (rng.nextFloat() * 0.08f + 0.025f) * (if (rng.nextBoolean()) 1f else -1f)
            val bowVert = h * bowFactor
            val poly = ArrayList<Point>(24)
            fun interpEdge(a: P, b: P, bowY: Double) {
                for (s in 0..8) {
                    val u = s / 8.0
                    val arch = 4.0 * u * (1.0 - u) * bowY
                    poly += Point(a.x + (b.x - a.x) * u, a.y + (b.y - a.y) * u + arch)
                }
            }
            interpEdge(quadPx[0], quadPx[1], bowVert.toDouble())
            interpEdge(quadPx[2], quadPx[3], -bowVert * 0.65)
            Imgproc.fillPoly(pMask, listOf(MatOfPoint(*poly.toTypedArray())), Scalar(255.0), Imgproc.LINE_AA)
        } else {
            Imgproc.fillPoly(pMask, listOf(MatOfPoint(*quadPx.map { Point(it.x, it.y) }.toTypedArray())), Scalar(255.0), Imgproc.LINE_AA)
        }

        // Alpha composite document onto background
        run {
            val a = Mat(); pMask.convertTo(a, CvType.CV_32F, 1.0 / 255.0)
            val a3 = Mat(); Core.merge(listOf(a, a, a), a3)
            val ones = Mat(h, w, CvType.CV_32FC3, Scalar(1.0, 1.0, 1.0))
            val inv3 = Mat(); Core.subtract(ones, a3, inv3)
            val fb = Mat(); bgr.convertTo(fb, CvType.CV_32FC3)
            val fp = Mat(); warped.convertTo(fp, CvType.CV_32FC3)
            Core.multiply(fb, inv3, fb)
            Core.multiply(fp, a3, fp)
            Core.add(fb, fp, fb)
            fb.convertTo(bgr, CvType.CV_8UC3)
            a.release(); a3.release(); ones.release(); inv3.release(); fb.release(); fp.release()
        }

        srcPts.release(); dstPts.release(); homography.release(); flatMat.release(); warped.release(); pMask.release()

        // Cast shadows, specular glare, fingers/thumb holding edges!
        val rollShadow = rng.nextDouble()
        if (rollShadow < (if (docKind == DocKind.DARK_BORDER_SHEET) 0.75 else 0.55)) {
            img = matToBufRgb(bgr)
            val g2 = img.createGraphics()
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            val fullSide = rng.nextDouble() < 0.45
            val pageOnly = rng.nextDouble() < 0.55
            if (pageOnly) {
                val path = Path2D.Double().apply {
                    moveTo(quadPx[0].x, quadPx[0].y)
                    for (k in 1..3) lineTo(quadPx[k].x, quadPx[k].y)
                    closePath()
                }
                g2.clip = path
            }
            val sAlpha = 95 + rng.nextInt(95)
            val x0: Float; val y0: Float; val vx: Float; val vy: Float
            if (fullSide) {
                when (rng.nextInt(4)) {
                    0 -> { // Left edge covered
                        x0 = (quadPx[0].x - w * 0.05).toFloat(); y0 = 0f
                        vx = (w * (0.20 + rng.nextDouble() * 0.22)).toFloat(); vy = (rng.nextDouble() * h * 0.12 - h * 0.06).toFloat()
                    }
                    1 -> { // Right edge covered
                        x0 = (quadPx[1].x + w * 0.05).toFloat(); y0 = 0f
                        vx = -(w * (0.20 + rng.nextDouble() * 0.22)).toFloat(); vy = (rng.nextDouble() * h * 0.12 - h * 0.06).toFloat()
                    }
                    2 -> { // Top edge covered
                        x0 = 0f; y0 = (quadPx[0].y - h * 0.05).toFloat()
                        vx = (rng.nextDouble() * w * 0.12 - w * 0.06).toFloat(); vy = (h * (0.24 + rng.nextDouble() * 0.24)).toFloat()
                    }
                    else -> { // Bottom edge covered
                        x0 = 0f; y0 = (quadPx[3].y + h * 0.05).toFloat()
                        vx = (rng.nextDouble() * w * 0.12 - w * 0.06).toFloat(); vy = -(h * (0.24 + rng.nextDouble() * 0.24)).toFloat()
                    }
                }
            } else {
                x0 = (quadPx[0].x + (rng.nextDouble() - 0.3) * w * 0.3).toFloat()
                y0 = (quadPx[0].y + (rng.nextDouble() - 0.2) * h * 0.4).toFloat()
                vx = (w * (0.25 + rng.nextDouble() * 0.35)).toFloat()
                vy = (h * (0.15 + rng.nextDouble() * 0.35)).toFloat()
            }
            val soft = if (rng.nextBoolean()) 0.02f else 0.16f
            g2.paint = LinearGradientPaint(
                x0, y0, x0 + vx, y0 + vy,
                floatArrayOf(0f, soft, 1f - soft, 1f),
                arrayOf(Color(0, 0, 0, 0), Color(18, 20, 26, sAlpha), Color(18, 20, 26, sAlpha), Color(0, 0, 0, 0))
            )
            g2.fillRect(0, 0, w, h)
            g2.dispose()
            bgr.release()
            bgr = bufToMatRgb(img)
        }

        // Glare highlight on paper (20%)
        if (rng.nextDouble() < 0.20) {
            img = matToBufRgb(bgr)
            val g2 = img.createGraphics()
            val gx = (quadPx.sumOf { it.x } / 4.0 + (rng.nextDouble() - 0.5) * w * 0.18).toFloat()
            val gy = (quadPx.sumOf { it.y } / 4.0 + (rng.nextDouble() - 0.5) * h * 0.18).toFloat()
            val gradR = max(w, h) * (0.10f + rng.nextFloat() * 0.12f)
            g2.paint = RadialGradientPaint(gx, gy, gradR, floatArrayOf(0f, 0.55f, 1f), arrayOf(Color(255, 255, 255, 190), Color(255, 255, 252, 85), Color(255, 255, 255, 0)))
            g2.fillOval((gx - gradR).toInt(), (gy - gradR).toInt(), (gradR * 2).toInt(), (gradR * 2).toInt())
            g2.dispose()
            bgr.release()
            bgr = bufToMatRgb(img)
        }

        // Fingers / thumb holding the page edge (26% — CNN learns to preserve smooth paper boundary under fingers!)
        if (rng.nextDouble() < 0.26) {
            img = matToBufRgb(bgr)
            val g2 = img.createGraphics()
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            drawHoldingFinger(g2, w, h, quadPx, rng)
            g2.dispose()
            bgr.release()
            bgr = bufToMatRgb(img)
        }

        applyGlobalPhotoDegradation(bgr, w, h, rng)
        val normTruth = effectiveQuad.map { P((it.x / w).coerceIn(0.0, 1.0), (it.y / h).coerceIn(0.0, 1.0)) }
        return Triple(bgr, normTruth, true)
    }

    private fun applyGlobalPhotoDegradation(bgr: Mat, w: Int, h: Int, rng: Random) {
        // Warm / Cool illumination cast
        val tempRoll = rng.nextDouble()
        if (tempRoll < 0.30) {
            val blueScale = 0.68 + rng.nextDouble() * 0.16
            val greenScale = 0.88 + rng.nextDouble() * 0.08
            Core.multiply(bgr, Scalar(blueScale, greenScale, 1.0), bgr)
            Core.add(bgr, Scalar(0.0, 0.0, 8.0 + rng.nextDouble() * 10.0), bgr)
        } else if (tempRoll < 0.42) {
            Core.multiply(bgr, Scalar(1.0, 0.96, 0.84 + rng.nextDouble() * 0.1), bgr)
        }

        // Camera sensor softness / slight defocus
        if (rng.nextDouble() < 0.25) {
            val scale = 0.38 + rng.nextDouble() * 0.32
            val small = Mat()
            Imgproc.resize(bgr, small, Size((w * scale).coerceAtLeast(32.0), (h * scale).coerceAtLeast(24.0)), 0.0, 0.0, Imgproc.INTER_LINEAR)
            Imgproc.resize(small, bgr, Size(w.toDouble(), h.toDouble()), 0.0, 0.0, Imgproc.INTER_LINEAR)
            small.release()
        }

        // Dim light gain + Gaussian sensor noise
        val gain = if (rng.nextDouble() < 0.20) 0.34 + rng.nextDouble() * 0.28 else 0.85 + rng.nextDouble() * 0.22
        val noiseSd = if (rng.nextDouble() < 0.25) 11.0 + rng.nextDouble() * 8.0 else 3.5 + rng.nextDouble() * 4.5
        val bytes = ByteArray(w * h * 3)
        bgr.get(0, 0, bytes)
        var idx = 0
        for (p in 0 until w * h) {
            val n = rng.nextGaussian() * noiseSd
            val b = ((bytes[idx].toInt() and 255) * gain + n).toInt().coerceIn(0, 255)
            val gVal = ((bytes[idx + 1].toInt() and 255) * gain + n).toInt().coerceIn(0, 255)
            val r = ((bytes[idx + 2].toInt() and 255) * gain + n).toInt().coerceIn(0, 255)
            bytes[idx] = b.toByte()
            bytes[idx + 1] = gVal.toByte()
            bytes[idx + 2] = r.toByte()
            idx += 3
        }
        bgr.put(0, 0, bytes)
    }

    private fun randomQuad(w: Int, h: Int, kind: DocKind, rng: Random): List<P> {
        val cx = w * (0.5 + (rng.nextDouble() - 0.5) * 0.20)
        val cy = h * (0.5 + (rng.nextDouble() - 0.5) * 0.18)
        val (baseW, baseH) = when (kind) {
            DocKind.CARD -> (w * (0.28 + rng.nextDouble() * 0.42)) to 0.0
            DocKind.RECEIPT -> (w * (0.19 + rng.nextDouble() * 0.16)) to (h * (0.68 + rng.nextDouble() * 0.22))
            DocKind.SPREAD -> (w * (0.62 + rng.nextDouble() * 0.22)) to (h * (0.52 + rng.nextDouble() * 0.24))
            else -> (w * (0.36 + rng.nextDouble() * 0.30)) to (h * (0.56 + rng.nextDouble() * 0.30))
        }
        val finalH = if (kind == DocKind.CARD) (baseW * 540.0 / 856.0) else baseH
        val deg = (rng.nextDouble() - 0.5) * 44.0
        val rad = Math.toRadians(deg)
        val cs = cos(rad); val sn = sin(rad)
        val hw = baseW / 2.0; val hh = finalH / 2.0
        // Perspective keystone trapezoid modulation
        val topScale = 1.0 - rng.nextDouble() * 0.24
        val botScale = 1.0 + rng.nextDouble() * 0.14
        val leftSkew = (rng.nextDouble() - 0.5) * w * 0.05
        val raw = listOf(
            -hw * topScale + leftSkew to -hh,
            hw * topScale + leftSkew to -hh,
            hw * botScale - leftSkew to hh,
            -hw * botScale - leftSkew to hh
        )
        val jx = w * 0.015; val jy = h * 0.015
        return raw.map { (lx, ly) ->
            val rx = cx + lx * cs - ly * sn + (rng.nextDouble() - 0.5) * jx
            val ry = cy + lx * sn + ly * cs + (rng.nextDouble() - 0.5) * jy
            P(rx.coerceIn(-w * 0.02, w * 1.02), ry.coerceIn(-h * 0.02, h * 1.02))
        }
    }

    private fun pickPageColor(kind: DocKind, surface: Surface, rng: Random): Color {
        return when (kind) {
            DocKind.DARK_DOC -> Color(32 + rng.nextInt(25), 35 + rng.nextInt(25), 38 + rng.nextInt(25))
            DocKind.CARD -> {
                val palette = listOf(Color(196, 214, 236), Color(242, 242, 236), Color(195, 224, 198), Color(242, 224, 196), Color(224, 212, 236))
                palette[rng.nextInt(palette.size)]
            }
            DocKind.FAINT_SHEET -> when (surface) {
                Surface.WHITE_DESK -> Color(250, 250, 248)
                Surface.GREY_DESK -> Color(224, 224, 220)
                Surface.CREAM_DESK -> Color(244, 232, 196)
                else -> Color(238 + rng.nextInt(15), 238 + rng.nextInt(14), 232 + rng.nextInt(16))
            }
            else -> when (rng.nextInt(6)) {
                0 -> Color(250, 236, 145) // yellow legal pad
                1 -> Color(175, 204, 238) // blue tinted sheet
                2 -> Color(245, 235, 214) // cream paper
                else -> Color(245 + rng.nextInt(10), 245 + rng.nextInt(10), 240 + rng.nextInt(12))
            }
        }
    }

    private fun drawSurface(g: Graphics2D, w: Int, h: Int, surface: Surface, rng: Random) {
        val bg = when (surface) {
            Surface.WOOD_OAK -> Color(138 + rng.nextInt(24), 94 + rng.nextInt(20), 58 + rng.nextInt(16))
            Surface.WOOD_DARK -> Color(68 + rng.nextInt(20), 46 + rng.nextInt(14), 32 + rng.nextInt(12))
            Surface.MARBLE -> Color(212 + rng.nextInt(22), 210 + rng.nextInt(22), 206 + rng.nextInt(22))
            Surface.DARK_MAT -> Color(30 + rng.nextInt(16), 32 + rng.nextInt(16), 36 + rng.nextInt(16))
            Surface.GREY_DESK -> Color(196 + rng.nextInt(20), 196 + rng.nextInt(20), 192 + rng.nextInt(20))
            Surface.WHITE_DESK -> Color(234 + rng.nextInt(10), 234 + rng.nextInt(10), 232 + rng.nextInt(10))
            Surface.CREAM_DESK -> Color(232 + rng.nextInt(12), 218 + rng.nextInt(12), 178 + rng.nextInt(12))
            Surface.GREEN_DESK -> Color(46 + rng.nextInt(20), 112 + rng.nextInt(26), 74 + rng.nextInt(18))
            Surface.GRID_MAT -> Color(192 + rng.nextInt(24), 146 + rng.nextInt(24), 60 + rng.nextInt(20))
            Surface.FABRIC_STRIPE -> Color(150 + rng.nextInt(40), 145 + rng.nextInt(40), 140 + rng.nextInt(40))
        }
        g.color = bg
        g.fillRect(0, 0, w, h)

        when (surface) {
            Surface.WOOD_OAK, Surface.WOOD_DARK -> repeat(55) {
                val y = rng.nextInt(h)
                g.color = Color(if (rng.nextBoolean()) 60 else 180, 45, 28, 30 + rng.nextInt(38))
                g.stroke = BasicStroke(1f + rng.nextFloat() * 2.5f)
                g.drawLine(0, y, w, y + rng.nextInt(24) - 12)
            }
            Surface.MARBLE -> repeat(18) {
                g.color = Color(145, 145, 150, 22 + rng.nextInt(35))
                g.stroke = BasicStroke(1f + rng.nextFloat() * 3f)
                val x1 = rng.nextInt(w); val y1 = rng.nextInt(h)
                g.drawLine(x1, y1, x1 + rng.nextInt(w / 2) - w / 4, y1 + rng.nextInt(h / 2) - h / 4)
            }
            Surface.GRID_MAT -> {
                g.color = Color(24, 48, 145, 175)
                g.stroke = BasicStroke(max(4f, w * 0.015f))
                val stepX = max(28, w / 10)
                val stepY = max(24, h / 8)
                var x = -w / 4; while (x < w * 1.25) { g.drawLine(x, 0, x + w / 5, h); x += stepX }
                var y = -h / 4; while (y < h * 1.25) { g.drawLine(0, y, w, y + h / 8); y += stepY }
            }
            Surface.FABRIC_STRIPE -> {
                g.color = Color(80, 90, 110, 60)
                g.stroke = BasicStroke(max(2f, w * 0.008f))
                var x = 0; while (x < w) { g.drawLine(x, 0, x, h); x += max(14, w / 24) }
            }
            else -> Unit
        }
    }

    private fun drawSheetTexture(
        g: Graphics2D, w: Int, h: Int, bg: Color, faint: Boolean, spread: Boolean, receipt: Boolean, forceBorder: Boolean, rng: Random
    ) {
        g.color = bg
        g.fillRect(0, 0, w, h)
        val inkColor = if (faint) Color(95, 95, 100) else Color(28, 30, 35)
        val margin = if (receipt) 14f else 32f
        val cols = if (spread) listOf(margin to w / 2f - 18f, w / 2f + 18f to w - margin) else listOf(margin to w - margin)

        if (!faint) {
            cols.forEach { (x0, x1) ->
                var y = margin + 10f
                val headSize = if (receipt) 16 else 22
                g.color = inkColor
                g.font = Font(Font.SANS_SERIF, Font.BOLD, headSize)
                g.drawString("SCANPRO DOCUMENT", x0, y)
                y += headSize * 1.6f
                g.font = Font(Font.SANS_SERIF, Font.PLAIN, if (receipt) 11 else 13)
                while (y < h - margin - 18f) {
                    val lineLen = (x1 - x0) * (0.45f + rng.nextFloat() * 0.52f)
                    g.fillRect(x0.toInt(), y.toInt(), lineLen.toInt(), if (receipt) 4 else 5)
                    y += if (receipt) 11f else 14f
                    if (rng.nextInt(10) == 0) {
                        g.drawLine(x0.toInt(), y.toInt(), x1.toInt(), y.toInt())
                        y += 8f
                    }
                }
            }
        } else {
            // Minimal sparse notes
            g.color = inkColor
            g.stroke = BasicStroke(1.5f)
            repeat(8 + rng.nextInt(8)) {
                val y = (margin + rng.nextFloat() * (h - 2 * margin)).toInt()
                val x = (margin + rng.nextFloat() * (w * 0.25f)).toInt()
                g.drawLine(x, y, x + (w * (0.2f + rng.nextFloat() * 0.4f)).toInt(), y + rng.nextInt(5) - 2)
            }
        }

        // Printed dark frame (explicitly teaches ML scorer that thin printed borders are pages even under shadow!)
        if (forceBorder || (!spread && !receipt && rng.nextDouble() < 0.14)) {
            val inset = if (forceBorder && rng.nextDouble() < 0.72) 0 else if (rng.nextBoolean()) 0 else 10
            val thick = if (forceBorder) (14 + rng.nextInt(16)) else (12 + rng.nextInt(14))
            g.color = Color(25, 25, 30)
            g.fillRect(inset, inset, w - 2 * inset, thick)
            g.fillRect(inset, h - inset - thick, w - 2 * inset, thick)
            g.fillRect(inset, inset, thick, h - 2 * inset)
            g.fillRect(w - inset - thick, inset, thick, h - 2 * inset)
        }

        // Optional embedded colour image on page
        if (!faint && !receipt && rng.nextDouble() < 0.24) {
            val rx = (w * 0.16).toInt(); val ry = (h * 0.34).toInt()
            val rw = (w * 0.68).toInt(); val rh = (h * 0.32).toInt()
            g.paint = GradientPaint(rx.toFloat(), ry.toFloat(), Color(195, 48, 45), (rx + rw).toFloat(), (ry + rh).toFloat(), Color(42, 148, 65))
            g.fillRect(rx, ry, rw, rh)
        }

        if (spread) {
            g.paint = LinearGradientPaint(
                w / 2f - 28f, 0f, w / 2f + 28f, 0f,
                floatArrayOf(0f, 0.5f, 1f),
                arrayOf(Color(0, 0, 0, 0), Color(0, 0, 0, 125), Color(0, 0, 0, 0))
            )
            g.fillRect((w / 2f - 28f).toInt(), 0, 56, h)
        }
    }

    private fun drawDarkDocTexture(g: Graphics2D, w: Int, h: Int, rng: Random) {
        g.color = Color(34, 38, 44)
        g.fillRect(0, 0, w, h)
        g.color = Color(232, 232, 224)
        var y = 40
        while (y < h - 40) {
            val len = (w * (0.4 + rng.nextDouble() * 0.45)).toInt()
            g.fillRect(36, y, len, 6)
            y += 18
        }
    }

    private fun drawIdCardTexture(g: Graphics2D, w: Int, h: Int, cardColor: Color, rng: Random) {
        g.paint = GradientPaint(0f, 0f, cardColor, w.toFloat(), h.toFloat(), cardColor.darker())
        g.fillRect(0, 0, w, h)
        g.color = Color(cardColor.red / 2, cardColor.green / 2, (cardColor.blue * 3 / 4).coerceAtMost(255))
        g.fillRect(0, 0, w, (h * 0.16).toInt())
        g.color = Color(245, 245, 240)
        g.fillRect(20, 14, 150, 12)
        g.color = Color(215, 190, 160)
        g.fillRect((w * 0.06).toInt(), (h * 0.24).toInt(), (w * 0.26).toInt(), (h * 0.55).toInt())
        g.color = Color(212, 178, 92)
        g.fillRoundRect((w * 0.74).toInt(), (h * 0.28).toInt(), (w * 0.13).toInt(), (h * 0.16).toInt(), 6, 6)
        g.color = Color(35, 35, 42)
        repeat(5) { r ->
            g.fillRect((w * 0.37).toInt(), (h * 0.28 + r * h * 0.10).toInt(), (w * (0.28 + rng.nextFloat() * 0.22)).toInt(), 5)
        }
    }

    private fun drawHoldingFinger(g: Graphics2D, w: Int, h: Int, quad: List<P>, rng: Random) {
        val side = rng.nextInt(4)
        val a = quad[side]; val b = quad[(side + 1) % 4]
        val t = 0.25 + rng.nextDouble() * 0.5
        val px = a.x + (b.x - a.x) * t; val py = a.y + (b.y - a.y) * t
        val cx = quad.sumOf { it.x } / 4.0; val cy = quad.sumOf { it.y } / 4.0
        var nx = cx - px; var ny = cy - py
        val nLen = hypot(nx, ny).coerceAtLeast(1.0)
        nx /= nLen; ny /= nLen
        val r = min(w, h) * (0.028 + rng.nextDouble() * 0.018)
        val skinBase = when (rng.nextInt(3)) {
            0 -> Color(224, 182, 152)
            1 -> Color(188, 136, 102)
            else -> Color(132, 92, 68)
        }
        val startX = px - nx * r * 2.5
        val startY = py - ny * r * 2.5
        val endX = px + nx * r * 1.1
        val endY = py + ny * r * 1.1
        g.color = Color(0, 0, 0, 55)
        g.stroke = BasicStroke((r * 2.15).toFloat(), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.drawLine((startX + 3).toInt(), (startY + 4).toInt(), (endX + 3).toInt(), (endY + 4).toInt())
        g.color = skinBase
        g.stroke = BasicStroke((r * 2.0).toFloat(), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.drawLine(startX.toInt(), startY.toInt(), endX.toInt(), endY.toInt())
    }

    private fun drawDeskDistractor(g: Graphics2D, w: Int, h: Int, rng: Random) {
        val onRight = rng.nextBoolean()
        g.color = Color(20, 22, 26)
        val px = if (onRight) (w * 0.78).toInt() else (w * 0.04).toInt()
        g.fillRoundRect(px, (h * 0.30).toInt(), (w * 0.14).toInt(), (h * 0.38).toInt(), 14, 14)
    }

    private fun drawNegativeClutter(g: Graphics2D, w: Int, h: Int, kind: NegKind, rng: Random) {
        val sx = w / 1280f
        val sy = h / 960f
        when (kind) {
            NegKind.BARE -> Unit
            NegKind.DARK_LAPTOP, NegKind.SILVER_LAPTOP -> {
                val x = (w * (0.16 + rng.nextDouble() * 0.08)).toInt()
                val y = (h * (0.14 + rng.nextDouble() * 0.10)).toInt()
                val lw = (w * (0.52 + rng.nextDouble() * 0.14)).toInt()
                val lh = (h * (0.48 + rng.nextDouble() * 0.12)).toInt()
                g.color = if (kind == NegKind.SILVER_LAPTOP) Color(172 + rng.nextInt(20), 174 + rng.nextInt(20), 178 + rng.nextInt(20)) else Color(54, 56, 60)
                g.fillRoundRect(x, y, lw, lh, 12, 12)
                val bz = (20 * sx).toInt().coerceAtLeast(8)
                g.color = Color(24, 28, 36)
                g.fillRect(x + bz, y + bz, lw - 2 * bz, lh - 2 * bz)
                val inBz = (24 * sx).toInt().coerceAtLeast(8)
                g.color = Color(210 + rng.nextInt(32), 215 + rng.nextInt(30), 225 + rng.nextInt(25))
                g.fillRect(x + bz + inBz, y + bz + inBz, lw - 2 * (bz + inBz), lh - 2 * (bz + inBz))
            }
            NegKind.TABLET_DOC -> {
                val tw = (w * (0.36 + rng.nextDouble() * 0.16)).toInt()
                val th = (h * (0.64 + rng.nextDouble() * 0.18)).toInt()
                val x = ((w - tw) / 2 + (rng.nextDouble() - 0.5) * w * 0.15).toInt()
                val y = ((h - th) / 2 + (rng.nextDouble() - 0.5) * h * 0.10).toInt()
                g.color = Color(14, 14, 18)
                g.fillRoundRect(x, y, tw, th, 18, 18)
                val bzX = (tw * 0.065).toInt().coerceAtLeast(6)
                val bzY = (th * 0.055).toInt().coerceAtLeast(8)
                g.color = Color(244, 245, 244)
                g.fillRect(x + bzX, y + bzY, tw - 2 * bzX, th - 2 * bzY)
                g.color = Color(42, 42, 46)
                var ry = y + bzY + 12
                while (ry < y + th - bzY - 10) {
                    val rw = ((tw - 2 * bzX - 16) * (0.4 + rng.nextDouble() * 0.5)).toInt()
                    g.fillRect(x + bzX + 8, ry, rw, 3)
                    ry += max(7, (12 * sy).toInt())
                }
            }
            NegKind.KEYBOARD -> {
                val kw = (w * 0.68).toInt(); val kh = (h * 0.30).toInt()
                val x = ((w - kw) / 2); val y = ((h - kh) / 2)
                g.color = Color(38, 38, 42)
                g.fillRoundRect(x, y, kw, kh, 12, 12)
                g.color = Color(220, 220, 224)
                val cw = kw / 15; val ch = kh / 5
                for (r in 0 until 5) for (c in 0 until 15) {
                    g.fillRoundRect(x + 8 + c * cw, y + 6 + r * ch, (cw * 0.78).toInt(), (ch * 0.76).toInt(), 3, 3)
                }
            }
            NegKind.NOTEBOOK_COVER -> {
                val nw = (w * (0.36 + rng.nextDouble() * 0.14)).toInt()
                val nh = (h * (0.58 + rng.nextDouble() * 0.16)).toInt()
                val x = ((w - nw) / 2 + (rng.nextDouble() - 0.5) * w * 0.14).toInt()
                val y = ((h - nh) / 2 + (rng.nextDouble() - 0.5) * h * 0.10).toInt()
                val coverColors = listOf(Color(38, 44, 58), Color(115, 36, 44), Color(28, 30, 34), Color(42, 72, 62))
                val cov = coverColors[rng.nextInt(coverColors.size)]
                g.color = Color(0, 0, 0, 75)
                g.fillRoundRect(x + 5, y + 6, nw, nh, 14, 14)
                g.color = cov
                g.fillRoundRect(x, y, nw, nh, 14, 14)
                g.color = cov.darker()
                g.fillRect(x, y, (nw * 0.08).toInt(), nh)
                g.color = Color(205, 175, 115)
                g.fillRect(x + (nw * 0.25).toInt(), y + (nh * 0.22).toInt(), (nw * 0.50).toInt(), (nh * 0.09).toInt())
                g.color = Color(18, 18, 22)
                g.fillRect(x + nw - (nw * 0.12).toInt(), y, (6 * sx).toInt().coerceAtLeast(3), nh)
            }
            NegKind.CLUTTER_MIX -> {
                g.color = Color(235, 234, 230)
                g.fillOval((w * 0.22).toInt(), (h * 0.28).toInt(), (h * 0.28).toInt(), (h * 0.28).toInt())
                g.color = Color(145, 65, 42)
                g.fillOval((w * 0.25).toInt(), (h * 0.32).toInt(), (h * 0.20).toInt(), (h * 0.20).toInt())
                g.color = Color(16, 42, 155)
                g.stroke = BasicStroke(max(3f, 8 * sx))
                g.drawLine((w * 0.55).toInt(), (h * 0.30).toInt(), (w * 0.80).toInt(), (h * 0.66).toInt())
                // Spiral dark notebook
                g.color = Color(170, 28, 38)
                g.fillRect((w * 0.36).toInt(), (h * 0.16).toInt(), (w * 0.32).toInt(), (h * 0.58).toInt())
            }
        }
    }

    private fun bufToMatRgb(img: BufferedImage): Mat {
        val px = (img.raster.dataBuffer as DataBufferInt).data
        val bytes = ByteArray(px.size * 3)
        for (i in px.indices) {
            val p = px[i]
            bytes[i * 3] = (p and 255).toByte()
            bytes[i * 3 + 1] = ((p shr 8) and 255).toByte()
            bytes[i * 3 + 2] = ((p shr 16) and 255).toByte()
        }
        return Mat(img.height, img.width, CvType.CV_8UC3).also { it.put(0, 0, bytes) }
    }

    private fun matToBufRgb(m: Mat): BufferedImage {
        val img = BufferedImage(m.cols(), m.rows(), BufferedImage.TYPE_INT_RGB)
        val bytes = ByteArray(m.cols() * m.rows() * 3)
        m.get(0, 0, bytes)
        val px = (img.raster.dataBuffer as DataBufferInt).data
        for (i in px.indices) {
            px[i] = ((bytes[i * 3 + 2].toInt() and 255) shl 16) or
                ((bytes[i * 3 + 1].toInt() and 255) shl 8) or
                (bytes[i * 3].toInt() and 255)
        }
        return img
    }
}
