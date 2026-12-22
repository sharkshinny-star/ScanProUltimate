package com.example.scanpro.core.util

import android.os.StatFs
import com.example.scanpro.R
import com.example.scanpro.core.text.userError
import java.io.File
import com.example.scanpro.model.ScanPage

/**
 * Free-space checks before a save, an import or an export (R170). Running out of room part-way through leaves the person
 * with a vague system error, so the work is refused up front with the plain "not enough free space" message when the
 * estimate does not fit. The estimates are deliberately generous; a failure that still happens mid-write is cleaned up by
 * the writers themselves (temp file, then rename), so the original is never touched.
 */
object StorageSpace {
    /** Head-room kept free on top of an estimate: the database, thumbnails and the system's own needs. */
    internal const val MARGIN_BYTES = 8L * 1024 * 1024

    /** Per-page allowance for the PDF structure and text layer, on top of the page picture. */
    private const val PER_PAGE_OVERHEAD = 64L * 1024

    /** Free bytes on the volume holding [dir]; tests replace it to simulate a nearly full phone. */
    internal var availableBytes: (File) -> Long = ::statFsAvailable

    private fun statFsAvailable(dir: File): Long {
        // The folder may not exist yet (a new document's): ask about the nearest folder that does.
        var probe: File? = dir.absoluteFile
        while (probe != null && !probe.exists()) probe = probe.parentFile
        return try {
            // A volume of no size at all was not measured, which is not the same as a full one.
            if (probe == null) Long.MAX_VALUE else StatFs(probe.path).let { if (it.totalBytes <= 0L) Long.MAX_VALUE else it.availableBytes }
        } catch (_: Exception) {
            // Unknown is not "full": never block work because the volume could not be measured.
            Long.MAX_VALUE
        }
    }

    /** Throws the "not enough free space" message when less than [neededBytes] plus the margin is free where [dir] is. */
    fun requireFree(dir: File?, neededBytes: Long) {
        if (dir == null || neededBytes < 0) return
        if (availableBytes(dir) < neededBytes + MARGIN_BYTES) userError(R.string.err_no_space)
    }

    /**
     * What writing a PDF of [pages] needs at its peak: the JPEG copies of the pictures, the PDF built from them and the
     * rewritten PDF beside it before the rename, each about the size of the pictures (the pages are already compressed).
     */
    fun exportNeed(pages: List<ScanPage>): Long =
        pages.sumOf { File(it.imagePath).length() + PER_PAGE_OVERHEAD } * 3

    /**
     * What restoring a `.scanpro` package of [sourceBytes] needs at its peak (S11): the copy of the package, its unpacked
     * pages, the pages copied into the library and the rebuilt PDF, about four times the package.
     */
    fun restoreNeed(sourceBytes: Long): Long = if (sourceBytes < 0) 0L else sourceBytes * 4

    /** What importing a file of [sourceBytes] needs: the copy, and about as much again for the pages drawn from it. */
    fun importNeed(sourceBytes: Long): Long = if (sourceBytes < 0) 0L else sourceBytes * 2
}
