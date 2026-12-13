import java.util.Random
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Differentiable compact Mobile Residual-UNet trained from scratch in pure Kotlin.
 * Every operator maps 1-to-1 onto TFLite builtin ops (`CONV_2D`, `DEPTHWISE_CONV_2D`,
 * `ADD`, `RESIZE_BILINEAR`, `LOGISTIC`) with fused `RELU6` / `NONE`.
 */
class CompactCnn(seed: Long = 20261127L) {
    companion object {
        const val IN_H = 96
        const val IN_W = 128
        const val IN_C = 4
        const val OUT_C = 2
    }

    sealed class LayerSpec {
        abstract val name: String
    }

    class ConvLayer(
        override val name: String,
        val hIn: Int,
        val wIn: Int,
        val cIn: Int,
        val hOut: Int,
        val wOut: Int,
        val cOut: Int,
        val kH: Int,
        val kW: Int,
        val stride: Int,
        val act: Byte,
        rng: Random
    ) : LayerSpec() {
        val w = FloatArray(cOut * kH * kW * cIn)
        val b = FloatArray(cOut)
        val padH = ((hOut - 1) * stride + kH - hIn).coerceAtLeast(0) / 2
        val padW = ((wOut - 1) * stride + kW - wIn).coerceAtLeast(0) / 2

        init {
            val fanIn = kH * kW * cIn
            val std = sqrt(2.0 / fanIn).toFloat()
            for (i in w.indices) w[i] = (rng.nextGaussian() * std).toFloat()
            if (act == TfliteFormat.ACT_RELU6) b.fill(0.02f)
        }
    }

    class DwConvLayer(
        override val name: String,
        val hIn: Int,
        val wIn: Int,
        val c: Int,
        val kH: Int,
        val kW: Int,
        val act: Byte,
        rng: Random
    ) : LayerSpec() {
        val w = FloatArray(kH * kW * c) // [1, kH, kW, c]
        val b = FloatArray(c)
        val padH = (kH - 1) / 2
        val padW = (kW - 1) / 2

        init {
            val std = sqrt(2.0 / (kH * kW)).toFloat()
            for (i in w.indices) w[i] = (rng.nextGaussian() * std).toFloat()
            if (act == TfliteFormat.ACT_RELU6) b.fill(0.02f)
        }
    }

    private val rng = Random(seed)

    // Encoder
    val s0 = ConvLayer("s0", 96, 128, 4, 96, 128, 8, 3, 3, 1, TfliteFormat.ACT_RELU6, rng)
    val e1Down = ConvLayer("e1_down", 96, 128, 8, 48, 64, 16, 3, 3, 2, TfliteFormat.ACT_RELU6, rng)
    val e1Dw = DwConvLayer("e1_dw", 48, 64, 16, 3, 3, TfliteFormat.ACT_RELU6, rng)
    val e1Pw = ConvLayer("e1_pw", 48, 64, 16, 48, 64, 16, 1, 1, 1, TfliteFormat.ACT_NONE, rng)

    val e2Down = ConvLayer("e2_down", 48, 64, 16, 24, 32, 24, 3, 3, 2, TfliteFormat.ACT_RELU6, rng)
    val e2Dw = DwConvLayer("e2_dw", 24, 32, 24, 3, 3, TfliteFormat.ACT_RELU6, rng)
    val e2Pw = ConvLayer("e2_pw", 24, 32, 24, 24, 32, 24, 1, 1, 1, TfliteFormat.ACT_NONE, rng)

    val e3Down = ConvLayer("e3_down", 24, 32, 24, 12, 16, 36, 3, 3, 2, TfliteFormat.ACT_RELU6, rng)
    val e3Dw = DwConvLayer("e3_dw", 12, 16, 36, 3, 3, TfliteFormat.ACT_RELU6, rng)
    val e3Pw = ConvLayer("e3_pw", 12, 16, 36, 12, 16, 36, 1, 1, 1, TfliteFormat.ACT_NONE, rng)

    val e4Down = ConvLayer("e4_down", 12, 16, 36, 6, 8, 48, 3, 3, 2, TfliteFormat.ACT_RELU6, rng)
    val c1Dw = DwConvLayer("c1_dw", 6, 8, 48, 5, 5, TfliteFormat.ACT_RELU6, rng)
    val c1Pw = ConvLayer("c1_pw", 6, 8, 48, 6, 8, 48, 1, 1, 1, TfliteFormat.ACT_NONE, rng)
    val c2Dw = DwConvLayer("c2_dw", 6, 8, 48, 3, 3, TfliteFormat.ACT_RELU6, rng)
    val c2Pw = ConvLayer("c2_pw", 6, 8, 48, 6, 8, 48, 1, 1, 1, TfliteFormat.ACT_NONE, rng)

    // Decoder
    val d3Proj = ConvLayer("d3_proj", 12, 16, 48, 12, 16, 36, 1, 1, 1, TfliteFormat.ACT_NONE, rng)
    val d3Dw = DwConvLayer("d3_dw", 12, 16, 36, 3, 3, TfliteFormat.ACT_RELU6, rng)
    val d3Pw = ConvLayer("d3_pw", 12, 16, 36, 12, 16, 36, 1, 1, 1, TfliteFormat.ACT_RELU6, rng)

    val d2Proj = ConvLayer("d2_proj", 24, 32, 36, 24, 32, 24, 1, 1, 1, TfliteFormat.ACT_NONE, rng)
    val d2Dw = DwConvLayer("d2_dw", 24, 32, 24, 3, 3, TfliteFormat.ACT_RELU6, rng)
    val d2Pw = ConvLayer("d2_pw", 24, 32, 24, 24, 32, 24, 1, 1, 1, TfliteFormat.ACT_RELU6, rng)

    val d1Proj = ConvLayer("d1_proj", 48, 64, 24, 48, 64, 16, 1, 1, 1, TfliteFormat.ACT_NONE, rng)
    val d1Dw = DwConvLayer("d1_dw", 48, 64, 16, 3, 3, TfliteFormat.ACT_RELU6, rng)
    val d1Pw = ConvLayer("d1_pw", 48, 64, 16, 48, 64, 16, 1, 1, 1, TfliteFormat.ACT_RELU6, rng)

    val d0Proj = ConvLayer("d0_proj", 96, 128, 16, 96, 128, 8, 1, 1, 1, TfliteFormat.ACT_NONE, rng)
    val d0Dw = DwConvLayer("d0_dw", 96, 128, 8, 3, 3, TfliteFormat.ACT_RELU6, rng)
    val headMid = ConvLayer("head_mid", 96, 128, 8, 96, 128, 12, 1, 1, 1, TfliteFormat.ACT_RELU6, rng)
    val headOut = ConvLayer("head_out", 96, 128, 12, 96, 128, 2, 1, 1, 1, TfliteFormat.ACT_NONE, rng)

