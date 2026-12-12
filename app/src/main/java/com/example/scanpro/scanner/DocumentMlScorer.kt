package com.example.scanpro.scanner

import org.opencv.core.Mat
import org.opencv.core.Point
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Output of [DocumentSegmenter] (or desktop TFLite verifier) at `[MlPreprocess.MODEL_W] x [MlPreprocess.MODEL_H]`.
 */
data class MlSegmentation(
    val pageProb: FloatArray,
    val boundaryProb: FloatArray,
    val width: Int = MlPreprocess.MODEL_W,
    val height: Int = MlPreprocess.MODEL_H
) {
    /** Mean foreground page probability across the entire frame; low (< 0.04) strongly indicates a bare/clutter frame. */
    fun foregroundRatio(threshold: Float = 0.45f): Float {
        var hits = 0
        for (p in pageProb) if (p >= threshold) hits++
        return hits.toFloat() / pageProb.size.coerceAtLeast(1)
    }

    override fun equals(other: Any?): Boolean = this === other || (other is MlSegmentation && width == other.width && height == other.height && pageProb.contentEquals(other.pageProb) && boundaryProb.contentEquals(other.boundaryProb))
    override fun hashCode(): Int = (pageProb.contentHashCode() * 31 + boundaryProb.contentHashCode()) * 31 + width
}

/**
 * Trained neural candidate reranker & page-vs-clutter classifier.
 *
 * Extracts 18 fast, normalized geometric, visual edge/bezel, and neural-segmentation-agreement features for each
 * candidate quad without allocating OpenCV Mats (< 0.03 ms/candidate), and evaluates dual compact MLPs:
 *  - Hybrid MLP (18 -> 16 -> 2): used when neural segmentation probabilities are available.
 *  - Visual Fallback MLP (14 -> 14 -> 2): used when running in pure OpenCV grayscale-only mode.
 *
 * Output vector `[fitProb, isPageProb]`:
 *  - `fitProb`: expected completeness & boundary alignment against the true document (`[0, 1]`).
 *  - `isPageProb`: posterior probability that the outlined region is a scannable document rather than clutter
 *    such as a silver/dark laptop, tablet screen, keyboard, notebook cover, or desk pattern (`[0, 1]`).
 */
object DocumentMlScorer {
    const val BASE_FEATURES = 14
    const val TOTAL_FEATURES = 18

    data class Prediction(
        val fitProb: Float,
        val isPageProb: Float,
        val features: FloatArray
    ) {
        override fun equals(other: Any?): Boolean = this === other || (other is Prediction && fitProb == other.fitProb && isPageProb == other.isPageProb && features.contentEquals(other.features))
        override fun hashCode(): Int = (fitProb.hashCode() * 31 + isPageProb.hashCode()) * 31 + features.contentHashCode()
    }

    private val grayThreadBuf = ThreadLocal<ByteArray>()

    fun obtainGrayBytes(gray: Mat): ByteArray {
        val needed = gray.cols() * gray.rows()
        var buf = grayThreadBuf.get()
        if (buf == null || buf.size < needed) {
            buf = ByteArray(needed)
            grayThreadBuf.set(buf)
        }
        gray.get(0, 0, buf)
        return buf
    }

