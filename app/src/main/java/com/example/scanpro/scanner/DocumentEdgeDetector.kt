package com.example.scanpro.scanner

import com.example.scanpro.imaging.OpenCvRuntime
import android.graphics.Bitmap
import androidx.annotation.StringRes
import com.example.scanpro.R
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfDouble
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.RotatedRect
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

data class DocumentDetection(
    val quad: CropQuad?,
    val confidence: Float,
    val blurScore: Double,
    val brightness: Double,
    val frameWidth: Int,
    val frameHeight: Int,
    val guidance: Guidance,
    /** Share of the page covered by its largest clipped-white patch (see [PageQuality.glareShare]); 0 without a page. */
    val glareShare: Double = 0.0,
    /**
     * Sides of the outline whose inside edge is clearly darker than both the surface just outside and the middle of
     * the outline (R58): a dark rim round a brighter inside, as a laptop or a keyboard has and a page does not.
     */
    val framedSides: Int = 0,
    /**
     * Trained ML probability (`0..1`) that the selected outline is an actual scannable document rather than clutter
     * (silver/dark laptop, tablet screen, keyboard, notebook cover, or bare desk). `-1f` when ML scoring was not run.
     */
    val mlPageScore: Float = -1f,
    /**
     * T72: with no ML score, document mode only: the inside does not look like a written page ([PageLikeness]), so a
     * photo is not cropped to it (a laptop, a keyboard, a notebook cover).
     */
    val looksLikeObject: Boolean = false,
    /**
     * T97: every mode but ID card: every side of the outline lies along an edge and its inside is lighter than the surface round
     * it, as a page photographed from far away is. Such an outline is used as a photo's crop down to [MIN_FAR_PAGE_AREA].
     */
    val clearPageOutline: Boolean = false,
    /**
     * The page reads as blurred by [blurScore] but its strongest strokes are crisp ([PageQuality.strokesCrispIn]): a page
     * of little print (a certificate on a fine background, phone test 2026-12-17), not a blurred one. Only measured when
     * [blurScore] is under [PageQuality.BLUR_LIMIT] on an outlined page; false otherwise.
     */
    val strokesCrisp: Boolean = false,
    /**
     * A large outline ([DARK_BLOCKS_AREA] or more of the frame) whose inside is no lighter than its surroundings and has
     * whole dark blocks in it ([PageLikeness.dullWithDarkBlocks]): a laptop seen at an angle, a ceiling line to its
     * keyboard (phone test, 2026-12-18), not a page. Not drawn live and not auto-captured; the crop of a photo is not
     * affected. Not measured when the ML page score is confident ([CONFIDENT_ML_PAGE]).
     */
    val darkObjectInside: Boolean = false,
    /**
     * What the inside of the outline says about it ([PageEvidence]), for the live camera only: Auto takes a photo only on
     * [PageVerdict.PAGE], and [PageVerdict.NOT_A_PAGE] (a panelled door) is not drawn. The crop of a photo is not affected.
     */
    val pageVerdict: PageVerdict = PageVerdict.NOT_MEASURED
) {
    val isBlurry: Boolean get() = blurScore < PageQuality.BLUR_LIMIT && !strokesCrisp
    val isDark: Boolean get() = brightness < PageQuality.DARK_LIMIT
    val isSkewed: Boolean get() = quad?.let { ScanAlignment.isSkewed(it, frameWidth, frameHeight) } ?: false
    /** Share of the frame the outline covers, 0..1. */
    val areaRatio: Float get() = quad?.let { QuadGeometry.area(it) } ?: 0f
    /** The outline is (nearly) the whole frame: the background, not a page. */
    val fillsFrame: Boolean get() = areaRatio > FILLS_FRAME_AREA
    /**
     * Steady enough to capture: a confident outline that takes up a real share of the frame (a phone or a
     * card held far away does not), is not just the frame edge, and is sharp and lit. Something on it must also speak for
     * a page ([pageVerdict]).
     */
    val isReady: Boolean get() = isConvincingPage && !isBlurry && !isDark && !pageDoubted
    private val pageDoubted: Boolean get() = pageVerdict == PageVerdict.UNSURE || pageVerdict == PageVerdict.NOT_A_PAGE
    /** A dark rim round a brighter inside on most sides: a laptop or a keyboard, not a page (R58). */
    val isFramedObject: Boolean get() = framedSides >= FRAMED_OBJECT_SIDES
    /**
     * The outline is trusted to be a page: confident, a real share of the frame, not just the frame edge, and not a
     * dark-rimmed object or clutter distractor. When trained ML probabilities are attached, [mlPageScore] also guards
     * against silver laptops / tablet screens (`framedSides == 0`) while rescuing printed dark-bordered pages.
     */
    val isConvincingPage: Boolean
        get() = quad != null && confidence >= READY_CONFIDENCE && areaRatio >= MIN_READY_AREA && !fillsFrame && !darkObjectInside &&
            (if (mlPageScore >= 0f) mlPageScore >= 0.48f && (!isFramedObject || mlPageScore >= 0.72f) else !isFramedObject)

    /**
     * Whether the outline found in a photo that is already taken is used as its crop: found with some confidence and
     * big enough to be the page. The live camera needs [MIN_READY_AREA] before it will shoot; a photo is judged more
     * kindly, but a small thing in the frame (a sticker, a phone, a card of another kind) is not the page and must not
     * cut it down. [minArea] 0 keeps even small outlines, for modes whose subject is small (an ID card).
     */
    /**
     * F510: whether the live camera draws this outline at all. Like Google's scanner, no outline is drawn over a room, a
     * bed or a dark frame: only an outline that is usable as a page ([isUsableOutline]), found with the confidence the
     * guidance asks for, in a lit frame, and not taken for clutter (a dark-rimmed object, or a low ML page score).
     * Before this, every outline the detector returned was drawn, even while the hint said "Point the camera at a document".
     */
    fun showsLiveOutline(minArea: Float = MIN_PAGE_AREA): Boolean =
        isUsableOutline(minArea) && !isDark && confidence >= LIVE_OUTLINE_CONFIDENCE && !darkObjectInside && pageVerdict != PageVerdict.NOT_A_PAGE &&
            (if (mlPageScore >= 0f) mlPageScore >= 0.48f && (!isFramedObject || mlPageScore >= 0.72f) else !isFramedObject)

    fun isUsableOutline(minArea: Float = MIN_PAGE_AREA): Boolean =
        quad != null && confidence >= (if (clearPageOutline) MIN_CLEAR_PAGE_CONFIDENCE else MIN_OUTLINE_CONFIDENCE) &&
            areaRatio >= (if (clearPageOutline) minOf(minArea, MIN_FAR_PAGE_AREA) else minArea) && !fillsFrame &&
            (if (mlPageScore >= 0f) mlPageScore >= 0.42f && (!isFramedObject || mlPageScore >= 0.72f) else !looksLikeObject)

    companion object {
        const val MIN_READY_AREA = 0.2f
        /** The smallest share of a photo's frame its outline may cover to be used as the crop (the smallest page in the benchmark is 0.17). */
        const val MIN_PAGE_AREA = 0.12f
        /**
         * T97: the smallest share for a [clearPageOutline]: on DocScanner's far shots (S3) the page covers 6 to 12% of the
         * frame and was found exactly, then refused by [MIN_PAGE_AREA].
         */
        const val MIN_FAR_PAGE_AREA = 0.05f
        const val MIN_OUTLINE_CONFIDENCE = 0.34f
        /** F591: a far page with a clean edge on every side (see [clearPageOutline]) is usable from a slightly lower confidence. */
        const val MIN_CLEAR_PAGE_CONFIDENCE = 0.30f
        /** F510: the live outline is drawn from this confidence. F619: 0.44, a little below the 0.48 at which the hint stops asking to move closer (bench `live`: about twice as many correct outlines drawn, same nine wrong; not checked on a device). */
        const val LIVE_OUTLINE_CONFIDENCE = 0.44f
        /** The bar for a page to be trusted: ready to shoot (auto-capture), no "move closer" hint, and a photo cut to its outline ([CropConfidence.CONFIDENT]). */
        const val READY_CONFIDENCE = 0.48f
        /** Three, not four: an object at the frame edge has a side with no surface outside it to compare. */
        /** An outline over this share of the frame is the frame itself, not a page. */
        const val FILLS_FRAME_AREA = 0.9f
        const val FRAMED_OBJECT_SIDES = 3
        /** Outlines from this share of the frame are checked for [darkObjectInside]: a page that large fills the view. */
        const val DARK_BLOCKS_AREA = 0.3f
        /** An ML page score from which the outline is trusted as a page without the [darkObjectInside] check. */
        const val CONFIDENT_ML_PAGE = 0.72f
    }
}

/** What the live scanner tells the user to do next; the screen resolves [labelRes] in the current language. */
enum class Guidance(@StringRes val labelRes: Int) {
    POINT_AT_DOCUMENT(R.string.scan_guidance_point_at_document),
    MORE_LIGHT(R.string.scan_guidance_more_light),
    HOLD_STEADY(R.string.scan_guidance_hold_steady),
    MOVE_CLOSER(R.string.scan_guidance_move_closer),
    /** A hint only: glare does not hold back the capture (glossy paper under a ceiling light would never be taken). */
    GLARE(R.string.scan_guidance_glare),
    /** A gentle geometric alignment hint; not a claim about text orientation. */
    ALIGN_PAGE(R.string.scan_guidance_align_page),
    /** Auto-capture only: this is the page just taken (R32), so the shutter waits for the next one. */
    SAME_PAGE(R.string.scan_guidance_same_page),
    /** Outlined, but nothing on it speaks for a page: Auto takes no photo, the shutter still does. */
    UNSURE_PAGE(R.string.scan_guidance_unsure_page),
    READY(R.string.scan_guidance_ready)
}

/**
 * W2-B: which way to move the phone when the page's outline runs off the edge of the frame; spoken for screen reader
 * users only (the outline itself shows a sighted person the same). The screen resolves [labelRes].
 */
enum class EdgeDirection(@StringRes val labelRes: Int) {
    /** The top edge of the page is cut off: the page goes on above the frame, so the phone moves up. */
    TOP(R.string.ux3_cam_edge_top),
    BOTTOM(R.string.ux3_cam_edge_bottom),
    LEFT(R.string.ux3_cam_edge_left),
    RIGHT(R.string.ux3_cam_edge_right),
    /** Two or more sides are cut off: the page is too big for the frame from here, so the phone moves back. */
    BACK(R.string.ux3_cam_edge_several)
}

/** How near the frame's side (as a share of the frame's shorter side) a corner must lie for the outline to count as reaching it. */
internal const val EDGE_CUT_MARGIN = 0.02f

/**
 * W2-B: the direction to move the phone when [quad], an outline in a [frameWidth] x [frameHeight] frame, runs off the frame,
 * or null when the whole page is in view (or there is no outline). A side counts as cut off when at least two corners of
 * the outline lie on it, so a corner that only touches the border, as a page turned a little does, is not a complaint.
 * One side cut: move towards that side (the missing part of the page lies beyond it). Two or more: [EdgeDirection.BACK].
 * A pure function of the geometry: no frame, no OpenCV.
 */
fun edgeDirection(quad: CropQuad?, frameWidth: Int, frameHeight: Int): EdgeDirection? {
    if (quad == null || frameWidth <= 0 || frameHeight <= 0) return null
    val margin = EDGE_CUT_MARGIN * minOf(frameWidth, frameHeight)
    val mx = margin / frameWidth
    val my = margin / frameHeight
    val corners = listOf(quad.topLeft, quad.topRight, quad.bottomRight, quad.bottomLeft)
    val cut = buildList {
        if (corners.count { it.y <= my } >= 2) add(EdgeDirection.TOP)
        if (corners.count { it.y >= 1f - my } >= 2) add(EdgeDirection.BOTTOM)
        if (corners.count { it.x <= mx } >= 2) add(EdgeDirection.LEFT)
        if (corners.count { it.x >= 1f - mx } >= 2) add(EdgeDirection.RIGHT)
    }
    return when (cut.size) {
        0 -> null
        1 -> cut.single()
        else -> EdgeDirection.BACK
    }
}

/**
 * High-precision OpenCV document detector for mobile scanning.
 * Combines Canny edge analysis, adaptive thresholding, multi-epsilon polygon approximation,
 * convex hull quad extraction, and corner geometry scoring.
 */
object DocumentEdgeDetector {
    init { OpenCvRuntime.ensureLoaded() }

    private const val ANALYSIS_LONG_SIDE = 900.0