    val allConv: List<ConvLayer> = listOf(
        s0, e1Down, e1Pw, e2Down, e2Pw, e3Down, e3Pw, e4Down, c1Pw, c2Pw,
        d3Proj, d3Pw, d2Proj, d2Pw, d1Proj, d1Pw, d0Proj, headMid, headOut
    )
    val allDw: List<DwConvLayer> = listOf(
        e1Dw, e2Dw, e3Dw, c1Dw, c2Dw, d3Dw, d2Dw, d1Dw, d0Dw
    )

    val parameterCount: Int
        get() = allConv.sumOf { it.w.size + it.b.size } + allDw.sumOf { it.w.size + it.b.size }

    /** Reusable per-worker forward/backward activation & gradient arena. */
    class Workspace {
        var lastLossDouble = 0.0
        val aS0 = FloatArray(96 * 128 * 8)
        val aE1Down = FloatArray(48 * 64 * 16)
        val aE1Dw = FloatArray(48 * 64 * 16)
        val aE1Pw = FloatArray(48 * 64 * 16)
        val aE1 = FloatArray(48 * 64 * 16)

        val aE2Down = FloatArray(24 * 32 * 24)
        val aE2Dw = FloatArray(24 * 32 * 24)
        val aE2Pw = FloatArray(24 * 32 * 24)
        val aE2 = FloatArray(24 * 32 * 24)

        val aE3Down = FloatArray(12 * 16 * 36)
        val aE3Dw = FloatArray(12 * 16 * 36)
        val aE3Pw = FloatArray(12 * 16 * 36)
        val aE3 = FloatArray(12 * 16 * 36)

        val aE4Down = FloatArray(6 * 8 * 48)
        val aC1Dw = FloatArray(6 * 8 * 48)
        val aC1Pw = FloatArray(6 * 8 * 48)
        val aC1 = FloatArray(6 * 8 * 48)
        val aC2Dw = FloatArray(6 * 8 * 48)
        val aC2Pw = FloatArray(6 * 8 * 48)
        val aC2 = FloatArray(6 * 8 * 48)

        val aU3 = FloatArray(12 * 16 * 48)
        val aD3Proj = FloatArray(12 * 16 * 36)
        val aD3Add = FloatArray(12 * 16 * 36)
        val aD3Dw = FloatArray(12 * 16 * 36)
        val aD3 = FloatArray(12 * 16 * 36)

        val aU2 = FloatArray(24 * 32 * 36)
        val aD2Proj = FloatArray(24 * 32 * 24)
        val aD2Add = FloatArray(24 * 32 * 24)
        val aD2Dw = FloatArray(24 * 32 * 24)
        val aD2 = FloatArray(24 * 32 * 24)

        val aU1 = FloatArray(48 * 64 * 24)
        val aD1Proj = FloatArray(48 * 64 * 16)
        val aD1Add = FloatArray(48 * 64 * 16)
        val aD1Dw = FloatArray(48 * 64 * 16)
        val aD1 = FloatArray(48 * 64 * 16)

        val aU0 = FloatArray(96 * 128 * 16)
        val aD0Proj = FloatArray(96 * 128 * 8)
        val aD0Add = FloatArray(96 * 128 * 8)
        val aD0Dw = FloatArray(96 * 128 * 8)
        val aHeadMid = FloatArray(96 * 128 * 12)
        val aLogits = FloatArray(96 * 128 * 2)
        val aProbs = FloatArray(96 * 128 * 2)

        // Corresponding gradients (dual-use scratch buffers carefully ordered during backward)
        val gInDummy = FloatArray(96 * 128 * 4)
        val gS0 = FloatArray(96 * 128 * 8)
        val gS0Skip = FloatArray(96 * 128 * 8)
        val gE1Down = FloatArray(48 * 64 * 16)
        val gE1Dw = FloatArray(48 * 64 * 16)
        val gE1Pw = FloatArray(48 * 64 * 16)
        val gE1 = FloatArray(48 * 64 * 16)

        val gE2Down = FloatArray(24 * 32 * 24)
        val gE2Dw = FloatArray(24 * 32 * 24)
        val gE2Pw = FloatArray(24 * 32 * 24)
        val gE2 = FloatArray(24 * 32 * 24)

        val gE3Down = FloatArray(12 * 16 * 36)
        val gE3Dw = FloatArray(12 * 16 * 36)
        val gE3Pw = FloatArray(12 * 16 * 36)
        val gE3 = FloatArray(12 * 16 * 36)

        val gE4Down = FloatArray(6 * 8 * 48)
        val gC1Dw = FloatArray(6 * 8 * 48)
        val gC1Pw = FloatArray(6 * 8 * 48)
        val gC1 = FloatArray(6 * 8 * 48)
        val gC2Dw = FloatArray(6 * 8 * 48)
        val gC2Pw = FloatArray(6 * 8 * 48)
        val gC2 = FloatArray(6 * 8 * 48)

        val gU3 = FloatArray(12 * 16 * 48)
        val gD3Proj = FloatArray(12 * 16 * 36)
        val gD3Add = FloatArray(12 * 16 * 36)
        val gD3Dw = FloatArray(12 * 16 * 36)
        val gD3 = FloatArray(12 * 16 * 36)

        val gU2 = FloatArray(24 * 32 * 36)
        val gD2Proj = FloatArray(24 * 32 * 24)
        val gD2Add = FloatArray(24 * 32 * 24)
        val gD2Dw = FloatArray(24 * 32 * 24)
        val gD2 = FloatArray(24 * 32 * 24)

        val gU1 = FloatArray(48 * 64 * 24)
        val gD1Proj = FloatArray(48 * 64 * 16)
        val gD1Add = FloatArray(48 * 64 * 16)
        val gD1Dw = FloatArray(48 * 64 * 16)
        val gD1 = FloatArray(48 * 64 * 16)

        val gU0 = FloatArray(96 * 128 * 16)
        val gD0Proj = FloatArray(96 * 128 * 8)
        val gD0Add = FloatArray(96 * 128 * 8)
        val gD0Dw = FloatArray(96 * 128 * 8)
        val gHeadMid = FloatArray(96 * 128 * 12)
        val gLogits = FloatArray(96 * 128 * 2)
    }

    class GradBucket(net: CompactCnn) {
        val convW = net.allConv.map { FloatArray(it.w.size) }
        val convB = net.allConv.map { FloatArray(it.b.size) }
        val dwW = net.allDw.map { FloatArray(it.w.size) }
        val dwB = net.allDw.map { FloatArray(it.b.size) }

        fun zero() {
            convW.forEach { it.fill(0f) }
            convB.forEach { it.fill(0f) }
            dwW.forEach { it.fill(0f) }
            dwB.forEach { it.fill(0f) }
        }

        fun addFrom(other: GradBucket) {
            for (i in convW.indices) {
                val dstW = convW[i]; val srcW = other.convW[i]
                for (k in dstW.indices) dstW[k] += srcW[k]
                val dstB = convB[i]; val srcB = other.convB[i]
                for (k in dstB.indices) dstB[k] += srcB[k]
            }
            for (i in dwW.indices) {
                val dstW = dwW[i]; val srcW = other.dwW[i]
                for (k in dstW.indices) dstW[k] += srcW[k]
                val dstB = dwB[i]; val srcB = other.dwB[i]
                for (k in dstB.indices) dstB[k] += srcB[k]
            }
        }
    }

