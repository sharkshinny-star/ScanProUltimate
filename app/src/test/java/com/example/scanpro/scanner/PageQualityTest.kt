package com.example.scanpro.scanner

import com.example.scanpro.model.CropQuad
import com.example.scanpro.imaging.NativeOpenCv
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

class PageQualityTest {
    @Before fun opencv() = NativeOpenCv.require()

    /** A 600 x 800 grey page with "text": dark strokes, so it is sharp and not clipped anywhere. */
    private fun page(level: Double = 205.0): Mat {
        val m = Mat(800, 600, CvType.CV_8UC1, Scalar(level))
        for (row in 0 until 30) {
            Imgproc.line(m, Point(60.0, 80.0 + row * 22), Point(60.0 + (row * 37 % 420) + 60, 80.0 + row * 22), Scalar(30.0), 3)
        }
        return m
    }

    private val whole = Rect(0, 0, 600, 800)

    /** F887: worked out in whole numbers, a quarter of the memory; every limit stays right because the number is the same. */
    @Test
    fun sharpnessIsWhatItWasInDoubles() {
        val noise = Mat(800, 600, CvType.CV_8UC1).also { org.opencv.core.Core.randu(it, 0.0, 256.0) }
        for (m in listOf(page(), noise)) {
            val exact = Mat()
            Imgproc.Laplacian(m, exact, CvType.CV_64F)
            val spread = org.opencv.core.MatOfDouble()
            org.opencv.core.Core.meanStdDev(exact, org.opencv.core.MatOfDouble(), spread)
            val expected = spread.toArray()[0].let { it * it }
            assertEquals(expected, PageQuality.sharpness(m, whole), expected * 1e-9)
            m.release(); exact.release(); spread.release()
        }
    }

    @Test
    fun aReflectionIsGlare() {
        val m = page()
        // A solid clipped patch of about 4 % of the page, like a ceiling light on glossy paper.
        Imgproc.ellipse(m, Point(380.0, 300.0), Size(90.0, 55.0), 20.0, 0.0, 360.0, Scalar(255.0), -1)
        val share = PageQuality.glareShare(m, whole)
        assertTrue("share $share", PageQuality.isGlare(share))
        m.release()
    }

    @Test
    fun aReflectionShortOfFullWhiteOnADimmerPageIsGlare() {
        // T71: the camera metered on the page (paper 180), so the ceiling light's reflection peaks at 244, not 255.
        // Before T71 only 250 and up counted, and this page had no glare hint.
        val m = page(level = 180.0)
        Imgproc.ellipse(m, Point(380.0, 300.0), Size(90.0, 55.0), 20.0, 0.0, 360.0, Scalar(244.0), -1)
        assertTrue(PageQuality.isGlare(PageQuality.glareShare(m, whole)))
        m.release()
    }

    @Test
    fun brightPaperStillNeedsFullWhite() {
        assertEquals(250.0, PageQuality.glareLimit(235.0), 1e-9)
        assertEquals(240.0, PageQuality.glareLimit(120.0), 1e-9)
        assertEquals(245.0, PageQuality.glareLimit(205.0), 1e-9)
        // A white page at 238 with a lighter but unclipped band (246): paper, not a reflection.
        val m = page(level = 238.0)
        Imgproc.rectangle(m, Point(300.0, 0.0), Point(600.0, 800.0), Scalar(246.0), -1)
        assertFalse(PageQuality.isGlare(PageQuality.glareShare(m, whole)))
        m.release()
    }

    @Test
    fun aBlurredPhotoScoresUnderTheLiveLimitAndASharpOneOver() {
        // A 1800 × 2400 photo of a page of thin text, as the burst scores it: shrunk to 900 px like the live frames.
        val sharp = Mat(2400, 1800, CvType.CV_8UC1, Scalar(215.0))
        for (row in 0 until 70) for (word in 0 until 9) {
            val x = 140.0 + word * 170; val y = 160.0 + row * 30
            Imgproc.rectangle(sharp, Point(x, y), Point(x + 120 - (row * 13 + word * 7) % 50, y + 10), Scalar(35.0), -1)
        }
        val shaken = Mat()
        Imgproc.GaussianBlur(sharp, shaken, Size(0.0, 0.0), 5.0)
        val page = com.example.scanpro.model.CropQuad(
            com.example.scanpro.model.NormalizedPoint(0.05f, 0.05f), com.example.scanpro.model.NormalizedPoint(0.95f, 0.05f),
            com.example.scanpro.model.NormalizedPoint(0.95f, 0.95f), com.example.scanpro.model.NormalizedPoint(0.05f, 0.95f)
        )
        val sharpScore = PageQuality.photoSharpness(sharp, page)
        val shakenScore = PageQuality.photoSharpness(shaken, page)
        assertTrue("sharp $sharpScore", sharpScore > PageQuality.BLUR_LIMIT)
        assertTrue("shaken $shakenScore", shakenScore < PageQuality.BLUR_LIMIT)
        assertTrue(PageQuality.photoSharpness(shaken, null) < PageQuality.photoSharpness(sharp, null))
        sharp.release(); shaken.release()
    }

