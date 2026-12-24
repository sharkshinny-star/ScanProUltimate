package com.example.scanpro.imaging

import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.PenInk
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.ceil
import kotlin.math.ln
import org.opencv.photo.Photo

/**
 * The page "look" (clean-up, filters, tonal adjustments) on 3-channel RGB OpenCV images. It uses no Android
 * classes, so the unit tests run it on a desktop JVM against the real OpenCV (see MatFiltersTest).
 *
 * Every function takes ownership of its input: it either returns it (nothing to do, or edited in place) or
 * releases it once the result replaces it. Pass a clone to keep the original.
 */
internal object MatFilters {
    private const val SHADOW_ESTIMATE_SIZE = 600.0
    private const val SHADOW_SIGMA = 30.0
    /** Channel spread (0..255) under which a pixel counts as neutral (ink or paper) for the black point (T98). */
    private const val INK_MAX_SPREAD = 48
    /** [documentLevels]: channel spread at which a pixel stops counting as fully neutral, and the range over which it fades (T98). */
    private const val NEUTRAL_SPREAD_FROM = 24.0
    private const val NEUTRAL_SPREAD_RANGE = 48.0
    /** [whiteboard]: the most a light pixel is raised, and the darkest-channel level below which nothing is (T98). */
    private const val BOARD_LIFT = 42.0
    private const val BOARD_LIFT_FROM = 120.0
    private const val BOARD_LIFT_RANGE = 30.0
    /** [whiteboard]'s brightness with its contrast: below 0, so grey print up to about 156 gets darker, not lighter. */
    private const val BOARD_BRIGHTNESS = -8f
    private const val PAPER_MAX_SATURATION = 59.0
    /** Black and white: with the lighting divided out (paper at 255), anything darker than this is solid ink. */
    private const val SOLID_INK_LEVEL = 128.0
    /** The same without Enhance: a mid-grey table head (about 134) comes out solid, not as a hollow frame. */
    private const val PLAIN_INK_LEVEL = 150.0
    /** Sauvola (T74): the long side the window statistics are read at, the weight k of the spread (0.07: a paper pixel must be 7 % darker than its flat surroundings to count as ink, about 18 grey levels, far above sensor noise after the light is divided out), and its range R. */
    private const val SAUVOLA_SIDE = 1000.0
    private const val SAUVOLA_K = 0.07
    /** Sauvola's k for a page Auto-enhance has already worked on (F643). */
    private const val SAUVOLA_K_ENHANCED = 0.22
    private const val SAUVOLA_R = 128.0
    /** Radius (on the statistics copy) of the closing that finds the paper around a stroke, and how much darker than it ink must be. */
    private const val CLOSE_RADIUS = 2
    /** B&W's solid-ink median is 5 px on a page this long (where it was tuned) and in proportion on other sizes. */
    private const val SOLID_INK_MEDIAN_SIDE = 2200.0
    /** [toGrey]: share of the channel spread taken from the luminance, above a dead zone that keeps sensor noise neutral. */
    private const val GREY_COLOUR_WEIGHT = 0.25
    private const val GREY_COLOUR_FROM = 16.0
    /** [neutralisePaper]: a paper whose channels differ by less than this share is left as it is. */
    private const val NEUTRAL_PAPER_SPREAD = 0.02
    /** A B&W preview is thresholded at this many times its size, if that stays within [PREVIEW_SUPERSAMPLE_MAX_SIDE]. */
    private const val PREVIEW_SUPERSAMPLE = 2.0
    private const val PREVIEW_SUPERSAMPLE_MAX_SIDE = 3000.0
    /** The unsharp mask's σ on the supersampled B&W preview (0.6 preview pixels). */
    private const val PREVIEW_EDGE_SIGMA = 1.2
    /** [sharpenSigma]'s floor. */
    private const val MIN_SHARPEN_SIGMA = 0.5
    private const val INK_BELOW_PAPER = 0.03
    /** The closing check above applies only where the closed level is at least this bright, i.e. paper (T74 review). */
    private const val CLOSE_CHECK_MIN_PAPER = 140.0
    /** A tint on the brightest tones is taken for the light's colour between these saturations (0..255). */
    private const val CAST_MIN_SATURATION = 12.0
    private const val CAST_MAX_SATURATION = 80.0
    private const val DARK_TABLE_SATURATION = 115.0
    /** [paperTintOf]: the paper's saturation (0..1) from which a pastel tint is its own, and over how much more that fades in. */
    private const val TINT_FROM = 0.20
    private const val TINT_RANGE = 0.05

    /** True when applying this look would change any pixel. */
    fun changesPixels(filter: PageFilter, adjustments: PageAdjustments): Boolean =
        adjustments.removeFingers || adjustments.removeShadows || adjustments.penInk != PenInk.NONE || filter != PageFilter.ORIGINAL || !adjustments.isTonallyNeutral()

    /** Pen-ink, finger and shadow removal, when switched on; [picture] when the caller already knows page from photo. */
    fun cleanUp(rgb: Mat, adjustments: PageAdjustments, picture: Boolean? = null): Mat {
        var page = rgb
        // W8-B: first, on the page's own colours, before fingers (red ink can look like skin) and shadows are touched.
        if (adjustments.penInk != PenInk.NONE) page = page.then { InkRemoval.remove(it, adjustments.penInk) }
        if (adjustments.removeFingers) page = page.then { PageCleanup.removeFingers(it) }
        if (adjustments.removeShadows) page = page.then { PageCleanup.evenLight(it, picture ?: !isSheet(it)) }
        return page
    }

    /**
     * The named filter followed by the user's tonal adjustments. Every named filter except Original starts from the
     * auto-enhanced page when the page's [PageAdjustments.enhance] is on (T50); Original stays the photo as taken.
     */
    fun style(rgb: Mat, filter: PageFilter, adjustments: PageAdjustments, picture: Boolean? = null, prepared: Prep = Prep.PLAIN, preview: Boolean = false): Mat {
        // F514: with Enhance on, Auto Clean keeps the verdict made on the photo as taken (page or picture). A picture is
        // not enhanced first: Auto Clean's photo look already balances, levels and lifts it, and the two lifts stacked
        // doubled the grain of a dim photo.
        // Magic Colour and Greyscale ask the same (2026-12-22): a photo of a room went through Enhance's paper steps first,
        // and came out with washed blue blacks and a green wall.
        val photoLook = filter == PageFilter.AUTO || filter == PageFilter.COLOR || filter == PageFilter.GRAY
        val isPicture = photoLook && (picture ?: (adjustments.enhance && AutoEnhance.looksLikePicture(rgb)))
        val enhance = adjustments.enhance && filter != PageFilter.ORIGINAL && !isPicture
        // F639: judged on the page before Enhance, whether Enhance flattens it cleanly (then the filter skips its own pass).
        val prep = when {
            prepared != Prep.PLAIN -> prepared
            !enhance -> Prep.PLAIN
            filter != PageFilter.ORIGINAL && AutoEnhance.flattensCleanly(rgb) -> Prep.FLATTENED
            else -> Prep.ENHANCED
        }
        var page = if (enhance) rgb.then { AutoEnhance.apply(it) } else rgb
        page = page.then { applyNamedFilter(it, filter, isPicture, prep, preview) }
        if (!adjustments.isTonallyNeutral()) page = page.then { applyUserAdjustments(it, adjustments.normalized()) }
        return page
    }

    /**
     * The whole look, in the order the page pipeline applies it. [preview]: the picture stands for a larger saved page
     * (the review, the adjustment dialog, the filter strip), so Black and white draws its edges as the saved page looks
     * when shrunk to this size ([blackWhiteDocument]); every other step already follows the picture's size.
     */
    fun look(rgb: Mat, filter: PageFilter, adjustments: PageAdjustments, preview: Boolean = false): Mat =
        style(cleanUp(rgb, adjustments), filter, adjustments, preview = preview)

    /** Applies [filter] to a 3-channel RGB image; returns [source] itself for the original look. */
    internal fun applyNamedFilter(source: Mat, filter: PageFilter, picture: Boolean = false, prep: Prep = Prep.PLAIN, preview: Boolean = false): Mat = when (filter) {
        PageFilter.ORIGINAL -> source
        PageFilter.AUTO -> if (picture) autoPhoto(source) else smartAuto(source, prep)
        PageFilter.COLOR -> if (picture) autoPhoto(source, MAGIC_PHOTO_SATURATION)
            else colourDocument(source, prep = prep, white = MAGIC_WHITE, saturation = MAGIC_SATURATION, photoSaturation = MAGIC_PHOTO_SATURATION)
        PageFilter.GRAY -> if (picture) autoPhoto(source).also { toGrey(it) } else greyDocument(source, prep)
        PageFilter.BW -> blackWhiteDocument(source, prep, preview)
        PageFilter.WHITEBOARD -> boardBase(source, prep).then { whiteboard(it) }
    }

    /** The user's tonal adjustments, in place on [source] (T87: no second full-size copy); returns [source]. */
    internal fun applyUserAdjustments(source: Mat, adjustments: PageAdjustments): Mat {
        val a = adjustments.normalized()
        return colorMatrixInPlace(source, saturation = a.saturation, contrast = a.contrast, brightness = a.brightness * ToneCurve.BRIGHTNESS_SPAN)
    }

    /**
     * Auto Clean: looks at the picture first. A page of paper gets its shadows and colour cast removed (paper turns
     * white), its ink deepened and a gentle sharpen. Anything else (a whiteboard shot from afar, a photo, an object)
     * is not flattened, which washed such pictures out: it gets white balance, automatic levels, a lift if it is
     * underexposed and a light sharpen, like a camera app's auto-enhance.
     */
    internal fun smartAuto(rgb: Mat, prep: Prep = Prep.PLAIN): Mat {
        val paper = paperStats(rgb, dimIsNotPaper = true)
        val page = pageWeight(rgb, paper, prep)
        return if (page > 0.0) autoDocument(rgb, paper, prep, page) else autoPhoto(rgb)
    }

    /**
     * Whether Remove shadows may treat [rgb] as a sheet of paper: by the same judgement as Auto Clean. The plain paper share
     * it went by took a photo of people in pale clothes for a page and bleached it in blotches (owner, 2026-12-25).
     */
    internal fun isSheet(rgb: Mat): Boolean = pageWeight(rgb, paperStats(rgb, dimIsNotPaper = true), Prep.PLAIN) >= 0.5

