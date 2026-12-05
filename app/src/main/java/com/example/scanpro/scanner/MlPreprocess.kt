package com.example.scanpro.scanner

import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.max
import kotlin.math.min

/**
 * Shared 4-channel `[96, 128, 4]` NHWC input builder for the neural document & boundary segmentation CNN:
 *  - Channel 0: Luma normalised to `[-1, 1]`
 *  - Channel 1: Cb chrominance difference normalised (`0` when colour planes absent)
 *  - Channel 2: Cr chrominance difference normalised (`0` when colour planes absent)
 *  - Channel 3: Multi-scale Sobel edge magnitude max-pooled `2x2` from `256x192` -> `128x96`, normalised `[-1, 1]`
 *
 * Uses only OpenCV + Kotlin arrays so desktop training/benchmarks and Android live/photo inference produce
 * bit-consistent inputs.
 */
object MlPreprocess {
    const val MODEL_W = 128
    const val MODEL_H = 96
    const val MODEL_C = 4
    const val INPUT_FLOATS = MODEL_H * MODEL_W * MODEL_C
    const val OUTPUT_CHANNELS = 2
    const val OUTPUT_FLOATS = MODEL_H * MODEL_W * OUTPUT_CHANNELS

    private const val EDGE_W = MODEL_W * 2
    private const val EDGE_H = MODEL_H * 2

    private class Scratch {
        val graySmall = Mat()
        val edgeGray = Mat()
        val gx = Mat()
        val gy = Mat()
        val mag = Mat()
        val planesSmall = Mat()
        val lumaBytes = ByteArray(MODEL_W * MODEL_H)
        val planeBytes = ByteArray(MODEL_W * MODEL_H * 2)
        val edgeBytes = ByteArray(EDGE_W * EDGE_H)

        fun release() {
            graySmall.release()
            edgeGray.release()
            gx.release()
            gy.release()
            mag.release()
            planesSmall.release()
        }
    }

    private val tls = ThreadLocal<Scratch>()

    private fun obtainScratch(): Scratch {
        val cur = tls.get()
        if (cur != null) return cur
        return Scratch().also { tls.set(it) }
    }

    /**
     * Fills [out] (length >= [INPUT_FLOATS]) in NHWC float32 format from single-channel [gray] and optional
     * 2-channel `[Cb, Cr]` [colourPlanes].
     */
    fun buildInput(gray: Mat, colourPlanes: Mat? = null, out: FloatArray = FloatArray(INPUT_FLOATS)): FloatArray {
        require(gray.channels() == 1 && !gray.empty()) { "Expected non-empty single-channel grayscale Mat" }
        require(out.size >= INPUT_FLOATS) { "Output buffer too small" }
        val s = obtainScratch()

        // Channel 0: normalized luma at 128x96
        val lumaInterp = if (gray.cols() > MODEL_W * 2) Imgproc.INTER_AREA else Imgproc.INTER_LINEAR
        Imgproc.resize(gray, s.graySmall, Size(MODEL_W.toDouble(), MODEL_H.toDouble()), 0.0, 0.0, lumaInterp)
        s.graySmall.get(0, 0, s.lumaBytes)

        // Channel 3: Sobel gradient at 256x192 max-pooled 2x2 down to 128x96 so fine document borders stay crisp
        val edgeInterp = if (gray.cols() > EDGE_W * 2) Imgproc.INTER_AREA else Imgproc.INTER_LINEAR
        Imgproc.resize(gray, s.edgeGray, Size(EDGE_W.toDouble(), EDGE_H.toDouble()), 0.0, 0.0, edgeInterp)
        Imgproc.Sobel(s.edgeGray, s.gx, CvType.CV_16S, 1, 0, 3)
        Imgproc.Sobel(s.edgeGray, s.gy, CvType.CV_16S, 0, 1, 3)
        Core.convertScaleAbs(s.gx, s.gx)
        Core.convertScaleAbs(s.gy, s.gy)
        Core.addWeighted(s.gx, 0.5, s.gy, 0.5, 0.0, s.mag)
        s.mag.get(0, 0, s.edgeBytes)

        val hasColour = colourPlanes != null && !colourPlanes.empty() && colourPlanes.channels() == 2
        if (hasColour) {
            val cInterp = if (colourPlanes.cols() > MODEL_W * 2) Imgproc.INTER_AREA else Imgproc.INTER_LINEAR
            Imgproc.resize(colourPlanes, s.planesSmall, Size(MODEL_W.toDouble(), MODEL_H.toDouble()), 0.0, 0.0, cInterp)
            s.planesSmall.get(0, 0, s.planeBytes)
        }

        val lumaBytes = s.lumaBytes
        val planeBytes = s.planeBytes
        val edgeBytes = s.edgeBytes
        for (y in 0 until MODEL_H) {
            val rowOff = y * MODEL_W
            val er0 = (y * 2) * EDGE_W
            val er1 = er0 + EDGE_W
            for (x in 0 until MODEL_W) {
                val idx = rowOff + x
                val o = idx * MODEL_C
                val yVal = lumaBytes[idx].toInt() and 0xFF
                out[o] = (yVal - 127.5f) / 127.5f
                if (hasColour) {
                    val pIdx = idx * 2
                    val cb = planeBytes[pIdx].toInt() and 0xFF
                    val cr = planeBytes[pIdx + 1].toInt() and 0xFF
                    out[o + 1] = ((cb - 128f) / 64f).coerceIn(-1f, 1f)
                    out[o + 2] = ((cr - 128f) / 64f).coerceIn(-1f, 1f)
                } else {
                    out[o + 1] = 0f
                    out[o + 2] = 0f
                }
                val ex = x * 2
                val eMax = max(
                    max(edgeBytes[er0 + ex].toInt() and 0xFF, edgeBytes[er0 + ex + 1].toInt() and 0xFF),
                    max(edgeBytes[er1 + ex].toInt() and 0xFF, edgeBytes[er1 + ex + 1].toInt() and 0xFF)
                )
                out[o + 3] = min(eMax / 48f - 1f, 1f).coerceIn(-1f, 1f)
            }
        }
        return out
    }
}