    private val convIndex = allConv.withIndex().associate { (i, l) -> l to i }
    private val dwIndex = allDw.withIndex().associate { (i, l) -> l to i }

    fun forward(x: FloatArray, ws: Workspace): FloatArray {
        forwardConv(s0, x, ws.aS0)

        forwardConv(e1Down, ws.aS0, ws.aE1Down)
        forwardDw(e1Dw, ws.aE1Down, ws.aE1Dw)
        forwardConv(e1Pw, ws.aE1Dw, ws.aE1Pw)
        forwardAdd(ws.aE1Down, ws.aE1Pw, ws.aE1, relu6 = true)

        forwardConv(e2Down, ws.aE1, ws.aE2Down)
        forwardDw(e2Dw, ws.aE2Down, ws.aE2Dw)
        forwardConv(e2Pw, ws.aE2Dw, ws.aE2Pw)
        forwardAdd(ws.aE2Down, ws.aE2Pw, ws.aE2, relu6 = true)

        forwardConv(e3Down, ws.aE2, ws.aE3Down)
        forwardDw(e3Dw, ws.aE3Down, ws.aE3Dw)
        forwardConv(e3Pw, ws.aE3Dw, ws.aE3Pw)
        forwardAdd(ws.aE3Down, ws.aE3Pw, ws.aE3, relu6 = true)

        forwardConv(e4Down, ws.aE3, ws.aE4Down)
        forwardDw(c1Dw, ws.aE4Down, ws.aC1Dw)
        forwardConv(c1Pw, ws.aC1Dw, ws.aC1Pw)
        forwardAdd(ws.aE4Down, ws.aC1Pw, ws.aC1, relu6 = true)
        forwardDw(c2Dw, ws.aC1, ws.aC2Dw)
        forwardConv(c2Pw, ws.aC2Dw, ws.aC2Pw)
        forwardAdd(ws.aC1, ws.aC2Pw, ws.aC2, relu6 = true)

        forwardResize(ws.aC2, 6, 8, 48, ws.aU3, 12, 16)
        forwardConv(d3Proj, ws.aU3, ws.aD3Proj)
        forwardAdd(ws.aD3Proj, ws.aE3, ws.aD3Add, relu6 = true)
        forwardDw(d3Dw, ws.aD3Add, ws.aD3Dw)
        forwardConv(d3Pw, ws.aD3Dw, ws.aD3)

        forwardResize(ws.aD3, 12, 16, 36, ws.aU2, 24, 32)
        forwardConv(d2Proj, ws.aU2, ws.aD2Proj)
        forwardAdd(ws.aD2Proj, ws.aE2, ws.aD2Add, relu6 = true)
        forwardDw(d2Dw, ws.aD2Add, ws.aD2Dw)
        forwardConv(d2Pw, ws.aD2Dw, ws.aD2)

        forwardResize(ws.aD2, 24, 32, 24, ws.aU1, 48, 64)
        forwardConv(d1Proj, ws.aU1, ws.aD1Proj)
        forwardAdd(ws.aD1Proj, ws.aE1, ws.aD1Add, relu6 = true)
        forwardDw(d1Dw, ws.aD1Add, ws.aD1Dw)
        forwardConv(d1Pw, ws.aD1Dw, ws.aD1)

        forwardResize(ws.aD1, 48, 64, 16, ws.aU0, 96, 128)
        forwardConv(d0Proj, ws.aU0, ws.aD0Proj)
        forwardAdd(ws.aD0Proj, ws.aS0, ws.aD0Add, relu6 = true)
        forwardDw(d0Dw, ws.aD0Add, ws.aD0Dw)
        forwardConv(headMid, ws.aD0Dw, ws.aHeadMid)
        forwardConv(headOut, ws.aHeadMid, ws.aLogits)

        val probs = ws.aProbs
        val logits = ws.aLogits
        for (i in probs.indices) {
            val v = logits[i]
            probs[i] = if (v >= 0f) {
                val e = exp(-v)
                1f / (1f + e)
            } else {
                val e = exp(v)
                e / (1f + e)
            }
        }
        return probs
    }