    /** How much [rgb] is a page, 0 to 1: [PageRegions.weight]; after Enhance the plain paper share decides, as it did. */
    private fun pageWeight(rgb: Mat, paper: PaperStats, prep: Prep): Double = when {
        prep != Prep.PLAIN -> if (paper.fraction >= DOCUMENT_PAPER_FRACTION) 1.0 else 0.0
        else -> {
            // Paper in the dark is grey; what is strongly coloured there is a table or a floor (129 to 190 against 66 at most, F822).
            val rimCounts = if (paper.dark) ((DARK_TABLE_SATURATION - paper.tintSaturation) / (DARK_TABLE_SATURATION - CAST_MAX_SATURATION)).coerceIn(0.0, 1.0) else 1.0
            val page = if (paper.tint == null) 0.0 else PageRegions.weight(rgb, paper.fraction, strong = paper.tintSaturation > CAST_MAX_SATURATION, rimCounts = rimCounts)
            if (page >= 1.0) page else max(page, PageRegions.writing(rgb))
        }
    }

    /**
     * The tint of the page's paper to put back, or null. After Enhance: what [AutoEnhance.paperTint] says. Without it the
     * light has only been divided out here, and phones leave white paper pink or blue by up to a fifth (156 of 202 real
     * white pages, scan-bench `quality pages=`), so only a stronger tint is taken for the paper's own; a sheet more strongly
     * coloured than any light ([CAST_MAX_SATURATION]) keeps all of it.
     */
    private fun paperTintOf(paper: PaperStats, prep: Prep): DoubleArray? {
        val colour = paper.tint ?: return null
        val top = colour.max()
        if (top < 1.0) return null
        if (prep != Prep.PLAIN) return AutoEnhance.paperTint(colour, top / 255.0)
        val saturation = paper.tintSaturation / 255.0
        val strong = ((saturation - 0.29) / 0.05).coerceIn(0.0, 1.0)
        val pastel = AutoEnhance.paperTint(colour, top / 255.0)
        val sure = ((saturation - TINT_FROM) / TINT_RANGE).coerceIn(0.0, 1.0)
        if (strong <= 0.0 && (pastel == null || sure <= 0.0)) return null
        return DoubleArray(3) { c ->
            val soft = if (pastel == null) 1.0 else 1.0 + (pastel[c] - 1.0) * sure
            soft + (colour[c] / top - soft) * strong
        }
    }

    /** Share of the picture that looks like paper: low saturation and close to the brightest tones in it. */
    internal fun paperFraction(rgb: Mat): Double = paperStats(rgb).fraction

    /** [fraction] of the picture that is paper, and the channel [gains] that take the light's tint off it (null: none). */
    private class PaperStats(val fraction: Double, val gains: DoubleArray?, val tint: DoubleArray? = null, val dark: Boolean = false) {
        /** 0..255. */
        val tintSaturation: Double get() = if (tint == null) 0.0 else (tint.max() - tint.min()) / tint.max() * 255.0
    }

    /**
     * Paper is judged after the light's tint is taken off (2026-11-18). A white sheet under a warm lamp photographs as
     * cream, with a saturation just above the paper limit, so it used to count as "not a page": Auto Clean and Colour
     * then gave it the photo treatment and left it yellow and unevenly lit. The tint is the colour of the brightest
     * tones; it is only believed up to [CAST_MAX_SATURATION], so a sheet that really is coloured stays a picture.
     */
    private fun paperStats(rgb: Mat, dimIsNotPaper: Boolean = false): PaperStats {
        val small = Mat()
        try {
            val scale = min(1.0, 256.0 / max(rgb.cols(), rgb.rows()))
            Imgproc.resize(rgb, small, Size(), scale, scale, Imgproc.INTER_AREA)
            val bytes = ByteArray((small.total() * 3).toInt())
            small[0, 0, bytes]
            val n = bytes.size / 3
            if (n == 0) return PaperStats(0.0, null)
            fun channel(i: Int, c: Int) = bytes[i * 3 + c].toInt() and 0xFF
            val values = IntArray(n) { max(channel(it, 0), max(channel(it, 1), channel(it, 2))) }
            val bright = percentile(values, 0.9)
            // The tint: the median colour of the brightest tones.
            val histograms = Array(3) { IntArray(256) }
            var top = 0
            for (i in 0 until n) if (values[i] >= bright * 0.85) {
                for (c in 0 until 3) histograms[c][channel(i, c)]++
                top++
            }
            val tint = DoubleArray(3) { c ->
                var seen = 0
                var median = 255
                for (v in 0 until 256) { seen += histograms[c][v]; if (seen * 2 >= top) { median = v; break } }
                median.toDouble().coerceAtLeast(1.0)
            }
            val strongest = tint.max()
            val tintSaturation = (strongest - tint.min()) / strongest * 255.0
            val gains = if (tintSaturation in CAST_MIN_SATURATION..CAST_MAX_SATURATION) DoubleArray(3) { strongest / tint[it] } else null
            var paper = 0
            for (i in 0 until n) {
                var hi = 0.0
                var lo = 255.0
                for (c in 0 until 3) {
                    val v = min(255.0, channel(i, c) * (gains?.get(c) ?: 1.0))
                    if (v > hi) hi = v
                    if (v < lo) lo = v
                }
                val saturation = if (hi <= 0.0) 0.0 else (hi - lo) / hi * 255.0
                if (saturation < 45 && hi >= bright * 0.72) paper++
            }
            // In the dark the share says nothing (see [MIN_PAPER_BRIGHTNESS]): [PageRegions] decides by the sheet itself.
            val dark = dimIsNotPaper && bright < MIN_PAPER_BRIGHTNESS
            return PaperStats(if (dark) 0.0 else paper.toDouble() / n, gains, tint, dark)
        } finally {
            small.release()
        }
    }

    /**
     * Auto Clean and Magic Colour used to be one look (both cleaned a page the same way and gave a photo the same levels), so
     * they could not be told apart on the owner's phone (2026-12-18). Auto Clean is the document look: paper pushed to white
     * from a low white point ([AUTO_WHITE]; tones from there up become white) and muted colour ([AUTO_SATURATION]). Magic
     * Colour keeps and boosts colour ([MAGIC_SATURATION]) on a lifted background that is not blown out (a high white point,
     * [MAGIC_WHITE]), also on a photo.
     */
    internal const val AUTO_WHITE = 238.0
    internal const val AUTO_SATURATION = 0.9f
    internal const val MAGIC_WHITE = 252.0
    internal const val MAGIC_SATURATION = 1.5f
    /** On a photo half as much more colour turned a faint cast on a wall into a colour of its own. */
    internal const val MAGIC_PHOTO_SATURATION = 1.25f

    /**
     * A picture whose brightest tones are this dark or darker is not a sheet of paper (a dim laptop screen, a dark room): paper
     * is judged against the brightest tones, so a uniformly dim scene used to pass for a page and was lifted to white. A dim
     * sheet is still found by its rim or its writing ([PageRegions.weight], [PageRegions.writing]).
     */
    private const val MIN_PAPER_BRIGHTNESS = 100.0

    // Ink: pull the darkest few percent to black so faint print reads clearly; paper is already white.
    private fun autoDocument(rgb: Mat, paper: PaperStats, prep: Prep = Prep.PLAIN, page: Double = 1.0): Mat =
        cleanPage(rgb, paper.gains, inkQuantile = 0.02, inkCap = 110.0, white = AUTO_WHITE, saturation = AUTO_SATURATION, sharpen = 0.80, tint = paperTintOf(paper, prep), prep = prep, page = page)

    /**
     * A page of paper with its shadows and colour cast divided out (the paper turns white), the darkest
     * [inkQuantile] of it pulled to black (never from above [inkCap], so a pale page is not crushed), everything
     * from [white] up clipped to white, then [saturation] and [sharpenText] by [sharpen] (T74: held to the original's range, so it cannot halo). [gains] take the light's
     * tint off first (see [paperStats]), so the shadow estimate recognises tinted paper as paper. Works in place on
     * [rgb] and returns it (T87: one full-size copy at a time, see `ImagingMemoryCeilingTest`).
     */
    private fun cleanPage(
        rgb: Mat, gains: DoubleArray?, inkQuantile: Double, inkCap: Double, white: Double, saturation: Float, sharpen: Double,
        tint: DoubleArray? = null, prep: Prep = Prep.PLAIN, page: Double = 1.0, photoSaturation: Float = PHOTO_SATURATION
    ): Mat {
        if (prep == Prep.PLAIN) {
            val photo = if (page < 1.0) photoLevels(rgb) else null
            try {
                flattenPage(rgb, page)?.let { read ->
                    try {
                        return cleanFlatPage(rgb, read, inkQuantile, inkCap, white, saturation, sharpen, if (read.twoLights) null else tint, page, photo, photoSaturation)
                    } finally { read.release() }
                }
                // Hardly a page, and no paper on it to tell the light by: the photo look alone.
                if (photo != null) return applyPhotoLevels(rgb, photo, photoSaturation)
            } finally {
                photo?.release()
            }
        }
        val enhanced = prep != Prep.PLAIN
        // F639: when Enhance has already divided out the light (and the page is not colourful) a second division only adds
        // noise and clipping, so it is skipped; the light's tint is gone too, and the paper Enhance left at
        // [AutoEnhance.PAPER_TARGET] is brought to white by the white point below. A tint Enhance kept stays as it is.
        val flattened = prep == Prep.FLATTENED
        if (gains != null && !flattened) Core.multiply(rgb, Scalar(gains[0], gains[1], gains[2]), rgb)
        val flat = if (flattened) rgb else removeShadows(rgb, inPlace = true)
        // F636: after Auto-enhance the ink has already been stretched (to about 28 when it was faint), so a second full
        // stretch crushed it: the darkest 1 % went to 0, strokes thickened and pen colour turned black (research note
        // docs/planning/SCAN_QUALITY_RESEARCH_2026-12-15.md). After Enhance the black point is therefore capped at
        // [ENHANCED_INK_CAP]: on 38 DocScanner photos handwriting edges are 23 % less harsh and the darkest tones stay
        // near black (5-12) instead of 0-3; the synthetic page keeps text contrast above the unfiltered page.
        val ink = min(percentileOfInk(flat, inkQuantile), if (enhanced) min(inkCap, ENHANCED_INK_CAP) else inkCap)
        documentLevels(flat, black = ink, white = if (flattened) min(white, FLATTENED_WHITE) else white)
        if (saturation != 1f) colorMatrixInPlace(flat, saturation = saturation, contrast = 1f, brightness = 0f)
        // F639: lighter sharpening after Enhance, whose contrast gain already makes edges harder (less grain on flat paper).
        val sharpened = sharpenText(flat, if (enhanced) sharpen * ENHANCED_SHARPEN_SCALE else sharpen)
        // Coloured paper (T74): the tint the page had, kept by [AutoEnhance.paperTint]'s rule, goes back on the white paper.
        if (tint != null && !flattened) Core.multiply(sharpened, Scalar(tint[0], tint[1], tint[2]), sharpened)
        return sharpened
    }

