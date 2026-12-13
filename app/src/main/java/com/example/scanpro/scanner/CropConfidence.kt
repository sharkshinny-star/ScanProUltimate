package com.example.scanpro.scanner

import com.example.scanpro.model.CropQuad

/**
 * T107 (F420): what to do with the outline found in a photo that is already taken. A confident outline is the crop,
 * exactly as before. An outline that is usable ([DocumentDetection.isUsableOutline]) but not confident is a guess:
 * cutting the photo to it silently may cut the page, so the photo keeps its full frame and is flagged
 * ([PageIssue.CHECK_EDGES]); the review's crop handles and loupe are where it is confirmed. No outline at all stays
 * the full frame, as before (the review already flags it).
 */
object CropConfidence {
    /** Below this a usable outline is a guess; the same floor the live camera asks before it will shoot. */
    const val CONFIDENT = DocumentDetection.READY_CONFIDENCE

    data class Decision(val quad: CropQuad, val uncertain: Boolean)

    fun decide(detection: DocumentDetection?, minArea: Float): Decision {
        val quad = detection?.quad
        if (detection == null || quad == null || !detection.isUsableOutline(minArea)) return Decision(CropQuad.DEFAULT, false)
        return if (detection.confidence >= CONFIDENT) Decision(quad, false) else Decision(CropQuad.DEFAULT, true)
    }
}