    /**
     * Computes hybrid BCE + Soft-Dice loss over both output channels (`PageMask` & `BoundaryMask`)
     * and backpropagates gradients into `grads`.
     */
    fun forwardBackward(
        x: FloatArray,
        target: FloatArray,
        hasDocument: Boolean,
        ws: Workspace,
        grads: GradBucket
    ): Float {
        val probs = forward(x, ws)
        val nPix = IN_H * IN_W

        // Soft Dice sums for Page channel (skip dice if negative scene so empty target doesn't distort division)
        var pageInter = 0.0
        var pagePSum = 0.0
        var pageTSum = 0.0
        var bndInter = 0.0
        var bndPSum = 0.0
        var bndTSum = 0.0

        var bceLoss = 0.0
        val boundaryPosWeight = 3.5f
        val negSceneWeight = if (hasDocument) 1.0f else 1.4f

        for (i in 0 until nPix) {
            val p0 = probs[i * 2].coerceIn(1e-6f, 1f - 1e-6f)
            val t0 = target[i * 2]
            bceLoss += (-(t0 * ln(p0) + (1f - t0) * ln(1f - p0))) * negSceneWeight
            pageInter += p0 * t0
            pagePSum += p0
            pageTSum += t0

            val p1 = probs[i * 2 + 1].coerceIn(1e-6f, 1f - 1e-6f)
            val t1 = target[i * 2 + 1]
            val bw = 1f + (boundaryPosWeight - 1f) * t1
            bceLoss += (-(t1 * ln(p1) + (1f - t1) * ln(1f - p1))) * bw * 0.75f
            bndInter += p1 * t1
            bndPSum += p1
            bndTSum += t1
        }
        val meanBce = bceLoss / nPix

        val pageDenom = pagePSum + pageTSum + 1.0
        val pageDiceLoss = if (hasDocument) 1.0 - (2.0 * pageInter + 1.0) / pageDenom else 0.0
        val bndDenom = bndPSum + bndTSum + 1.0
        val bndDiceLoss = if (hasDocument) 1.0 - (2.0 * bndInter + 1.0) / bndDenom else 0.0

        val pageDiceWeight = 0.45f
        val bndDiceWeight = 0.35f
        val totalLossDouble = meanBce + pageDiceWeight * pageDiceLoss + bndDiceWeight * bndDiceLoss
        ws.lastLossDouble = totalLossDouble
        val totalLoss = totalLossDouble.toFloat()

        // Gradient w.r.t logits: for BCE dL/dz = (p - t) * weight; for Soft-Dice dL/dz = dL/dp * p * (1 - p)
        val gLogits = ws.gLogits
        val invN = 1f / nPix
        val pageDiceScale = if (hasDocument) (-2.0 * pageDiceWeight / (pageDenom * pageDenom)).toFloat() else 0f
        val bndDiceScale = if (hasDocument) (-2.0 * bndDiceWeight / (bndDenom * bndDenom)).toFloat() else 0f

        for (i in 0 until nPix) {
            val p0 = probs[i * 2]
            val t0 = target[i * 2]
            val gBce0 = (p0 - t0) * negSceneWeight * invN
            val gDice0 = if (hasDocument) {
                val dLossDp = (t0 * pageDenom - (pageInter + 0.5)) * pageDiceScale
                (dLossDp * p0 * (1f - p0)).toFloat()
            } else 0f
            gLogits[i * 2] = gBce0 + gDice0

            val p1 = probs[i * 2 + 1]
            val t1 = target[i * 2 + 1]
            val bw = 1f + (boundaryPosWeight - 1f) * t1
            val gBce1 = (p1 - t1) * bw * 0.75f * invN
            val gDice1 = if (hasDocument) {
                val dLossDp = (t1 * bndDenom - (bndInter + 0.5)) * bndDiceScale
                (dLossDp * p1 * (1f - p1)).toFloat()
            } else 0f
            gLogits[i * 2 + 1] = gBce1 + gDice1
        }

        // Backprop decoder
        backwardConv(headOut, ws.aHeadMid, ws.aLogits, gLogits, ws.gHeadMid, grads, zeroGradOut = true)
        backwardConv(headMid, ws.aD0Dw, ws.aHeadMid, ws.gHeadMid, ws.gD0Dw, grads, zeroGradOut = true)
        backwardDw(d0Dw, ws.aD0Add, ws.aD0Dw, ws.gD0Dw, ws.gD0Add, grads, zeroGradOut = true)
        backwardAdd(ws.aD0Add, ws.gD0Add, ws.gD0Proj, ws.gS0Skip, relu6 = true)
        backwardConv(d0Proj, ws.aU0, ws.aD0Proj, ws.gD0Proj, ws.gU0, grads, zeroGradOut = true)
        backwardResize(ws.gU0, 96, 128, ws.gD1, 48, 64, 16)

        backwardConv(d1Pw, ws.aD1Dw, ws.aD1, ws.gD1, ws.gD1Dw, grads, zeroGradOut = true)
        backwardDw(d1Dw, ws.aD1Add, ws.aD1Dw, ws.gD1Dw, ws.gD1Add, grads, zeroGradOut = true)
        backwardAdd(ws.aD1Add, ws.gD1Add, ws.gD1Proj, ws.gE1, relu6 = true)
        backwardConv(d1Proj, ws.aU1, ws.aD1Proj, ws.gD1Proj, ws.gU1, grads, zeroGradOut = true)
        backwardResize(ws.gU1, 48, 64, ws.gD2, 24, 32, 24)

        backwardConv(d2Pw, ws.aD2Dw, ws.aD2, ws.gD2, ws.gD2Dw, grads, zeroGradOut = true)
        backwardDw(d2Dw, ws.aD2Add, ws.aD2Dw, ws.gD2Dw, ws.gD2Add, grads, zeroGradOut = true)
        backwardAdd(ws.aD2Add, ws.gD2Add, ws.gD2Proj, ws.gE2, relu6 = true)
        backwardConv(d2Proj, ws.aU2, ws.aD2Proj, ws.gD2Proj, ws.gU2, grads, zeroGradOut = true)
        backwardResize(ws.gU2, 24, 32, ws.gD3, 12, 16, 36)

        backwardConv(d3Pw, ws.aD3Dw, ws.aD3, ws.gD3, ws.gD3Dw, grads, zeroGradOut = true)
        backwardDw(d3Dw, ws.aD3Add, ws.aD3Dw, ws.gD3Dw, ws.gD3Add, grads, zeroGradOut = true)
        backwardAdd(ws.aD3Add, ws.gD3Add, ws.gD3Proj, ws.gE3, relu6 = true)
        backwardConv(d3Proj, ws.aU3, ws.aD3Proj, ws.gD3Proj, ws.gU3, grads, zeroGradOut = true)
        backwardResize(ws.gU3, 12, 16, ws.gC2, 6, 8, 48)

        // Backprop bottleneck + encoder (accumulating skip connections cleanly!)
        backwardAdd(ws.aC2, ws.gC2, ws.gC1, ws.gC2Pw, relu6 = true)
        backwardConv(c2Pw, ws.aC2Dw, ws.aC2Pw, ws.gC2Pw, ws.gC2Dw, grads, zeroGradOut = true)
        backwardDw(c2Dw, ws.aC1, ws.aC2Dw, ws.gC2Dw, ws.gC1, grads, zeroGradOut = false)

        backwardAdd(ws.aC1, ws.gC1, ws.gE4Down, ws.gC1Pw, relu6 = true)
        backwardConv(c1Pw, ws.aC1Dw, ws.aC1Pw, ws.gC1Pw, ws.gC1Dw, grads, zeroGradOut = true)
        backwardDw(c1Dw, ws.aE4Down, ws.aC1Dw, ws.gC1Dw, ws.gE4Down, grads, zeroGradOut = false)
        backwardConv(e4Down, ws.aE3, ws.aE4Down, ws.gE4Down, ws.gE3, grads, zeroGradOut = false)

        backwardAdd(ws.aE3, ws.gE3, ws.gE3Down, ws.gE3Pw, relu6 = true)
        backwardConv(e3Pw, ws.aE3Dw, ws.aE3Pw, ws.gE3Pw, ws.gE3Dw, grads, zeroGradOut = true)
        backwardDw(e3Dw, ws.aE3Down, ws.aE3Dw, ws.gE3Dw, ws.gE3Down, grads, zeroGradOut = false)
        backwardConv(e3Down, ws.aE2, ws.aE3Down, ws.gE3Down, ws.gE2, grads, zeroGradOut = false)

        backwardAdd(ws.aE2, ws.gE2, ws.gE2Down, ws.gE2Pw, relu6 = true)
        backwardConv(e2Pw, ws.aE2Dw, ws.aE2Pw, ws.gE2Pw, ws.gE2Dw, grads, zeroGradOut = true)
        backwardDw(e2Dw, ws.aE2Down, ws.aE2Dw, ws.gE2Dw, ws.gE2Down, grads, zeroGradOut = false)
        backwardConv(e2Down, ws.aE1, ws.aE2Down, ws.gE2Down, ws.gE1, grads, zeroGradOut = false)

        backwardAdd(ws.aE1, ws.gE1, ws.gE1Down, ws.gE1Pw, relu6 = true)
        backwardConv(e1Pw, ws.aE1Dw, ws.aE1Pw, ws.gE1Pw, ws.gE1Dw, grads, zeroGradOut = true)
        backwardDw(e1Dw, ws.aE1Down, ws.aE1Dw, ws.gE1Dw, ws.gE1Down, grads, zeroGradOut = false)
        backwardConv(e1Down, ws.aS0, ws.aE1Down, ws.gE1Down, ws.gS0, grads, zeroGradOut = true)
        for (i in ws.gS0.indices) ws.gS0[i] += ws.gS0Skip[i]

        backwardConv(s0, x, ws.aS0, ws.gS0, ws.gInDummy, grads, zeroGradOut = true)

        return totalLoss
    }