    /**
     * The rest of [cleanPage] on a page whose light [flattenPage] took out: faint strokes deepened, levels with a soft
     * shoulder, colour, sharpening, the paper's own tint. What is printed in [read] (a photo, a dark block, a pale
     * fill under its text) keeps its tones: it only had the light taken off. [page] under 1 blends every step towards the photo look, whose levels are [photo].
     */
    private fun cleanFlatPage(
        rgb: Mat, read: PageRegions.Page, inkQuantile: Double, inkCap: Double, white: Double, saturation: Float, sharpen: Double,
        tint: DoubleArray?, page: Double, photo: Mat?, photoSaturation: Float
    ): Mat {
        val ink = min(percentileOfInk(rgb, inkQuantile, read.printed), inkCap)
        deepenFaintStrokes(rgb, page, fills = read.fills)
        val lut = shoulderLut(ink, white)
        try {
            if (photo != null) {
                val single = Mat()
                try { Imgproc.cvtColor(lut, single, Imgproc.COLOR_GRAY2RGB); Core.addWeighted(single, page, photo, 1.0 - page, 0.0, lut) } finally { single.release() }
            }
            val density = if (saturation > 1f) VIVID_MARK_DENSITY else MARK_DENSITY
            // On a strongly coloured sheet taken to white, black ink reads as the opposite colour: there every pixel takes the levels.
            val colouredSheet = tint != null && tint.min() < STRONG_TINT
            onNeutralPixels(rgb, lut, Levels(read.printed, read.fills, if (colouredSheet) 0.0 else page, 1.0 + (density - 1.0) * page))
        } finally {
            lut.release()
        }
        fun blend(ofPage: Double, ofPhoto: Double) = ofPhoto + (ofPage - ofPhoto) * page
        val colour = blend(saturation.toDouble(), photoSaturation.toDouble()).toFloat()
        if (colour != 1f) colorMatrixInPlace(rgb, saturation = colour, contrast = 1f, brightness = 0f)
        val sharpened = sharpenText(rgb, blend(sharpen, PHOTO_SHARPEN))
        if (tint != null) Core.multiply(sharpened, Scalar(blend(tint[0], 1.0), blend(tint[1], 1.0), blend(tint[2], 1.0)), sharpened)
        return sharpened
    }

    /**
     * The document levels as one table for grey: [black] and below to black, then straight up to [SHOULDER] of the way to
     * [white], then bending over to reach white a little above it. A hard corner at [white] cut off a pencil stroke's pale
     * side, and the light parts of a drawing, in one step; paper, which sits near 250, still ends white.
     */
    private fun shoulderLut(black: Double, white: Double): Mat {
        val table = ByteArray(256)
        val span = (white - black).coerceAtLeast(1.0)
        val end = min(1.0 + SHOULDER_PAST, (SHOULDER_WHITE - black) / span).coerceAtLeast(1.0)
        val bend = (end - SHOULDER) / (1.0 - SHOULDER)
        for (v in 0 until 256) {
            val x = ((v - black) / span).coerceAtLeast(0.0)
            val tone = if (x <= SHOULDER) x else 1.0 - (1.0 - SHOULDER) * (1.0 - (x - SHOULDER) / (end - SHOULDER)).coerceAtLeast(0.0).pow(bend)
            table[v] = (tone * 255.0 + 0.5).toInt().coerceIn(0, 255).toByte()
        }
        return Mat(1, 256, CvType.CV_8U).also { it.put(0, 0, table) }
    }

    private const val SHOULDER = 0.90
    private const val SHOULDER_PAST = 0.06
    private const val SHOULDER_WHITE = 253.0

    /**
     * Pencil and pale print, in place on a page whose light is out: a stroke a little darker than the paper round it is made
     * darker still, by up to [FAINT_MOST] levels, before the levels would wash it into the white. How much darker a point is
     * than its surroundings is read on a copy about half the page's size, after averaging, so single grains do not count, and only what stands
     * clear of the page's own grain does. Print shining through from the back is softer than a pen's stroke and stays below
     * the line; a dark stroke needs no help and gets none. The rim of one of [fills] is no stroke and is left alone.
     */
    private fun deepenFaintStrokes(rgb: Mat, strength: Double = 1.0, least: Double = FAINT_FROM, grains: Double = FAINT_GRAIN, fills: Mat? = null) {
        val half = Mat(); val gray = Mat(); val round = Mat(); val full = Mat(); val strip3 = Mat(); val lut = Mat(1, 256, CvType.CV_8U)
        try {
            // At one size whatever the page's, so a preview and the page it stands for deepen the same strokes.
            val scale = min(1.0, FAINT_SIDE / max(rgb.cols(), rgb.rows()))
            Imgproc.resize(rgb, half, Size(), scale, scale, Imgproc.INTER_AREA)
            Imgproc.cvtColor(half, gray, Imgproc.COLOR_RGB2GRAY); half.release()
            val sigma = max(FAINT_MIN_SIGMA, max(gray.cols(), gray.rows()) * FAINT_SIGMA)
            Imgproc.GaussianBlur(gray, round, Size(0.0, 0.0), sigma)
            Core.subtract(round, gray, round)
            val grain = percentileOf(round, 0.75) / 0.6745
            val from = max(least, grains * grain)
            lut.put(0, 0, ByteArray(256) { d ->
                val rise = ((d - from) * FAINT_GAIN).coerceIn(0.0, FAINT_MOST)
                val fade = 1.0 - ((d - FAINT_FADE_FROM) / FAINT_FADE).coerceIn(0.0, 1.0)
                (rise * fade * strength + 0.5).toInt().toByte()
            })
            Core.LUT(round, lut, round)
            if (fills != null && Core.countNonZero(fills) > 0) skipRims(round, fills)
            Imgproc.resize(round, full, rgb.size(), 0.0, 0.0, Imgproc.INTER_LINEAR)
            forEachStrip(rgb.rows()) { from0, to ->
                val target = rgb.rowRange(from0, to); val part = full.rowRange(from0, to)
                Imgproc.cvtColor(part, strip3, Imgproc.COLOR_GRAY2RGB)
                Core.subtract(target, strip3, target)
                target.release(); part.release()
            }
        } finally {
            listOf(half, gray, round, full, strip3, lut).forEach(Mat::release)
        }
    }