    @Test
    fun brightDeskOutsideTheDetectedPageDoesNotCountAsGlare() {
        // A skewed, medium-grey page on a pure white table; the bounding rectangle includes table pixels.
        val m = Mat(800, 800, CvType.CV_8UC1, Scalar(255.0))
        val polygon = listOf(Point(180.0, 80.0), Point(700.0, 180.0), Point(620.0, 710.0), Point(100.0, 610.0))
        val outline = org.opencv.core.MatOfPoint(*polygon.toTypedArray())
        try {
            Imgproc.fillConvexPoly(m, outline, Scalar(205.0))
            val share = PageQuality.glareShare(m, Rect(100, 80, 601, 631), polygon)
            assertEquals("Bright table is not glare on the page", 0.0, share, 1e-9)
        } finally {
            outline.release()
            m.release()
        }
    }

    @Test
    fun scatteredWhiteSpecksAreNotGlare() {
        val m = page()
        // Many tiny white dots (a white logo's anti-aliasing, sparkle in the paper): opened away, never one patch.
        for (i in 0 until 400) Imgproc.circle(m, Point((i * 53 % 580) + 10.0, (i * 97 % 780) + 10.0), 1, Scalar(255.0), -1)
        assertFalse(PageQuality.isGlare(PageQuality.glareShare(m, whole)))
        m.release()
    }

    @Test
    fun aCleanPageAndAnOverExposedSheetAreNotGlare() {
        val clean = page()
        assertEquals(0.0, PageQuality.glareShare(clean, whole), 1e-9)
        val blown = Mat(800, 600, CvType.CV_8UC1, Scalar(255.0))
        assertFalse("an evenly over-exposed sheet is not a reflection", PageQuality.isGlare(PageQuality.glareShare(blown, whole)))
        clean.release(); blown.release()
    }

    @Test
    fun onlyThePageRegionCounts() {
        val m = page()
        // Glare on the table outside the region asked about is not the page's problem.
        Imgproc.rectangle(m, Point(0.0, 0.0), Point(140.0, 140.0), Scalar(255.0), -1)
        assertFalse(PageQuality.isGlare(PageQuality.glareShare(m, Rect(200, 200, 400, 600))))
        m.release()
    }

    private fun detection(quad: CropQuad?, blur: Double = 500.0, brightness: Double = 160.0, glare: Double = 0.0) =
        DocumentDetection(quad, 0.9f, blur, brightness, 900, 1200, Guidance.READY, glare)

    @Test
    fun issuesFollowTheLiveCamerasLimits() {
        val quad = CropQuad.DEFAULT
        assertEquals(emptySet<PageIssue>(), PageQuality.issues(detection(quad)))
        assertEquals(setOf(PageIssue.BLURRY), PageQuality.issues(detection(quad, blur = 40.0)))
        assertEquals(setOf(PageIssue.DARK), PageQuality.issues(detection(quad, brightness = 30.0)))
        assertEquals(setOf(PageIssue.GLARE), PageQuality.issues(detection(quad, glare = 0.05)))
        assertEquals(setOf(PageIssue.BLURRY, PageIssue.GLARE, PageIssue.DARK), PageQuality.issues(detection(quad, 40.0, 30.0, 0.05)))
    }

    @Test
    fun withoutAPageOnlyDarknessIsJudged() {
        // Sharpness and glare over the whole frame would be about the table, not the page.
        assertEquals(setOf(PageIssue.DARK), PageQuality.issues(detection(null, blur = 10.0, brightness = 20.0, glare = 0.05)))
    }

    @Test
    fun repeatedPageAndEmptyFramesStayStable() {
        // The page path measures sharpness on the page; the empty path falls back to the whole frame. Both run
        // repeatedly, as the live analyser does, and every per-frame Mat is released in the detector's finally.
        val frame = Mat(1200, 900, CvType.CV_8UC1, Scalar(45.0))
        val sheet = page()
        val pageRegion = frame.submat(Rect(150, 200, 600, 800))
        try {
            sheet.copyTo(pageRegion)
        } finally {
            pageRegion.release()
        }
        val emptyFrame = Mat(1200, 900, CvType.CV_8UC1, Scalar(45.0))
        try {
            repeat(8) {
                val result = DocumentEdgeDetector.detect(frame)
                assertNotNull("page found on pass $it", result.quad)
                assertTrue("finite page sharpness on pass $it", result.blurScore.isFinite())
            }
            repeat(8) {
                val result = DocumentEdgeDetector.detect(emptyFrame)
                assertTrue("empty frame is not capture-ready on pass $it", result.guidance != Guidance.READY)
                assertTrue("finite whole-frame sharpness on pass $it", result.blurScore.isFinite())
            }
        } finally {
            frame.release()
            sheet.release()
            emptyFrame.release()
        }
    }