    private fun forwardConv(l: ConvLayer, x: FloatArray, y: FloatArray) {
        val hIn = l.hIn; val wIn = l.wIn; val cIn = l.cIn
        val hOut = l.hOut; val wOut = l.wOut; val cOut = l.cOut
        val kH = l.kH; val kW = l.kW; val s = l.stride
        val padH = l.padH; val padW = l.padW
        val w = l.w; val b = l.b
        val act6 = l.act == TfliteFormat.ACT_RELU6

        if (kH == 1 && kW == 1 && s == 1) {
            val nSpatial = hOut * wOut
            for (p in 0 until nSpatial) {
                val xOff = p * cIn
                val yOff = p * cOut
                for (oc in 0 until cOut) {
                    var sum = b[oc]
                    val wOff = oc * cIn
                    for (ic in 0 until cIn) sum += x[xOff + ic] * w[wOff + ic]
                    y[yOff + oc] = if (act6) sum.coerceIn(0f, 6f) else sum
                }
            }
            return
        }

        val wOcStride = kH * kW * cIn
        val kwStride = kW * cIn
        for (oh in 0 until hOut) {
            val ihBase = oh * s - padH
            for (ow in 0 until wOut) {
                val iwBase = ow * s - padW
                val outBase = (oh * wOut + ow) * cOut
                for (oc in 0 until cOut) {
                    var sum = b[oc]
                    val wOcBase = oc * wOcStride
                    for (kh in 0 until kH) {
                        val ih = ihBase + kh
                        if (ih < 0 || ih >= hIn) continue
                        val inRow = ih * wIn * cIn
                        val wKh = wOcBase + kh * kwStride
                        for (kw in 0 until kW) {
                            val iw = iwBase + kw
                            if (iw < 0 || iw >= wIn) continue
                            val inOff = inRow + iw * cIn
                            val wOff = wKh + kw * cIn
                            for (ic in 0 until cIn) sum += x[inOff + ic] * w[wOff + ic]
                        }
                    }
                    y[outBase + oc] = if (act6) sum.coerceIn(0f, 6f) else sum
                }
            }
        }
    }

    private fun backwardConv(
        l: ConvLayer,
        x: FloatArray,
        y: FloatArray,
        gOut: FloatArray,
        gIn: FloatArray,
        grads: GradBucket,
        zeroGradOut: Boolean
    ) {
        if (zeroGradOut) gIn.fill(0f)
        val idx = convIndex[l]!!
        val gw = grads.convW[idx]
        val gb = grads.convB[idx]
        val hIn = l.hIn; val wIn = l.wIn; val cIn = l.cIn
        val hOut = l.hOut; val wOut = l.wOut; val cOut = l.cOut
        val kH = l.kH; val kW = l.kW; val s = l.stride
        val padH = l.padH; val padW = l.padW
        val w = l.w
        val act6 = l.act == TfliteFormat.ACT_RELU6

        if (kH == 1 && kW == 1 && s == 1) {
            val nSpatial = hOut * wOut
            for (p in 0 until nSpatial) {
                val xOff = p * cIn
                val yOff = p * cOut
                for (oc in 0 until cOut) {
                    val yVal = y[yOff + oc]
                    if (act6 && (yVal <= 0f || yVal >= 6f)) continue
                    val go = gOut[yOff + oc]
                    if (go == 0f) continue
                    gb[oc] += go
                    val wOff = oc * cIn
                    for (ic in 0 until cIn) {
                        gw[wOff + ic] += go * x[xOff + ic]
                        gIn[xOff + ic] += go * w[wOff + ic]
                    }
                }
            }
            return
        }

        val wOcStride = kH * kW * cIn
        val kwStride = kW * cIn
        for (oh in 0 until hOut) {
            val ihBase = oh * s - padH
            for (ow in 0 until wOut) {
                val iwBase = ow * s - padW
                val outBase = (oh * wOut + ow) * cOut
                for (oc in 0 until cOut) {
                    val yVal = y[outBase + oc]
                    if (act6 && (yVal <= 0f || yVal >= 6f)) continue
                    val go = gOut[outBase + oc]
                    if (go == 0f) continue
                    gb[oc] += go
                    val wOcBase = oc * wOcStride
                    for (kh in 0 until kH) {
                        val ih = ihBase + kh
                        if (ih < 0 || ih >= hIn) continue
                        val inRow = ih * wIn * cIn
                        val wKh = wOcBase + kh * kwStride
                        for (kw in 0 until kW) {
                            val iw = iwBase + kw
                            if (iw < 0 || iw >= wIn) continue
                            val inOff = inRow + iw * cIn
                            val wOff = wKh + kw * cIn
                            for (ic in 0 until cIn) {
                                gw[wOff + ic] += go * x[inOff + ic]
                                gIn[inOff + ic] += go * w[wOff + ic]
                            }
                        }
                    }
                }
            }
        }
    }

    private fun forwardDw(l: DwConvLayer, x: FloatArray, y: FloatArray) {
        val h = l.hIn; val w = l.wIn; val c = l.c
        val kH = l.kH; val kW = l.kW; val padH = l.padH; val padW = l.padW
        val wt = l.w; val b = l.b
        val act6 = l.act == TfliteFormat.ACT_RELU6
        for (oh in 0 until h) {
            val ihBase = oh - padH
            for (ow in 0 until w) {
                val iwBase = ow - padW
                val outBase = (oh * w + ow) * c
                for (ch in 0 until c) {
                    var sum = b[ch]
                    for (kh in 0 until kH) {
                        val ih = ihBase + kh
                        if (ih < 0 || ih >= h) continue
                        val inRow = ih * w * c
                        val wKh = kh * kW * c
                        for (kw in 0 until kW) {
                            val iw = iwBase + kw
                            if (iw < 0 || iw >= w) continue
                            sum += x[inRow + iw * c + ch] * wt[wKh + kw * c + ch]
                        }
                    }
                    y[outBase + ch] = if (act6) sum.coerceIn(0f, 6f) else sum
                }
            }
        }
    }