    /**
     * Computes all [TOTAL_FEATURES] normalized features for ordered 4-corner [points] in analysis pixel space
     * (`[width] x [height]`). Feature slots `14..17` are zeroed when [mlSeg] is null.
     */
    fun extractFeatures(
        points: List<Point>,
        grayBytes: ByteArray,
        width: Int,
        height: Int,
        areaRatio: Double,
        rectangularity: Double,
        angleScore: Double,
        edgeBalance: Double,
        onBorderCount: Int,
        mlSeg: MlSegmentation?
    ): FloatArray {
        val f = FloatArray(TOTAL_FEATURES)
        f[0] = areaRatio.toFloat().coerceIn(0f, 1f)
        f[1] = rectangularity.toFloat().coerceIn(0f, 1f)
        f[2] = angleScore.toFloat().coerceIn(0f, 1f)
        f[3] = edgeBalance.toFloat().coerceIn(0f, 1f)
        f[4] = (onBorderCount / 4.0).toFloat().coerceIn(0f, 1f)

        val cx = points.sumOf { it.x } / 4.0
        val cy = points.sumOf { it.y } / 4.0

        fun pxAt(x: Double, y: Double): Int? {
            val xi = x.toInt()
            val yi = y.toInt()
            return if (xi < 0 || yi < 0 || xi >= width || yi >= height) null else grayBytes[yi * width + xi].toInt() and 0xFF
        }

        // Centre statistics (8x8 grid over middle 50% of quad)
        var cSum = 0.0
        var cSq = 0.0
        var cCnt = 0
        for (i in 0 until 8) {
            val u = 0.25 + 0.5 * (i + 0.5) / 8.0
            for (j in 0 until 8) {
                val v = 0.25 + 0.5 * (j + 0.5) / 8.0
                val tx = points[0].x + (points[1].x - points[0].x) * u
                val ty = points[0].y + (points[1].y - points[0].y) * u
                val bx = points[3].x + (points[2].x - points[3].x) * u
                val by = points[3].y + (points[2].y - points[3].y) * u
                val valPx = pxAt(tx + (bx - tx) * v, ty + (by - ty) * v) ?: continue
                cSum += valPx
                cSq += valPx * valPx
                cCnt++
            }
        }
        val centreMean = if (cCnt > 0) cSum / cCnt else 128.0
        val centreVar = if (cCnt > 1) max(0.0, cSq / cCnt - centreMean * centreMean) else 0.0
        val centreStd = sqrt(centreVar)

        var jumpSum = 0.0
        var jumpCnt = 0
        var minSideJump = Double.MAX_VALUE
        var edgeHits = 0
        var signedPos = 0
        var signedNeg = 0
        var outSum = 0.0
        var outCnt = 0
        var inNearSum = 0.0
        var inNearSq = 0.0
        var inNearCnt = 0
        var framedSides = 0
        var deepBezelSides = 0
        var outerBezelSides = 0
        var overshootCnt = 0
        var overshootTotal = 0

        for (s in 0 until 4) {
            val a = points[s]
            val b = points[(s + 1) % 4]
            val len = hypot(b.x - a.x, b.y - a.y)
            if (len < 6.0) continue
            val tx = (b.x - a.x) / len
            val ty = (b.y - a.y) / len
            var nx = -ty
            var ny = tx
            if (nx * (cx - (a.x + b.x) * 0.5) + ny * (cy - (a.y + b.y) * 0.5) < 0.0) {
                nx = -nx; ny = -ny
            }

            var sJump = 0.0
            var sCnt = 0
            var rimSumNear = 0.0; var rimNearN = 0
            var rimSumDeep = 0.0; var rimDeepN = 0
            var rimOutSum = 0.0; var rimOutN = 0
            var outMoat10Sum = 0.0; var outMoat10N = 0
            var outMoat20Sum = 0.0; var outMoat20N = 0
            var outMoat30Sum = 0.0; var outMoat30N = 0
            var outFarSum = 0.0; var outFarN = 0
            val deepIn = max(36.0, min(width, height) * 0.055)

            val steps = 16
            for (k in 1 until steps) {
                val u = k.toDouble() / steps
                val px = a.x + (b.x - a.x) * u
                val py = a.y + (b.y - a.y) * u
                val vIn = pxAt(px + nx * 3.5, py + ny * 3.5)
                val vOut = pxAt(px - nx * 4.0, py - ny * 4.0)
                if (vIn != null && vOut != null) {
                    val diff = vIn - vOut
                    val aDiff = abs(diff).toDouble()
                    sJump += aDiff; sCnt++
                    jumpSum += aDiff; jumpCnt++
                    if (aDiff >= 8.0) edgeHits++
                    if (diff >= 5) signedPos++ else if (diff <= -5) signedNeg++
                }
                if (vOut != null) {
                    outSum += vOut; outCnt++
                    rimOutSum += vOut; rimOutN++
                }
                val vNear = pxAt(px + nx * 6.5, py + ny * 6.5)
                if (vNear != null) {
                    inNearSum += vNear
                    inNearSq += vNear * vNear
                    inNearCnt++
                    rimSumNear += vNear; rimNearN++
                }
                val vDeep = pxAt(px + nx * deepIn, py + ny * deepIn)
                if (vDeep != null) {
                    rimSumDeep += vDeep; rimDeepN++
                }
                pxAt(px - nx * 10.0, py - ny * 10.0)?.let { outMoat10Sum += it; outMoat10N++ }
                pxAt(px - nx * 20.0, py - ny * 20.0)?.let { outMoat20Sum += it; outMoat20N++ }
                pxAt(px - nx * 30.0, py - ny * 30.0)?.let { outMoat30Sum += it; outMoat30N++ }
                pxAt(px - nx * 52.0, py - ny * 52.0)?.let { outFarSum += it; outFarN++ }
            }

            if (sCnt > 0) minSideJump = min(minSideJump, sJump / sCnt) else minSideJump = 0.0
            if (rimNearN >= 5 && rimOutN >= 5) {
                val nearMean = rimSumNear / rimNearN
                val outMean = rimOutSum / rimOutN
                if (nearMean + 24.0 <= outMean && nearMean + 24.0 <= centreMean) {
                    framedSides++
                }
                if (rimDeepN >= 5) {
                    val deepMean = rimSumDeep / rimDeepN
                    // Laptop body / wide bezel (37+ px): either stays dark with no rebound back to paper (dark laptop),
                    // or plunges from a bright metallic rim into a pitch-dark inner screen bezel (silver laptop).
                    val staysDarkNoRebound = nearMean + 22.0 <= centreMean && deepMean < nearMean + 28.0 && deepMean + 20.0 <= centreMean
                    val metallicOuterIntoInnerBezel = nearMean >= 110.0 && deepMean + 38.0 <= nearMean && deepMean <= 75.0
                    if (staysDarkNoRebound || metallicOuterIntoInnerBezel) {
                        deepBezelSides++
                    }
                }
                if (outFarN >= 5) {
                    val farMean = outFarSum / outFarN
                    var minMoatMean = Double.MAX_VALUE
                    if (outMoat10N >= 5) minMoatMean = min(minMoatMean, outMoat10Sum / outMoat10N)
                    if (outMoat20N >= 5) minMoatMean = min(minMoatMean, outMoat20Sum / outMoat20N)
                    if (outMoat30N >= 5) minMoatMean = min(minMoatMean, outMoat30Sum / outMoat30N)
                    // A tablet / phone screen sits inside a pitch-dark outer bezel moat wrapped by a brighter desk.
                    if (minMoatMean <= 48.0 && minMoatMean + 35.0 <= nearMean && minMoatMean + 24.0 <= farMean) {
                        outerBezelSides++
                    }
                }
            }

            // Line extension overshoot outside both corners (distinguishes grid mats/furniture lines from isolated sheets)
            for (endSign in listOf(-1.0, 1.0)) {
                val ox = if (endSign < 0) a.x - tx * 14.0 else b.x + tx * 14.0
                val oy = if (endSign < 0) a.y - ty * 14.0 else b.y + ty * 14.0
                val e1 = pxAt(ox + nx * 3.5, oy + ny * 3.5)
                val e2 = pxAt(ox - nx * 3.5, oy - ny * 3.5)
                if (e1 != null && e2 != null) {
                    overshootTotal++
                    if (abs(e1 - e2) >= 12) overshootCnt++
                }
            }
        }

        val meanJump = if (jumpCnt > 0) jumpSum / jumpCnt else 0.0
        val outMean = if (outCnt > 0) outSum / outCnt else centreMean
        val signedConsistency = if (jumpCnt > 0) abs(signedPos - signedNeg).toDouble() / jumpCnt else 0.0

        f[5] = (meanJump / 42.0).toFloat().coerceIn(0f, 1f)
        f[6] = ((if (minSideJump == Double.MAX_VALUE) 0.0 else minSideJump) / 28.0).toFloat().coerceIn(0f, 1f)
        f[7] = (if (jumpCnt > 0) edgeHits.toDouble() / jumpCnt else 0.0).toFloat().coerceIn(0f, 1f)
        f[8] = signedConsistency.toFloat().coerceIn(0f, 1f)
        f[9] = (abs(centreMean - outMean) / 55.0).toFloat().coerceIn(0f, 1f)
        f[10] = (framedSides / 4.0).toFloat().coerceIn(0f, 1f)
        f[11] = (deepBezelSides / 4.0).toFloat().coerceIn(0f, 1f)
        f[12] = (outerBezelSides / 4.0).toFloat().coerceIn(0f, 1f)
        f[13] = (0.65 * (if (overshootTotal > 0) overshootCnt.toDouble() / overshootTotal else 0.0) +
            0.35 * (centreStd / 65.0).coerceIn(0.0, 1.0)).toFloat().coerceIn(0f, 1f)

        if (mlSeg != null) {
            val mw = mlSeg.width
            val mh = mlSeg.height
            val sx = mw.toDouble() / width
            val sy = mh.toDouble() / height
            val mp = points.map { Pair(it.x * sx, it.y * sy) }

            // Compute quad signed orientation & half-plane inequalities at ML resolution
            val signedArea2 = (mp[1].first - mp[0].first) * (mp[2].second - mp[0].second) -
                (mp[1].second - mp[0].second) * (mp[2].first - mp[0].first)
            val ori = if (signedArea2 >= 0.0) 1.0 else -1.0

            val minX = floorCoord(mp.minOf { it.first } - 3.0).coerceIn(0, mw - 1)
            val maxX = ceilCoord(mp.maxOf { it.first } + 3.0).coerceIn(0, mw - 1)
            val minY = floorCoord(mp.minOf { it.second } - 3.0).coerceIn(0, mh - 1)
            val maxY = ceilCoord(mp.maxOf { it.second } + 3.0).coerceIn(0, mh - 1)

            val ax0 = mp[0].first; val ay0 = mp[0].second; val dx0 = mp[1].first - ax0; val dy0 = mp[1].second - ay0
            val ax1 = mp[1].first; val ay1 = mp[1].second; val dx1 = mp[2].first - ax1; val dy1 = mp[2].second - ay1
            val ax2 = mp[2].first; val ay2 = mp[2].second; val dx2 = mp[3].first - ax2; val dy2 = mp[3].second - ay2
            val ax3 = mp[3].first; val ay3 = mp[3].second; val dx3 = mp[0].first - ax3; val dy3 = mp[0].second - ay3

            var inProbSum = 0.0
            var inCount = 0
            var interSum = 0.0
            var quadAreaPx = 0.0
            var maskSumAll = 0.0
            var outRingSum = 0.0
            var outRingCnt = 0

            val pageProb = mlSeg.pageProb
            for (p in pageProb) maskSumAll += p

            for (y in minY..maxY) {
                val py = y + 0.5
                val rowOff = y * mw
                for (x in minX..maxX) {
                    val px = x + 0.5
                    val c0 = (dx0 * (py - ay0) - dy0 * (px - ax0)) * ori
                    val c1 = (dx1 * (py - ay1) - dy1 * (px - ax1)) * ori
                    val c2 = (dx2 * (py - ay2) - dy2 * (px - ax2)) * ori
                    val c3 = (dx3 * (py - ay3) - dy3 * (px - ax3)) * ori
                    val pVal = pageProb[rowOff + x]
                    if (c0 >= 0.0 && c1 >= 0.0 && c2 >= 0.0 && c3 >= 0.0) {
                        inProbSum += pVal
                        interSum += pVal
                        inCount++
                        quadAreaPx += 1.0
                    } else {
                        outRingSum += pVal
                        outRingCnt++
                    }
                }
            }

            // Soft IoU over the entire 96x128 grid
            val union = quadAreaPx + maskSumAll - interSum
            val mlIoU = if (union > 1e-3) interSum / union else 0.0

            // Sample boundary probability along all 4 sides
            var bndSum = 0.0
            var bndCnt = 0
            val bndProb = mlSeg.boundaryProb
            for (s in 0 until 4) {
                val p0 = mp[s]
                val p1 = mp[(s + 1) % 4]
                for (k in 0..16) {
                    val u = k / 16.0
                    val bx = (p0.first + (p1.first - p0.first) * u).toInt().coerceIn(0, mw - 1)
                    val by = (p0.second + (p1.second - p0.second) * u).toInt().coerceIn(0, mh - 1)
                    // 3x3 max around perimeter pixel so sub-cell alignment doesn't miss crisp thin peaks
                    var localMax = bndProb[by * mw + bx]
                    if (bx > 0) localMax = max(localMax, bndProb[by * mw + bx - 1])
                    if (bx + 1 < mw) localMax = max(localMax, bndProb[by * mw + bx + 1])
                    if (by > 0) localMax = max(localMax, bndProb[(by - 1) * mw + bx])
                    if (by + 1 < mh) localMax = max(localMax, bndProb[(by + 1) * mw + bx])
                    bndSum += localMax
                    bndCnt++
                }
            }

            f[14] = (if (inCount > 0) inProbSum / inCount else 0.0).toFloat().coerceIn(0f, 1f)
            f[15] = (if (outRingCnt > 0) outRingSum / outRingCnt else 0.0).toFloat().coerceIn(0f, 1f)
            f[16] = mlIoU.toFloat().coerceIn(0f, 1f)
            f[17] = (if (bndCnt > 0) bndSum / bndCnt else 0.0).toFloat().coerceIn(0f, 1f)
        }
        return f
    }

