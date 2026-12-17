package com.example.scanpro.imaging

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import java.io.File
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow

/**
 * Shared Robolectric stand-in for the system PDF renderer, which reports 0 pages on the JVM (TOOLS-E2E-5). It has one
 * page per entry of [pageSizes] (points, which PdfRenderer reports as pixels at 72 dpi); a page in [inkedPages] is
 * drawn with a black box over its middle, every other page draws nothing. Register both [FakePdfRenderer] and
 * [FakePdfRendererPage] in the test's `@Config(shadows = ...)` and call [reset] before each test.
 */
@Implements(PdfRenderer::class)
class FakePdfRenderer {
    @Implementation
    protected fun __constructor__(input: ParcelFileDescriptor) {
        // Which file was opened (the descriptor's real path), so a test can tell the original from a flattened copy.
        runCatching { File("/proc/self/fd/${input.fd}").canonicalFile.name }.getOrNull()?.let { openedFiles += it }
    }

    @Implementation
    protected fun getPageCount(): Int = pageSizes.size

    @Implementation
    protected fun openPage(index: Int): PdfRenderer.Page {
        require(index in pageSizes.indices) { "Invalid page index" }
        val page = Shadow.newInstanceOf(PdfRenderer.Page::class.java)
        Shadow.extract<FakePdfRendererPage>(page).pageIndex = index
        return page
    }

    @Implementation
    protected fun close() = Unit

    companion object {
        /** Width and height of each page, in points; the count is the renderer's page count. */
        var pageSizes: List<Pair<Int, Int>> = emptyList()

        /** 0-based pages drawn with ink; the rest come out as plain paper. */
        var inkedPages: Set<Int> = emptySet()

        /** The file names renderers were opened on since [reset], in order. */
        val openedFiles = mutableListOf<String>()

        /** [count] US Letter pages and no ink. */
        fun reset(count: Int = 0) {
            pageSizes = List(count) { 612 to 792 }
            inkedPages = emptySet()
            openedFiles.clear()
        }
    }
}

@Implements(PdfRenderer.Page::class)
class FakePdfRendererPage {
    var pageIndex = 0

    @Implementation
    protected fun getIndex(): Int = pageIndex

    @Implementation
    protected fun getWidth(): Int = FakePdfRenderer.pageSizes[pageIndex].first

    @Implementation
    protected fun getHeight(): Int = FakePdfRenderer.pageSizes[pageIndex].second

    @Implementation
    protected fun render(destination: Bitmap, destClip: Rect?, transform: Matrix?, renderMode: Int) {
        if (pageIndex !in FakePdfRenderer.inkedPages) return
        val w = destination.width
        val h = destination.height
        Canvas(destination).drawRect(w * 0.2f, h * 0.2f, w * 0.8f, h * 0.8f, Paint().apply { color = Color.BLACK })
    }

    @Implementation
    protected fun close() = Unit
}
