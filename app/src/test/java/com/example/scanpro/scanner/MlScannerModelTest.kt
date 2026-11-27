package com.example.scanpro.scanner

import com.example.scanpro.data.CropQuad
import com.example.scanpro.data.NormalizedPoint
import com.example.scanpro.data.ScanMode
import com.example.scanpro.imaging.NativeOpenCv
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.imgproc.Imgproc
import java.io.File

/**
 * Tests the bundled on-device neural segmentation asset contract, [MlPreprocess] tensor encoding,
 * [DocumentMlScorer] clutter-vs-page discrimination, and post-capture gating in [DocumentDetection] /
 * [OpenCvScanProcessor].
 */
class MlScannerModelTest {
    @Test
    fun bundledTfliteAssetExistsWithValidFlatBufferHeader() {
        val asset = listOf(
            File("src/main/assets/${DocumentSegmenter.MODEL_ASSET}"),
            File("app/src/main/assets/${DocumentSegmenter.MODEL_ASSET}")
        ).firstOrNull { it.isFile }
        assertNotNull("Expected bundled asset ${DocumentSegmenter.MODEL_ASSET}", asset)
        val bytes = asset!!.readBytes()
        assertTrue("Unexpectedly small model file: ${bytes.size}", bytes.size > 100_000)
        // TFLite FlatBuffer files have file identifier "TFL3" at offset 4..7.
        val magic = String(bytes.copyOfRange(4, 8), Charsets.US_ASCII)
        assertEquals("TFL3", magic)
    }

    @Test
    fun preprocessMatchesModelContractAndZerosAbsentChroma() {
        NativeOpenCv.require()
        val gray = Mat(720, 960, CvType.CV_8UC1, Scalar(80.0))
        Imgproc.rectangle(gray, Point(180.0, 90.0), Point(780.0, 630.0), Scalar(242.0), -1)
        for (r in 0 until 12) {
            Imgproc.line(gray, Point(220.0, 140.0 + r * 35.0), Point(720.0, 140.0 + r * 35.0), Scalar(30.0), 3)
        }
        val planes = Mat(180, 240, CvType.CV_8UC2, Scalar(152.0, 108.0))
        try {
            val greyOnly = MlPreprocess.buildInput(gray, colourPlanes = null)
            assertEquals(MlPreprocess.INPUT_FLOATS, greyOnly.size)
            for (v in greyOnly) {
                assertTrue("Value out of [-1, 1]: $v", v in -1f..1f)
            }
            for (px in 0 until MlPreprocess.MODEL_W * MlPreprocess.MODEL_H) {
                val base = px * MlPreprocess.MODEL_C
                assertEquals(0f, greyOnly[base + 1], 0f)
                assertEquals(0f, greyOnly[base + 2], 0f)
            }
            val hasPositiveEdge = (0 until MlPreprocess.MODEL_W * MlPreprocess.MODEL_H)
                .any { greyOnly[it * MlPreprocess.MODEL_C + 3] > 0.2f }
            assertTrue("Expected edge channel activation for document border/text", hasPositiveEdge)

            val withChroma = MlPreprocess.buildInput(gray, colourPlanes = planes)
            assertTrue("Expected non-zero Cb activation", withChroma[1] > 0.2f)
            assertTrue("Expected non-zero Cr activation", withChroma[2] < -0.2f)
        } finally {
            gray.release()
            planes.release()
        }
    }

    @Test
    fun hybridScorerAcceptsPrintedDarkBorderPageAndRejectsTabletClutter() {
        NativeOpenCv.require()
        val w = 900
        val h = 700
        val quad = listOf(Point(200.0, 120.0), Point(700.0, 120.0), Point(700.0, 580.0), Point(200.0, 580.0))

        // Synthetic MlSegmentation matching the candidate outline.
        val seg = syntheticMaskForQuad(quad, w, h)

        // 1. White sheet with printed dark inner frame on wood desk
        val docGray = Mat(h, w, CvType.CV_8UC1, Scalar(118.0))
        Imgproc.rectangle(docGray, Point(200.0, 120.0), Point(700.0, 580.0), Scalar(244.0), -1)
        Imgproc.rectangle(docGray, Point(216.0, 136.0), Point(684.0, 564.0), Scalar(32.0), 10)
        for (r in 0 until 10) {
            Imgproc.line(docGray, Point(250.0, 180.0 + r * 30.0), Point(650.0, 180.0 + r * 30.0), Scalar(40.0), 3)
        }

        // 2. Tablet screen showing a glowing page surrounded by a dark glass bezel on desk
        val tabletGray = Mat(h, w, CvType.CV_8UC1, Scalar(120.0))
        Imgproc.rectangle(tabletGray, Point(172.0, 92.0), Point(728.0, 608.0), Scalar(22.0), -1)
        Imgproc.rectangle(tabletGray, Point(200.0, 120.0), Point(700.0, 580.0), Scalar(235.0), -1)
        for (r in 0 until 10) {
            Imgproc.line(tabletGray, Point(250.0, 180.0 + r * 30.0), Point(650.0, 180.0 + r * 30.0), Scalar(45.0), 3)
        }

        try {
            val docRes = DocumentEdgeDetector.detect(docGray, segmentation = seg)
            assertNotNull("Expected page detection", docRes.quad)
            assertTrue("Expected ML page score >= 0.48, got ${docRes.mlPageScore}", docRes.mlPageScore >= 0.48f)
            assertTrue("Expected convincing page", docRes.isConvincingPage)

            val docFeatures = DocumentMlScorer.extractFeatures(
                points = quad,
                grayBytes = DocumentMlScorer.obtainGrayBytes(docGray),
                width = w,
                height = h,
                areaRatio = 0.36,
                rectangularity = 0.99,
                angleScore = 1.0,
                edgeBalance = 0.95,
                onBorderCount = 0,
                mlSeg = seg
            )
            val tabletFeatures = DocumentMlScorer.extractFeatures(
                points = quad,
                grayBytes = DocumentMlScorer.obtainGrayBytes(tabletGray),
                width = w,
                height = h,
                areaRatio = 0.36,
                rectangularity = 0.99,
                angleScore = 1.0,
                edgeBalance = 0.95,
                onBorderCount = 0,
                mlSeg = seg
            )
            assertTrue("Expected trained scorer weights", DocumentMlScorer.IS_TRAINED)
            val docPred = DocumentMlScorer.predict(docFeatures, withMl = true)!!
            val tabletPred = DocumentMlScorer.predict(tabletFeatures, withMl = true)!!
            assertTrue("Printed page prob=${docPred.isPageProb} should exceed 0.6", docPred.isPageProb > 0.6f)
            assertTrue("Tablet screen prob=${tabletPred.isPageProb} should be rejected (< 0.42)", tabletPred.isPageProb < 0.42f)

            // Pure-OpenCV fallback (segmentation == null) keeps mlPageScore == -1f.
            val fallback = DocumentEdgeDetector.detect(docGray, segmentation = null)
            assertEquals(-1f, fallback.mlPageScore, 0f)
        } finally {
            docGray.release()
            tabletGray.release()
        }
    }