    private fun backwardDw(
        l: DwConvLayer,
        x: FloatArray,
        y: FloatArray,
        gOut: FloatArray,
        gIn: FloatArray,
        grads: GradBucket,
        zeroGradOut: Boolean
    ) {
        if (zeroGradOut) gIn.fill(0f)
        val idx = dwIndex[l]!!
        val gw = grads.dwW[idx]
        val gb = grads.dwB[idx]
        val h = l.hIn; val w = l.wIn; val c = l.c
        val kH = l.kH; val kW = l.kW; val padH = l.padH; val padW = l.padW
        val wt = l.w
        val act6 = l.act == TfliteFormat.ACT_RELU6
        for (oh in 0 until h) {
            val ihBase = oh - padH
            for (ow in 0 until w) {
                val iwBase = ow - padW
                val outBase = (oh * w + ow) * c
                for (ch in 0 until c) {
                    val yVal = y[outBase + ch]
                    if (act6 && (yVal <= 0f || yVal >= 6f)) continue
                    val go = gOut[outBase + ch]
                    if (go == 0f) continue
                    gb[ch] += go
                    for (kh in 0 until kH) {
                        val ih = ihBase + kh
                        if (ih < 0 || ih >= h) continue
                        val inRow = ih * w * c
                        val wKh = kh * kW * c
                        for (kw in 0 until kW) {
                            val iw = iwBase + kw
                            if (iw < 0 || iw >= w) continue
                            val inIdx = inRow + iw * c + ch
                            val wIdx = wKh + kw * c + ch
                            gw[wIdx] += go * x[inIdx]
                            gIn[inIdx] += go * wt[wIdx]
                        }
                    }
                }
            }
        }
    }

    private fun forwardAdd(a: FloatArray, b: FloatArray, y: FloatArray, relu6: Boolean) {
        if (relu6) {
            for (i in y.indices) y[i] = (a[i] + b[i]).coerceIn(0f, 6f)
        } else {
            for (i in y.indices) y[i] = a[i] + b[i]
        }
    }

    private fun backwardAdd(y: FloatArray, gOut: FloatArray, gA: FloatArray, gB: FloatArray, relu6: Boolean) {
        if (relu6) {
            for (i in y.indices) {
                val v = y[i]
                val g = if (v <= 0f || v >= 6f) 0f else gOut[i]
                gA[i] = g
                gB[i] = g
            }
        } else {
            for (i in y.indices) {
                val g = gOut[i]
                gA[i] = g
                gB[i] = g
            }
        }
    }

    private fun forwardResize(x: FloatArray, hIn: Int, wIn: Int, c: Int, y: FloatArray, hOut: Int, wOut: Int) {
        val scaleH = hIn.toFloat() / hOut.toFloat()
        val scaleW = wIn.toFloat() / wOut.toFloat()
        for (oh in 0 until hOut) {
            val fy = oh * scaleH
            val y0 = floor(fy).toInt()
            val y1 = min(y0 + 1, hIn - 1)
            val dy = fy - y0
            val idy = 1f - dy
            for (ow in 0 until wOut) {
                val fx = ow * scaleW
                val x0 = floor(fx).toInt()
                val x1 = min(x0 + 1, wIn - 1)
                val dx = fx - x0
                val idx = 1f - dx
                val p00 = (y0 * wIn + x0) * c
                val p01 = (y0 * wIn + x1) * c
                val p10 = (y1 * wIn + x0) * c
                val p11 = (y1 * wIn + x1) * c
                val outOff = (oh * wOut + ow) * c
                for (k in 0 until c) {
                    val top = x[p00 + k] * idx + x[p01 + k] * dx
                    val bot = x[p10 + k] * idx + x[p11 + k] * dx
                    y[outOff + k] = top * idy + bot * dy
                }
            }
        }
    }

    private fun backwardResize(gOut: FloatArray, hOut: Int, wOut: Int, gIn: FloatArray, hIn: Int, wIn: Int, c: Int) {
        gIn.fill(0f)
        val scaleH = hIn.toFloat() / hOut.toFloat()
        val scaleW = wIn.toFloat() / wOut.toFloat()
        for (oh in 0 until hOut) {
            val fy = oh * scaleH
            val y0 = floor(fy).toInt()
            val y1 = min(y0 + 1, hIn - 1)
            val dy = fy - y0
            val idy = 1f - dy
            for (ow in 0 until wOut) {
                val fx = ow * scaleW
                val x0 = floor(fx).toInt()
                val x1 = min(x0 + 1, wIn - 1)
                val dx = fx - x0
                val idx = 1f - dx
                val w00 = idy * idx
                val w01 = idy * dx
                val w10 = dy * idx
                val w11 = dy * dx
                val p00 = (y0 * wIn + x0) * c
                val p01 = (y0 * wIn + x1) * c
                val p10 = (y1 * wIn + x0) * c
                val p11 = (y1 * wIn + x1) * c
                val outOff = (oh * wOut + ow) * c
                for (k in 0 until c) {
                    val g = gOut[outOff + k]
                    gIn[p00 + k] += g * w00
                    gIn[p01 + k] += g * w01
                    gIn[p10 + k] += g * w10
                    gIn[p11 + k] += g * w11
                }
            }
        }
    }

    /** AdamW Optimizer state across all Conv2D & DepthwiseConv2D layers. */
    class AdamW(net: CompactCnn, val weightDecay: Float = 1e-4f) {
        private val mConvW = net.allConv.map { FloatArray(it.w.size) }
        private val vConvW = net.allConv.map { FloatArray(it.w.size) }
        private val mConvB = net.allConv.map { FloatArray(it.b.size) }
        private val vConvB = net.allConv.map { FloatArray(it.b.size) }

        private val mDwW = net.allDw.map { FloatArray(it.w.size) }
        private val vDwW = net.allDw.map { FloatArray(it.w.size) }
        private val mDwB = net.allDw.map { FloatArray(it.b.size) }
        private val vDwB = net.allDw.map { FloatArray(it.b.size) }

        private var step = 0

        fun step(net: CompactCnn, grads: GradBucket, batchSize: Int, lr: Float) {
            step++
            val beta1 = 0.9f
            val beta2 = 0.999f
            val eps = 1e-8f
            val invB = 1f / batchSize
            val b1Corr = (1.0 - Math.pow(beta1.toDouble(), step.toDouble())).toFloat()
            val b2Corr = (1.0 - Math.pow(beta2.toDouble(), step.toDouble())).toFloat()

            // Global gradient norm clipping (max norm = 5.0) for smooth convergence
            var normSq = 0.0
            for (i in grads.convW.indices) {
                for (g in grads.convW[i]) { val s = g * invB; normSq += s * s }
                for (g in grads.convB[i]) { val s = g * invB; normSq += s * s }
            }
            for (i in grads.dwW.indices) {
                for (g in grads.dwW[i]) { val s = g * invB; normSq += s * s }
                for (g in grads.dwB[i]) { val s = g * invB; normSq += s * s }
            }
            val norm = sqrt(normSq).toFloat()
            val clipScale = if (norm > 5.0f) 5.0f / norm else 1.0f
            val effScale = invB * clipScale

            fun updateArr(param: FloatArray, g: FloatArray, m: FloatArray, v: FloatArray, decay: Boolean) {
                for (k in param.indices) {
                    val gk = g[k] * effScale
                    val mk = beta1 * m[k] + (1f - beta1) * gk
                    val vk = beta2 * v[k] + (1f - beta2) * gk * gk
                    m[k] = mk
                    v[k] = vk
                    val mHat = mk / b1Corr
                    val vHat = vk / b2Corr
                    if (decay) param[k] *= (1f - lr * weightDecay)
                    param[k] -= lr * mHat / (sqrt(vHat) + eps)
                }
            }

            for (i in net.allConv.indices) {
                val l = net.allConv[i]
                updateArr(l.w, grads.convW[i], mConvW[i], vConvW[i], decay = true)
                updateArr(l.b, grads.convB[i], mConvB[i], vConvB[i], decay = false)
            }
            for (i in net.allDw.indices) {
                val l = net.allDw[i]
                updateArr(l.w, grads.dwW[i], mDwW[i], vDwW[i], decay = true)
                updateArr(l.b, grads.dwB[i], mDwB[i], vDwB[i], decay = false)
            }
        }