    private fun floorCoord(v: Double): Int = floor(v).toInt()
    private fun ceilCoord(v: Double): Int = ceil(v).toInt()

    private fun sigmoid(x: Float): Float = if (x >= 0f) {
        1f / (1f + exp(-x))
    } else {
        val e = exp(x)
        e / (1f + e)
    }

    private fun runMlp(
        features: FloatArray,
        nIn: Int,
        nHidden: Int,
        w1: FloatArray,
        b1: FloatArray,
        w2: FloatArray,
        b2: FloatArray
    ): Pair<Float, Float> {
        val h = FloatArray(nHidden)
        for (j in 0 until nHidden) {
            var s = b1[j]
            val off = j * nIn
            for (i in 0 until nIn) s += features[i] * w1[off + i]
            h[j] = if (s > 0f) s else 0f
        }
        var o0 = b2[0]
        var o1 = b2[1]
        for (j in 0 until nHidden) {
            o0 += h[j] * w2[j]
            o1 += h[j] * w2[nHidden + j]
        }
        return sigmoid(o0) to sigmoid(o1)
    }

    /** Returns null until trained weights are populated by `CandidateScorerTrainer`. */
    fun predict(features: FloatArray, withMl: Boolean): Prediction? {
        if (!IS_TRAINED) return null
        val (fit, isPage) = if (withMl) {
            runMlp(features, TOTAL_FEATURES, HYB_HIDDEN, HYB_W1, HYB_B1, HYB_W2, HYB_B2)
        } else {
            runMlp(features, BASE_FEATURES, FB_HIDDEN, FB_W1, FB_B1, FB_W2, FB_B2)
        }
        // T82: with RANK_BY_FIT off the scorer is a page-or-clutter classifier only. The detector ranks by
        // (heuristic * 0.52 + fit * 0.48 + precise bonus) * (0.2 + 0.8 * isPage); a constant fit keeps the OpenCV
        // ranking between outlines of the same object (v1's learned fit reordered them and cost corner accuracy under
        // hard shadows, R106) while isPage still demotes clutter.
        return Prediction(if (RANK_BY_FIT) fit else FIT_NEUTRAL, isPage, features)
    }