    @Test
    fun isUsableOutlineRespectsIdCardMinAreaWhileBlockingClutterAndFramedObjects() {
        val smallCardQuad = CropQuad(
            NormalizedPoint(0.35f, 0.35f),
            NormalizedPoint(0.65f, 0.35f),
            NormalizedPoint(0.65f, 0.55f),
            NormalizedPoint(0.35f, 0.55f)
        ) // area = 0.06
        val cardDetection = DocumentDetection(
            quad = smallCardQuad,
            confidence = 0.52f,
            blurScore = 300.0,
            brightness = 150.0,
            frameWidth = 900,
            frameHeight = 1200,
            guidance = Guidance.MOVE_CLOSER,
            glareShare = 0.0,
            framedSides = 0,
            mlPageScore = 0.85f
        )
        assertFalse("Standard page minArea=0.12 rejects tiny outlines", cardDetection.isUsableOutline(DocumentDetection.MIN_PAGE_AREA))
        assertTrue("ID_CARD minArea=0 keeps valid small ID card outlines", cardDetection.isUsableOutline(OpenCvScanProcessor.minAreaFor(ScanMode.ID_CARD)))

        val largePageQuad = CropQuad(
            NormalizedPoint(0.15f, 0.15f),
            NormalizedPoint(0.85f, 0.15f),
            NormalizedPoint(0.85f, 0.85f),
            NormalizedPoint(0.15f, 0.85f)
        ) // area = 0.49
        val tabletClutter = cardDetection.copy(quad = largePageQuad, confidence = 0.65f, mlPageScore = 0.22f)
        assertFalse("Low ML page probability must block clutter", tabletClutter.isUsableOutline())

        val unrescuedLaptop = cardDetection.copy(quad = largePageQuad, confidence = 0.68f, framedSides = 4, mlPageScore = 0.55f)
        assertFalse("Framed object with < 0.72 ML certainty remains blocked", unrescuedLaptop.isUsableOutline())

        val rescuedCertificate = cardDetection.copy(quad = largePageQuad, confidence = 0.68f, framedSides = 3, mlPageScore = 0.90f)
        assertTrue("High-certainty printed border document should be rescued", rescuedCertificate.isUsableOutline())

        val frameFillingBg = cardDetection.copy(quad = CropQuad.DEFAULT, confidence = 0.85f, mlPageScore = 0.95f)
        assertFalse("Outline covering >90% of frame must not crop", frameFillingBg.isUsableOutline(0f))
    }

    @Test
    fun runtimeReturnsNullGracefullyWhenUninitializedOnJvm() {
        assertNull(DocumentMlRuntime.activeAccelerator())
        NativeOpenCv.require()
        val gray = Mat(240, 320, CvType.CV_8UC1, Scalar(120.0))
        try {
            assertNull(DocumentMlRuntime.segmentIfReady(gray, null))
            assertNull(DocumentMlRuntime.segment(gray, null))
        } finally {
            gray.release()
        }
    }

    private fun syntheticMaskForQuad(quad: List<Point>, frameW: Int, frameH: Int): MlSegmentation {
        val w = MlPreprocess.MODEL_W
        val h = MlPreprocess.MODEL_H
        val fw = frameW.toDouble()
        val fh = frameH.toDouble()
        val x0 = (quad.minOf { it.x } * w / fw).toInt()
        val x1 = (quad.maxOf { it.x } * w / fw).toInt()
        val y0 = (quad.minOf { it.y } * h / fh).toInt()
        val y1 = (quad.maxOf { it.y } * h / fh).toInt()
        val page = FloatArray(w * h)
        val bnd = FloatArray(w * h)
        for (y in y0..y1) {
            for (x in x0..x1) {
                page[y * w + x] = 0.96f
                if (kotlin.math.abs(x - x0) <= 1 || kotlin.math.abs(x - x1) <= 1 ||
                    kotlin.math.abs(y - y0) <= 1 || kotlin.math.abs(y - y1) <= 1
                ) {
                    bnd[y * w + x] = 0.90f
                }
            }
        }
        return MlSegmentation(page, bnd, w, h)
    }
}