        fun saveState(file: java.io.File) {
            file.parentFile?.mkdirs()
            java.io.DataOutputStream(java.io.BufferedOutputStream(java.io.FileOutputStream(file))).use { out ->
                out.writeInt(step)
                fun writeList(list: List<FloatArray>) {
                    out.writeInt(list.size)
                    for (arr in list) {
                        out.writeInt(arr.size)
                        for (v in arr) out.writeFloat(v)
                    }
                }
                writeList(mConvW); writeList(vConvW); writeList(mConvB); writeList(vConvB)
                writeList(mDwW); writeList(vDwW); writeList(mDwB); writeList(vDwB)
            }
        }

        fun loadState(file: java.io.File): Boolean {
            if (!file.exists()) return false
            java.io.DataInputStream(java.io.BufferedInputStream(java.io.FileInputStream(file))).use { inp ->
                step = inp.readInt()
                fun readList(list: List<FloatArray>) {
                    val sz = inp.readInt()
                    require(sz == list.size)
                    for (arr in list) {
                        val len = inp.readInt()
                        require(len == arr.size)
                        for (k in arr.indices) arr[k] = inp.readFloat()
                    }
                }
                readList(mConvW); readList(vConvW); readList(mConvB); readList(vConvB)
                readList(mDwW); readList(vDwW); readList(mDwB); readList(vDwB)
            }
            return true
        }
    }

    /** Export exact computational graph into TFLite v3 FlatBuffer bytes. */
    fun toTfliteBytes(): ByteArray {
        val buffers = ArrayList<ByteArray>()
        buffers += ByteArray(0) // index 0 empty sentinel
        val tensors = ArrayList<TfliteFormat.TensorDef>()
        val ops = ArrayList<TfliteFormat.OpDef>()

        fun addFloatConst(name: String, shape: IntArray, data: FloatArray): Int {
            val bufIdx = buffers.size
            buffers += TfliteFormat.floatsToBytes(data)
            val tIdx = tensors.size
            tensors += TfliteFormat.TensorDef(shape, TfliteFormat.TENSOR_FLOAT32, bufIdx, name)
            return tIdx
        }

        fun addIntConst(name: String, data: IntArray): Int {
            val bufIdx = buffers.size
            buffers += TfliteFormat.intsToBytes(data)
            val tIdx = tensors.size
            tensors += TfliteFormat.TensorDef(intArrayOf(data.size), TfliteFormat.TENSOR_INT32, bufIdx, name)
            return tIdx
        }

        fun addActTensor(name: String, shape: IntArray): Int {
            val tIdx = tensors.size
            tensors += TfliteFormat.TensorDef(shape, TfliteFormat.TENSOR_FLOAT32, 0, name)
            return tIdx
        }

        fun emitConv(l: ConvLayer, inT: Int): Int {
            val wT = addFloatConst("${l.name}/weight", intArrayOf(l.cOut, l.kH, l.kW, l.cIn), l.w)
            val bT = addFloatConst("${l.name}/bias", intArrayOf(l.cOut), l.b)
            val outT = addActTensor(l.name, intArrayOf(1, l.hOut, l.wOut, l.cOut))
            ops += TfliteFormat.OpDef(
                builtinOp = TfliteFormat.OP_CONV_2D,
                version = 1,
                inputs = intArrayOf(inT, wT, bT),
                outputs = intArrayOf(outT),
                options = TfliteFormat.OpOptions.Conv2D(
                    padding = TfliteFormat.PADDING_SAME,
                    strideW = l.stride,
                    strideH = l.stride,
                    activation = l.act
                )
            )
            return outT
        }

        fun emitDw(l: DwConvLayer, inT: Int): Int {
            val wT = addFloatConst("${l.name}/weight", intArrayOf(1, l.kH, l.kW, l.c), l.w)
            val bT = addFloatConst("${l.name}/bias", intArrayOf(l.c), l.b)
            val outT = addActTensor(l.name, intArrayOf(1, l.hIn, l.wIn, l.c))
            ops += TfliteFormat.OpDef(
                builtinOp = TfliteFormat.OP_DEPTHWISE_CONV_2D,
                version = 1,
                inputs = intArrayOf(inT, wT, bT),
                outputs = intArrayOf(outT),
                options = TfliteFormat.OpOptions.DepthwiseConv2D(
                    padding = TfliteFormat.PADDING_SAME,
                    strideW = 1,
                    strideH = 1,
                    depthMultiplier = 1,
                    activation = l.act
                )
            )
            return outT
        }

        fun emitAdd(name: String, aT: Int, bT: Int, shape: IntArray, act: Byte): Int {
            val outT = addActTensor(name, shape)
            ops += TfliteFormat.OpDef(
                builtinOp = TfliteFormat.OP_ADD,
                version = 1,
                inputs = intArrayOf(aT, bT),
                outputs = intArrayOf(outT),
                options = TfliteFormat.OpOptions.Add(activation = act)
            )
            return outT
        }

        fun emitResize(name: String, inT: Int, hOut: Int, wOut: Int, c: Int): Int {
            val sizeT = addIntConst("${name}/size", intArrayOf(hOut, wOut))
            val outT = addActTensor(name, intArrayOf(1, hOut, wOut, c))
            ops += TfliteFormat.OpDef(
                builtinOp = TfliteFormat.OP_RESIZE_BILINEAR,
                version = 1,
                inputs = intArrayOf(inT, sizeT),
                outputs = intArrayOf(outT),
                options = TfliteFormat.OpOptions.ResizeBilinear(alignCorners = false, halfPixelCenters = false)
            )
            return outT
        }

        val inputT = addActTensor("input_image_edges", intArrayOf(1, IN_H, IN_W, IN_C))
        val tS0 = emitConv(s0, inputT)

        val tE1Down = emitConv(e1Down, tS0)
        val tE1 = emitAdd("e1_out", tE1Down, emitConv(e1Pw, emitDw(e1Dw, tE1Down)), intArrayOf(1, 48, 64, 16), TfliteFormat.ACT_RELU6)

        val tE2Down = emitConv(e2Down, tE1)
        val tE2 = emitAdd("e2_out", tE2Down, emitConv(e2Pw, emitDw(e2Dw, tE2Down)), intArrayOf(1, 24, 32, 24), TfliteFormat.ACT_RELU6)

        val tE3Down = emitConv(e3Down, tE2)
        val tE3 = emitAdd("e3_out", tE3Down, emitConv(e3Pw, emitDw(e3Dw, tE3Down)), intArrayOf(1, 12, 16, 36), TfliteFormat.ACT_RELU6)

        val tE4Down = emitConv(e4Down, tE3)
        val tC1 = emitAdd("c1_out", tE4Down, emitConv(c1Pw, emitDw(c1Dw, tE4Down)), intArrayOf(1, 6, 8, 48), TfliteFormat.ACT_RELU6)
        val tC2 = emitAdd("c2_out", tC1, emitConv(c2Pw, emitDw(c2Dw, tC1)), intArrayOf(1, 6, 8, 48), TfliteFormat.ACT_RELU6)

        val tU3 = emitResize("up3", tC2, 12, 16, 48)
        val tD3Add = emitAdd("d3_add", emitConv(d3Proj, tU3), tE3, intArrayOf(1, 12, 16, 36), TfliteFormat.ACT_RELU6)
        val tD3 = emitConv(d3Pw, emitDw(d3Dw, tD3Add))

        val tU2 = emitResize("up2", tD3, 24, 32, 36)
        val tD2Add = emitAdd("d2_add", emitConv(d2Proj, tU2), tE2, intArrayOf(1, 24, 32, 24), TfliteFormat.ACT_RELU6)
        val tD2 = emitConv(d2Pw, emitDw(d2Dw, tD2Add))

        val tU1 = emitResize("up1", tD2, 48, 64, 24)
        val tD1Add = emitAdd("d1_add", emitConv(d1Proj, tU1), tE1, intArrayOf(1, 48, 64, 16), TfliteFormat.ACT_RELU6)
        val tD1 = emitConv(d1Pw, emitDw(d1Dw, tD1Add))

        val tU0 = emitResize("up0", tD1, 96, 128, 16)
        val tD0Add = emitAdd("d0_add", emitConv(d0Proj, tU0), tS0, intArrayOf(1, 96, 128, 8), TfliteFormat.ACT_RELU6)
        val tHeadLogits = emitConv(headOut, emitConv(headMid, emitDw(d0Dw, tD0Add)))

        val outputT = addActTensor("doc_boundary_probs", intArrayOf(1, IN_H, IN_W, OUT_C))
        ops += TfliteFormat.OpDef(
            builtinOp = TfliteFormat.OP_LOGISTIC,
            version = 1,
            inputs = intArrayOf(tHeadLogits),
            outputs = intArrayOf(outputT),
            options = TfliteFormat.OpOptions.Logistic
        )

        val spec = TfliteFormat.ModelSpec(
            description = "ScanPro Mobile Document & Boundary Segmentation UNet v1",
            tensors = tensors,
            inputs = intArrayOf(inputT),
            outputs = intArrayOf(outputT),
            ops = ops,
            buffers = buffers
        )
        return TfliteFormat.serialize(spec)
    }