    @Test
    fun theDetectorReportsGlareOnAPageAndSaysSo() {
        // A dark desk with a lit page on it and a reflection on the page.
        val frame = Mat(1200, 900, CvType.CV_8UC1, Scalar(45.0))
        val sheet = page()
        sheet.copyTo(frame.submat(Rect(150, 200, 600, 800)))
        Imgproc.ellipse(frame, Point(530.0, 500.0), Size(90.0, 55.0), 20.0, 0.0, 360.0, Scalar(255.0), -1)
        val result = DocumentEdgeDetector.detect(frame)
        assertTrue("page found", result.quad != null)
        assertTrue("glare ${result.glareShare}", PageQuality.isGlare(result.glareShare))
        assertEquals(Guidance.GLARE, result.guidance)
        assertTrue("glare is a hint only: it does not stop the capture", result.isReady)
        assertEquals(setOf(PageIssue.GLARE), PageQuality.issues(result))
        frame.release(); sheet.release()
    }

    /**
     * A certificate-like page as a photo of about 1240 × 1754: light paper under a fine guilloche (concentric waves,
     * [pattern] grey levels either way), a few lines of small sharp print. Like the income certificate of the phone test
     * (2026-12-17): little ink, so the Laplacian on the page reads it as blurred.
     */
    private fun certificate(pattern: Double = 18.0, lines: Int = 6): Mat {
        val w = 1240; val h = 1754
        val pixels = ByteArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val r = kotlin.math.hypot(x - 620.0, y - 700.0)
            val v = 228.0 + pattern * kotlin.math.sin(r * 2.1 + 6 * kotlin.math.sin(x * 0.011) + 4 * kotlin.math.cos(y * 0.013))
            pixels[y * w + x] = v.toInt().coerceIn(0, 255).toByte()
        }
        val m = Mat(h, w, CvType.CV_8UC1).apply { put(0, 0, pixels) }
        for (i in 0 until lines) {
            Imgproc.putText(m, "Income certificate No 12/34 issued to the holder", Point(90.0, 160.0 + i * 46.0), Imgproc.FONT_HERSHEY_SIMPLEX, 0.9, Scalar(35.0), 2)
        }
        return m
    }

    private fun blurred(m: Mat, sigma: Double) = Mat().also { Imgproc.GaussianBlur(m, it, Size(0.0, 0.0), sigma) }

    /** Shake along x: a [length]-pixel box blur in one direction only. */
    private fun shaken(m: Mat, length: Int): Mat {
        val kernel = Mat(1, length, CvType.CV_32F, Scalar(1.0 / length))
        return Mat().also { Imgproc.filter2D(m, it, -1, kernel); kernel.release() }
    }

    private fun issuesOf(photo: Mat): Set<PageIssue> {
        val quad = CropQuad.DEFAULT
        return PageQuality.issues(detection(quad, blur = PageQuality.photoSharpness(photo, quad)), PageQuality.photoStrokesCrisp(photo, quad))
    }

    @Test
    fun aSharpCertificateOnAFineBackgroundIsNotBlurred() {
        for (pattern in listOf(0.0, 18.0, 40.0)) {
            val page = certificate(pattern)
            val laplacian = PageQuality.photoSharpness(page, CropQuad.DEFAULT)
            // The false alarm: the Laplacian alone calls this sharp page blurred.
            assertTrue("pattern $pattern: Laplacian $laplacian", laplacian < PageQuality.BLUR_LIMIT)
            assertTrue("pattern $pattern: strokes crisp", PageQuality.photoStrokesCrisp(page, CropQuad.DEFAULT))
            assertEquals("pattern $pattern", emptySet<PageIssue>(), issuesOf(page))
            assertEquals("no sharper photo is asked for", PageQuality.BLUR_LIMIT, PageQuality.capturedSharpness(page, CropQuad.DEFAULT), 1e-9)
            page.release()
        }
    }

    @Test
    fun theSameCertificateBlurredOrShakenIsStillBlurred() {
        val page = certificate()
        for (sigma in listOf(3.0, 4.0, 6.0)) {
            val soft = blurred(page, sigma)
            assertFalse("sigma $sigma", PageQuality.photoStrokesCrisp(soft, CropQuad.DEFAULT))
            assertEquals("sigma $sigma", setOf(PageIssue.BLURRY), issuesOf(soft))
            assertTrue("sigma $sigma", PageQuality.capturedSharpness(soft, CropQuad.DEFAULT) < PageQuality.BLUR_LIMIT)
            soft.release()
        }
        for (length in listOf(7, 9, 15)) {
            val moved = shaken(page, length)
            assertEquals("shake $length", setOf(PageIssue.BLURRY), issuesOf(moved))
            moved.release()
        }
        page.release()
    }

    @Test
    fun strokeSharpnessDoesNotDependOnTheAmountOfInk() {
        // Dense and sparse print of the same crispness score alike; the Laplacian differs by more than ten times.
        val dense = certificate(pattern = 0.0, lines = 34)
        val sparse = certificate(pattern = 0.0, lines = 3)
        val box = { m: Mat -> Mat().also { Imgproc.resize(m, it, Size(m.cols() * 900.0 / m.rows(), 900.0)) } }
        val d = box(dense); val s = box(sparse)
        val region = Rect(40, 54, d.cols() - 80, d.rows() - 108)
        assertEquals(PageQuality.strokeSharpness(d, region), PageQuality.strokeSharpness(s, region), 0.05)
        assertTrue(PageQuality.photoSharpness(dense, CropQuad.DEFAULT) > 10 * PageQuality.photoSharpness(sparse, CropQuad.DEFAULT))
        dense.release(); sparse.release(); d.release(); s.release()
    }

    @Test
    fun aNearlyBlankPageHasNoStrokesToJudge() {
        val blank = certificate(pattern = 10.0, lines = 0)
        assertEquals(0.0, PageQuality.strokeSharpness(blank, Rect(0, 0, blank.cols(), blank.rows())), 1e-9)
        assertFalse(PageQuality.photoStrokesCrisp(blank, CropQuad.DEFAULT))
        blank.release()
    }

    @Test
    fun theLiveDetectorsBlurredCertificateIsClearedByItsStrokes() {
        // The path a captured page takes: the detector's Laplacian on the page, then the stroke check on the same photo.
        val frame = Mat(1800, 1350, CvType.CV_8UC1, Scalar(45.0))
        val sheet = certificate()
        val small = Mat().also { Imgproc.resize(sheet, it, Size(1050.0, 1485.0), 0.0, 0.0, Imgproc.INTER_AREA) }
        small.copyTo(frame.submat(Rect(150, 160, 1050, 1485)))
        val result = DocumentEdgeDetector.detect(frame)
        assertNotNull("page found", result.quad)
        assertTrue("Laplacian ${result.blurScore}", result.blurScore < PageQuality.BLUR_LIMIT)
        assertTrue("strokes crisp", result.strokesCrisp)
        assertFalse(result.isBlurry)
        // The live camera: no blur hold-back, so auto-capture is not kept waiting and the hint is not stuck (finding 3).
        assertTrue("guidance ${result.guidance}", result.guidance != Guidance.HOLD_STEADY)
        assertEquals(emptySet<PageIssue>(), PageQuality.issues(result))
        // The same frame out of focus is still blurred, live and after the shot.
        val soft = blurred(frame, 4.0)
        val softResult = DocumentEdgeDetector.detect(soft)
        assertNotNull("page found when blurred", softResult.quad)
        assertFalse(softResult.strokesCrisp)
        assertTrue(softResult.isBlurry)
        assertEquals(Guidance.HOLD_STEADY, softResult.guidance)
        assertEquals(setOf(PageIssue.BLURRY), PageQuality.issues(softResult))
        frame.release(); sheet.release(); small.release(); soft.release()
    }

    @Test
    fun googlePagesAreNotJudgedForBlurOrEdges() {
        val all = setOf(PageIssue.BLURRY, PageIssue.CHECK_EDGES, PageIssue.GLARE, PageIssue.DARK, PageIssue.BLANK, PageIssue.NOT_CHECKED)
        assertEquals(setOf(PageIssue.GLARE, PageIssue.DARK, PageIssue.BLANK, PageIssue.NOT_CHECKED), PageQuality.forGooglePage(all))
        assertEquals(emptySet<PageIssue>(), PageQuality.forGooglePage(setOf(PageIssue.BLURRY)))
        assertTrue("a blurred Google page alone does not open the review",
            FastSave.pagesNeedingReview(listOf(CropQuad.DEFAULT), listOf(PageQuality.forGooglePage(setOf(PageIssue.BLURRY))), outlineGiven = setOf(0)).isEmpty())
    }
}