    private const val FIT_NEUTRAL = 0.5f

    // <TRAINED_WEIGHTS_START>
    /**
     * The learned page finder is OFF for release 1.0 (R106): it scored a synthetic tablet screen as a page (0.94 against
     * a limit of 0.42) and has not been checked on real photos. While this is false the OpenCV ranking is used, the model
     * is never loaded and no frame is segmented ([DocumentMlRuntime]). The weights below stay in place; turning the finder
     * back on is part of R97, after a comparison of both on the real-photo set.
     */
    internal const val IS_TRAINED = false
    private const val RANK_BY_FIT = true
    private const val HYB_HIDDEN = 16
    private val HYB_W1 = floatArrayOf(
        0.846877f, -0.680796f, 0.136044f, -0.212600f, 0.747407f, 0.025585f, 0.063680f, 0.146966f, 
        0.096742f, -0.409632f, -0.019976f, -0.310633f, -0.456689f, -0.196127f, 0.394530f, -1.934606f, 
        1.238986f, 1.547014f, -0.077209f, -0.184770f, -0.126258f, -0.378100f, 0.087316f, 0.305485f, 
        0.363842f, -0.643565f, 0.206322f, -0.151216f, -0.087904f, 0.066853f, 0.016007f, -0.177050f, 
        -0.113006f, -0.136857f, -0.410664f, 0.198641f, -0.168069f, -0.385486f, 0.120483f, -0.003328f, 
        -0.075119f, -0.815890f, -0.054887f, 0.381792f, -0.384355f, -0.622818f, 0.502912f, -0.463116f, 
        -0.485076f, 0.128263f, -0.481522f, 0.261262f, -0.023794f, -0.235795f, 0.450518f, -0.495245f, 
        0.080483f, -0.341494f, 0.252235f, -0.690735f, -0.877324f, 0.080499f, -0.110527f, 0.426511f, 
        -0.329655f, 0.005767f, 0.166656f, -0.196885f, 0.200499f, 0.074431f, -0.085350f, 0.296246f, 
        0.352177f, 0.655728f, 0.417473f, 0.004545f, 0.318671f, -0.032582f, 0.928295f, 0.444560f, 
        0.274567f, 0.526914f, 0.270894f, 0.023040f, 0.505073f, 0.140545f, -0.297127f, 0.382604f, 
        -1.282561f, -0.247376f, 2.203276f, -0.571954f, 0.132031f, -0.204621f, 0.365542f, -0.272399f, 
        0.437207f, 0.146786f, 0.397458f, 0.049256f, 0.028616f, 0.590197f, -0.067708f, 0.074110f, 
        1.326789f, 0.170014f, 1.484497f, 0.303604f, 0.077955f, 0.883469f, 0.401253f, 0.599654f, 
        0.692564f, -0.325914f, -2.241112f, -0.544321f, -1.199406f, -0.795075f, -2.741450f, 0.400083f, 
        2.852054f, 0.621654f, -0.953764f, -1.400231f, 0.483722f, 1.458261f, 0.472598f, -0.543907f, 
        -0.037467f, 0.114850f, 0.211798f, 0.036467f, 0.248387f, -0.241145f, -0.187464f, 0.061024f, 
        -0.810949f, 0.170076f, -0.442936f, 0.053157f, 0.726283f, -0.423432f, 1.968051f, 0.277250f, 
        -0.250881f, -0.421950f, -0.052192f, -0.385331f, -0.344038f, 1.026977f, -0.341342f, -0.293567f, 
        -0.339584f, 0.286238f, -0.588302f, 0.434408f, 0.009062f, -0.157226f, -0.563864f, -0.306671f, 
        -0.133588f, 0.067789f, -0.359331f, -0.300068f, -0.104238f, -0.200525f, -0.360661f, -0.087085f, 
        -0.132219f, -0.635502f, -0.410604f, 0.120555f, -0.047103f, 0.168975f, 0.285370f, 0.271972f, 
        -0.380059f, 0.090561f, -0.032855f, -0.474675f, -0.092359f, -0.248242f, -0.289035f, -0.297954f, 
        -0.178344f, -0.181019f, -0.271016f, 0.030870f, 0.146823f, 0.020826f, -0.010534f, 0.335792f, 
        -0.323026f, 0.069436f, 0.009782f, -0.474722f, -0.698359f, -0.104661f, 0.341600f, -0.410521f, 
        -0.040087f, 0.435239f, 0.204354f, -0.242812f, 0.293455f, 0.259892f, -0.066031f, 0.073732f, 
        -0.621957f, 0.388474f, -0.128497f, -0.211467f, 0.982892f, -0.034294f, 0.830421f, 0.350446f, 
        0.417608f, 0.061182f, -0.563294f, 0.255884f, 0.057156f, 0.272457f, 0.064390f, -0.483959f, 
        0.057789f, -0.104332f, -0.940465f, -0.001092f, -0.212335f, -0.089444f, 0.418221f, -0.338840f, 
        0.523116f, 0.053078f, -0.769322f, 0.851512f, 0.644385f, 0.299904f, 0.211912f, 0.138387f, 
        0.094007f, 0.285773f, 0.665944f, 0.042535f, 1.277097f, 0.634322f, 0.510959f, 0.177313f, 
        -0.790239f, -0.536121f, -0.915546f, -0.101556f, -1.353804f, 0.518317f, 0.594408f, -0.597148f, 
        -1.954527f, 0.170132f, 0.533481f, 0.368217f, -0.148548f, 0.386491f, 1.191166f, -1.287534f, 
        0.634641f, 0.320727f, 0.083727f, 0.100279f, -0.213883f, -0.435072f, 2.067745f, -0.537077f, 
        -0.004133f, 0.471039f, -0.637883f, -0.481975f, -0.388948f, 0.398066f, 0.587658f, -0.309614f, 
        -0.516560f, 0.385270f, -0.100095f, -0.629713f, 1.324660f, -0.120012f, 1.172977f, 0.177507f
    )
    private val HYB_B1 = floatArrayOf(
        -0.632209f, 0.000000f, -0.167812f, -0.316870f, 0.568326f, -0.740037f, 1.495432f, -0.338166f, 
        -0.199542f, -0.122688f, -0.122549f, -0.291172f, 0.116877f, 0.966897f, 0.545199f, -0.729607f
    )
    private val HYB_W2 = floatArrayOf(
        1.267843f, 0.070408f, -0.086484f, -0.125648f, -0.706882f, 1.104186f, -0.699455f, -0.083056f, 
        0.761284f, 0.208031f, 0.117643f, 0.799868f, -0.445784f, -0.640665f, -0.414179f, 0.467559f, 
        1.073019f, 0.050214f, -0.031461f, 0.067414f, -1.193797f, 2.198151f, -2.075802f, 1.748785f, 
        -0.333839f, -0.212053f, -0.127219f, 0.689028f, 0.389696f, -0.809875f, -1.550168f, 1.822940f
    )
    private val HYB_B2 = floatArrayOf(
        -0.338360f, -0.444237f
    )

