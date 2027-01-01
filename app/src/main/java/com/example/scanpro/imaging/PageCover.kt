package com.example.scanpro.imaging

import android.content.Context
import android.graphics.Path
import android.graphics.PointF
import android.graphics.Region
import android.net.Uri
import com.example.scanpro.core.concurrent.BackgroundWork
import com.tom_roush.pdfbox.contentstream.PDFGraphicsStreamEngine
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.graphics.blend.BlendMode
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDTransparencyGroup
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImage
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Finds the pages a mark behind the content would not be seen on: a scan is one picture (or a few strips) over the whole
 * page, and some apps paint a white background first. Pictures are placed, never decoded.
 */
internal object PageCover {
    /** The page is looked at in this many cells across and down; this share of them must be hidden. */
    private const val CELLS = 20
    private const val COVERED = 0.9f
    private const val SOLID = 0.99

    /** The covered pages (1-based) of the PDF at [uri]; none when it cannot be read. */
    suspend fun coveredPages(context: Context, uri: Uri): Set<Int> = withContext(BackgroundWork.tools) {
        val temp = PdfToolsEngine.copyUriToTemp(context, uri, "page_cover_${UUID.randomUUID()}.pdf")
        try {
            PdfToolsEngine.openPdf(temp, "").use { doc -> coveredPages(doc) }
        } finally {
            temp.delete()
        }
    }

    suspend fun coveredPages(doc: PDDocument): Set<Int> {
        val covered = LinkedHashSet<Int>()
        doc.pages.forEachIndexed { index, page ->
            currentCoroutineContext().ensureActive()
            if (isCovered(page)) covered += index + 1
        }
        return covered
    }

    /** Whether solid pictures and fills hide (almost) all of [page]. A page that cannot be read counts as not covered. */
    fun isCovered(page: PDPage): Boolean = runCatching { Engine(page).hiddenShare() >= COVERED }.getOrDefault(false)

    private class Engine(page: PDPage) : PDFGraphicsStreamEngine(page) {
        // Without it a pattern reads as a plain colour, and a page seen through one as covered (F978).
        init { PageInk.listen(this) }

        private val box = page.cropBox
        private val hidden = BooleanArray(CELLS * CELLS)
        private var path = Path()
        private var current = PointF(0f, 0f)
        private var clipPending = false

        fun hiddenShare(): Float {
            processPage(page)
            return hidden.count { it }.toFloat() / hidden.size
        }

        /** Marks the cells whose centre lies in [shape], as far as the clipping in force lets it paint. */
        private fun hide(shape: Path) {
            val state = graphicsState
            if (state.nonStrokeAlphaConstant < SOLID || state.softMask != null) return
            if (state.blendMode != BlendMode.NORMAL && state.blendMode != BlendMode.COMPATIBLE) return
            val painted = Region()
            if (!painted.setPath(shape, state.currentClippingPath)) return
            for (row in 0 until CELLS) for (column in 0 until CELLS) {
                val x = (box.lowerLeftX + box.width * (column + 0.5f) / CELLS).roundToInt()
                val y = (box.lowerLeftY + box.height * (row + 0.5f) / CELLS).roundToInt()
                if (painted.contains(x, y)) hidden[row * CELLS + column] = true
            }
        }

        override fun drawImage(pdImage: PDImage) {
            // A stencil or a picture with a mask lets what is under it show.
            if (pdImage.isStencil) return
            val dictionary = (pdImage as? PDImageXObject)?.cosObject
            if (dictionary != null && (dictionary.containsKey(COSName.SMASK) || dictionary.containsKey(COSName.MASK))) return
            val m = graphicsState.currentTransformationMatrix
            fun corner(u: Float, v: Float) = m.transformPoint(u, v)
            val corners = listOf(corner(0f, 0f), corner(1f, 0f), corner(1f, 1f), corner(0f, 1f))
            hide(Path().apply {
                corners.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
                close()
            })
        }

        /** A see-through group draws its parts at full strength, so it is judged as a whole here. */
        override fun showTransparencyGroup(form: PDTransparencyGroup) {
            val state = graphicsState
            if (state.nonStrokeAlphaConstant >= SOLID && state.softMask == null) super.showTransparencyGroup(form)
        }

        // Text never hides a page: skipping it saves working out every letter.
        override fun showTextString(string: ByteArray) = Unit
        override fun showTextStrings(array: COSArray) = Unit

        override fun appendRectangle(p0: PointF, p1: PointF, p2: PointF, p3: PointF) {
            path.moveTo(p0.x, p0.y); path.lineTo(p1.x, p1.y); path.lineTo(p2.x, p2.y); path.lineTo(p3.x, p3.y); path.close()
            current = PointF(p0.x, p0.y)
        }
        override fun moveTo(x: Float, y: Float) { path.moveTo(x, y); current = PointF(x, y) }
        override fun lineTo(x: Float, y: Float) { path.lineTo(x, y); current = PointF(x, y) }
        override fun curveTo(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) {
            path.cubicTo(x1, y1, x2, y2, x3, y3)
            current = PointF(x3, y3)
        }
        override fun getCurrentPoint(): PointF = current
        override fun closePath() = path.close()

        override fun clip(windingRule: Path.FillType) {
            path.fillType = windingRule
            clipPending = true
        }

        /** The path is done with: it narrows the clipping now if W asked for that, and the next path starts empty. */
        override fun endPath() {
            if (clipPending) graphicsState.intersectClippingPath(path)
            clipPending = false
            path = Path()
        }
        override fun strokePath() = endPath()
        override fun fillPath(windingRule: Path.FillType) {
            path.fillType = windingRule
            if (!graphicsState.nonStrokingColor.isPattern) hide(path)
            endPath()
        }
        override fun fillAndStrokePath(windingRule: Path.FillType) = fillPath(windingRule)
        override fun shadingFill(shadingName: COSName?) = Unit
    }
}