    /** [change] set to nothing along the outlines of [fills]: the step from paper to a fill is no stroke. */
    private fun skipRims(change: Mat, fills: Mat) {
        val rim = Mat(); val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(5.0, 5.0))
        try {
            Imgproc.morphologyEx(fills, rim, Imgproc.MORPH_GRADIENT, kernel)
            Imgproc.resize(rim, rim, change.size(), 0.0, 0.0, Imgproc.INTER_NEAREST)
            change.setTo(Scalar(0.0), rim)
        } finally {
            rim.release(); kernel.release()
        }
    }

    /** [deepenFaintStrokes]: the surroundings' width as a share of the copy's long side, and at least; the least dip that counts, in levels and in times the grain; gain, most, and where a stroke is dark enough. */
    private const val FAINT_SIDE = 1754.0
    private const val FAINT_SIGMA = 4.0 / FAINT_SIDE
    private const val FAINT_MIN_SIGMA = 1.3
    private const val FAINT_FROM = 5.0
    private const val FAINT_GRAIN = 3.0
    /** In black and white a deepened grain is a speck, so only a stroke well clear of the grain is helped. */
    private const val BW_FAINT_FROM = 8.0
    private const val BW_FAINT_GRAIN = 7.0
    private const val FAINT_GAIN = 0.8
    private const val FAINT_MOST = 14.0
    private const val FAINT_FADE_FROM = 34.0
    private const val FAINT_FADE = 50.0

    /** The [q] quantile of a one-channel 8-bit image, on every fourth row. */
    private fun percentileOf(gray: Mat, q: Double): Double {
        val histogram = IntArray(256); val row = ByteArray(gray.cols()); var n = 0
        for (y in 0 until gray.rows() step 4) { gray.get(y, 0, row); for (b in row) histogram[b.toInt() and 0xFF]++; n += row.size }
        var seen = 0
        for (v in 0 until 256) { seen += histogram[v]; if (seen > q * n) return v.toDouble() }
        return 255.0
    }

    /**
     * Colour (2026-11-18): the paper evened out and lifted to white like Auto Clean, but the colours and the tones in
     * between kept close to the page: a light black point, a little saturation, a gentle sharpen. It used to even the
     * light out in Lab and then run CLAHE, which on a flat sheet has nothing to work on but the paper itself: it left
     * the page mid-grey and mottled, amplified sensor noise and put a bright glow round and inside every solid block
     * (seen in `scripts/scan-bench` `enhance dump=`). A picture that is not a page (see [paperFraction]) gets the
     * photo treatment, as in Auto Clean.
     */
    internal fun colourDocument(
        rgb: Mat, keepTint: Boolean = true, prep: Prep = Prep.PLAIN, white: Double = 246.0, saturation: Float = 1.0f, photoSaturation: Float = 1.06f
    ): Mat {
        val paper = paperStats(rgb, dimIsNotPaper = true)
        val page = pageWeight(rgb, paper, prep)
        return if (page > 0.0) {
            cleanPage(rgb, paper.gains, inkQuantile = 0.01, inkCap = 56.0, white = white, saturation = saturation, sharpen = 0.70, tint = if (keepTint) paperTintOf(paper, prep) else null, prep = prep,
                page = page, photoSaturation = photoSaturation)
        } else autoPhoto(rgb, photoSaturation)
    }

    /**
     * Greyscale: [colourDocument] with the colour taken out, so the paper is white and even here too.
     *
     * 2026-12-17 (fidelity bench): after Enhance flattened the page, Grey divided out the light a second time, only to
     * take off a coloured paper's tint Enhance keeps; on a page with a photo the second division read the photo's bright
     * parts as paper and blew them out to white. The kept tint is one colour over the whole page, so it now comes off
     * with three gains instead ([neutralisePaper]). And the grey keeps colour contrast ([toGrey]): a yellow highlighter
     * or a light coloured mark no longer fades into the paper.
     */
    internal fun greyDocument(rgb: Mat, prep: Prep = Prep.PLAIN): Mat {
        if (prep == Prep.FLATTENED) neutralisePaper(rgb)
        val colour = colourDocument(rgb, keepTint = false, prep = prep)
        toGrey(colour)
        return colour
    }

    /** Takes the paper's tint (the median colour of the brightest tones) off [rgb] with one gain per channel, in place. */
    private fun neutralisePaper(rgb: Mat) {
        val tint = paperStats(rgb).tint ?: return
        val top = tint.max()
        if (top < 1.0 || (top - tint.min()) / top < NEUTRAL_PAPER_SPREAD) return
        Core.multiply(rgb, Scalar(top / tint[0], top / tint[1], top / tint[2]), rgb)
    }

    /**
     * [rgb] to grey in place (kept as three equal channels), keeping colour contrast: the luminance, made darker by
     * [GREY_COLOUR_WEIGHT] of the channel spread above [GREY_COLOUR_FROM], in proportion to the luminance, so a light
     * coloured mark keeps standing out from the paper. Plain luminance put a yellow highlighter (spread about 175) at 226
     * on paper at 255, close to invisible; here it is about 191. A dark colour changes little (a navy block 63 -> 55), so
     * it stays apart from black text. Neutral pixels (ink, paper, sensor noise under the dead zone) keep their luminance.
     * Strip by strip: no second full-size image (T87). A simple form of colour-to-grey conversions that keep chromatic
     * contrast (Gooch et al., "Color2Gray", SIGGRAPH 2005; Smith et al., "Apparent greyscale", Eurographics 2008).
     */
    internal fun toGrey(rgb: Mat) {
        val gray = Mat(); val hi = Mat(); val lo = Mat(); val c = Mat()
        try {
            forEachStrip(rgb.rows()) { from, to ->
                val part = rgb.rowRange(from, to)
                Imgproc.cvtColor(part, gray, Imgproc.COLOR_RGB2GRAY)
                Core.extractChannel(part, hi, 0); hi.copyTo(lo)
                for (k in 1..2) { Core.extractChannel(part, c, k); Core.max(hi, c, hi); Core.min(lo, c, lo) }
                Core.subtract(hi, lo, hi)
                // (spread − dead zone) · weight · luminance / 255, saturating at 0, taken from the luminance: a light colour
                // (a highlighter) is darkened most, a dark one (a navy logo, blue ink) hardly, so it does not merge with black.
                hi.convertTo(hi, CvType.CV_8U, GREY_COLOUR_WEIGHT, -GREY_COLOUR_FROM * GREY_COLOUR_WEIGHT)
                Core.multiply(hi, gray, hi, 1.0 / 255.0)
                Core.subtract(gray, hi, gray)
                Imgproc.cvtColor(gray, part, Imgproc.COLOR_GRAY2RGB)
                part.release()
            }
        } finally {
            listOf(gray, hi, lo, c).forEach(Mat::release)
        }
    }

    /**
     * Black and white (T74): a Sauvola threshold for the strokes, on the page with its light divided out, plus everything
     * that is solidly dark. Sauvola compares each pixel with its neighbourhood's mean and spread, so faint, thin strokes
     * (pencil, a weak printer) survive where the old "mean minus 14" rule lost them, and flat paper, whose spread is
     * nil, is never speckled. The flattening first means a shadow edge no longer reads as a stroke. The solid-ink rule
     * of 2026-11-18 stays: the inside of a filled block (a logo, a table header, a stamp) matches its surroundings
     * and would come out white with only an outline left.
     */
    internal fun blackWhiteDocument(rgb: Mat, prep: Prep = Prep.PLAIN, preview: Boolean = false): Mat {
        // F639: no second light division when Enhance already flattened the page (it merged faint pencil strokes).
        var plain = false
        val flat = when (prep) {
            Prep.FLATTENED -> rgb
            Prep.ENHANCED -> removeShadows(rgb, inPlace = true)
            Prep.PLAIN -> flattenPage(rgb)?.let { it.release(); plain = true; deepenFaintStrokes(rgb, least = BW_FAINT_FROM, grains = BW_FAINT_GRAIN); rgb } ?: removeShadows(rgb, inPlace = true)
        }
        val gray = Mat()
        val strokes = Mat()
        val solid = Mat()
        val fine = Mat()
        try {
            Imgproc.cvtColor(flat, gray, Imgproc.COLOR_RGB2GRAY)
            // A preview stands for a page two to three times its size, whose pure black edges, shrunk, are soft: a preview
            // thresholded at its own size had stepped, heavier edges than the saved page (2026-12-17, fidelity bench). So a
            // preview is thresholded at [PREVIEW_SUPERSAMPLE] times its size and averaged back down: the same strokes as
            // the saved page, seen at preview size. A saved page stays pure black and white (the PDF's 1-bit path needs it).
            val supersample = preview && max(gray.cols(), gray.rows()) * PREVIEW_SUPERSAMPLE <= PREVIEW_SUPERSAMPLE_MAX_SIDE
            val work = if (supersample) fine.also {
                Imgproc.resize(gray, it, Size(), PREVIEW_SUPERSAMPLE, PREVIEW_SUPERSAMPLE, Imgproc.INTER_CUBIC)
                // Shrinking to preview size blurred each edge over about one more saved-page pixel; thresholded near the
                // paper's level that blur read as ink and made strokes heavier than on the saved page. A light unsharp mask
                // gives the edge its slope back (bench `fidelity preview`: 1.35 -> 0.99 grey levels from the saved page).
                val blurred = Mat()
                Imgproc.GaussianBlur(it, blurred, Size(0.0, 0.0), PREVIEW_EDGE_SIGMA)
                Core.addWeighted(it, 2.0, blurred, -1.0, 0.0, it)
                blurred.release()
            } else gray
            sauvola(work, strokes, enhanced = prep != Prep.PLAIN)
            Imgproc.threshold(work, solid, if (plain) PLAIN_INK_LEVEL else SOLID_INK_LEVEL, 255.0, Imgproc.THRESH_BINARY)
            // A block right at the level would come out speckled; the median makes each neighbourhood one or the other. Its
            // size follows the page (5 px at 2,200 px, where it was tuned), so a 3,400 px page and a preview match it.
            val median = solidInkMedian(max(work.cols(), work.rows()))
            if (median >= 3) Imgproc.medianBlur(solid, solid, median)
            Core.min(strokes, solid, strokes)
            if (supersample) Imgproc.resize(strokes, gray, gray.size(), 0.0, 0.0, Imgproc.INTER_AREA)
            // Into the page's own memory (T87).
            Imgproc.cvtColor(if (supersample) gray else strokes, flat, Imgproc.COLOR_GRAY2RGB)
            return flat
        } finally {
            gray.release(); strokes.release(); solid.release(); fine.release()
        }
    }

    /** The odd median size for B&W's solid ink on a page [longSide] px long: 5 at [SOLID_INK_MEDIAN_SIDE] px, in proportion. */
    internal fun solidInkMedian(longSide: Int): Int {
        val size = 5.0 * longSide / SOLID_INK_MEDIAN_SIDE
        return (2 * Math.round((size - 1) / 2).toInt() + 1).coerceAtLeast(1)
    }

    /**
     * Sauvola's rule, T = mean · (1 + k · (σ / R − 1)), with the mean and σ of a window about the size of a text line
     * gap (the old rule's window). The statistics are read on a copy at most [SAUVOLA_SIDE] pixels long and the
     * threshold map is enlarged in 8 bits, so the full-size work is one comparison: the cost does not grow with the
     * photo's size. [bw] gets 255 for paper and 0 for ink, the size of [gray].
     */
    internal fun sauvola(gray: Mat, bw: Mat, enhanced: Boolean = false) {
        // F643: after Enhance the ink is already stretched, so the low k that keeps faint strokes on a plain page lets
        // paper grain through as black specks and thickens strokes until letters touch; a stricter k fixes both and
        // loses no ink (`scan-bench t74`: specks on light pencil 0.43 % -> 0.01 %, ink kept 99.4-100 %).
        val k = if (enhanced) SAUVOLA_K_ENHANCED else SAUVOLA_K
        val scale = min(1.0, SAUVOLA_SIDE / max(gray.cols(), gray.rows()))
        val small = Mat(); val f = Mat(); val mean = Mat(); val sq = Mat(); val meanSq = Mat(); val variance = Mat()
        val threshold = Mat(); val threshold8 = Mat(); val full = Mat()
        try {
            if (scale < 1.0) Imgproc.resize(gray, small, Size(), scale, scale, Imgproc.INTER_AREA) else gray.copyTo(small)
            small.convertTo(f, CvType.CV_32F)
            // Read on the statistics copy, the window and the closing below are already the same share of the page at 1,280
            // px (the review) as at 3,400 (the saved page). The floor only acts on thumbnails under 550 px: a smaller window
            // there turned the far side of a mid-tone block white (FilterQualityT74Test).
            val radius = max(4, (max(10, min(gray.cols(), gray.rows()) / 55) * scale).toInt())
            val window = Size((2 * radius + 1).toDouble(), (2 * radius + 1).toDouble())
            Imgproc.boxFilter(f, mean, CvType.CV_32F, window)
            Core.multiply(f, f, sq)
            Imgproc.boxFilter(sq, meanSq, CvType.CV_32F, window)
            Core.multiply(mean, mean, variance)
            Core.subtract(meanSq, variance, variance)
            Core.max(variance, Scalar(0.0), variance)
            Core.sqrt(variance, variance)
            // T = mean · (1 − k) + mean · k · σ / R
            Core.multiply(variance, Scalar(k / SAUVOLA_R), variance)
            Core.add(variance, Scalar(1.0 - k), variance)
            Core.multiply(mean, variance, threshold)
            threshold.convertTo(threshold8, CvType.CV_8U)
            // A stroke is also darker than the paper just around it: a closing fills strokes narrower than the window with
            // the paper's level, so a wide, slightly dark band (a shadow's soft edge, left a few per cent too dark by the
            // light estimate) is not mistaken for ink. A pixel counts as ink only below both limits.
            val closeSize = (2 * CLOSE_RADIUS + 1).toDouble()
            val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(closeSize, closeSize))
            val closed = Mat(); val closedLimit = Mat()
            try {
                Imgproc.morphologyEx(small, closed, Imgproc.MORPH_CLOSE, kernel)
                Core.multiply(closed, Scalar(1.0 - INK_BELOW_PAPER), closedLimit)
                // Only against paper: inside a flat mid-tone block (a red stamp, a coloured header) the "paper around it"
                // is the block itself, which can never be 3 % darker than itself, so its edge went white (T74 review).
                val notPaper = Mat()
                try {
                    Core.compare(closed, Scalar(CLOSE_CHECK_MIN_PAPER), notPaper, Core.CMP_LT)
                    closedLimit.setTo(Scalar(255.0), notPaper)
                } finally {
                    notPaper.release()
                }
                Core.min(threshold8, closedLimit, threshold8)
            } finally {
                kernel.release(); closed.release(); closedLimit.release()
            }
            if (scale < 1.0) Imgproc.resize(threshold8, full, gray.size(), 0.0, 0.0, Imgproc.INTER_LINEAR) else threshold8.copyTo(full)
            // Paper (255) where the pixel is brighter than its threshold.
            Core.compare(gray, full, bw, Core.CMP_GT)
        } finally {
            listOf(small, f, mean, sq, meanSq, variance, threshold, threshold8, full).forEach(Mat::release)
        }
    }

    /** What [whiteboard] works on: a clean page with stronger colours, or the photo treatment for anything else. */
    private fun boardBase(rgb: Mat, prep: Prep = Prep.PLAIN): Mat {
        val paper = paperStats(rgb, dimIsNotPaper = true)
        val page = pageWeight(rgb, paper, prep)
        return if (page > 0.0) {
            cleanPage(rgb, paper.gains, inkQuantile = 0.02, inkCap = 80.0, white = 244.0, saturation = 1.25f, sharpen = 0.60, prep = prep, page = page)
        } else autoPhoto(rgb)
    }

    /** The photo look's own colour and sharpening. */
    private const val PHOTO_SATURATION = 1.06f
    private const val PHOTO_SHARPEN = 0.3

    private fun autoPhoto(rgb: Mat, saturation: Float = PHOTO_SATURATION): Mat {
        val levels = photoLevels(rgb)
        try { return applyPhotoLevels(rgb, levels, saturation) } finally { levels.release() }
    }

    private fun applyPhotoLevels(rgb: Mat, levels: Mat, saturation: Float): Mat {
        Core.LUT(rgb, levels, rgb)
        colorMatrixInPlace(rgb, saturation = saturation, contrast = 1.0f, brightness = 0f)
        return unsharp(rgb, amount = PHOTO_SHARPEN)
    }

    /** The photo look's white balance, levels and lift for [rgb], as one table per channel. */
    private fun photoLevels(rgb: Mat): Mat {
        val small = Mat()
        try {
            val scale = min(1.0, 512.0 / max(rgb.cols(), rgb.rows()))
            Imgproc.resize(rgb, small, Size(), scale, scale, Imgproc.INTER_AREA)
            val bytes = ByteArray((small.total() * 3).toInt())
            small.get(0, 0, bytes)
            val n = bytes.size / 3
            // White balance from what is nearly grey already (a wall, paper, cloth), never from the whole picture: "grey
            // world" took a brown room for a brown lamp and turned its blacks blue and its wall green (2026-12-22).
            val sums = DoubleArray(3); var count = 0
            for (i in 0 until n) {
                val r = bytes[i * 3].toInt() and 0xFF; val g = bytes[i * 3 + 1].toInt() and 0xFF; val b = bytes[i * 3 + 2].toInt() and 0xFF
                val hi = max(r, max(g, b)); val lo = min(r, min(g, b))
                if (hi in 60..240 && hi - lo <= hi * NEAR_GREY) { sums[0] += r.toDouble(); sums[1] += g.toDouble(); sums[2] += b.toDouble(); count++ }
            }
            val gains = if (count < n / 12) doubleArrayOf(1.0, 1.0, 1.0) else {
                val grey = (sums[0] + sums[1] + sums[2]) / 3.0
                DoubleArray(3) { c -> (1.0 + (grey / sums[c].coerceAtLeast(1.0) - 1.0) * 0.5).coerceIn(0.93, 1.07) }
            }
            // Levels from the luminance spread, without clipping more than a sliver at either end.
            val luma = IntArray(n) { i ->
                ((bytes[i * 3].toInt() and 0xFF) * 0.299 + (bytes[i * 3 + 1].toInt() and 0xFF) * 0.587 + (bytes[i * 3 + 2].toInt() and 0xFF) * 0.114).toInt()
            }
            val black = percentile(luma, 0.005).coerceAtMost(48.0)
            val white = percentile(luma, 0.995).coerceAtLeast(200.0)
            // Underexposed shots get a midtone lift (gamma), so a dim room reads like the eye saw it.
            val mean = luma.average()
            val stretchedMean = ((mean - black) / (white - black)).coerceIn(0.05, 0.95)
            val gamma = if (stretchedMean < 0.42) (ln(0.46) / ln(stretchedMean)).coerceIn(0.6, 1.0) else 1.0
            return levelsLut(black, white, gains, gamma)
        } finally {
            small.release()
        }
    }

    private const val NEAR_GREY = 0.18
    /** Below this share of the range the lift fades out, so black stays black instead of turning grey. */
    private const val TOE = 0.22

    /** One table for all three channels: black and white points, then [gamma] with the darkest tones held, then the gain (none on black). */
    private fun levelsLut(black: Double, white: Double, gains: DoubleArray, gamma: Double): Mat {
        val table = ByteArray(256 * 3)
        val span = (white - black).coerceAtLeast(1.0)
        for (v in 0 until 256) {
            val x = ((v - black) / span).coerceIn(0.0, 1.0)
            val near = (x / TOE).coerceIn(0.0, 1.0)
            val tone = x + (x.pow(gamma) - x) * near * near * (3 - 2 * near)
            for (c in 0 until 3) table[v * 3 + c] = (tone * (1.0 + (gains[c] - 1.0) * near) * 255.0 + 0.5).toInt().coerceIn(0, 255).toByte()
        }
        return Mat(1, 256, CvType.CV_8UC3).also { it.put(0, 0, table) }
    }

    /**
     * T98: the document levels (the ink's level to black, [white] and up to white), as before, but only on near-neutral
     * pixels (ink, pencil, paper); clearly coloured pixels, which are never paper or ink, keep their values, and between
     * the two the change is blended by [neutralWeight]. Applied to every pixel, the per-channel stretch had pushed
     * coloured areas 15-38 CIE76 units off their colour (`scan-bench enhance`). In place on [rgb].
     */
    private fun documentLevels(rgb: Mat, black: Double, white: Double) {
        val lut = levelsLut(black, white, doubleArrayOf(1.0, 1.0, 1.0), 1.0)
        try {
            onNeutralPixels(rgb, lut)
        } finally {
            lut.release()
        }
    }

    /**
     * Pointwise, in strips, in place on [rgb] (T98): [lut] (a 256-entry table, one channel or three) applied in full to
     * the near-neutral pixels, not at all to the clearly coloured ones, and in proportion to [neutralWeight] between.
     */
    internal fun onNeutralPixels(rgb: Mat, lut: Mat) = onNeutralPixels(rgb, lut, null)

    /**
     * [levels] for a page whose light [flattenPage] took out. Thin coloured strokes (a pen, a stamp's rim) are then found as
     * coloured across their whole width, and near-white pixels take the table whatever is beside them, so the paper round
     * a red stroke is as white as elsewhere. What is printed keeps its tones, a pale fill
     * too, but not the dark text on it; on a picture that is partly a page the table
     * applies to that much more of the coloured pixels, as the photo look does.
     */
    private class Levels(val printed: Mat, val fills: Mat, val page: Double, val density: Double)

    private fun onNeutralPixels(rgb: Mat, lut: Mat, levels: Levels?) {
        val weight = neutralWeight(rgb, thinStrokes = levels != null)
        val mapped = Mat(); val up = Mat(); val down = Mat(); val w3 = Mat(); val paper = Mat(); val channel = Mat(); val printed = Mat()
        val fills = Mat(); val paperLut = Mat(); val markLut = Mat(); val fillLut = Mat()
        try {
            if (levels != null) {
                table(paperLut) { (it - PAPER_WHITE_FROM) * 255.0 / PAPER_WHITE_RANGE }
                table(markLut) { 255.0 - (255.0 - it) * levels.density }
                if (levels.page < 1.0) weight.convertTo(weight, -1, levels.page, 255.0 * (1.0 - levels.page))
                Imgproc.resize(levels.printed, printed, rgb.size(), 0.0, 0.0, Imgproc.INTER_LINEAR)
                if (levels.page < 1.0) printed.convertTo(printed, -1, levels.page, 0.0)
                if (Core.countNonZero(levels.fills) > 0) {
                    table(fillLut) { (FILL_TEXT - it) * 255.0 / FILL_FADE * levels.page }
                    Imgproc.resize(levels.fills, fills, rgb.size(), 0.0, 0.0, Imgproc.INTER_LINEAR)
                }
            }
            forEachStrip(rgb.rows()) { from, to ->
                val part = rgb.rowRange(from, to)
                val w = weight.rowRange(from, to)
                val coloured = Core.minMaxLoc(w).minVal < 255.0
                if (levels != null) {
                    val p = printed.rowRange(from, to)
                    if (coloured) {
                        Core.extractChannel(part, paper, 0)
                        for (k in 1..2) { Core.extractChannel(part, channel, k); Core.min(paper, channel, paper) }
                        Core.LUT(paper, paperLut, paper)
                        Core.max(w, paper, w)
                    }
                    if (!fills.empty()) {
                        val f = fills.rowRange(from, to)
                        if (Core.minMaxLoc(f).maxVal > 0.0) {
                            Core.extractChannel(part, paper, 0)
                            for (k in 1..2) { Core.extractChannel(part, channel, k); Core.min(paper, channel, paper) }
                            // How much darker than its fill a pixel is: hardly, and it is the fill; clearly, and it is text on it.
                            Core.subtract(f, paper, channel)
                            Core.LUT(channel, fillLut, channel)
                            Imgproc.threshold(f, paper, FILL_LEAST, 255.0, Imgproc.THRESH_BINARY)
                            Core.bitwise_and(channel, paper, paper)
                            Core.max(p, paper, p)
                        }
                        f.release()
                    }
                    Core.subtract(w, p, w)
                    p.release()
                }
                val range = Core.minMaxLoc(w)
                // A strip of only neutral pixels (most of a text page) takes the table directly; one of only coloured ones is left.
                if (range.minVal >= 255.0) { Core.LUT(part, lut, part); part.release(); w.release(); return@forEachStrip }
                if (levels == null && range.maxVal <= 0.0) { part.release(); w.release(); return@forEachStrip }
                Core.LUT(part, lut, mapped)
                if (levels != null && coloured) {
                    // Pen and stamp ink a little denser, its colour with it; what is printed stays as it is.
                    val p = printed.rowRange(from, to)
                    Imgproc.threshold(p, channel, 127.0, 255.0, Imgproc.THRESH_BINARY_INV)
                    Core.LUT(part, markLut, up); up.copyTo(part, channel)
                    p.release()
                }
                // The change as two non-negative halves, each scaled by the weight, then added to and taken from the pixel.
                Core.subtract(mapped, part, up)
                Core.subtract(part, mapped, down)
                Imgproc.cvtColor(w, w3, Imgproc.COLOR_GRAY2RGB)
                Core.multiply(up, w3, up, 1.0 / 255.0)
                Core.multiply(down, w3, down, 1.0 / 255.0)
                Core.add(part, up, part)
                Core.subtract(part, down, part)
                part.release(); w.release()
            }
        } finally {
            listOf(weight, mapped, up, down, w3, paper, channel, printed, fills, paperLut, markLut, fillLut).forEach(Mat::release)
        }
    }

    /** [into] as a one-channel table of [tone]. */
    private fun table(into: Mat, tone: (Int) -> Double) {
        into.create(1, 256, CvType.CV_8U)
        into.put(0, 0, ByteArray(256) { (tone(it) + 0.5).toInt().coerceIn(0, 255).toByte() })
    }

    /** How much further from white a coloured mark on a flattened page is moved: ink photographs paler than it is. */
    private const val MARK_DENSITY = 1.2
    private const val VIVID_MARK_DENSITY = 1.06
    /** [paperTintOf]: a tint whose weakest channel is under this is a sheet of strong colour. */
    private const val STRONG_TINT = 0.71
    /** Darkest channel from which a pixel of a flattened page is taken for paper beside a coloured mark, and up to where. */
    private const val PAPER_WHITE_FROM = 226
    private const val PAPER_WHITE_RANGE = 18
    /** Levels under its pale fill at which a pixel is text on it, and over which it fades to that; the least level of a fill. */
    private const val FILL_TEXT = 40
    private const val FILL_FADE = 22
    private const val FILL_LEAST = 80.0
    /** Channel spread, on the averaged copy, from which a coloured stroke is widened over its soft sides. */
    private const val STROKE_SPREAD = 30.0

    /**
     * How neutral each pixel is, 255 (channel spread up to [NEUTRAL_SPREAD_FROM]) to 0, full size, one channel. The
     * spread is read on a copy a third of the size, averaged, then enlarged: boosted sensor noise has colourful speckles
     * that would otherwise count as colour and stay on the paper, while a coloured area keeps its spread.
     */
    private fun neutralWeight(rgb: Mat, thinStrokes: Boolean = false): Mat {
        val small = Mat(); val c = Mat(); val hi = Mat(); val lo = Mat(); val weight = Mat()
        try {
            Imgproc.resize(rgb, small, Size(max(1.0, rgb.cols() / 3.0), max(1.0, rgb.rows() / 3.0)), 0.0, 0.0, Imgproc.INTER_AREA)
            Core.extractChannel(small, hi, 0); hi.copyTo(lo)
            for (k in 1..2) { Core.extractChannel(small, c, k); Core.max(hi, c, hi); Core.min(lo, c, lo) }
            Core.subtract(hi, lo, hi)
            if (thinStrokes) {
                // A stroke narrower than three pixels is thinned out by the averaging: it lends its spread to its neighbours.
                val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0))
                try { Imgproc.dilate(hi, c, kernel); Imgproc.threshold(c, c, STROKE_SPREAD, 255.0, Imgproc.THRESH_TOZERO); Core.max(hi, c, hi) } finally { kernel.release() }
            }
            hi.convertTo(hi, CvType.CV_8U, -255.0 / NEUTRAL_SPREAD_RANGE, 255.0 + NEUTRAL_SPREAD_FROM * 255.0 / NEUTRAL_SPREAD_RANGE)
            Imgproc.resize(hi, weight, rgb.size(), 0.0, 0.0, Imgproc.INTER_LINEAR)
            return weight
        } catch (error: Throwable) {
            weight.release()
            throw error
        } finally {
            listOf(small, c, hi, lo).forEach(Mat::release)
        }
    }

    /**
     * The sharpening radius: in proportion to the page (2.3 px on a 3,400 px page), so a preview made at 1,280 px is
     * sharpened like the saved page seen at that size (2026-12-17). It had a floor of 1 px, which sharpened a 1,280 px
     * preview 18 % and a 360 px filter thumbnail four times coarser than the page it stands for; the floor is now half a
     * pixel, under which a Gaussian has no width left to sharpen with.
     */
    internal fun sharpenSigma(rgb: Mat): Double = max(MIN_SHARPEN_SIGMA, max(rgb.cols(), rgb.rows()) / 1500.0)

    /** Unsharp mask scaled to the picture's size, in place on [rgb]; returns it. */
    private fun unsharp(rgb: Mat, amount: Double): Mat {
        val blurred = Mat()
        try {
            val sigma = sharpenSigma(rgb)
            Imgproc.GaussianBlur(rgb, blurred, Size(0.0, 0.0), sigma)
            Core.addWeighted(rgb, 1.0 + amount, blurred, -amount, 0.0, rgb)
            return rgb
        } finally {
            blurred.release()
        }
    }

    /** [rgb] made [scale] times bigger (a new Mat): Lanczos, then the held text sharpening at the width an enlarged edge has. */
    internal fun enlarge(rgb: Mat, scale: Int, amount: Double = ENLARGE_SHARPEN): Mat {
        val big = Mat()
        Imgproc.resize(rgb, big, Size(rgb.cols().toDouble() * scale, rgb.rows().toDouble() * scale), 0.0, 0.0, Imgproc.INTER_LANCZOS4)
        return sharpenText(big, amount, sigma = ENLARGE_SIGMA * scale)
    }

    private const val ENLARGE_SHARPEN = 0.9
    private const val ENLARGE_SIGMA = 0.55

    /**
     * Text-edge sharpening (T74): an unsharp mask of [amount] on the luminance only, whose result is then held between the
     * smallest and largest luminance of the original within a window of about 2 sigma, so it can never ring above the
     * paper or below the ink beside a stroke (a halo). The change is added equally to the three channels, so colours do
     * not fringe, and everything runs on 8-bit, one-channel images except the final add. Works in place on [rgb] and
     * returns it.
     */
    internal fun sharpenText(rgb: Mat, amount: Double, guard: Boolean = true, sigma: Double = sharpenSigma(rgb)): Mat {
        if (amount <= 0.0 || rgb.empty()) return rgb
        val gray = Mat(); val blurred = Mat(); val sharp = Mat(); val strip3 = Mat()
        try {
            Imgproc.cvtColor(rgb, gray, Imgproc.COLOR_RGB2GRAY)
            Imgproc.GaussianBlur(gray, blurred, Size(0.0, 0.0), sigma)
            Core.addWeighted(gray, 1.0 + amount, blurred, -amount, 0.0, sharp)
            if (guard) {
                val size = (2 * ceil(sigma).toInt() + 1).toDouble()
                val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(size, size))
                try {
                    Imgproc.erode(gray, blurred, kernel)
                    Core.max(sharp, blurred, sharp)
                    Imgproc.dilate(gray, blurred, kernel)
                    Core.min(sharp, blurred, sharp)
                } finally {
                    kernel.release()
                }
            }
            // The change as two non-negative 8-bit images (saturating subtraction), added to and taken from every channel.
            // T87: "up" reuses the blur's memory and "down" the sharpened copy's, and the three-channel add runs in strips.
            val up = blurred; val down = sharp
            Core.subtract(sharp, gray, up)
            Core.subtract(gray, down, down)
            gray.release()
            forEachStrip(rgb.rows()) { from, to ->
                val target = rgb.rowRange(from, to)
                val upStrip = up.rowRange(from, to); val downStrip = down.rowRange(from, to)
                Imgproc.cvtColor(upStrip, strip3, Imgproc.COLOR_GRAY2RGB)
                Core.add(target, strip3, target)
                Imgproc.cvtColor(downStrip, strip3, Imgproc.COLOR_GRAY2RGB)
                Core.subtract(target, strip3, target)
                target.release(); upStrip.release(); downStrip.release()
            }
            return rgb
        } finally {
            listOf(gray, blurred, sharp, strip3).forEach(Mat::release)
        }
    }

    /**
     * T98: the [q] quantile of the luminance of the near-neutral pixels (channel spread under [INK_MAX_SPREAD]), the
     * ink's level, read on the same averaged copy as before. Taken over every pixel, a page with a coloured logo or chart put its black point on the colour, and
     * the levels then darkened every colour (`scan-bench enhance`). With too few neutral pixels, all pixels count.
     */
    private fun percentileOfInk(rgb: Mat, q: Double, printed: Mat? = null): Double {
        val small = Mat(); val skip = Mat()
        try {
            val scale = min(1.0, 512.0 / max(rgb.cols(), rgb.rows()))
            Imgproc.resize(rgb, small, Size(), scale, scale, Imgproc.INTER_AREA)
            val bytes = ByteArray((small.total() * 3).toInt())
            small.get(0, 0, bytes)
            val n = bytes.size / 3
            // A photo or a dark block says nothing about how dark the ink is.
            val away = if (printed == null) null else { Imgproc.resize(printed, skip, small.size(), 0.0, 0.0, Imgproc.INTER_LINEAR); ByteArray(n).also { skip.get(0, 0, it) } }
            val all = IntArray(n)
            val neutral = IntArray(n)
            var count = 0
            for (i in 0 until n) {
                val r = bytes[i * 3].toInt() and 0xFF; val g = bytes[i * 3 + 1].toInt() and 0xFF; val b = bytes[i * 3 + 2].toInt() and 0xFF
                val y = ((r * 299 + g * 587 + b * 114) / 1000)
                all[i] = y
                if (max(r, max(g, b)) - min(r, min(g, b)) < INK_MAX_SPREAD && (away == null || away[i] >= 0 && away[i] < 64)) neutral[count++] = y
            }
            return if (count >= (if (away == null) n / 4 else n / 12)) percentile(neutral.copyOf(count), q) else percentile(all, q)
        } finally {
            small.release(); skip.release()
        }
    }

    /** The [q] quantile of a one-channel 8-bit image, read on a copy at most 512 pixels long. */
    private fun percentileOfChannel(gray: Mat, q: Double): Double {
        val small = Mat()
        try {
            val scale = min(1.0, 512.0 / max(gray.cols(), gray.rows()))
            Imgproc.resize(gray, small, Size(), scale, scale, Imgproc.INTER_AREA)
            val bytes = ByteArray(small.total().toInt())
            small.get(0, 0, bytes)
            return percentile(IntArray(bytes.size) { bytes[it].toInt() and 0xFF }, q)
        } finally {
            small.release()
        }
    }

    private fun percentileOfGray(rgb: Mat, q: Double): Double {
        val small = Mat(); val gray = Mat()
        try {
            val scale = min(1.0, 512.0 / max(rgb.cols(), rgb.rows()))
            Imgproc.resize(rgb, small, Size(), scale, scale, Imgproc.INTER_AREA)
            Imgproc.cvtColor(small, gray, Imgproc.COLOR_RGB2GRAY)
            val bytes = ByteArray(gray.total().toInt())
            gray.get(0, 0, bytes)
            return percentile(IntArray(bytes.size) { bytes[it].toInt() and 0xFF }, q)
        } finally {
            small.release(); gray.release()
        }
    }

    private fun percentile(values: IntArray, q: Double): Double {
        if (values.isEmpty()) return 0.0
        val histogram = IntArray(256)
        values.forEach { histogram[it.coerceIn(0, 255)]++ }
        val target = (q * values.size).toLong()
        var seen = 0L
        for (v in 0 until 256) {
            seen += histogram[v]
            if (seen > target) return v.toDouble()
        }
        return 255.0
    }

    /**
     * Evens out shadows and lighting: every colour channel is divided by an estimate of the bare paper under it.
     * The estimate is made at low resolution from text-free (dilated), low-saturation pixels only, so coloured
     * blocks such as logos and photos keep their colour instead of being washed out to white.
     *
     * [extendPaper] (the "Remove shadows" switch): where there is no paper near, the light is carried over from the paper
     * further away, blended in smoothly. Without it such an area is divided by its own colour, which makes it white.
     */
    internal fun removeShadows(rgb: Mat, inPlace: Boolean = false, extendPaper: Boolean = false): Mat {
        val small = Mat(); val dilated = Mat(); val paper = Mat(); val hsv = Mat()
        val saturation = Mat(); val mask = Mat(); val maskF = Mat(); val paperF = Mat(); val masked = Mat()
        val den = Mat(); val den3 = Mat(); val bgF = Mat(); val fallback = Mat(); val fallbackF = Mat()
        val sparse = Mat(); val background = Mat(); val full = Mat(); val out = Mat()
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(7.0, 7.0))
        try {
            val scale = min(1.0, SHADOW_ESTIMATE_SIZE / max(rgb.cols(), rgb.rows()).toDouble())
            Imgproc.resize(rgb, small, Size(), scale, scale, Imgproc.INTER_AREA)
            // Dilating keeps the brightest nearby value, which wipes dark text strokes out of the paper estimate.
            Imgproc.dilate(small, dilated, kernel)
            Imgproc.medianBlur(dilated, paper, 9)
            Imgproc.cvtColor(paper, hsv, Imgproc.COLOR_RGB2HSV)
            Core.extractChannel(hsv, saturation, 1)
            Imgproc.threshold(saturation, mask, PAPER_MAX_SATURATION, 1.0, Imgproc.THRESH_BINARY_INV)
            mask.convertTo(maskF, CvType.CV_32F)
            paper.convertTo(paperF, CvType.CV_32FC3)
            Core.merge(listOf(maskF, maskF, maskF), den3)
            Core.multiply(paperF, den3, masked)
            // Normalised convolution: the average paper colour nearby, ignoring coloured (masked-out) pixels.
            Imgproc.GaussianBlur(masked, masked, Size(0.0, 0.0), SHADOW_SIGMA)
            Imgproc.GaussianBlur(maskF, den, Size(0.0, 0.0), SHADOW_SIGMA)
            Core.max(den, Scalar(1e-3), den)
            Core.merge(listOf(den, den, den), den3)
            Core.divide(masked, den3, bgF)
            if (extendPaper) {
                extendPaperLight(paperF, maskF, den, bgF)
            } else {
                // Large coloured areas with no paper nearby fall back to a plain local median.
                Imgproc.medianBlur(paper, fallback, 21)
                fallback.convertTo(fallbackF, CvType.CV_32FC3)
                Core.compare(den, Scalar(0.02), sparse, Core.CMP_LE)
                fallbackF.copyTo(bgF, sparse)
            }
            bgF.convertTo(background, CvType.CV_8UC3)
            Core.max(background, Scalar(1.0, 1.0, 1.0), background)
            // The small estimate's buffers go before the full-size map is made (T87).
            listOf(small, dilated, paper, hsv, saturation, mask, maskF, paperF, masked, den, den3, bgF, fallback, fallbackF, sparse).forEach(Mat::release)
            Imgproc.resize(background, full, rgb.size(), 0.0, 0.0, Imgproc.INTER_LINEAR)
            // In place (T87) when the caller hands the page over: one full-size map instead of the map and a copy.
            val target = if (inPlace) rgb else out
            Core.divide(rgb, full, target, 255.0)
            return target
        } catch (error: Throwable) {
            out.release()
            throw error
        } finally {
            listOf(small, dilated, paper, hsv, saturation, mask, maskF, paperF, masked, den, den3, bgF,
                fallback, fallbackF, sparse, background, full, kernel).forEach(Mat::release)
        }
    }

    /**
     * [rgb], a page of paper, with the light on it divided out, in place: its paper's level becomes 255 in every channel.
     * The light follows a hard shadow edge and is never read off a photo or a dark block ([PageRegions]); [strength] under
     * 1 takes only that part of it out. Returns what was read, for the caller to release, or null
     * when there is too little paper to tell the light by, with [rgb] unchanged.
     */
    internal fun flattenPage(rgb: Mat, strength: Double = 1.0): PageRegions.Page? {
        val page = PageRegions.read(rgb) ?: return null
        val full = Mat()
        try {
            if (strength < 1.0) page.light.convertTo(page.light, -1, strength, 255.0 * (1.0 - strength))
            Imgproc.resize(page.light, full, rgb.size(), 0.0, 0.0, Imgproc.INTER_LINEAR)
            Core.divide(rgb, full, rgb, 255.0)
            return page
        } catch (error: Throwable) {
            page.release()
            throw error
        } finally {
            full.release()
        }
    }

    /**
     * [light] (the paper near each pixel) blended into the paper of a wide surrounding where [near], the share of paper
     * close by, is small, and into the page's mean paper where there is none in the wide surrounding either.
     */
    private fun extendPaperLight(paper: Mat, mask: Mat, near: Mat, light: Mat) {
        val p = Mat(); val m = Mat(); val m3 = Mat(); val wide = Mat(); val share = Mat(); val share3 = Mat(); val diff = Mat()
        try {
            // At a quarter of the size: the blur is wide and its result smooth.
            Imgproc.resize(mask, m, Size(), 0.25, 0.25, Imgproc.INTER_AREA)
            Core.merge(listOf(mask, mask, mask), m3); Core.multiply(paper, m3, p)
            Imgproc.resize(p, p, m.size(), 0.0, 0.0, Imgproc.INTER_AREA)
            val covered = Core.mean(m).`val`[0]
            if (covered <= 1e-4) return
            val mean = Core.mean(p).`val`.map { it / covered }
            Imgproc.GaussianBlur(p, p, Size(0.0, 0.0), SHADOW_SIGMA)
            Imgproc.GaussianBlur(m, m, Size(0.0, 0.0), SHADOW_SIGMA)
            // The mean paper counts as a little paper everywhere, so it only decides where nothing else is near.
            Core.add(p, Scalar(mean[0] * 0.02, mean[1] * 0.02, mean[2] * 0.02), p); Core.add(m, Scalar(0.02), m)
            Core.merge(listOf(m, m, m), m3); Core.divide(p, m3, p)
            Imgproc.resize(p, wide, light.size(), 0.0, 0.0, Imgproc.INTER_LINEAR)
            // 0 at a share of 0.02, 1 at 0.22 and more.
            near.convertTo(share, CvType.CV_32F, 5.0, -0.1)
            Core.max(share, Scalar(0.0), share); Core.min(share, Scalar(1.0), share)
            Core.merge(listOf(share, share, share), share3)
            Core.subtract(light, wide, diff); Core.multiply(diff, share3, diff); Core.add(wide, diff, light)
        } finally {
            listOf(p, m, m3, wide, share, share3, diff).forEach(Mat::release)
        }
    }

    /**
     * R147 "Erase marks": [out] is the RGB [image] with the pixels under [mask] (8-bit, 255 = mark) filled in. On a
     * paper-like page (the ring just outside the mask is mostly bright) the fill is [paperFill], which keeps paper flat;
     * on a photo or a dark or busy surround it is TELEA inpainting of [radius] px, which follows structure.
     * Returns true when the paper fill was used.
     */
    internal fun fillMarks(image: Mat, mask: Mat, radius: Double, out: Mat): Boolean {
        val ring = Mat(); val grown = Mat(); val gray = Mat(); val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(25.0, 25.0))
        try {
            Imgproc.dilate(mask, grown, kernel)
            Core.subtract(grown, mask, ring)
            Imgproc.cvtColor(image, gray, Imgproc.COLOR_RGB2GRAY)
            val values = ArrayList<Int>()
            val bytes = ByteArray(gray.total().toInt()); gray.get(0, 0, bytes)
            val ringBytes = ByteArray(bytes.size); ring.get(0, 0, ringBytes)
            for (i in bytes.indices) if (ringBytes[i].toInt() != 0) values += bytes[i].toInt() and 0xFF
            if (values.size >= 16) {
                values.sort()
                val bright = values[(values.size * 0.9).toInt().coerceAtMost(values.size - 1)]
                val paperShare = values.count { it >= 0.85 * bright }.toDouble() / values.size
                if (bright > 110 && paperShare >= 0.6) {
                    paperFill(image, mask, out)
                    return true
                }
            }
            Photo.inpaint(image, mask, out, radius, Photo.INPAINT_TELEA)
            return false
        } finally {
            listOf(ring, grown, gray, kernel).forEach(Mat::release)
        }
    }

    /**
     * [out] is [image] with the pixels under [mask] replaced by the paper around them (T74b): a normalised blur of the
     * bright, unmasked pixels (strokes and the mask itself weigh nothing), wide where the hole is deep. Inpainting
     * (TELEA) smeared the edge of a large hole, a finger 100 px across, into grey streaks; text under the mask is lost
     * either way, but the paper stays paper.
     */
    internal fun paperFill(image: Mat, mask: Mat, out: Mat) {
        val gray = Mat(); val keepMask = Mat(); val weight = Mat(); val weightF = Mat(); val imageF = Mat(); val weighted = Mat()
        val narrow = Mat(); val narrowW = Mat(); val wide = Mat(); val wideW = Mat(); val fill = Mat(); val w3 = Mat(); val ww3 = Mat(); val alpha = Mat()
        try {
            Imgproc.cvtColor(image, gray, Imgproc.COLOR_RGB2GRAY)
            val bright = percentileOfGray(image, 0.9)
            Core.bitwise_not(mask, keepMask)
            // 1 for paper-bright pixels, falling to 0 for ink, and 0 under the mask.
            gray.convertTo(weightF, CvType.CV_32F, 1.0 / max(1.0, 0.45 * bright), -0.55 / 0.45)
            Core.max(weightF, Scalar(0.0), weightF); Core.min(weightF, Scalar(1.0), weightF)
            keepMask.convertTo(weight, CvType.CV_32F, 1.0 / 255.0)
            Core.multiply(weightF, weight, weightF)
            image.convertTo(imageF, CvType.CV_32FC3)
            Core.merge(listOf(weightF, weightF, weightF), w3)
            Core.multiply(imageF, w3, weighted)
            for ((sigma, color, weightOut) in listOf(Triple(18.0, narrow, narrowW), Triple(70.0, wide, wideW))) {
                Imgproc.GaussianBlur(weighted, color, Size(0.0, 0.0), sigma)
                Imgproc.GaussianBlur(weightF, weightOut, Size(0.0, 0.0), sigma)
            }
            // The narrow estimate where it has enough paper behind it, the wide one elsewhere, blended between.
            val share = Mat(); Core.multiply(narrowW, Scalar(1.0 / 0.25), share)
            Core.min(share, Scalar(1.0), share); Core.max(share, Scalar(0.0), share)
            val share3 = Mat(); Core.merge(listOf(share, share, share), share3)
            Core.max(narrowW, Scalar(1e-4), narrowW); Core.max(wideW, Scalar(1e-4), wideW)
            Core.merge(listOf(narrowW, narrowW, narrowW), w3); Core.merge(listOf(wideW, wideW, wideW), ww3)
            Core.divide(narrow, w3, narrow); Core.divide(wide, ww3, wide)
            // T74c: the "1" is a scalar now; the full Mat of ones this made was never released.
            val inv = Mat(); Core.subtract(share3, Scalar(1.0, 1.0, 1.0), inv); Core.multiply(inv, Scalar(-1.0, -1.0, -1.0), inv)
            Core.multiply(narrow, share3, narrow); Core.multiply(wide, inv, wide); Core.add(narrow, wide, fill)
            fill.convertTo(fill, CvType.CV_8UC3)
            // Feathered edge: the fill fades in over a few pixels at the mask's border.
            mask.convertTo(alpha, CvType.CV_32F, 1.0 / 255.0)
            Imgproc.GaussianBlur(alpha, alpha, Size(0.0, 0.0), 3.0)
            val a3 = Mat(); Core.merge(listOf(alpha, alpha, alpha), a3)
            val fillF = Mat(); fill.convertTo(fillF, CvType.CV_32FC3)
            val diff = Mat(); Core.subtract(fillF, imageF, diff); Core.multiply(diff, a3, diff); Core.add(imageF, diff, diff)
            diff.convertTo(out, CvType.CV_8UC3)
            listOf(share, share3, inv, a3, fillF, diff).forEach(Mat::release)
        } finally {
            listOf(gray, keepMask, weight, weightF, imageF, weighted, narrow, narrowW, wide, wideW, fill, w3, ww3, alpha).forEach(Mat::release)
        }
    }

    /**
     * The same 4x5 colour matrix Android's ColorMatrix builds for setSaturation followed by a contrast and
     * brightness shift, applied with OpenCV: out = contrast * saturate(in) + 128 * (1 - contrast) + brightness.
     */
    internal fun colorMatrix(rgb: Mat, saturation: Float, contrast: Float, brightness: Float): Mat {
        // Android weights luminance as 0.213 R + 0.715 G + 0.072 B when desaturating.
        val inv = 1f - saturation
        val r = 0.213f * inv; val g = 0.715f * inv; val b = 0.072f * inv
        val t = 128f * (1f - contrast) + brightness
        val transform = Mat(3, 4, CvType.CV_32F)
        val out = Mat()
        try {
            transform.put(
                0, 0,
                floatArrayOf(
                    contrast * (r + saturation), contrast * g, contrast * b, t,
                    contrast * r, contrast * (g + saturation), contrast * b, t,
                    contrast * r, contrast * g, contrast * (b + saturation), t
                )
            )
            Core.transform(rgb, out, transform)
            return out
        } catch (error: Throwable) {
            out.release()
            throw error
        } finally {
            transform.release()
        }
    }

    /** [colorMatrix] written back into [rgb] a strip at a time (T87: no full-size copy); returns [rgb]. */
    internal fun colorMatrixInPlace(rgb: Mat, saturation: Float, contrast: Float, brightness: Float): Mat {
        val inv = 1f - saturation
        val r = 0.213f * inv; val g = 0.715f * inv; val b = 0.072f * inv
        val t = 128f * (1f - contrast) + brightness
        val transform = Mat(3, 4, CvType.CV_32F)
        val strip = Mat()
        try {
            transform.put(
                0, 0,
                floatArrayOf(
                    contrast * (r + saturation), contrast * g, contrast * b, t,
                    contrast * r, contrast * (g + saturation), contrast * b, t,
                    contrast * r, contrast * g, contrast * (b + saturation), t
                )
            )
            forEachStrip(rgb.rows()) { from, to ->
                val rows = rgb.rowRange(from, to)
                Core.transform(rows, strip, transform)
                strip.copyTo(rows)
                rows.release()
            }
            return rgb
        } finally {
            transform.release(); strip.release()
        }
    }

    /** Rows per strip for full-size per-pixel work (T87): a few MB at 4,600 px wide. */
    private const val STRIP_ROWS = 256

    /** [block] on consecutive row ranges [from, to) of an image [rows] high. */
    private inline fun forEachStrip(rows: Int, block: (from: Int, to: Int) -> Unit) {
        var from = 0
        while (from < rows) {
            val to = min(rows, from + STRIP_ROWS)
            block(from, to)
            from = to
        }
    }

    /**
     * Lifts the paper towards white while keeping pen strokes: each pixel is raised by up to [BOARD_LIFT], by how light
     * its darkest channel is (none at [BOARD_LIFT_FROM] and below, or lower for a tinted or dim board, the full lift
     * [BOARD_LIFT_RANGE] above that, smoothly between; a coloured marker's darkest channel is low, so it is not washed out), then the
     * contrast is raised, with [BOARD_BRIGHTNESS]. T98: the old rule added 16 to every pixel, ink included, 26 more
     * above 150, and a brightness of +6 with the contrast, which made weak or small print lighter than in the photo
     * (`scan-bench enhance`, DocScanner dev); light paper still ends white.
     */
    internal fun whiteboard(rgb: Mat): Mat {
        // T87: in place on [rgb], one channel at a time instead of a split into three full-size planes.
        val darkest = Mat()
        val channel = Mat()
        val lift = Mat()
        val lut = Mat(1, 256, CvType.CV_8U)
        val strip3 = Mat()
        try {
            Core.extractChannel(rgb, darkest, 0)
            Core.extractChannel(rgb, channel, 1)
            Core.min(darkest, channel, darkest)
            Core.extractChannel(rgb, channel, 2)
            Core.min(darkest, channel, darkest)
            channel.release()
            // The lift starts below the paper's own darkest-channel level (its 90th percentile) when that is low: a tinted
            // or dim board whose paper never reaches [BOARD_LIFT_FROM] is still lifted.
            val from = min(BOARD_LIFT_FROM, percentileOfChannel(darkest, 0.9) - BOARD_LIFT_RANGE - 10.0).coerceAtLeast(40.0)
            lut.put(0, 0, ByteArray(256) { v ->
                val x = ((v - from) / BOARD_LIFT_RANGE).coerceIn(0.0, 1.0)
                (BOARD_LIFT * x * x * (3 - 2 * x) + 0.5).toInt().toByte()
            })
            Core.LUT(darkest, lut, lift)
            darkest.release()
            forEachStrip(rgb.rows()) { from, to ->
                val target = rgb.rowRange(from, to)
                val part = lift.rowRange(from, to)
                Imgproc.cvtColor(part, strip3, Imgproc.COLOR_GRAY2RGB)
                Core.add(target, strip3, target)
                target.release(); part.release()
            }
            return colorMatrixInPlace(rgb, saturation = 1.08f, contrast = 1.28f, brightness = BOARD_BRIGHTNESS)
        } finally {
            darkest.release(); channel.release(); lift.release(); lut.release(); strip3.release()
        }
    }

    /** Adaptive thresholding keeps text readable under uneven paper lighting. */
    internal fun adaptiveBlackWhite(rgb: Mat): Mat {
        val gray = Mat()
        val bw = Mat()
        val out = Mat()
        try {
            Imgproc.cvtColor(rgb, gray, Imgproc.COLOR_RGB2GRAY)
            // The old rule painted a pixel black when its grey level was below the neighbourhood mean minus 13, so a
            // pixel exactly at the threshold stayed white. OpenCV paints it black when the level is not above
            // mean minus C, which takes C = 14 to match. Against the old code on 30 real photographs this halves the
            // differing pixels (mean 1.2% to 0.5%); inside the page every remaining one is within one grey level.
            val radius = max(10, min(rgb.cols(), rgb.rows()) / 55)
            Imgproc.adaptiveThreshold(gray, bw, 255.0, Imgproc.ADAPTIVE_THRESH_MEAN_C, Imgproc.THRESH_BINARY, 2 * radius + 1, 14.0)
            Imgproc.cvtColor(bw, out, Imgproc.COLOR_GRAY2RGB)
            return out
        } catch (error: Throwable) {
            out.release()
            throw error
        } finally {
            gray.release(); bw.release()
        }
    }

    /** Runs one step on an OpenCV image and frees the input when the step produced a new one. */
    /** Above this share of paper-like pixels, Auto Clean treats the picture as a document. */
    internal const val DOCUMENT_PAPER_FRACTION = 0.45
    /** F636: after Auto-enhance, the most a named filter's black point may be (Enhance has already stretched the ink). */
    internal const val ENHANCED_INK_CAP = 20.0
    /** F639: the white point after Enhance flattened the page (its paper sits at [AutoEnhance.PAPER_TARGET], 245). */
    internal const val FLATTENED_WHITE = 242.0
    /** F639: share of a filter's text sharpening kept after Enhance. */
    internal const val ENHANCED_SHARPEN_SCALE = 0.6

    /** What happened to a page before its named filter (F636, F639). */
    internal enum class Prep {
        /** Enhance off. */
        PLAIN,
        /** Enhance ran but did not flatten the light as a page, or the page is colourful: the filter flattens it itself. */
        ENHANCED,
        /** Enhance divided out the light of a page with little strong colour: the filter skips its own division. */
        FLATTENED
    }

    private inline fun Mat.then(step: (Mat) -> Mat): Mat {
        // Also freed when the step fails: the page is then tried again at half size straight away.
        val result = freedOnFailure(Mat::release, step)
        if (result !== this) release()
        return result
    }
}