    private const val FB_HIDDEN = 14
    private val FB_W1 = floatArrayOf(
        1.906472f, 0.553604f, 1.344564f, -0.392332f, -0.143841f, -0.446460f, -2.082499f, -1.173989f, 
        -1.541981f, 0.501791f, 0.439258f, -0.425011f, -0.905882f, -3.399657f, -1.267655f, 2.766356f, 
        3.672221f, -2.440361f, -2.287228f, -1.026530f, 0.952631f, -0.525970f, 0.510409f, -0.283528f, 
        0.296987f, 0.317555f, 0.220070f, -0.570664f, -0.244203f, -0.793932f, -0.018868f, 0.315650f, 
        0.014755f, -0.346728f, -0.271204f, -0.510633f, -0.294347f, -0.177000f, -0.132807f, 0.048610f, 
        -0.132665f, 0.520601f, -0.598169f, 0.952315f, -0.682290f, 0.027786f, -0.893573f, -0.556242f, 
        0.449463f, 0.001925f, 0.048897f, 0.790184f, -0.536831f, 0.743774f, -0.193441f, 0.141789f, 
        -0.142147f, 0.020708f, -0.291937f, -0.492339f, -0.250946f, 0.013622f, -0.080757f, 0.427582f, 
        -0.586934f, -0.157115f, -0.230171f, 0.038802f, 0.414768f, -0.514742f, 0.234726f, -0.639854f, 
        -0.769276f, -0.178678f, -0.541399f, 0.318414f, -0.022494f, -0.182025f, -0.205480f, 0.235989f, 
        -0.738807f, 0.173335f, -0.507718f, 0.334461f, 0.491445f, -0.270571f, 0.002846f, -0.364756f, 
        -0.313939f, -0.585797f, -0.092310f, 0.079631f, 0.030971f, -0.495514f, 0.283102f, -0.089467f, 
        0.500058f, -0.859134f, -1.074130f, 2.622576f, 3.474903f, -2.361981f, 0.324631f, -0.856162f, 
        0.342700f, -0.829141f, 1.593505f, -0.117852f, 0.789298f, 0.340770f, 0.208855f, -1.428836f, 
        2.179573f, -1.139547f, -0.039750f, 0.620475f, 1.158493f, 1.626931f, -0.503369f, 0.871618f, 
        -0.027187f, -0.265527f, 0.705596f, 0.930251f, 0.362086f, 1.184330f, -0.809004f, 0.805189f, 
        -0.924831f, -2.252392f, 2.460568f, 1.080269f, -0.918916f, 0.895213f, 0.075558f, -0.425863f, 
        -0.289263f, 0.885196f, 0.028464f, 1.434947f, -0.650896f, -0.368995f, 0.018626f, -0.525815f, 
        -0.451262f, 0.168169f, 0.244099f, -0.471182f, -0.133734f, 0.028960f, -0.290198f, -0.384596f, 
        -0.009755f, 0.962045f, -0.138946f, 0.015514f, -0.435147f, -0.171754f, 0.116483f, -0.195999f, 
        -0.864161f, -0.356891f, 0.177490f, 0.041710f, -0.259233f, -0.105315f, -0.253702f, -0.307544f, 
        -0.893193f, -0.503520f, -0.263052f, 0.063151f, -0.621966f, 0.154155f, 0.534745f, 0.275934f, 
        -0.468815f, -0.329055f, -0.374629f, 0.101581f, -0.088532f, 0.346223f, -2.906340f, 2.474385f, 
        1.932428f, -2.324510f, -2.939076f, 0.179137f, 0.479609f, -1.006912f, -0.662873f, 0.259838f, 
        0.672026f, -0.709686f, 0.524730f, 1.866126f
    )
    private val FB_B1 = floatArrayOf(
        -0.362746f, -2.497512f, 0.000000f, -0.053927f, -0.095963f, -0.034143f, -0.187717f, -2.672903f, 
        -0.302818f, 1.150287f, 0.000000f, -0.161312f, -0.213824f, -0.313105f
    )
    private val FB_W2 = floatArrayOf(
        -1.746877f, -2.813302f, 0.433754f, -0.178617f, 0.326857f, -0.448507f, 0.112757f, -0.948056f, 
        1.201519f, -2.090404f, -0.023342f, 0.104230f, -0.008623f, -2.026126f, -2.959395f, -3.095632f, 
        -0.357919f, -0.520547f, -0.027730f, 0.360973f, 0.203152f, -2.099754f, 1.978691f, -2.868461f, 
        -0.451716f, 0.582270f, -0.422297f, -2.867614f
    )
    private val FB_B2 = floatArrayOf(
        -0.216084f, 0.003137f
    )
    // <TRAINED_WEIGHTS_END>
}