    /** Load trained weights back from a serialized TFLite model for multi-stage continued training. */
    fun loadFromTfliteBytes(bytes: ByteArray) {
        val parsed = TfliteFormat.ParsedModel(bytes)
        val byName = parsed.tensors.associateBy { it.name }
        for (l in allConv) {
            val wSrc = byName["${l.name}/weight"]?.bufferFloat ?: error("Missing ${l.name}/weight")
            val bSrc = byName["${l.name}/bias"]?.bufferFloat ?: error("Missing ${l.name}/bias")
            System.arraycopy(wSrc, 0, l.w, 0, l.w.size)
            System.arraycopy(bSrc, 0, l.b, 0, l.b.size)
        }
        for (l in allDw) {
            val wSrc = byName["${l.name}/weight"]?.bufferFloat ?: error("Missing ${l.name}/weight")
            val bSrc = byName["${l.name}/bias"]?.bufferFloat ?: error("Missing ${l.name}/bias")
            System.arraycopy(wSrc, 0, l.w, 0, l.w.size)
            System.arraycopy(bSrc, 0, l.b, 0, l.b.size)
        }
    }

    /** Numerical gradient verification across representative weights to prove backprop exactness. */
    fun verifyGradients(log: (String) -> Unit = {}): Double {
        val r = Random(99L)
        val x = FloatArray(IN_H * IN_W * IN_C) { (r.nextFloat() * 2f - 1f) }
        val target = FloatArray(IN_H * IN_W * OUT_C) { if (r.nextFloat() > 0.7f) 1f else 0f }
        val ws = Workspace()
        val grads = GradBucket(this)
        grads.zero()
        forwardBackward(x, target, hasDocument = true, ws = ws, grads = grads)

        val eps = 1e-3f
        var maxRelErr = 0.0
        fun bestIdx(arr: FloatArray): Int {
            var best = 0
            for (i in arr.indices) if (abs(arr[i]) > abs(arr[best])) best = i
            return best
        }
        val checks = listOf(
            "s0" to Triple(s0.w, grads.convW[0], bestIdx(grads.convW[0])),
            "e1Pw" to Triple(e1Pw.w, grads.convW[2], bestIdx(grads.convW[2])),
            "e3Down" to Triple(e3Down.w, grads.convW[5], bestIdx(grads.convW[5])),
            "c1Pw" to Triple(c1Pw.w, grads.convW[8], bestIdx(grads.convW[8])),
            "d3Proj" to Triple(d3Proj.w, grads.convW[10], bestIdx(grads.convW[10])),
            "d1Pw" to Triple(d1Pw.w, grads.convW[15], bestIdx(grads.convW[15])),
            "headOut" to Triple(headOut.w, grads.convW[18], bestIdx(grads.convW[18])),
            "c1Dw" to Triple(c1Dw.w, grads.dwW[3], bestIdx(grads.dwW[3])),
            "d2Dw" to Triple(d2Dw.w, grads.dwW[6], bestIdx(grads.dwW[6]))
        )
        for ((name, triple) in checks) {
            val (param, analGrad, idx) = triple
            val orig = param[idx]
            param[idx] = orig + eps
            val lPlus = evalLossOnly(x, target, ws)
            param[idx] = orig - eps
            val lMinus = evalLossOnly(x, target, ws)
            param[idx] = orig
            val num = (lPlus - lMinus) / (2.0 * eps)
            val ana = analGrad[idx].toDouble()
            val denom = max(1e-4, abs(num) + abs(ana))
            val rel = abs(num - ana) / denom
            log("  gradCheck[$name]: num=%.6e ana=%.6e rel=%.6f".format(num, ana, rel))
            if (rel > maxRelErr) maxRelErr = rel
        }
        return maxRelErr
    }

    private fun evalLossOnly(x: FloatArray, target: FloatArray, ws: Workspace): Double {
        val g = GradBucket(this)
        forwardBackward(x, target, hasDocument = true, ws = ws, grads = g)
        return ws.lastLossDouble
    }
}