    private val kernel3x3 by lazy { Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0)) }
    private val kernel5x5 by lazy { Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(5.0, 5.0)) }
    private val kernel9x9 by lazy { Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(9.0, 9.0)) }
    /**
     * 0.05, was 0.08 (2026-11-19): an ID card at arm's length covers about 7% of the frame and had no outline at all;
     * a small outline still scores under the capture gate (area is nearly half the score), so it shows and asks to
     * move closer rather than vanishing.
     */
    private const val MIN_DOCUMENT_AREA_RATIO = 0.05
    /**
     * Canny limits on the blurred colour-difference planes (Cb, Cr): a card's coloured band or a coloured page against
     * a desk of the same brightness has no brightness edge, but a colour step of 15 to 60 levels (2026-11-19).
     */
    /** [preferEnclosing]: side tolerance as a share of the frame's long side, least area growth, least share of the score. */
    // R112: the cloud's values here (0.025, 0.85) and solidity cubed. The Mac's 0.032 / 0.78 with solidity squared win on ID
    // cards (9/9 against 6/9) but cost the sharp-band shadow scene (corner error 2.40 % against 0.09 %); see AUDIT_FINDINGS R112.
    private const val PART_TOLERANCE = 0.025
    private const val PART_MIN_GROWTH = 1.08
    private const val PART_MAX_SUPPORT_DROP = 0.4
    private const val PART_MIN_SCORE = 0.90f

    /** The finder's mode-dependent knobs (T70, R112): document mode is the long-tested set, ID-card mode its own. */
    private class FinderTuning(val partTolerance: Double, val partMinScore: Float, val solidityCubed: Boolean)
    private val DOCUMENT_TUNING = FinderTuning(PART_TOLERANCE, PART_MIN_SCORE, solidityCubed = true)
    /**
     * ID cards are small, rounded and often on a patterned surface: a wider side tolerance and a lower score floor for
     * preferring the enclosing outline, and solidity squared, keep the card whole (bench 9/9 against 6/9). Only here; the
     * document values above cost the sharp-band shadow scene when loosened.
     */
    private val ID_CARD_TUNING = FinderTuning(0.032, 0.78f, solidityCubed = false)
    private fun tuningFor(mode: com.example.scanpro.model.ScanMode) = if (mode == com.example.scanpro.model.ScanMode.ID_CARD) ID_CARD_TUNING else DOCUMENT_TUNING
    private const val COLOUR_CANNY_LOW = 10.0
    private const val COLOUR_CANNY_HIGH = 20.0
    /** Canny limits for the faint-edge source, on a widely blurred copy where a 12-level step peaks near 5. */
    private const val FAINT_CANNY_LOW = 2.5
    private const val FAINT_CANNY_HIGH = 7.0
    /** F986: the least weight of a [SheetFinder] sheet's page score; its fit makes up the rest. */
    private const val SHEET_WEIGHT = 0.5
    /** Weight of an outline rebuilt from straight edges ([LineQuadFinder]), before its edge support. */
    private const val LINE_WEIGHT = 0.95
    /** T72: how much more of their length the recovered corner's sides must follow edges than the old sides did, and at least. */
    private const val HIDDEN_CORNER_GAIN = 0.15
    private const val HIDDEN_CORNER_MIN_SUPPORT = 0.35
    /** How far a snapped side may slide (px at the analysis scale), the samples per side, and the least mean step. */
    private const val SNAP_RANGE = 5
    private const val SNAP_RANGE_ML = 8
    private const val SNAP_SAMPLES = 40
    private const val SNAP_MIN_STEP = 6.0
    /**
     * The straight-edge search runs only when the best closed outline scores below this. A page the contour sources
     * already agree on (a plain page scores 0.56 and up on the benchmark) never pays for the search; a page broken by
     * a shadow scores 0.2 to 0.45 there and does. 0.56, was 0.5 (2026-11-19): a part of the object (a tilted card's
     * face under its header band, the lit part of a page under a shadow over most of one side) scores 0.50 to 0.52,
     * just over the old gate, so the whole object was never searched for.
     */
    private const val LINE_SEARCH_BELOW = 0.56f
    /**
     * T97 (F411), side support: in every mode but ID card (as document mode) the winner is chosen by its score times
     * `SUPPORT_FLOOR + (1 - SUPPORT_FLOOR) * support` (the score itself stays the reported confidence), where
     * support is the mean, over its four sides, of the share of each side with a brightness or faint edge within
     * [SUPPORT_REACH] px. On real photos (DocScanner val) the page was usually among the candidates but lost to a larger
     * region of desk, mat or wall: an outline closed by the frame border or running across texture, with two or more
     * sides on no edge at all, which the area term (0.46 of the score) favoured. A side lying along the frame border has
     * no edge to check and counts [BORDER_SIDE_SUPPORT] (a page cut off by the frame keeps three real sides).
     */
    private const val SUPPORT_FLOOR = 0.15
    private const val BORDER_SIDE_SUPPORT = 0.2
    private const val SUPPORT_REACH = 4
    private const val SUPPORT_SAMPLES = 32
    /**
     * T97: when side support overturns the plain-score winner, the new winner must be lighter than what surrounds it
     * (mean of a strip [SURROUND_OFFSET] px inside its sides against one as far outside) by [LIGHTER_SHARE] of the
     * surround's level and at least [LIGHTER_MIN] grey levels (relative, T96 review: a fixed gap shrinks in dim photos):
     * paper on a desk is, while a photo or a text block printed on a page (strongly edged, darker than the paper
     * round it) is not, and the page that the plain score chose stays.
     */
    private const val LIGHTER_SHARE = 0.06
    private const val LIGHTER_MIN = 3.0
    /** T97: the least mean side support of an enclosing plain-score winner that keeps its place (desk regions: 0.1 to 0.25). */
    private const val ENCLOSING_MIN_SUPPORT = 0.4
    // R203, a page on a blank mat: the enclosing outline is a plain, uniform surface (a cutting mat, a folder) and the sheet on
    // it is much brighter. The mat outscores the sheet on area alone; the sheet is chosen when the ring between them is blank.
    private const val MAT_INNER_MIN_AREA = 0.12
    private const val MAT_INNER_MAX_AREA = 0.6
    private const val MAT_RING_MAX_SPREAD = 24.0
    private const val MAT_MIN_BRIGHTER = 50.0
    private const val MAT_MIN_MARGIN = 0.03
    // T120 (F423), stacks: when sheets overlap, prefer the top sheet over the outer stack outline.
    private const val STACK_INNER_MIN_AREA = 0.45
    /** F531: the inner outline taken over a whole-frame winner: at least this share of the frame, with this mean side support. */
    private const val WHOLE_FRAME_INNER_MIN_AREA = 0.05
    private const val WHOLE_FRAME_INNER_MIN_SUPPORT = 0.35
    /** F531: a side with less edge support than this follows nothing. */
    private const val WHOLE_FRAME_NO_EDGE = 0.25
    /** The lowest mean side support of an inner outline that is not darker than its surround (a page with faint edges on a stack). */
    private const val WHOLE_FRAME_WEAK_INNER_SUPPORT = 0.25
    /** A chosen outline whose inside is darker than this share of its surround, with no text, is an object, not the page. */
    private const val DARK_OBJECT_SHARE = 0.6
    private const val WHOLE_FRAME_RESCUE_SCORE = 0.40f
    private const val REFUSED_WHOLE_MIN_SUPPORT = 0.8
    private const val NEAR_GATE_MIN_SCORE = 0.30f
    private const val STACK_INNER_MAX_AREA = 0.85
    private const val STACK_INNER_MIN_SIDE = 0.55
    /**
     * T97 review: the far-page shape band and the least text spread of a far page of another shape (see [farPageLike]).
     * F549: the band starts at 1.1 (was 1.25). A tilted A4 sheet looks 1.0 to 1.24 as often as 1.41 (SmartDoc 2015, CC BY 4.0,
     * bench only): square notes and cards at 1.0 to 1.09 are still out, and the no-page small-object scenes stay uncropped.
     */
    private val FAR_PAGE_ASPECT = 1.1..1.48
    private const val FAR_PAGE_INK_SPREAD = 0.75
    private const val FAR_SQUARE_INK_SPREAD = 0.3
    private const val KEYSTONE_MIN_SUPPORT = 0.95
    private const val KEYSTONE_MIN_RATIO = 1.15
    private const val TALL_PAGE_MAX_ASPECT = 1.9
    private const val TALL_PAGE_MIN_SUPPORT = 0.8
    private const val TALL_PAGE_MIN_RATIO = 1.10
    private const val ONE_WEAK_OTHERS_SUPPORT = 0.94
    private const val WEAK_SIDE_OTHERS_SUPPORT = 0.84
    private const val WEAK_SIDE_MIN_SUPPORT = 0.3
    private const val ALL_SIDES_LIGHTER_MIN = 4.0
    private const val ONE_EDGE_WHOLE_MIN_AREA = 0.6
    private const val ONE_EDGE_REAL_SUPPORT = 0.6
    private const val SIDE_LIGHTER_MIN = 15.0
    private const val PAIR_LIGHTER_MIN = 30.0
    /** F414: the least mean side support of an outline found inside a frame-clipped winner, and the least share of a block's score an enclosing page needs. */
    private const val CLIPPED_INNER_MIN_SUPPORT = 0.6
    private const val BLOCK_ENCLOSING_MIN_SCORE = 0.5f
    /** T97: the least support of every side for [DocumentDetection.clearPageOutline] (no side may lie along the frame border). F549: 0.75 (was 0.85; motion-blurred frames of a clear page sit at 0.75 to 0.85). */
    private const val CLEAR_SIDE_SUPPORT = 0.75
    /**
     * F549: the fallback searches (adaptive-threshold sources, straight-edge line finder) also run when no outline whose sides
     * average at least [FALLBACK_MIN_SUPPORT] edge support scores [SUPPORTED_SEARCH_BELOW]: a desk closed by the frame can
     * score 0.8 on area and shape with no edge under it, and used to switch them off, so a faint white page was never looked for.
     */
    private const val FALLBACK_MIN_SUPPORT = 0.4
    private const val SUPPORTED_SEARCH_BELOW = 0.45f
    private const val SURROUND_OFFSET = 4.0
    /**
     * F175, colour source: the least gap between the mean colour strengths of the two sides of the Otsu split
     * (chroma map units: chromaticity distance from neutral times [CHROMA_SCALE]) for the split to count as page
     * against surface, and the smallest share of the frame each side must cover. Wood against white paper is about 80,
     * wood against yellow paper about 35; a grey or white desk is near 0.
     */
    private const val CHROMA_MIN_GAP = 24.0
    private const val CHROMA_MIN_SHARE = 0.08
    private const val CHROMA_WEIGHT = 0.96
    /** Tint source (a page and its desk of one brightness and colour strength but another hue): gap, weight, blur and trigger. */
    private const val TINT_MIN_GAP = 6.0
    private const val TINT_WEIGHT = 0.96
    private const val TINT_BLUR = 9.0
    private const val TINT_SEARCH_BELOW = 0.56f
    internal const val CHROMA_SCALE = 600.0
    internal const val CHROMA_DARK_SUM = 90.0

    /**
     * Colour strength of every pixel: how far its chromaticity (each channel's share of r + g + b) is from neutral, as
     * an 8-bit map the size of [rgba]. A share does not change when the light dims, so a shadow leaves a page's value
     * where it was (CIE a/b, used first, shrank in shadow: lit yellow paper read stronger than wood and shadowed yellow
     * weaker, so no split separated them). Near-black pixels, whose shares are noise, fade towards neutral. Against a
     * coloured surface the page edge stays visible here where the brightness edge is lost (F175). The live camera path
     * makes the same map from the frame's own colour planes ([LiveChroma]).
     */
    fun chromaMap(rgba: Mat): Mat {
        val rgb = Mat(); val f = Mat(); val ch = ArrayList<Mat>(); val sum = Mat(); val rn = Mat(); val gn = Mat()
        val magnitude = Mat(); val damp = Mat()
        try {
            Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)
            rgb.convertTo(f, CvType.CV_32FC3)
            Core.split(f, ch)
            Core.add(ch[0], ch[1], sum); Core.add(sum, ch[2], sum); Core.add(sum, Scalar(1.0), sum)
            Core.divide(ch[0], sum, rn); Core.subtract(rn, Scalar(1.0 / 3.0), rn)
            Core.divide(ch[1], sum, gn); Core.subtract(gn, Scalar(1.0 / 3.0), gn)
            Core.magnitude(rn, gn, magnitude)
            // Full weight from a channel sum of CHROMA_DARK_SUM up; below it the shares fade out linearly.
            Core.multiply(sum, Scalar(1.0 / CHROMA_DARK_SUM), damp)
            Imgproc.threshold(damp, damp, 1.0, 1.0, Imgproc.THRESH_TRUNC)
            Core.multiply(magnitude, damp, magnitude)
            val out = Mat()
            magnitude.convertTo(out, CvType.CV_8U, CHROMA_SCALE)
            return out
        } finally {
            rgb.release(); f.release(); ch.forEach(Mat::release); sum.release(); rn.release(); gn.release()
            magnitude.release(); damp.release()
        }
    }

    /**
     * Finds the page in [grayInput]. [chroma] is the colour-strength map ([chromaMap]), [colourPlanes] the two
     * colour-difference planes (Cb then Cr), and [segmentation] the optional neural segmentation output at
     * `[MlPreprocess.MODEL_W] x [MlPreprocess.MODEL_H]`.
     */
    fun detect(
        grayInput: Mat,
        chroma: Mat? = null,
        colourPlanes: Mat? = null,
        segmentation: MlSegmentation? = null,
        /** The scan mode: ID-card mode uses its own finder tuning; every other mode (the default) is unchanged. */
        mode: com.example.scanpro.model.ScanMode = com.example.scanpro.model.ScanMode.DOCUMENT,
        /** What the learned page finder ([PageNet]) says about the same frame, or null when it did not run. */
        learned: PageNet.Found? = null
    ): DocumentDetection {
        return detectInternal(grayInput, chroma, colourPlanes, segmentation, collectOnly = false, mode = mode, learned = learned).first!!
    }

    /** [detect] for the live camera: the page round a printed block is looked for once in a few frames, and kept in [blocks] between. */
    internal fun detectLive(
        grayInput: Mat, chroma: Mat?, colourPlanes: Mat?, segmentation: MlSegmentation?, mode: com.example.scanpro.model.ScanMode, blocks: PrintedBlockPage.Memory,
        learned: PageNet.Found? = null
    ): DocumentDetection = detectInternal(grayInput, chroma, colourPlanes, segmentation, collectOnly = false, mode = mode, blocks = blocks, learned = learned).first!!

    internal data class TrainingCandidate(
        val points: List<Point>,
        val analysisWidth: Int,
        val analysisHeight: Int,
        val heuristicScore: Float,
        val features: FloatArray
    )

    internal fun collectCandidatesForTraining(
        grayInput: Mat,
        chroma: Mat? = null,
        colourPlanes: Mat? = null,
        segmentation: MlSegmentation? = null
    ): List<TrainingCandidate> {
        return detectInternal(grayInput, chroma, colourPlanes, segmentation, collectOnly = true).second
    }

    private fun detectInternal(
        grayInput: Mat,
        chroma: Mat?,
        colourPlanes: Mat?,
        segmentation: MlSegmentation?,
        collectOnly: Boolean,
        mode: com.example.scanpro.model.ScanMode = com.example.scanpro.model.ScanMode.DOCUMENT,
        blocks: PrintedBlockPage.Memory? = null,
        learned: PageNet.Found? = null
    ): Pair<DocumentDetection?, List<TrainingCandidate>> {
        val tuning = tuningFor(mode)
        require(grayInput.channels() == 1) { "DocumentEdgeDetector expects a grayscale Mat" }
        require(colourPlanes == null || (colourPlanes.channels() == 2 && !colourPlanes.empty())) { "The colour planes must be a 2-channel Mat" }
        // Any size with the frame's shape: the map is brought to the working size below (the live camera passes a quarter-size one).
        require(chroma == null || (chroma.channels() == 1 && !chroma.empty())) { "The colour map must be a single-channel Mat" }
        // Any size, but the frame's shape: a map of another shape would be stretched onto the frame and point the colour
        // outlines at the wrong place, so it is left out (brightness alone, as without colour).
        val colourMap = chroma?.takeIf {
            kotlin.math.abs(it.cols().toDouble() / it.rows() - grayInput.cols().toDouble() / grayInput.rows()) <
                2.0 / minOf(it.rows(), it.cols()).coerceAtLeast(1)
        }

        val planes = colourPlanes?.takeIf {
            kotlin.math.abs(it.cols().toDouble() / it.rows() - grayInput.cols().toDouble() / grayInput.rows()) <
                2.0 / minOf(it.rows(), it.cols()).coerceAtLeast(1)
        }

        val working = resizeForAnalysis(grayInput)
        val processed = Mat()
        val edgesCanny = Mat()
        val edgesAdaptive = Mat()
        val combinedEdges = Mat()
        val kernel = kernel5x5
        val bigKernel = kernel9x9
        // Every per-frame Mat is released in the outer finally, so an exception part-way through a frame
        // (the analyser runs this up to 30 times a second) cannot leak native memory.
        val half = Mat()
        val halfKernel = kernel5x5
        val brightMask = Mat()
        val darkMask = Mat()
        val cannyClosed = Mat()
        val smooth = Mat()
        val faintEdges = Mat()
        val faintClosed = Mat()
        val thinEdges = Mat()
        val chromaWork = Mat()
        val chromaHigh = Mat()
        val chromaLow = Mat()
        val supportMap = Mat()

        try {
            Imgproc.GaussianBlur(working, processed, Size(5.0, 5.0), 0.0)

            // Method 1: Dynamic Canny
            val meanLuma = Core.mean(processed).`val`[0].coerceIn(20.0, 230.0)
            val lower = max(15.0, meanLuma * 0.5)
            val upper = min(255.0, meanLuma * 1.4)
            Imgproc.Canny(processed, edgesCanny, lower, upper)
            // Colour edges (2026-11-19): Canny on each blurred colour-difference plane, added to the brightness edges.
            // Fixed limits: the planes sit near 128 whatever the light, so a page edge is a step of a known size there.
            if (planes != null) addColourEdges(planes, working.size(), edgesCanny)

            // Methods 3 and 4 only need the rough region of the page, not pixel-exact edges, so both run on a half-
            // size copy and their maps are scaled back up (nearest, so they stay binary). Measured 2026-11-18: 3.0 ms
            // less per frame, and every benchmark scene's corner error within 0.1 points of the full-size maps.
            val size = working.size()
            Imgproc.resize(processed, half, Size(size.width / 2, size.height / 2), 0.0, 0.0, Imgproc.INTER_AREA)

            // Method 3: paper is usually the big bright (or big dark) region against its surroundings, so
            // a global threshold finds it even where the page edge itself is faint or shadowed.
            Imgproc.threshold(half, brightMask, 0.0, 255.0, Imgproc.THRESH_BINARY + Imgproc.THRESH_OTSU)
            Core.bitwise_not(brightMask, darkMask)
            Imgproc.morphologyEx(brightMask, brightMask, Imgproc.MORPH_CLOSE, halfKernel)
            Imgproc.morphologyEx(brightMask, brightMask, Imgproc.MORPH_OPEN, halfKernel)
            Imgproc.morphologyEx(darkMask, darkMask, Imgproc.MORPH_CLOSE, halfKernel)
            Imgproc.morphologyEx(darkMask, darkMask, Imgproc.MORPH_OPEN, halfKernel)
            Imgproc.resize(brightMask, brightMask, size, 0.0, 0.0, Imgproc.INTER_NEAREST)
            Imgproc.resize(darkMask, darkMask, size, 0.0, 0.0, Imgproc.INTER_NEAREST)

            // Cleaner Canny map for the contour search: dilated so a small gap in the page outline closes.
            Imgproc.dilate(edgesCanny, cannyClosed, kernel)
            Imgproc.morphologyEx(cannyClosed, cannyClosed, Imgproc.MORPH_CLOSE, bigKernel)

            // Method 4: faint edges. The Canny limits above scale with the frame's brightness, so a bright page with a
            // faint edge (grey on grey, white on a pale table) sits below them. Here Canny runs on a widely blurred
            // copy with low limits: text, wood grain and noise average out, while the long step between the page
            // margin and the surface behind it stays. Hysteresis keeps a faint stretch of the outline when it joins a
            // strong one (a page with a shadow along two sides), so the outline still closes.
            // On the half-size copy: a 13x13 blur there matches the 25x25 blur here, and the same brightness step
            // climbs in half the pixels, so the gradient doubles and the Canny limits double with it.
            Imgproc.GaussianBlur(half, smooth, Size(13.0, 13.0), 0.0)
            Imgproc.Canny(smooth, faintEdges, FAINT_CANNY_LOW * 2, FAINT_CANNY_HIGH * 2)
            Imgproc.resize(faintEdges, faintEdges, size, 0.0, 0.0, Imgproc.INTER_NEAREST)
            Imgproc.dilate(faintEdges, faintClosed, kernel)
            Imgproc.morphologyEx(faintClosed, faintClosed, Imgproc.MORPH_CLOSE, bigKernel)

            // Brightness is cheap. Sharpness is measured after candidate selection, on the page alone, so a
            // frame with a page pays for one Laplacian; the whole-frame one runs only when there is no page.
            val brightness = Core.mean(working).`val`[0]

            val frameArea = working.cols().toDouble() * working.rows().toDouble()
            val frameWidth = working.cols().toDouble()
            val frameHeight = working.rows().toDouble()
            var best: Candidate? = null

            // Each source finds its own candidates; the best-scoring page outline overall wins. Weights
            // favour the sources that are least likely to trace text or texture instead of the page.
            // The thin Canny map keeps a page separate from a neighbouring object it nearly touches, which
            // the heavily closed maps would fuse into one blob; it is searched with every contour, not just outer ones.
            Imgproc.morphologyEx(edgesCanny, thinEdges, Imgproc.MORPH_CLOSE, kernel)

            // T97: the edge maps as bytes, for [sideSupport]; read once per frame, and only when a candidate is scored.
            val supportEdges by lazy {
                Core.bitwise_or(edgesCanny, faintEdges, supportMap)
                // F631: grown once by SUPPORT_REACH (a square of 2 x reach + 1), so "an edge within reach" below is one
                // lookup per sample instead of a scan of 81 pixels. The result is the same; pixels off the frame count as no edge.
                val reach = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(2.0 * SUPPORT_REACH + 1, 2.0 * SUPPORT_REACH + 1))
                Imgproc.dilate(supportMap, supportMap, reach)
                reach.release()
                ByteArray(supportMap.cols() * supportMap.rows()).also { supportMap.get(0, 0, it) }
            }
            /** T97: share of each of the four sides of [ordered] with an edge nearby; a side along the frame border counts [BORDER_SIDE_SUPPORT]. */
            fun sideSupports(ordered: List<Point>): DoubleArray {
                val edges = supportEdges
                val cols = working.cols(); val rows = working.rows()
                val margin = 0.012 * max(frameWidth, frameHeight)
                fun edgeNear(x: Double, y: Double): Boolean {
                    val xi = x.toInt(); val yi = y.toInt()
                    if (xi < 0 || yi < 0 || xi >= cols || yi >= rows) return false
                    return edges[yi * cols + xi].toInt() != 0
                }
                return DoubleArray(4) { i ->
                    val a = ordered[i]; val b = ordered[(i + 1) % 4]
                    val alongBorder = (a.x < margin && b.x < margin) || (a.y < margin && b.y < margin) ||
                        (a.x > frameWidth - margin && b.x > frameWidth - margin) || (a.y > frameHeight - margin && b.y > frameHeight - margin)
                    if (alongBorder) BORDER_SIDE_SUPPORT
                    else (0 until SUPPORT_SAMPLES).count { k ->
                        val t = 0.1 + 0.8 * k / (SUPPORT_SAMPLES - 1)
                        edgeNear(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
                    }.toDouble() / SUPPORT_SAMPLES
                }
            }

            val processedBytes by lazy { ByteArray(processed.cols() * processed.rows()).also { processed.get(0, 0, it) } }
            /** T97: mean brightness just inside the sides of [ordered] minus that just outside (samples off the frame skipped). */
            /** Mean brightness just inside and just outside the sides of [ordered]. */
            fun surroundMeans(ordered: List<Point>): Pair<Double, Double> {
                val bytes = processedBytes
                val cols = processed.cols(); val rows = processed.rows()
                val cx = ordered.sumOf { it.x } / 4; val cy = ordered.sumOf { it.y } / 4
                var inside = 0.0; var outside = 0.0; var n = 0
                for (i in 0 until 4) {
                    val a = ordered[i]; val b = ordered[(i + 1) % 4]
                    val len = hypot(b.x - a.x, b.y - a.y).coerceAtLeast(1e-6)
                    var nx = -(b.y - a.y) / len; var ny = (b.x - a.x) / len
                    if ((cx - a.x) * nx + (cy - a.y) * ny < 0) { nx = -nx; ny = -ny } // (nx, ny) points inward
                    for (k in 0 until SUPPORT_SAMPLES) {
                        val t = 0.1 + 0.8 * k / (SUPPORT_SAMPLES - 1)
                        val x = a.x + (b.x - a.x) * t; val y = a.y + (b.y - a.y) * t
                        val ix = (x + nx * SURROUND_OFFSET).toInt(); val iy = (y + ny * SURROUND_OFFSET).toInt()
                        val ox = (x - nx * SURROUND_OFFSET).toInt(); val oy = (y - ny * SURROUND_OFFSET).toInt()
                        if (ix !in 0 until cols || iy !in 0 until rows || ox !in 0 until cols || oy !in 0 until rows) continue
                        inside += bytes[iy * cols + ix].toInt() and 0xFF
                        outside += bytes[oy * cols + ox].toInt() and 0xFF
                        n++
                    }
                }
                return if (n == 0) 0.0 to 0.0 else inside / n to outside / n
            }
            /** T97 review: lighter than the surround by [LIGHTER_SHARE] of the surround's level, and by [LIGHTER_MIN] levels at least. */
            fun lighterThanSurround(ordered: List<Point>): Boolean {
                val (inside, outside) = surroundMeans(ordered)
                return inside - outside >= max(LIGHTER_MIN, LIGHTER_SHARE * outside)
            }

            /** Mean brightness just inside minus just outside the first side (q[0] to q[1]) of [q], over [SUPPORT_SAMPLES] samples. */
            fun sideDiff(q: List<Point>): Double {
                val bytes = processedBytes; val cols = processed.cols(); val rows = processed.rows()
                val cx = (q[0].x + q[1].x + q[2].x + q[3].x) / 4; val cy = (q[0].y + q[1].y + q[2].y + q[3].y) / 4
                val a = q[0]; val b = q[1]; val len = hypot(b.x - a.x, b.y - a.y).coerceAtLeast(1e-6)
                var nx = -(b.y - a.y) / len; var ny = (b.x - a.x) / len
                if ((cx - a.x) * nx + (cy - a.y) * ny < 0) { nx = -nx; ny = -ny }
                var d = 0.0; var n = 0
                for (k in 0 until SUPPORT_SAMPLES) {
                    val t = 0.1 + 0.8 * k / (SUPPORT_SAMPLES - 1); val x = a.x + (b.x - a.x) * t; val y = a.y + (b.y - a.y) * t
                    val ix = (x + nx * SURROUND_OFFSET).toInt(); val iy = (y + ny * SURROUND_OFFSET).toInt(); val ox = (x - nx * SURROUND_OFFSET).toInt(); val oy = (y - ny * SURROUND_OFFSET).toInt()
                    if (ix !in 0 until cols || iy !in 0 until rows || ox !in 0 until cols || oy !in 0 until rows) continue
                    d += (bytes[iy * cols + ix].toInt() and 0xFF) - (bytes[oy * cols + ox].toInt() and 0xFF); n++
                }
                return if (n == 0) 0.0 else d / n
            }
            /**
             * F573: a far page whose average is not lighter than its surround because one pair of sides lies against a dark photo or
             * rim (a magazine cover, a dark desk edge) while the others are clearly lighter: three sides lighter by [SIDE_LIGHTER_MIN],
             * or both sides of one opposite pair lighter by [PAIR_LIGHTER_MIN].
             */
            fun strongSidesLighter(ordered: List<Point>): Boolean {
                val d = (0 until 4).map { i -> sideDiff(listOf(ordered[i], ordered[(i + 1) % 4], ordered[(i + 2) % 4], ordered[(i + 3) % 4])) }
                return d.all { it >= ALL_SIDES_LIGHTER_MIN } || d.count { it >= SIDE_LIGHTER_MIN } >= 3 || (d[0] >= PAIR_LIGHTER_MIN && d[2] >= PAIR_LIGHTER_MIN) || (d[1] >= PAIR_LIGHTER_MIN && d[3] >= PAIR_LIGHTER_MIN)
            }

            /**
             * F573: an outline that covers most of the frame but has a real edge on only one side (the rest lie on the frame border or
             * along nothing) is a desk or floor, not a page (SmartDoc background 04: the table's far edge). It qualifies for the
             * inner-page rescue above.
             */
            fun oneEdgeWholeFrame(ordered: List<Point>, frameArea: Double): Boolean =
                quadArea(ordered) >= ONE_EDGE_WHOLE_MIN_AREA * frameArea && sideSupports(ordered).count { it >= ONE_EDGE_REAL_SUPPORT } <= 1

            /** Darker than the surround by more than [LIGHTER_MIN] levels (an object on the page's desk, not paper). */
            fun darkerThanSurround(ordered: List<Point>): Boolean {
                val (inside, outside) = surroundMeans(ordered)
                return outside - inside > LIGHTER_MIN
            }

            /**
             * R203: mean and spread of the brightness inside [outer] but outside [inner] (the ring), and the mean inside
             * [inner], sampled on a grid. Null when too few samples land in the ring.
             */
            fun ringAndInner(outer: List<Point>, inner: List<Point>): Triple<Double, Double, Double>? {
                val bytes = processedBytes
                val cols = processed.cols(); val rows = processed.rows()
                fun inside(q: List<Point>, x: Double, y: Double): Boolean {
                    val cx = q.sumOf { it.x } / 4.0; val cy = q.sumOf { it.y } / 4.0
                    return (0 until 4).all { i ->
                        val a = q[i]; val b = q[(i + 1) % 4]
                        val side = (b.x - a.x) * (y - a.y) - (b.y - a.y) * (x - a.x)
                        val centre = (b.x - a.x) * (cy - a.y) - (b.y - a.y) * (cx - a.x)
                        side * centre >= 0
                    }
                }
                val x0 = outer.minOf { it.x }; val x1 = outer.maxOf { it.x }
                val y0 = outer.minOf { it.y }; val y1 = outer.maxOf { it.y }
                var rn = 0; var rs = 0.0; var rq = 0.0; var inn = 0; var isum = 0.0
                for (gy in 0 until 40) for (gx in 0 until 40) {
                    val x = x0 + (x1 - x0) * (gx + 0.5) / 40; val y = y0 + (y1 - y0) * (gy + 0.5) / 40
                    val ix = x.toInt(); val iy = y.toInt()
                    if (ix !in 0 until cols || iy !in 0 until rows || !inside(outer, x, y)) continue
                    val v = (bytes[iy * cols + ix].toInt() and 0xFF).toDouble()
                    if (inside(inner, x, y)) { inn++; isum += v } else { rn++; rs += v; rq += v * v }
                }
                if (rn < 100 || inn < 20) return null
                val mean = rs / rn
                return Triple(mean, kotlin.math.sqrt((rq / rn - mean * mean).coerceAtLeast(0.0)), isum / inn)
            }

            /** The shared page score for four corners, or null when they cannot be a page. */
            fun scoreOf(points: Array<Point>, weight: Double): CandidateSpecs? {
                val ordered = order(points)
                val geometry = ordered.map { QuadGeometry.P(it.x, it.y) }
                if (!QuadGeometry.isPlausiblePage(geometry)) return null
                val polygon = MatOfPoint(*ordered.toTypedArray())
                try {
                    val polygonArea = abs(Imgproc.contourArea(polygon))
                    val areaRatio = (polygonArea / frameArea).coerceIn(0.0, 1.0)
                    // R112: the cloud's page score (bounding-box rectangularity, area weight 0.46). The Mac's min-area-rect
                    // score with an area plateau dropped hard-shadow pages from 50/50 to 47/50 with the finder off.
                    val rbox = Imgproc.boundingRect(polygon)
                    val rectangularity = if (rbox.area() <= 0) 0.0 else (polygonArea / rbox.area()).coerceIn(0.0, 1.0)

                    val angleScore = QuadGeometry.angleScore(geometry)
                    val edgeBalanceScore = edgeBalance(ordered)

                    var score = areaRatio * 0.46 + rectangularity * 0.22 + edgeBalanceScore * 0.14 + angleScore * 0.18
                    // An outline that is just the camera frame is the background, not a page.
                    val margin = 0.012 * max(frameWidth, frameHeight)
                    val onBorder = ordered.count {
                        it.x < margin || it.y < margin || it.x > frameWidth - margin || it.y > frameHeight - margin
                    }
                    if (areaRatio > 0.9 && onBorder >= 3) score *= 0.3
                    return CandidateSpecs(ordered, (score * weight).toFloat(), areaRatio, rectangularity, angleScore, edgeBalanceScore, onBorder)
                } finally {
                    polygon.release()
                }
            }
            // Every plausible outline is kept, so a part of the page that narrowly outscores the whole can be told apart below.
            val candidates = ArrayList<Candidate>()
            // T97: the best plain score so far, which decides (as before) whether the fallback and straight-edge searches run;
            // the winner itself is chosen by rank (score times side support in document mode).
            var topScore = 0f
            // F549: the best score among outlines whose sides really follow edges (see [SUPPORTED_SEARCH_BELOW]).
            var topSupportedScore = 0f
            val ranksBySupport = mode != com.example.scanpro.model.ScanMode.ID_CARD
            fun consider(points: Array<Point>, weight: Double, precise: Boolean, snapRange: Int = SNAP_RANGE) {
                val spec = scoreOf(points, weight) ?: return
                val rank = if (ranksBySupport) (spec.score * (SUPPORT_FLOOR + (1 - SUPPORT_FLOOR) * sideSupports(spec.ordered).average())).toFloat() else spec.score
                if (spec.score > topScore) topScore = spec.score
                if (ranksBySupport && spec.score > topSupportedScore && sideSupports(spec.ordered).average() >= FALLBACK_MIN_SUPPORT) topSupportedScore = spec.score
                val found = Candidate(
                    points = spec.ordered,
                    score = spec.score,
                    rank = rank,
                    precise = precise,
                    snapRange = snapRange,
                    heuristicScore = spec.score,
                    areaRatio = spec.areaRatio,
                    rectangularity = spec.rectangularity,
                    angleScore = spec.angleScore,
                    edgeBalance = spec.edgeBalance,
                    onBorderCount = spec.onBorderCount
                )
                candidates += found
                val current = best
                if (current == null || found.rank > current.rank) best = found
            }

            fun searchSources(sources: List<Source>) = sources.forEach { (map, weight, retrieval, precise) ->
                val contours = mutableListOf<MatOfPoint>()
                val sourceHierarchy = Mat()
                try {
                    // External contours only: a page is the outer outline, and text inside it is noise.
                    Imgproc.findContours(map, contours, sourceHierarchy, retrieval, Imgproc.CHAIN_APPROX_SIMPLE)
                    contours.forEach { contour ->
                        if (abs(Imgproc.contourArea(contour)) < frameArea * MIN_DOCUMENT_AREA_RATIO) return@forEach
                        val (points, solidity) = pageCorners(contour, frameArea) ?: return@forEach
                        // Several objects fused into one blob have a dented outline; a page is nearly solid.
                        consider(points, weight * (if (tuning.solidityCubed) solidity * solidity * solidity else solidity * solidity), precise)
                    }
                } finally {
                    contours.forEach(MatOfPoint::release)
                    sourceHierarchy.release()
                }
            }

            searchSources(listOf(
                Source(cannyClosed, 1.0, Imgproc.RETR_EXTERNAL, precise = true),
                Source(thinEdges, 0.98, Imgproc.RETR_LIST, precise = true),
                Source(brightMask, 0.96, Imgproc.RETR_EXTERNAL, precise = false),
                Source(darkMask, 0.96, Imgproc.RETR_EXTERNAL, precise = false),
                Source(faintClosed, 0.97, Imgproc.RETR_EXTERNAL, precise = false)
            ))

            // The fallback sources only run when the main four found no confident outline, so a plain page never
            // pays for them (F170; on the benchmark no scene's winner comes from them at a score under the gate).
            // Method 2: adaptive threshold for low-contrast edges on light or dark backgrounds, merged with the
            // Canny map; and the dark counterpart of the Otsu mask.
            if (topScore < LINE_SEARCH_BELOW || (ranksBySupport && topSupportedScore < SUPPORTED_SEARCH_BELOW)) {
                Imgproc.adaptiveThreshold(
                    processed,
                    edgesAdaptive,
                    255.0,
                    // A box mean, not a Gaussian one: 4.5 ms less per frame, and this map is only a fallback source.
                    Imgproc.ADAPTIVE_THRESH_MEAN_C,
                    Imgproc.THRESH_BINARY_INV,
                    15,
                    4.0
                )
                Core.bitwise_or(edgesCanny, edgesAdaptive, combinedEdges)
                Imgproc.morphologyEx(combinedEdges, combinedEdges, Imgproc.MORPH_CLOSE, kernel)
                searchSources(listOf(
                    Source(combinedEdges, 0.85, Imgproc.RETR_EXTERNAL, precise = true),
                    Source(darkMask, 0.7, Imgproc.RETR_EXTERNAL, precise = false)
                ))
            }

            // F175: colour source (only when the caller has colour, i.e. a captured photo). A shadow over most of one
            // side leaves that side of the page about as bright as the wood behind it, so no brightness source can
            // see its edge, but the page stays neutral while the surface is coloured. Split the colour-strength map
            // at its Otsu level and search both halves for the page; the usual page score then prefers the whole
            // page over its lit part. Skipped unless the two halves really differ (a grey or white desk has no colour
            // edge) and each covers a real share of the frame.
            if (colourMap != null) {
                Imgproc.resize(colourMap, chromaWork, working.size(), 0.0, 0.0, Imgproc.INTER_AREA)
                Imgproc.GaussianBlur(chromaWork, chromaWork, Size(7.0, 7.0), 0.0)
                Imgproc.threshold(chromaWork, chromaHigh, 0.0, 255.0, Imgproc.THRESH_BINARY + Imgproc.THRESH_OTSU)
                Core.bitwise_not(chromaHigh, chromaLow)
                val highShare = Core.countNonZero(chromaHigh) / frameArea
                if (highShare in CHROMA_MIN_SHARE..(1.0 - CHROMA_MIN_SHARE)) {
                    val gap = Core.mean(chromaWork, chromaHigh).`val`[0] - Core.mean(chromaWork, chromaLow).`val`[0]
                    if (gap >= CHROMA_MIN_GAP) {
                        for (mask in listOf(chromaHigh, chromaLow)) {
                            Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_OPEN, kernel)
                            Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_CLOSE, kernel)
                        }
                        searchSources(listOf(
                            Source(chromaLow, CHROMA_WEIGHT, Imgproc.RETR_EXTERNAL, precise = false),
                            Source(chromaHigh, CHROMA_WEIGHT, Imgproc.RETR_EXTERNAL, precise = false)
                        ))
                    }
                }
            }

            // Tint source: a white page on a pale desk of the same brightness and colour strength but another hue (a cool
            // page on a warm desk) has no brightness or chroma-magnitude edge, yet differs along the blue-yellow or
            // red-green axis. Each colour-difference plane is split at its own Otsu level; only a clear, big split counts.
            if (planes != null && (topScore < TINT_SEARCH_BELOW || (ranksBySupport && topSupportedScore < SUPPORTED_SEARCH_BELOW))) {
                val resizedPlanes = Mat(); val tintPlanes = ArrayList<Mat>()
                try {
                    Imgproc.resize(planes, resizedPlanes, working.size(), 0.0, 0.0, Imgproc.INTER_AREA)
                    Core.split(resizedPlanes, tintPlanes)
                    for (plane in tintPlanes) {
                        Imgproc.GaussianBlur(plane, chromaWork, Size(TINT_BLUR, TINT_BLUR), 0.0)
                        Imgproc.threshold(chromaWork, chromaHigh, 0.0, 255.0, Imgproc.THRESH_BINARY + Imgproc.THRESH_OTSU)
                        Core.bitwise_not(chromaHigh, chromaLow)
                        val share = Core.countNonZero(chromaHigh) / frameArea
                        if (share !in CHROMA_MIN_SHARE..(1.0 - CHROMA_MIN_SHARE)) continue
                        val gap = Core.mean(chromaWork, chromaHigh).`val`[0] - Core.mean(chromaWork, chromaLow).`val`[0]
                        if (gap < TINT_MIN_GAP) continue
                        for (mask in listOf(chromaHigh, chromaLow)) {
                            Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_OPEN, kernel)
                            Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_CLOSE, kernel)
                        }
                        searchSources(listOf(
                            Source(chromaLow, TINT_WEIGHT, Imgproc.RETR_EXTERNAL, precise = false),
                            Source(chromaHigh, TINT_WEIGHT, Imgproc.RETR_EXTERNAL, precise = false)
                        ))
                    }
                } finally {
                    resizedPlanes.release(); tintPlanes.forEach(Mat::release)
                }
            }

            if (segmentation != null) {
                extractMlCandidates(segmentation, working.cols(), working.rows()).forEach { mlPts ->
                    consider(mlPts, 0.96, precise = false, snapRange = SNAP_RANGE_ML)
                }
            }

            // F168: an outline broken by a hard shadow never closes, so no contour above traces it, and the best
            // outline is then only the lit part of the page, or nothing. Rebuild the page from its straight sides,
            // weighted by how much of the perimeter really has an edge. Only when no confident outline closed: a
            // clean page keeps exactly the result, and the time, it had before.
            if (topScore < LINE_SEARCH_BELOW || (ranksBySupport && topSupportedScore < SUPPORTED_SEARCH_BELOW)) {
                LineQuadFinder.find(edgesCanny, faintEdges, frameArea * MIN_DOCUMENT_AREA_RATIO).forEach { line ->
                    // Both line passes end with corners from full-resolution line fits, but a pass2 line can sit on
                    // the blurred map's thick edge, so its corners get the same snap as the coarse sources.
                    consider(line.points, LINE_WEIGHT * line.support, precise = false)
                }
            }

            // T97: side support does not overturn a plain-score winner that encloses the new one and is itself on edges
            // (a white page round a photo printed on it), unless the new one is lighter than its surroundings (a page on a mat).
            if (ranksBySupport) best?.let { chosen ->
                val plain = candidates.maxByOrNull { it.score }
                if (plain != null && plain !== chosen && plain.score > chosen.score && encloses(plain.points, chosen.points) &&
                    sideSupports(plain.points).average() >= ENCLOSING_MIN_SUPPORT &&
                    !lighterThanSurround(chosen.points)) best = plain
            }
            // F414: two more cases of the same kind, on real photos. (a) The winner is a region of the desk closed by the frame
            // (two or more sides along its border) round a page that is edged and lighter than the desk (a receipt in poor
            // light): the page. (b) The winner is a block printed on the page (a table), not lighter than the paper round
            // it, inside an edged outline that is lighter than its own surround: that outline, the page.
            if (ranksBySupport) best?.let { chosen ->
                val chosenSupports = sideSupports(chosen.points)
                val clipped = chosenSupports.count { it == BORDER_SIDE_SUPPORT } >= 2
                val inner = if (clipped) candidates.filter { c ->
                    c !== chosen && encloses(chosen.points, c.points) && sideSupports(c.points).let { sup ->
                        sup.none { it == BORDER_SIDE_SUPPORT } && sup.average() >= CLIPPED_INNER_MIN_SUPPORT
                    } && lighterThanSurround(c.points)
                }.maxByOrNull { it.rank } else null
                // Its source weight (a contour dented by the shadow, a weak line fit) undersells it; its sides, measured
                // directly, are the same evidence, so it is scored with their support as the weight.
                if (inner != null) best = scoreOf(inner.points.toTypedArray(), sideSupports(inner.points).average())
                    ?.takeIf { it.score > inner.score }?.let { inner.copy(score = it.score, heuristicScore = it.score) } ?: inner
                else if (!lighterThanSurround(chosen.points)) {
                    candidates.filter { c ->
                        c !== chosen && c.score >= chosen.score * BLOCK_ENCLOSING_MIN_SCORE && encloses(c.points, chosen.points) &&
                            sideSupports(c.points).average() >= ENCLOSING_MIN_SUPPORT && lighterThanSurround(c.points)
                    }.maxByOrNull { it.rank }?.let { best = it }
                }
            }

            // ML feature evaluation & learned candidate reranking across all hypotheses.
            // Hybrid neural reranking runs whenever neural segmentation is available; in pure OpenCV mode
            // (segmentation == null) preserve the calibrated OpenCV heuristic ranking directly so offline
            // fallback / JVM tests never regress on dark or small subjects.
            val withMl = segmentation != null
            val mlEnabled = collectOnly || (withMl && DocumentMlScorer.IS_TRAINED)
            if (mlEnabled && candidates.isNotEmpty()) {
                val grayBytes = DocumentMlScorer.obtainGrayBytes(processed)
                val wCols = working.cols()
                val wRows = working.rows()
                var rerankedBest: Candidate? = null
                val scoredList = ArrayList<Candidate>(candidates.size)
                for (c in candidates) {
                    val feats = DocumentMlScorer.extractFeatures(
                        points = c.points,
                        grayBytes = grayBytes,
                        width = wCols,
                        height = wRows,
                        areaRatio = c.areaRatio,
                        rectangularity = c.rectangularity,
                        angleScore = c.angleScore,
                        edgeBalance = c.edgeBalance,
                        onBorderCount = c.onBorderCount,
                        mlSeg = segmentation
                    )
                    val pred = if (withMl) DocumentMlScorer.predict(feats, true) else null
                    val updated = if (pred != null) {
                        val preciseBonus = if (c.precise) 0.055f else 0f
                        val rankScore = (c.heuristicScore * 0.52f + pred.fitProb * 0.48f + preciseBonus).coerceAtMost(1.0f) *
                            (0.20f + 0.80f * pred.isPageProb)
                        c.copy(score = rankScore, rank = rankScore, features = feats, mlPageScore = pred.isPageProb)
                    } else {
                        c.copy(features = feats)
                    }
                    scoredList += updated
                    if (rerankedBest == null || updated.score > rerankedBest.score) rerankedBest = updated
                }
                candidates.clear()
                candidates.addAll(scoredList)
                if (!collectOnly) {
                    best = rerankedBest
                }
            }

            if (collectOnly) {
                val trainedOut = candidates.mapNotNull { c ->
                    val f = c.features ?: return@mapNotNull null
                    TrainingCandidate(c.points, working.cols(), working.rows(), c.heuristicScore, f)
                }
                return null to trainedOut
            }

            // R203: a small bright sheet on a blank, uniform mat. The mat outscores the sheet on area; when the ring between
            // them is plain (little spread) and the sheet is much brighter, edged on all sides and not on the frame border, the
            // sheet is the page. A page with printed blocks or margins never qualifies: its inner outline is not lighter
            // than its surround, and a book's other page in the ring has ink.
            if (ranksBySupport) best?.let { chosen ->
                // A framed object (a laptop or tablet: its screen is bright inside a dark bezel) is not a mat.
                val framed = runCatching { PageFraming.framedSides(chosen.points, processed) }.getOrDefault(0) >= 3
                if (!framed && sideSupports(chosen.points).none { it == BORDER_SIDE_SUPPORT }) {
                    val chosenArea = quadArea(chosen.points)
                    val sheet = candidates.filter { c ->
                        c !== chosen && encloses(chosen.points, c.points) &&
                            quadArea(c.points).let { it >= chosenArea * MAT_INNER_MIN_AREA && it <= chosenArea * MAT_INNER_MAX_AREA } &&
                            sideSupports(c.points).let { sup -> sup.none { it == BORDER_SIDE_SUPPORT } && sup.average() >= ENCLOSING_MIN_SUPPORT } &&
                            lighterThanSurround(c.points) &&
                            // Margin of mat on all four sides: the lit part of a shadowed page shares a side with its page.
                            (0 until 4).all { i ->
                                val a = chosen.points[i]; val b = chosen.points[(i + 1) % 4]
                                c.points.all { p -> lineDistance(p, a, b) >= MAT_MIN_MARGIN * max(frameWidth, frameHeight) }
                            } &&
                            ringAndInner(chosen.points, c.points)?.let { (ringMean, ringSpread, innerMean) ->
                                ringSpread <= MAT_RING_MAX_SPREAD && innerMean - ringMean >= MAT_MIN_BRIGHTER
                            } == true
                    }.maxByOrNull { it.rank }
                    if (sheet != null) best = sheet
                }
            }

            // T120 (F423), stacks: when sheets overlap, the outline that closes round the whole pile
            // can outscore the top sheet. Prefer the top sheet (brightest, text-like, fully enclosed, strong
            // edge support) over the outer stack outline. Runs before preferEnclosing so the preferred
            // enclosing outline is not mistaken for a stack.
            if (ranksBySupport) best?.let { chosen ->
                val chosenArea = quadArea(chosen.points)
                val outerOnBorder = sideSupports(chosen.points).any { it == BORDER_SIDE_SUPPORT }
                val outerLighter = lighterThanSurround(chosen.points)
                val outerFramed = runCatching { PageFraming.framedSides(chosen.points, processed) }.getOrDefault(0) >= 3
                val top = if (outerOnBorder || outerLighter || outerFramed) null else candidates.filter { c ->
                    c !== chosen && encloses(chosen.points, c.points) &&
                        quadArea(c.points).let { it >= chosenArea * STACK_INNER_MIN_AREA && it <= chosenArea * STACK_INNER_MAX_AREA } &&
                        sideSupports(c.points).let { sup -> sup.none { it == BORDER_SIDE_SUPPORT } && sup.min() >= STACK_INNER_MIN_SIDE } &&
                        lighterThanSurround(c.points) &&
                        runCatching { PageLikeness.measure(c.points.toList(), working)?.texty == true }.getOrDefault(false)
                }.maxByOrNull { quadArea(it.points) }
                if (top != null) best = scoreOf(top.points.toTypedArray(), sideSupports(top.points).average())
                    ?.takeIf { it.score > top.score }?.let { top.copy(score = it.score, heuristicScore = it.score) } ?: top
            }

            // F531 (R206): in a dim room an outline with no real edge can win (its sides on the frame border or along nothing),
            // and that outline is then refused, so the page ends with none although a good page outline was among the
            // candidates (DocScanner dev D11-S4, D12-S4, D14-S4, D15-S4). Take the best other outline that looks like a page
            // instead: no side on the border, edges along most of its sides and text on it (a dim page need not be lighter
            // than its surround).
            if (ranksBySupport && mode == com.example.scanpro.model.ScanMode.DOCUMENT) best?.let { chosen ->
                // A dark, text-free object edged on all sides (a magazine cover, a mouse) wins on support when the page's own
                // edges are faint, as on a page lying on a stack on a cluttered desk (SmartDoc background 05).
                val darkObject = surroundMeans(chosen.points).let { (inside, outside) -> inside < DARK_OBJECT_SHARE * outside } &&
                    !runCatching { PageLikeness.measure(chosen.points.toList(), working)?.texty == true }.getOrDefault(false)
                if (darkObject || sideSupports(chosen.points).all { it == BORDER_SIDE_SUPPORT || it < WHOLE_FRAME_NO_EDGE } || oneEdgeWholeFrame(chosen.points, frameWidth.toDouble() * frameHeight)) {
                    val frameArea = frameWidth.toDouble() * frameHeight
                    val inner = candidates.filter { c ->
                        c !== chosen && quadArea(c.points) >= frameArea * WHOLE_FRAME_INNER_MIN_AREA &&
                            sideSupports(c.points).let { sup -> sup.none { it == BORDER_SIDE_SUPPORT } &&
                            (sup.average() >= WHOLE_FRAME_INNER_MIN_SUPPORT || (sup.average() >= WHOLE_FRAME_WEAK_INNER_SUPPORT && !darkerThanSurround(c.points))) } &&
                            runCatching { PageLikeness.measure(c.points.toList(), working)?.texty == true }.getOrDefault(false)
                    }.maxByOrNull { it.rank }
                    // Its own score is low in the dim (the reason it lost); it is lifted to just above the crop gate, still
                    // below the live outline's bar (LIVE_OUTLINE_CONFIDENCE), so it is used for the saved crop only.
                    if (inner != null) best = inner.copy(score = max(inner.score, WHOLE_FRAME_RESCUE_SCORE))
                }
            }
            // R206: the same in another form. A weak sliver of the page (a lit strip, a fold) wins narrowly and is then refused at
            // the gate, while the whole page round it, edged on every side and with text on it, scored lower (DocScanner dev
            // D14-S1). The page that encloses the refused winner is taken instead, lifted just above the gate as above.
            if (ranksBySupport && mode == com.example.scanpro.model.ScanMode.DOCUMENT) best?.let { chosen ->
                if (chosen.score < DocumentDetection.MIN_OUTLINE_CONFIDENCE) {
                    val whole = candidates.filter { c ->
                        c !== chosen && quadArea(c.points) > quadArea(chosen.points) && encloses(c.points, chosen.points) &&
                            sideSupports(c.points).let { sup -> sup.none { it == BORDER_SIDE_SUPPORT } && sup.average() >= REFUSED_WHOLE_MIN_SUPPORT } &&
                            runCatching { PageLikeness.measure(c.points.toList(), working)?.texty == true }.getOrDefault(false)
                    }.maxByOrNull { it.rank }
                    if (whole != null) best = whole.copy(score = max(whole.score, WHOLE_FRAME_RESCUE_SCORE))
                }
            }

            // The winner is a block printed on the page (a table, a framed form): the page round it is looked for with the print
            // wiped away ([PrintedBlockPage]). Not in ID-card mode, whose cards have printed blocks and no paper round them.
            if (ranksBySupport) best?.let { chosen ->
                PrintedBlockPage.find(chosen.points, processed, blocks)?.let { page ->
                    scoreOf(page.points.toTypedArray(), page.support)?.let { spec ->
                        best = chosen.copy(points = spec.ordered, score = max(spec.score, min(chosen.score, WHOLE_FRAME_RESCUE_SCORE)), heuristicScore = spec.score,
                            precise = false, areaRatio = spec.areaRatio, rectangularity = spec.rectangularity, angleScore = spec.angleScore,
                            edgeBalance = spec.edgeBalance, onBorderCount = spec.onBorderCount)
                    }
                }
            }

            // 2026-11-19: the whole before its part. A card's face below its coloured header band, the lit part of a
            // shadowed page or one page of an open book is a clean rectangle that can outscore the whole object by a
            // few hundredths, and which of the two won changed from frame to frame (the outline jumped). When another
            // outline encloses the winner, shares three of its sides and scores nearly as well, it is the object.
            best = preferEnclosing(best, candidates, tuning.partTolerance * max(frameWidth, frameHeight), tuning.partMinScore,
                support = if (mode == com.example.scanpro.model.ScanMode.DOCUMENT) { p -> sideSupports(p).average() } else null)

            // T72: a finger (or another object) over one corner, reaching the frame edge, pulls that corner of the outline out
            // to the frame border. The page's other three corners and its visible edges are still right, so the hidden corner
            // is proposed from them and kept only when its two sides follow real edges clearly better than the old ones did.
            if (mode == com.example.scanpro.model.ScanMode.DOCUMENT) best?.let { chosen ->
                recoverHiddenCorner(chosen.points, edgesCanny, faintEdges, frameWidth, frameHeight)?.let { (points, support) ->
                    scoreOf(points.toTypedArray(), LINE_WEIGHT * support)?.let { spec ->
                        // T97: compared like the winners, by score times side support.
                        val rank = (spec.score * (SUPPORT_FLOOR + (1 - SUPPORT_FLOOR) * sideSupports(spec.ordered).average())).toFloat()
                        if (rank > chosen.rank) best = chosen.copy(points = spec.ordered, score = spec.score, rank = rank, heuristicScore = spec.score,
                            precise = false, areaRatio = spec.areaRatio, rectangularity = spec.rectangularity, angleScore = spec.angleScore,
                            edgeBalance = spec.edgeBalance, onBorderCount = spec.onBorderCount)
                    }
                }
            }

            // F986: the winner is only the coloured half of a page, or the whole pile the page lies on ([SheetFinder]): asked where the
            // winner's own sides are hardly edged or run on past its corners, and taken only when the other sheet is much better.
            if (mode == com.example.scanpro.model.ScanMode.DOCUMENT) best?.let { chosen ->
                runCatching { SheetFinder.better(working, chosen.points) }.getOrNull()?.let { sheet ->
                    scoreOf(sheet.points.toTypedArray(), SHEET_WEIGHT + (1 - SHEET_WEIGHT) * sheet.fit)?.let { spec ->
                        best = chosen.copy(points = spec.ordered, score = spec.score, heuristicScore = spec.score, precise = false,
                            areaRatio = spec.areaRatio, rectangularity = spec.rectangularity, angleScore = spec.angleScore,
                            edgeBalance = spec.edgeBalance, onBorderCount = spec.onBorderCount)
                    }
                }
            }

            // F170: a winner from a half-size / ML source is up to a few px off at the analysis scale.
            // Each side is slid along its normal onto the strongest subpixel brightness + neural boundary peak;
            // a side with no clear step nearby stays where it was.
            best?.let { chosen ->
                // F414: in every mode but ID card a precise winner is snapped too: its contour polygon can cut a corner by a few px
                // (DocScanner val 92 -> 93/112, synthetic page IoU 0.986 -> 0.991); ID-card mode keeps the old rule.
                if (!chosen.precise || mode != com.example.scanpro.model.ScanMode.ID_CARD) {
                    val snapped = snapToGradient(chosen.points, processed, chosen.snapRange, segmentation)
                    if (snapped != null) best = chosen.copy(points = snapped)
                }
            }

            // F1006: a page on patterned cloth or carpet. The pattern has edges everywhere, so the outline found runs along the cloth or to
            // the photo's border, and the page alone is among no candidates. Paper is the large even area ([SmoothPaper]): looked for only
            // when the winner is doubtful, and taken only when what lies round it is busy and the winner is not as well edged.
            if (mode == com.example.scanpro.model.ScanMode.DOCUMENT && SmoothPaper.doubtful(best?.points?.let { sideSupports(it) }, best?.score ?: 0f, BORDER_SIDE_SUPPORT)) {
                val rival = best
                runCatching { SmoothPaper.find(working) }.getOrDefault(emptyList()).mapNotNull { page ->
                    val sup = sideSupports(order(page.toTypedArray()))
                    scoreOf(page.toTypedArray(), sup.average())?.takeIf { sup.none { s -> s == BORDER_SIDE_SUPPORT } && lighterThanSurround(it.ordered) }?.let { it to sup.average() }
                }.maxByOrNull { (spec, _) -> spec.areaRatio }?.let { (spec, support) ->
                    val before = rival?.let { sideSupports(it.points).average() } ?: 0.0
                    if (support >= SmoothPaper.MIN_SUPPORT && support > before) {
                        val base = rival ?: candidates.firstOrNull()
                        val score = max(spec.score, WHOLE_FRAME_RESCUE_SCORE)
                        best = base?.copy(points = spec.ordered, score = score, rank = score, heuristicScore = score, precise = false,
                            areaRatio = spec.areaRatio, rectangularity = spec.rectangularity, angleScore = spec.angleScore,
                            edgeBalance = spec.edgeBalance, onBorderCount = spec.onBorderCount)
                            ?: Candidate(points = spec.ordered, score = score, rank = score, precise = false, snapRange = SNAP_RANGE, heuristicScore = score,
                                areaRatio = spec.areaRatio, rectangularity = spec.rectangularity, angleScore = spec.angleScore,
                                edgeBalance = spec.edgeBalance, onBorderCount = spec.onBorderCount)
                        snapToGradient(best!!.points, processed, SNAP_RANGE, segmentation)?.let { snapped -> best = best!!.copy(points = snapped) }
                    }
                }
            }

            // The learned finder (R106) knows what a page looks like, the steps above know where its edges are: where both mean the same
            // page the outline from the edges stays; else the learned one is taken, its sides slid onto the edges beside them.
            // Not in Book mode: it learned single pages and would leave half of an open book out.
            if (learned != null && mode != com.example.scanpro.model.ScanMode.BOOK) {
                val outline = learned.points?.map { Point(it.x * frameWidth, it.y * frameHeight) }
                val same = outline != null && best?.let { PageNet.samePage(PageNet.overlap(it.points, outline), learned.sure) } == true
                if (same) best = best!!.let { b -> b.copy(score = max(b.score, PageNet.confidence(learned.sure)), mlPageScore = max(PageNet.pageScore(learned.sure), PageNet.BOTH_AGREE)) }
                else if (outline != null && learned.sure >= PageNet.LEAST_SURE) {
                    val snapped = snapToGradient(outline, processed, SNAP_RANGE, null) ?: outline
                    val spec = scoreOf(snapped.toTypedArray(), learned.sure.toDouble())
                    val score = PageNet.confidence(learned.sure)
                    best = Candidate(points = spec?.ordered ?: order(snapped.toTypedArray()), score = score, rank = score, precise = false, heuristicScore = score,
                        areaRatio = spec?.areaRatio ?: (quadArea(snapped) / (frameWidth.toDouble() * frameHeight)), rectangularity = spec?.rectangularity ?: 0.0,
                        angleScore = spec?.angleScore ?: 0.0, edgeBalance = spec?.edgeBalance ?: 0.0, onBorderCount = spec?.onBorderCount ?: 0,
                        mlPageScore = PageNet.pageScore(learned.sure))
                } else if (best != null && learned.most < PageNet.NOTHING_THERE) best = best!!.copy(mlPageScore = 0f)
            }

            // Document mode (2026-12-24): an outline that takes in a strip of an open book's facing page is cut at the fold
            // ([BookFoldCut]). It asks far more than F415's cut below, because here a wrong cut loses part of a normal page: the
            // dark line over the whole height, the facing page's paper brightening away from it in a ramp, a darker strip and no
            // text at the fold; a kink in the book's edge as well where the frame cuts the strip off. A printed rule, a table, a
            // tinted band, a shadow or a crease shows less than that (the bench's `fold` scenes; DocScanner dev 101 -> 107 of 112).
            if (mode == com.example.scanpro.model.ScanMode.DOCUMENT) best?.let { chosen ->
                runCatching { BookFoldCut.find(chosen.points, processed.cols(), processed.rows()) { processedBytes } }.getOrNull()?.let { cut ->
                    // Not when the page alone is too small to be used as the crop where page and strip together are:
                    // a crop with a strip of the next page is better than no crop.
                    fun share(p: List<Point>) = QuadGeometry.normalisedArea(p.map { QuadGeometry.P(it.x / frameWidth, it.y / frameHeight) })
                    if (share(cut.points) >= DocumentDetection.MIN_PAGE_AREA || share(chosen.points) < DocumentDetection.MIN_PAGE_AREA) best = chosen.copy(points = cut.points)
                }
            }

            // F415: an open book's outline that runs along its outer edge on the binding side is cut at the gutter. Book mode
            // only (T96 final review): on a flat page a shadow over the edge or a tinted margin band next to a printed margin
            // rule looks like a shaded facing page, and the cut would drop real content.
            if (mode == com.example.scanpro.model.ScanMode.BOOK) best?.let { chosen ->
                val cannyBytes = ByteArray(edgesCanny.cols() * edgesCanny.rows()).also { edgesCanny.get(0, 0, it) }
                // The grey picture is copied only when a fold line is found, for the facing-page check (T96 review).
                val grayBytes = { ByteArray(processed.cols() * processed.rows()).also { processed.get(0, 0, it) } }
                GutterFinder.find(chosen.points, cannyBytes, edgesCanny.cols(), edgesCanny.rows(), grayBytes)?.let { cut ->
                    best = chosen.copy(points = cut.points)
                }
            }

            // R206: the winner is the page itself and only its score is a little short of the gate (a dim page, DocScanner dev
            // D11-S4 at 0.339). Judged on the final, snapped outline: edged on most sides, none on the border, lighter than what
            // is round it and with text on it, it is lifted just above the gate like the rescues above (saved crop only).
            if (ranksBySupport && mode == com.example.scanpro.model.ScanMode.DOCUMENT) best?.let { chosen ->
                if (chosen.score >= NEAR_GATE_MIN_SCORE && chosen.score < DocumentDetection.MIN_OUTLINE_CONFIDENCE &&
                    sideSupports(chosen.points).let { sup -> sup.none { it == BORDER_SIDE_SUPPORT } && sup.average() >= REFUSED_WHOLE_MIN_SUPPORT } &&
                    lighterThanSurround(chosen.points) &&
                    runCatching { PageLikeness.measure(chosen.points.toList(), working)?.texty == true }.getOrDefault(false)
                ) best = chosen.copy(score = WHOLE_FRAME_RESCUE_SCORE)
            }

            val candidate = best
            val confidence = candidate?.score ?: 0f
            val mlPageScore = candidate?.mlPageScore ?: -1f
            val quad = candidate?.let { toNormalizedQuad(it.points, working.cols(), working.rows()) }
            // One native contour and bounding box per frame, shared by sharpness, exposure and glare.
            // The prior implementation allocated the contour twice on every detector pass.
            val pageBox = candidate?.let { selected ->
                runCatching {
                    val outline = MatOfPoint(*selected.points.toTypedArray())
                    try { Imgproc.boundingRect(outline) } finally { outline.release() }
                }.getOrNull()
            }
            // A dark desk surrounding a correctly exposed page should not show "More light" or block capture.
            val pageBrightness = pageBox?.let { box ->
                val region = working.submat(withinFrame(box, working.cols(), working.rows()))
                try { Core.mean(region).`val`[0] } finally { region.release() }
            } ?: brightness
            // Sharpness is judged on the page itself: a blurry background around a sharp page, or the other
            // way round, must not decide whether the capture is taken.
            val blur = pageBox?.let { box ->
                runCatching { varianceOfLaplacian(processed, withinFrame(box, working.cols(), working.rows())) }.getOrNull()
            } ?: varianceOfLaplacian(processed)
            // A low Laplacian on an outlined page may be little ink rather than blur: the strokes decide (before the 5 × 5
            // blur, on the page box). Only worked out then, so a sharp or empty frame costs nothing more.
            val strokesCrisp = pageBox != null && blur < PageQuality.BLUR_LIMIT &&
                runCatching { PageQuality.strokesCrispIn(working, withinFrame(pageBox, working.cols(), working.rows())) }.getOrDefault(false)
            // Mask the page polygon, not its bounding box: a white table outside a skewed page is not glare.
            val glare = if (candidate == null || pageBox == null) 0.0 else runCatching {
                PageQuality.glareShare(working, withinFrame(pageBox, working.cols(), working.rows()), candidate.points.toList())
            }.getOrDefault(0.0)
            val framed = if (candidate == null) 0 else runCatching { PageFraming.framedSides(candidate.points, processed) }.getOrDefault(0)
            val looksLikeObject = candidate != null && mlPageScore < 0f && mode == com.example.scanpro.model.ScanMode.DOCUMENT &&
                runCatching { PageLikeness.looksLikeObject(candidate.points.toList(), working, framed) }.getOrDefault(false)
            // T97: a far page: every side on an edge, lighter than what is round it, no dark rim, and shaped or written like
            // a page (a sticky note, a business card or a switch plate at that size is not one; T97 review, `s_` bench scenes).
            // Only below the usual area floor, where it is used: a larger outline never pays for it.
            val clearPage = candidate != null && mode != com.example.scanpro.model.ScanMode.ID_CARD && framed <= 1 &&
                quad != null && QuadGeometry.area(quad) < DocumentDetection.MIN_PAGE_AREA &&
                (clearSupports(sideSupports(candidate.points)) || textRichHalfEdged(candidate.points, working, sideSupports(candidate.points), lighterThanSurround(candidate.points))) &&
                // F591: one framed side (a dark rim along one edge) is allowed when the strong sides are lighter than what is round them.
                (framed == 0 || strongSidesLighter(candidate.points)) &&
                // F591: a page no lighter than its desk (white page on cream) is told from the desk by its text: ink over most of its cells.
                (lighterThanSurround(candidate.points) || strongSidesLighter(candidate.points) || inkOverMost(candidate.points, working)) &&
                farPageLike(candidate.points, working, sideSupports(candidate.points)) &&
                // T96 review of F414: the general object check is Document-only, so the far-page gate carries its own in every
                // mode it runs in (a laptop, a tablet or a cover is never a far page).
                !looksLikeObject && runCatching { !PageLikeness.looksLikeObject(candidate.points.toList(), working, framed) }.getOrDefault(false)
            // Phone test, 2026-12-18: a laptop at an angle outlined from a ceiling line to its keyboard. Live only; once per frame.
            val darkObjectInside = candidate != null && quad != null && mlPageScore < DocumentDetection.CONFIDENT_ML_PAGE &&
                QuadGeometry.area(quad) >= DocumentDetection.DARK_BLOCKS_AREA &&
                runCatching { PageLikeness.dullWithDarkBlocks(candidate.points.toList(), working) }.getOrDefault(false)
            // Once per frame, on the final outline. Without a clear answer the outline may be drawn but Auto waits.
            val pageVerdict = when {
                candidate == null || mode == com.example.scanpro.model.ScanMode.ID_CARD -> PageVerdict.NOT_MEASURED
                // The learned page finder takes a door or a window for a page too easily, so Auto asks for the same evidence with it as without it.
                learned == null && mlPageScore >= DocumentDetection.CONFIDENT_ML_PAGE -> PageVerdict.NOT_MEASURED
                looksLikeObject -> PageVerdict.NOT_A_PAGE
                else -> runCatching { PageEvidence.judge(candidate.points.toList(), working, chroma) }.getOrDefault(PageVerdict.UNSURE)
            }
            val isMlClutter = mlPageScore >= 0f && (mlPageScore < 0.48f || (framed >= DocumentDetection.FRAMED_OBJECT_SIDES && mlPageScore < 0.72f))
            val isHeuristicClutter = mlPageScore < 0f && framed >= DocumentDetection.FRAMED_OBJECT_SIDES
            val guidance = when {
                // Darkness first: a dark frame hides the outline, so "point at a document" would mislead.
                pageBrightness < PageQuality.DARK_LIMIT -> Guidance.MORE_LIGHT
                quad == null -> Guidance.POINT_AT_DOCUMENT
                // R58 + ML clutter gate: a laptop, tablet, or keyboard outlined as if it were a page.
                isMlClutter || isHeuristicClutter || darkObjectInside || pageVerdict == PageVerdict.NOT_A_PAGE -> Guidance.POINT_AT_DOCUMENT
                // Before the blur check, whose hint reads "Page found". From far away the print cannot be made out: closer helps.
                pageVerdict == PageVerdict.UNSURE ->
                    if (confidence < DocumentDetection.READY_CONFIDENCE || QuadGeometry.area(quad) < DocumentDetection.MIN_READY_AREA) Guidance.MOVE_CLOSER
                    else Guidance.UNSURE_PAGE
                blur < PageQuality.BLUR_LIMIT && !strokesCrisp -> Guidance.HOLD_STEADY
                confidence < DocumentDetection.READY_CONFIDENCE -> Guidance.MOVE_CLOSER
                PageQuality.isGlare(glare) -> Guidance.GLARE
                ScanAlignment.isSkewed(quad, working.cols(), working.rows()) -> Guidance.ALIGN_PAGE
                else -> Guidance.READY
            }

            return DocumentDetection(
                quad = quad,
                confidence = confidence,
                blurScore = blur,
                brightness = pageBrightness,
                frameWidth = working.cols(),
                frameHeight = working.rows(),
                guidance = guidance,
                glareShare = glare,
                framedSides = framed,
                mlPageScore = mlPageScore,
                looksLikeObject = looksLikeObject,
                clearPageOutline = clearPage,
                strokesCrisp = strokesCrisp,
                darkObjectInside = darkObjectInside,
                pageVerdict = pageVerdict
            ) to emptyList()
        } finally {
            if (working !== grayInput) working.release()
            processed.release()
            edgesCanny.release()
            edgesAdaptive.release()
            combinedEdges.release()
            chromaWork.release()
            chromaHigh.release()
            chromaLow.release()
            supportMap.release()
            brightMask.release()
            darkMask.release()
            cannyClosed.release()
            smooth.release()
            faintEdges.release()
            faintClosed.release()
            thinEdges.release()
            half.release()
        }
    }

    /** ORs the Canny edges of each of [colourPlanes]' two channels, brought to [size] and blurred, into [edges]. */
    private fun addColourEdges(colourPlanes: Mat, size: Size, edges: Mat) {
        val resized = Mat()
        val split = ArrayList<Mat>()
        val blurred = Mat()
        val colourEdges = Mat()
        try {
            // At the working size: at half of it the outline of a card filling the guide and of one at arm's length
            // was lost (benchmark, 2026-11-19), for about a millisecond saved.
            Imgproc.resize(colourPlanes, resized, size, 0.0, 0.0, Imgproc.INTER_AREA)
            Core.split(resized, split)
            split.forEach { plane ->
                Imgproc.GaussianBlur(plane, blurred, Size(7.0, 7.0), 0.0)
                Imgproc.Canny(blurred, colourEdges, COLOUR_CANNY_LOW, COLOUR_CANNY_HIGH)
                Core.bitwise_or(edges, colourEdges, edges)
            }
        } finally {
            resized.release(); split.forEach(Mat::release); blurred.release(); colourEdges.release()
        }
    }

    /** The Cb and Cr planes of [rgba] as one 2-channel 8-bit Mat (BT.601 full range, as [LiveChroma] reads the camera's). */
    fun colourPlanes(rgba: Mat): Mat {
        val rgb = Mat(); val ycrcb = Mat(); val ch = ArrayList<Mat>()
        try {
            Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)
            Imgproc.cvtColor(rgb, ycrcb, Imgproc.COLOR_RGB2YCrCb)
            Core.split(ycrcb, ch)
            val out = Mat()
            Core.merge(listOf(ch[2], ch[1]), out)
            return out
        } finally {
            rgb.release(); ycrcb.release(); ch.forEach(Mat::release)
        }
    }

    /** Variance of the Laplacian (higher is sharper) over [source], or only over [bounds] when given. */
    private fun varianceOfLaplacian(source: Mat, bounds: org.opencv.core.Rect? = null): Double {
        val region = if (bounds == null) source else source.submat(bounds)
        val laplacian = Mat()
        val mean = MatOfDouble()
        val stdDev = MatOfDouble()
        try {
            // Whole numbers from -1020 to 1020: 16 bits hold them exactly, in a quarter of the memory of doubles (F887).
            Imgproc.Laplacian(region, laplacian, CvType.CV_16S)
            Core.meanStdDev(laplacian, mean, stdDev)
            return stdDev.toArray().firstOrNull()?.let { it * it } ?: 0.0
        } finally {
            if (region !== source) region.release()
            laplacian.release()
            mean.release()
            stdDev.release()
        }
    }

    /** [rgba] shrunk (area averaging) to the analysis size for the colour maps, or null when it is already that small. */
    fun downscaledForMaps(rgba: Mat): Mat? {
        val longSide = max(rgba.cols(), rgba.rows())
        if (longSide <= ANALYSIS_LONG_SIDE) return null
        val scale = ANALYSIS_LONG_SIDE / longSide
        val out = Mat()
        Imgproc.resize(rgba, out, Size(rgba.cols() * scale, rgba.rows() * scale), 0.0, 0.0, Imgproc.INTER_AREA)
        return out
    }

    fun detect(
        bitmap: Bitmap, segmentation: MlSegmentation? = null, mode: com.example.scanpro.model.ScanMode = com.example.scanpro.model.ScanMode.DOCUMENT,
        /** Asks the learned page finder about the frame's brightness and colour planes; null without it. */
        learned: (Mat, Mat?) -> PageNet.Found? = { _, _ -> null }
    ): DocumentDetection {
        val rgba = Mat()
        val gray = Mat()
        var chroma: Mat? = null
        var planes: Mat? = null
        try {
            Utils.bitmapToMat(bitmap, rgba)
            Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
            // A captured photo has colour, which finds a page edge a shadow has hidden from the brightness (F175),
            // and colour edges where the brightness edge is missing altogether (2026-11-19).
            // R102: the maps are made from a copy at the detector's own working size ([ANALYSIS_LONG_SIDE]), not
            // from the full photo: about 90 MB less transient memory per capture, and the detector brings every map
            // to that size anyway.
            val mapSource = downscaledForMaps(rgba)
            try {
                chroma = runCatching { chromaMap(mapSource ?: rgba) }.getOrNull()
                planes = runCatching { colourPlanes(mapSource ?: rgba) }.getOrNull()
            } finally {
                mapSource?.release()
            }
            return detect(gray, chroma, planes, segmentation, mode, learned(gray, planes))
        } finally {
            rgba.release()
            gray.release()
            chroma?.release()
            planes?.release()
        }
    }

    /**
     * Four corners for a contour, or null if it does not look like a page. Works on the convex hull, so a
     * broken or notched outline (a thumb over the edge, a fold) still gives a clean quad.
     */
    private fun pageCorners(contour: MatOfPoint, frameArea: Double): Pair<Array<Point>, Double>? {
        val hullIndices = org.opencv.core.MatOfInt()
        val hull = try {
            Imgproc.convexHull(contour, hullIndices)
            val all = contour.toArray()
            hullIndices.toArray().map { all[it] }.toTypedArray()
        } finally {
            hullIndices.release()
        }
        if (hull.size < 4) return null

        val hull2f = MatOfPoint2f(*hull)
        try {
            val hullArea = abs(Imgproc.contourArea(hull2f))
            val solidity = if (hullArea <= 0) 0.0 else (abs(Imgproc.contourArea(contour)) / hullArea).coerceIn(0.0, 1.0)
            if (solidity < 0.58) return null
            val perimeter = Imgproc.arcLength(hull2f, true)
            for (ratio in listOf(0.015, 0.02, 0.028, 0.035, 0.045, 0.06)) {
                val approx = MatOfPoint2f()
                try {
                    Imgproc.approxPolyDP(hull2f, approx, perimeter * ratio, true)
                    val pts = approx.toArray()
                    if (pts.size == 4) {
                        val ordered = order(pts)
                        val geometry = ordered.map { QuadGeometry.P(it.x, it.y) }
                        if (QuadGeometry.isPlausiblePage(geometry)) {
                            return ordered.toTypedArray() to solidity
                        }
                    }
                    if (pts.size in 5..12) {
                        val quadPts = extractDominantQuad(pts, hullArea)
                        if (quadPts != null) return quadPts to solidity
                    }
                } finally {
                    approx.release()
                }
            }
            // No clean four-sided fit: use the tightest rectangle, but only if the outline really fills it.
            val minRect: RotatedRect = Imgproc.minAreaRect(hull2f)
            val boxArea = minRect.size.width * minRect.size.height
            if (boxArea < frameArea * MIN_DOCUMENT_AREA_RATIO || hullArea / boxArea < 0.55) return null
            val boxPts = Array(4) { Point() }
            minRect.points(boxPts)
            return order(boxPts).toTypedArray() to solidity
        } finally {
            hull2f.release()
        }
    }

    /**
     * Extracts 4 dominant corners from an approximated polygon with 5 to 12 vertices (common for rounded-corner
     * cards, passports, or slightly bevelled boundaries). Picks the quad subset that maximizes area while conforming to plausible geometry.
     */
    private fun extractDominantQuad(pts: Array<Point>, hullArea: Double): Array<Point>? {
        val n = pts.size
        if (n !in 5..12) return null
        var bestQuad: Array<Point>? = null
        var maxScore = 0.0

        for (i in 0 until n - 3) {
            for (j in i + 1 until n - 2) {
                for (k in j + 1 until n - 1) {
                    for (l in k + 1 until n) {
                        val candidate = arrayOf(pts[i], pts[j], pts[k], pts[l])
                        val ordered = order(candidate)
                        val geometry = ordered.map { QuadGeometry.P(it.x, it.y) }
                        if (!QuadGeometry.isPlausiblePage(geometry)) continue
                        val area = 0.5 * abs(
                            ordered[0].x * ordered[1].y + ordered[1].x * ordered[2].y +
                            ordered[2].x * ordered[3].y + ordered[3].x * ordered[0].y -
                            (ordered[1].x * ordered[0].y + ordered[2].x * ordered[1].y +
                             ordered[3].x * ordered[2].y + ordered[0].x * ordered[3].y)
                        )
                        val angle = QuadGeometry.angleScore(geometry)
                        val score = area * (0.65 + 0.35 * angle)
                        if (score > maxScore && (hullArea <= 0.0 || area / hullArea >= 0.70)) {
                            maxScore = score
                            bestQuad = ordered.toTypedArray()
                        }
                    }
                }
            }
        }
        return bestQuad
    }

    private fun resizeForAnalysis(source: Mat): Mat {
        val longSide = max(source.cols(), source.rows()).toDouble()
        if (longSide <= ANALYSIS_LONG_SIDE) return source
        val scale = ANALYSIS_LONG_SIDE / longSide
        val output = Mat()
        // Measured on the benchmark (2026-11-16): area averaging at a fractional scale took 14.5 ms of a 37 ms
        // detection for a 1280 px frame; bilinear takes 0.3 ms. Down to half size bilinear still reads every source
        // pixel's neighbourhood, and the 5x5 blur that follows removes what little aliasing is left. Below half size
        // it would skip pixels, so larger inputs keep area averaging.
        val method = if (scale >= 0.5) Imgproc.INTER_LINEAR else Imgproc.INTER_AREA
        Imgproc.resize(source, output, Size(source.cols() * scale, source.rows() * scale), 0.0, 0.0, method)
        return output
    }

    private fun order(points: Array<Point>): List<Point> {
        val cx = points.sumOf { it.x } / points.size
        val cy = points.sumOf { it.y } / points.size
        val clockwise = points.sortedBy { kotlin.math.atan2(it.y - cy, it.x - cx) }
        val start = clockwise.indices.minByOrNull { clockwise[it].x * clockwise[it].x + clockwise[it].y * clockwise[it].y } ?: 0
        return List(4) { clockwise[(start + it) % 4] }
    }

    private fun edgeBalance(points: List<Point>): Double {
        val top = hypot(points[1].x - points[0].x, points[1].y - points[0].y)
        val right = hypot(points[2].x - points[1].x, points[2].y - points[1].y)
        val bottom = hypot(points[3].x - points[2].x, points[3].y - points[2].y)
        val left = hypot(points[0].x - points[3].x, points[0].y - points[3].y)
        val hRatio = min(top, bottom) / max(top, bottom).coerceAtLeast(1.0)
        val vRatio = min(left, right) / max(left, right).coerceAtLeast(1.0)
        fun balance(ratio: Double): Double = when {
            ratio >= 0.70 -> 1.0
            ratio <= 0.35 -> (ratio / 0.35 * 0.5)
            else -> 0.5 + (ratio - 0.35) / 0.35 * 0.5
        }
        return (balance(hRatio) + balance(vRatio)) / 2.0
    }

    private fun toNormalizedQuad(points: List<Point>, width: Int, height: Int): CropQuad {
        // A corner past the frame edge slides along its side to where the side enters the frame; clamping x and y
        // separately moved it off both of its sides (see CornerClamp).
        val inFrame = CornerClamp.intoFrame(points.take(4).map { it.x to it.y }, width.toDouble(), height.toDouble())
        fun norm(corner: Pair<Double, Double>) = NormalizedPoint(
            (corner.first / width.toDouble()).toFloat().coerceIn(0f, 1f),
            (corner.second / height.toDouble()).toFloat().coerceIn(0f, 1f)
        )
        return CropQuad(norm(inFrame[0]), norm(inFrame[1]), norm(inFrame[2]), norm(inFrame[3]))
    }

    /** [box] cut to the frame: a page box that sticks out of the picture must not be shifted into it with its full size. */
    private fun withinFrame(box: org.opencv.core.Rect, cols: Int, rows: Int): org.opencv.core.Rect {
        val x0 = box.x.coerceIn(0, cols - 1)
        val y0 = box.y.coerceIn(0, rows - 1)
        val x1 = (box.x + box.width).coerceIn(x0 + 1, cols)
        val y1 = (box.y + box.height).coerceIn(y0 + 1, rows)
        return org.opencv.core.Rect(x0, y0, x1 - x0, y1 - y0)
    }

    private data class Source(val map: Mat, val weight: Double, val retrieval: Int, val precise: Boolean)

    private fun extractMlCandidates(seg: MlSegmentation, targetW: Int, targetH: Int): List<Array<Point>> {
        val mw = seg.width
        val mh = seg.height
        val mlArea = mw.toDouble() * mh.toDouble()
        val sx = targetW.toDouble() / mw
        val sy = targetH.toDouble() / mh
        val out = ArrayList<Array<Point>>(4)
        val mask = Mat(mh, mw, CvType.CV_8U)
        val bytes = ByteArray(mw * mh)
        try {
            for (thr in listOf(0.38f, 0.56f)) {
                for (i in bytes.indices) bytes[i] = if (seg.pageProb[i] >= thr) 255.toByte() else 0
                mask.put(0, 0, bytes)
                Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_CLOSE, kernel3x3)
                val contours = mutableListOf<MatOfPoint>()
                val hier = Mat()
                try {
                    Imgproc.findContours(mask, contours, hier, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)
                    for (c in contours) {
                        if (abs(Imgproc.contourArea(c)) < mlArea * MIN_DOCUMENT_AREA_RATIO) continue
                        val (pts, _) = pageCorners(c, mlArea) ?: continue
                        val scaled = Array(4) { idx -> Point(pts[idx].x * sx, pts[idx].y * sy) }
                        val ordered = order(scaled)
                        if (QuadGeometry.isPlausiblePage(ordered.map { QuadGeometry.P(it.x, it.y) })) {
                            out += ordered.toTypedArray()
                        }
                    }
                } finally {
                    contours.forEach(MatOfPoint::release)
                    hier.release()
                }
            }
        } finally {
            mask.release()
        }
        return out
    }

    /** A reused full-frame buffer for [snapToGradient]; the detector can run on more than one thread. */
    private val grayBuffer = ThreadLocal<ByteArray>()

    /**
     * Slides each side (at most [maxRange] px) along its normal onto the strongest brightness + neural boundary peak
     * with quadratic subpixel interpolation, returning null if no side improved meaningfully.
     */
    private fun snapToGradient(
        points: List<Point>,
        gray: Mat,
        maxRange: Int = SNAP_RANGE,
        segmentation: MlSegmentation? = null
    ): List<Point>? {
        val width = gray.cols()
        val height = gray.rows()
        var buffer = grayBuffer.get()
        if (buffer == null || buffer.size < width * height) {
            buffer = ByteArray(width * height)
            grayBuffer.set(buffer)
        }
        gray.get(0, 0, buffer)

        val mw = segmentation?.width ?: 0
        val mh = segmentation?.height ?: 0
        val bnd = segmentation?.boundaryProb

        fun bndAt(x: Double, y: Double): Double {
            if (bnd == null) return 0.0
            val bx = (x * mw / width).toInt().coerceIn(0, mw - 1)
            val by = (y * mh / height).toInt().coerceIn(0, mh - 1)
            return bnd[by * mw + bx].toDouble()
        }

        /** Mean |I(p+n) - I(p-n)| weighted gently by neural boundary peak when present, or null off frame. */
        fun ridge(ax: Double, ay: Double, bx: Double, by: Double, nx: Double, ny: Double): Double? {
            var sum = 0.0
            var inside = 0
            for (k in 0..SNAP_SAMPLES) {
                val t = 0.06 + 0.88 * k / SNAP_SAMPLES
                val x = ax + (bx - ax) * t
                val y = ay + (by - ay) * t
                val x0 = (x - nx * 1.5).toInt()
                val y0 = (y - ny * 1.5).toInt()
                val x1 = (x + nx * 1.5).toInt()
                val y1 = (y + ny * 1.5).toInt()
                if (x0 < 0 || y0 < 0 || x1 < 0 || y1 < 0 || x0 >= width || y0 >= height || x1 >= width || y1 >= height) continue
                inside++
                val step = abs((buffer[y1 * width + x1].toInt() and 255) - (buffer[y0 * width + x0].toInt() and 255)).toDouble()
                sum += if (bnd != null) step * (0.72 + 0.56 * bndAt(x, y)) else step
            }
            return if (inside < SNAP_SAMPLES / 2) null else sum / inside
        }

        var moved = false
        val shifted = ArrayList<DoubleArray>(4)
        for (i in 0 until 4) {
            val a = points[i]
            val b = points[(i + 1) % 4]
            val length = hypot(b.x - a.x, b.y - a.y)
            if (length < 8.0) return null
            val nx = -(b.y - a.y) / length
            val ny = (b.x - a.x) / length
            val ridges = DoubleArray(maxRange * 2 + 1) { Double.NEGATIVE_INFINITY }
            val centerRidge = ridge(a.x, a.y, b.x, b.y, nx, ny) ?: return null
            var bestShift = 0
            var bestRidge = centerRidge
            for (shift in -maxRange..maxRange) {
                val r = if (shift == 0) centerRidge else (ridge(a.x + nx * shift, a.y + ny * shift, b.x + nx * shift, b.y + ny * shift, nx, ny) ?: Double.NEGATIVE_INFINITY)
                ridges[shift + maxRange] = r
                if (r > bestRidge) {
                    bestRidge = r
                    bestShift = shift
                }
            }
            val keep = bestShift != 0 && bestRidge >= SNAP_MIN_STEP && bestRidge >= centerRidge * 1.12
            var useShift = 0.0
            if (keep) {
                moved = true
                useShift = bestShift.toDouble()
                // Subpixel parabolic interpolation around bestShift
                val idx = bestShift + maxRange
                if (idx > 0 && idx < ridges.lastIndex) {
                    val prev = ridges[idx - 1]
                    val next = ridges[idx + 1]
                    if (prev.isFinite() && next.isFinite()) {
                        val denom = 2.0 * (prev - 2.0 * bestRidge + next)
                        if (abs(denom) > 1e-6) {
                            val sub = ((prev - next) / denom).coerceIn(-0.45, 0.45)
                            useShift += sub
                        }
                    }
                }
            }
            shifted += doubleArrayOf(a.x + nx * useShift, a.y + ny * useShift, b.x + nx * useShift, b.y + ny * useShift)
        }
        if (!moved) return null

        // The corners are where neighbouring shifted sides cross, in the same order as before.
        val result = ArrayList<Point>(4)
        for (i in 0 until 4) {
            val s1 = shifted[(i + 3) % 4]
            val s2 = shifted[i]
            val d1x = s1[2] - s1[0]; val d1y = s1[3] - s1[1]
            val d2x = s2[2] - s2[0]; val d2y = s2[3] - s2[1]
            val det = d1x * d2y - d1y * d2x
            if (abs(det) < 1e-9) return null
            val t = ((s2[0] - s1[0]) * d2y - (s2[1] - s1[1]) * d2x) / det
            val x = s1[0] + d1x * t
            val y = s1[1] + d1y * t
            if (!x.isFinite() || !y.isFinite() || hypot(x - points[i].x, y - points[i].y) > maxRange * 2.2) return null
            result += Point(x, y)
        }
        return if (QuadGeometry.isPlausiblePage(result.map { QuadGeometry.P(it.x, it.y) })) result else null
    }

    private data class CandidateSpecs(
        val ordered: List<Point>,
        val score: Float,
        val areaRatio: Double,
        val rectangularity: Double,
        val angleScore: Double,
        val edgeBalance: Double,
        val onBorderCount: Int
    )

    /** [precise] when the points came from a full-resolution edge map; a half-size / ML source is snapped to full res. */
    private data class Candidate(
        val points: List<Point>,
        val score: Float,
        /** T97: what the winner is chosen by; [score] stays the reported confidence. */
        val rank: Float = score,
        val precise: Boolean,
        val snapRange: Int = SNAP_RANGE,
        val heuristicScore: Float = score,
        val areaRatio: Double = 0.0,
        val rectangularity: Double = 0.0,
        val angleScore: Double = 0.0,
        val edgeBalance: Double = 0.0,
        val onBorderCount: Int = 0,
        val features: FloatArray? = null,
        val mlPageScore: Float = -1f
    )

    /**
     * T72: when exactly one corner of [points] (ordered) lies on the frame border and the other three are well inside,
     * the corner the other three imply (parallelogram completion) replaces it if that point is inside the frame and the
     * two sides through it are supported by edges ([edgesCanny] or [faintEdges]) on clearly more of their length than the
     * old two sides. Returns the new corners and the share of their whole perimeter with an edge, or null. A page really cut off by the frame
     * completes outside it and is left alone.
     */
    private fun recoverHiddenCorner(points: List<Point>, edgesCanny: Mat, faintEdges: Mat, frameWidth: Double, frameHeight: Double): Pair<List<Point>, Double>? {
        val margin = 0.012 * max(frameWidth, frameHeight)
        fun onBorder(p: Point) = p.x < margin || p.y < margin || p.x > frameWidth - margin || p.y > frameHeight - margin
        val border = points.indices.filter { onBorder(points[it]) }
        if (border.size != 1) return null
        val k = border[0]
        val prev = points[(k + 3) % 4]; val next = points[(k + 1) % 4]; val opposite = points[(k + 2) % 4]
        if (listOf(prev, next, opposite).any { it.x < 3 * margin || it.y < 3 * margin || it.x > frameWidth - 3 * margin || it.y > frameHeight - 3 * margin }) return null
        // Parallelogram completion, and (T97/F411) two guesses that keep one of the corner's sides as a line and draw the
        // other through its far corner parallel to the side opposite it: under strong perspective the parallelogram lands
        // far off (r_white_on_white_tilted), while one of the two sides through the hidden corner is usually still right.
        fun cross(a: Point, da: Point, b: Point, db: Point): Point? {
            val det = da.x * db.y - da.y * db.x
            if (abs(det) < 1e-9) return null
            val t = ((b.x - a.x) * db.y - (b.y - a.y) * db.x) / det
            return Point(a.x + da.x * t, a.y + da.y * t)
        }
        val hidden = points[k]
        val guesses = listOfNotNull(
            Point(prev.x + next.x - opposite.x, prev.y + next.y - opposite.y),
            cross(next, Point(hidden.x - next.x, hidden.y - next.y), prev, Point(next.x - opposite.x, next.y - opposite.y)),
            cross(prev, Point(hidden.x - prev.x, hidden.y - prev.y), next, Point(prev.x - opposite.x, prev.y - opposite.y))
        ).filter { !(it.x < 2 * margin || it.y < 2 * margin || it.x > frameWidth - 2 * margin || it.y > frameHeight - 2 * margin) }
        if (guesses.isEmpty()) return null
        val cols = edgesCanny.cols(); val rows = edgesCanny.rows()
        val canny = ByteArray(cols * rows); edgesCanny.get(0, 0, canny)
        val faint = ByteArray(cols * rows); faintEdges.get(0, 0, faint)
        fun edgeNear(x: Double, y: Double): Boolean {
            val xi = x.toInt(); val yi = y.toInt()
            for (dy in -2..2) for (dx in -2..2) {
                val px = xi + dx; val py = yi + dy
                if (px < 0 || py < 0 || px >= cols || py >= rows) continue
                val i = py * cols + px
                if (canny[i].toInt() != 0 || faint[i].toInt() != 0) return true
            }
            return false
        }
        // Share of the side, away from its ends, with an edge within 2 px.
        fun support(a: Point, b: Point): Double = (0 until 40).count { s ->
            val t = 0.1 + 0.8 * s / 39.0
            edgeNear(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
        } / 40.0
        val old = (support(prev, points[k]) + support(points[k], next)) / 2
        val guess = guesses.maxByOrNull { (support(prev, it) + support(it, next)) / 2 }!!
        val new = (support(prev, guess) + support(guess, next)) / 2
        if (new < old + HIDDEN_CORNER_GAIN || new < HIDDEN_CORNER_MIN_SUPPORT) return null
        val recovered = points.toMutableList().also { it[k] = guess }
        // Weighted like a LineQuadFinder outline: by the share of the whole perimeter that has an edge.
        val perimeter = (0 until 4).sumOf { support(recovered[it], recovered[(it + 1) % 4]) } / 4
        return recovered to perimeter
    }

    /**
     * T97 review: a small outline is taken for a far page only when it has a page's shape (long side over short side in
     * [FAR_PAGE_ASPECT], ISO A and US letter under mild perspective; on DocScanner's far shots 1.38 to 1.43, the
     * handwriting there too faint to count as text) or text over most of it ([PageLikeness.Measure.texty] with ink in at
     * least [FAR_PAGE_INK_SPREAD] of its cells: the far receipts 0.83 to 0.88, a business card's few lines 0.63).
     */
    /** F591: text over most of the outline (a smooth desk has none). */
    private fun inkOverMost(points: List<Point>, gray: Mat): Boolean {
        val m = PageLikeness.measure(points, gray) ?: return false
        return m.texty && m.inkSpread >= INK_OVER_MOST
    }
    private const val INK_OVER_MOST = 0.75

    /**
     * F591: two sides weak (a page against a pale desk, a cable or a hand over an edge) but two clean, the outline lighter than
     * its surround and text over nearly all of it: a page, not a desk. Every side must still have some edge, or three be clean.
     */
    private fun textRichHalfEdged(points: List<Point>, gray: Mat, supports: DoubleArray, lighter: Boolean): Boolean {
        val v = supports.sorted()
        if (!lighter || aspectOf(points) > HALF_EDGED_MAX_ASPECT) return false
        // Either every side has some edge under it, or three sides are clean and only one is lost.
        if (!((v[0] >= HALF_EDGED_MIN_SUPPORT && v[1] >= HALF_EDGED_MIN_SUPPORT) || v[1] >= HALF_EDGED_THREE_CLEAN)) return false
        val m = PageLikeness.measure(points, gray) ?: return false
        return m.texty && m.inkSpread >= HALF_EDGED_INK_SPREAD
    }
    private const val HALF_EDGED_MIN_SUPPORT = 0.4
    private const val HALF_EDGED_THREE_CLEAN = 0.8
    private const val HALF_EDGED_MAX_ASPECT = 1.9
    private const val HALF_EDGED_INK_SPREAD = 0.85

    private fun aspectOf(points: List<Point>): Double {
        val across = hypot(points[1].x - points[0].x, points[1].y - points[0].y) + hypot(points[2].x - points[3].x, points[2].y - points[3].y)
        val down = hypot(points[3].x - points[0].x, points[3].y - points[0].y) + hypot(points[2].x - points[1].x, points[2].y - points[1].y)
        return max(across, down) / min(across, down)
    }

    private fun farPageLike(points: List<Point>, gray: Mat, supports: DoubleArray): Boolean {
        val across = hypot(points[1].x - points[0].x, points[1].y - points[0].y) + hypot(points[2].x - points[3].x, points[2].y - points[3].y)
        val down = hypot(points[3].x - points[0].x, points[3].y - points[0].y) + hypot(points[2].x - points[1].x, points[2].y - points[1].y)
        if (min(across, down) <= 0.0) return false
        if (max(across, down) / min(across, down) in FAR_PAGE_ASPECT) return true
        // F565: a page seen under strong tilt looks square (or very long) but its outline is a trapezoid, and a clean edge runs along every side.
        if (max(across, down) / min(across, down) < FAR_PAGE_ASPECT.start && supports.all { it >= KEYSTONE_MIN_SUPPORT } && perspectiveRatio(points) >= KEYSTONE_MIN_RATIO) return true
        // F569: a tall page far away (aspect up to [TALL_PAGE_MAX_ASPECT]) seen under perspective: every side on an edge and a clear taper.
        val asp = max(across, down) / min(across, down)
        if (asp > FAR_PAGE_ASPECT.endInclusive && asp <= TALL_PAGE_MAX_ASPECT && supports.all { it >= TALL_PAGE_MIN_SUPPORT } && perspectiveRatio(points) >= TALL_PAGE_MIN_RATIO) return true
        val m = PageLikeness.measure(points, gray) ?: return false
        // A tilted page can look square (1.0 to 1.1), a square note or card has few lines: text over a third of it is a page.
        val minSpread = if (max(across, down) / min(across, down) < FAR_PAGE_ASPECT.start) FAR_SQUARE_INK_SPREAD else FAR_PAGE_INK_SPREAD
        return m.texty && m.inkSpread >= minSpread
    }

    /** The larger ratio of opposite side lengths: 1.0 for a rectangle seen square on, more for a page seen under perspective. */
    /** F569: every side on an edge, or one side weak (blurred or low contrast) while the other three are clean ([ONE_WEAK_OTHERS_SUPPORT]). */
    private fun clearSupports(s: DoubleArray): Boolean {
        if (s.all { it >= CLEAR_SIDE_SUPPORT }) return true
        val v = s.sorted()
        return v[1] >= ONE_WEAK_OTHERS_SUPPORT || (v[1] >= WEAK_SIDE_OTHERS_SUPPORT && v[0] >= WEAK_SIDE_MIN_SUPPORT)
    }

    private fun perspectiveRatio(p: List<Point>): Double {
        val top = hypot(p[1].x - p[0].x, p[1].y - p[0].y); val bottom = hypot(p[2].x - p[3].x, p[2].y - p[3].y)
        val left = hypot(p[3].x - p[0].x, p[3].y - p[0].y); val right = hypot(p[2].x - p[1].x, p[2].y - p[1].y)
        return maxOf(max(top, bottom) / min(top, bottom).coerceAtLeast(1e-6), max(left, right) / min(left, right).coerceAtLeast(1e-6))
    }

    /** T97: every corner of [inner] inside the convex quadrilateral [outer] (or within 2 px of it). */
    private fun encloses(outer: List<Point>, inner: List<Point>): Boolean {
        val cx = outer.sumOf { it.x } / 4.0; val cy = outer.sumOf { it.y } / 4.0
        return inner.all { p ->
            (0 until 4).all { i ->
                val a = outer[i]; val b = outer[(i + 1) % 4]
                val side = (b.x - a.x) * (p.y - a.y) - (b.y - a.y) * (p.x - a.x)
                val centre = (b.x - a.x) * (cy - a.y) - (b.y - a.y) * (cx - a.x)
                side * centre >= 0 || lineDistance(p, a, b) <= 2.0
            }
        }
    }

    private fun quadArea(points: List<Point>): Double {
        var sum = 0.0
        for (i in points.indices) { val a = points[i]; val b = points[(i + 1) % points.size]; sum += a.x * b.y - b.x * a.y }
        return abs(sum) / 2.0
    }

    /** Distance from [p] to the line through [a] and [b]. */
    private fun lineDistance(p: Point, a: Point, b: Point): Double {
        val length = hypot(b.x - a.x, b.y - a.y).coerceAtLeast(1e-6)
        return abs((b.x - a.x) * (a.y - p.y) - (a.x - p.x) * (b.y - a.y)) / length
    }

    /**
     * [winner], or the largest of [candidates] it is a part of: an outline at least [PART_MIN_GROWTH] times its area
     * that scores at least [PART_MIN_SCORE] of it, with at least three of the winner's sides lying along its own
     * (both ends within [tolerance] px of the same side's line) and no corner of the winner more than [tolerance]
     * outside it. Three shared sides is what a part has and a page lying on a larger object (a desk mat, a folder)
     * does not. Corners are in the same order (top left first) in every candidate.
     * R206: with [support] (Document mode), a whole whose sides follow real edges much less than the part's do (by more than
     * [PART_MAX_SUPPORT_DROP] on average) is not taken: an outline that closes along nothing round a well-edged page
     * (DocScanner dev D26-S3); the whole of a shadowed page keeps enough of its edges to pass (synthetic x_shadow_corner_wedge).
     */
    private fun preferEnclosing(
        winner: Candidate?,
        candidates: List<Candidate>,
        tolerance: Double,
        minScore: Float = PART_MIN_SCORE,
        support: ((List<Point>) -> Double)? = null
    ): Candidate? {
        var chosen = winner ?: return null
        var area = quadArea(chosen.points)
        // An enclosing outline can itself be a part (the card's face, then the card): climb until nothing encloses.
        repeat(3) {
            val part = chosen
            val whole = candidates.filter { other ->
                if (other === part || other.score < part.score * minScore) return@filter false
                if (quadArea(other.points) < area * PART_MIN_GROWTH) return@filter false
                if (support != null && support(other.points) < support(part.points) - PART_MAX_SUPPORT_DROP) return@filter false
                var shared = 0
                for (pSide in 0 until 4) {
                    val p0 = part.points[pSide]
                    val p1 = part.points[(pSide + 1) % 4]
                    val matched = (0 until 4).any { oSide ->
                        val a = other.points[oSide]
                        val b = other.points[(oSide + 1) % 4]
                        lineDistance(p0, a, b) <= tolerance && lineDistance(p1, a, b) <= tolerance
                    }
                    if (matched) shared++
                }
                if (shared < 3) return@filter false
                // Inside the larger outline: every corner of the part on the inner side of each of its sides.
                val centreX = other.points.sumOf { it.x } / 4.0; val centreY = other.points.sumOf { it.y } / 4.0
                part.points.all { p ->
                    (0 until 4).all { i ->
                        val a = other.points[i]; val b = other.points[(i + 1) % 4]
                        val side = (b.x - a.x) * (p.y - a.y) - (b.y - a.y) * (p.x - a.x)
                        val inner = (b.x - a.x) * (centreY - a.y) - (b.y - a.y) * (centreX - a.x)
                        side * inner >= 0 || lineDistance(p, a, b) <= tolerance
                    }
                }
            }.maxByOrNull { quadArea(it.points) } ?: return chosen
            chosen = whole
            area = quadArea(whole.points)
        }
        return chosen
    }
}

