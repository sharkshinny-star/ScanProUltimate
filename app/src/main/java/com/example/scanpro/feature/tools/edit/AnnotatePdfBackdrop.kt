package com.example.scanpro.feature.tools.edit

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect

/**
 * The page picture behind the Annotate PDF editor with some of the file's own annotations painted out (Edit PDF
 * round 2). The previewer draws every annotation into the picture and cannot leave one out; the same page drawn
 * again without them supplies the pixels under the ones the user moved or deleted.
 */
internal object AnnotateBackdrop {
    /**
     * A copy of [base] with, for each rectangle in [rects] (left, top, right, bottom as shares of the page), the same
     * area of [clean] drawn over it. [base] is not changed: it is the previewer's cached picture.
     */
    fun patch(base: Bitmap, clean: Bitmap, rects: List<FloatArray>): Bitmap {
        val out = base.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        for (r in rects) {
            val dst = Rect(
                (r[0].coerceIn(0f, 1f) * out.width).toInt(), (r[1].coerceIn(0f, 1f) * out.height).toInt(),
                kotlin.math.ceil(r[2].coerceIn(0f, 1f) * out.width).toInt(), kotlin.math.ceil(r[3].coerceIn(0f, 1f) * out.height).toInt()
            )
            if (dst.width() <= 0 || dst.height() <= 0) continue
            val src = Rect(
                (r[0].coerceIn(0f, 1f) * clean.width).toInt(), (r[1].coerceIn(0f, 1f) * clean.height).toInt(),
                kotlin.math.ceil(r[2].coerceIn(0f, 1f) * clean.width).toInt(), kotlin.math.ceil(r[3].coerceIn(0f, 1f) * clean.height).toInt()
            )
            canvas.drawBitmap(clean, src, dst, null)
        }
        return out
    }
}
