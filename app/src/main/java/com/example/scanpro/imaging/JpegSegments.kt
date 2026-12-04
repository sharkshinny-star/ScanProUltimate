package com.example.scanpro.imaging

import java.io.ByteArrayOutputStream

/**
 * Finds and drops the segments of a JPEG that carry personal details (C04): APP1 (Exif with camera, date and GPS,
 * and an XMP packet), APP13 (Photoshop and IPTC captions) and COM (comments). The picture itself is copied byte for
 * byte; the JFIF header (APP0), the colour profile (APP2) and Adobe's colour-transform marker (APP14, needed for CMYK
 * files) stay, so the picture looks the same.
 */
internal object JpegSegments {
    private const val MARKER = 0xFF
    private const val SOI = 0xD8
    private const val SOS = 0xDA
    private const val EOI = 0xD9
    private const val APP1 = 0xE1
    private const val APP13 = 0xED
    private const val COM = 0xFE

    private fun isPersonal(marker: Int) = marker == APP1 || marker == APP13 || marker == COM

    /** True when [jpeg] starts like a JPEG and holds at least one segment [strip] would drop. */
    fun hasPersonalData(jpeg: ByteArray): Boolean = walk(jpeg) { _, _, _ -> } > 0

    /** [jpeg] without its personal segments, or the same array when it holds none (or is not a JPEG). */
    fun strip(jpeg: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(jpeg.size)
        var copiedUpTo = 0
        val dropped = walk(jpeg) { start, end, _ ->
            out.write(jpeg, copiedUpTo, start - copiedUpTo)
            copiedUpTo = end
        }
        if (dropped == 0) return jpeg
        out.write(jpeg, copiedUpTo, jpeg.size - copiedUpTo)
        return out.toByteArray()
    }

    /** Calls [onPersonal] with (start, end, marker) of each personal segment before the scan data; returns how many. */
    private inline fun walk(jpeg: ByteArray, onPersonal: (Int, Int, Int) -> Unit): Int {
        if (jpeg.size < 4 || jpeg[0].toInt() and 0xFF != MARKER || jpeg[1].toInt() and 0xFF != SOI) return 0
        var pos = 2
        var count = 0
        while (pos + 4 <= jpeg.size) {
            if (jpeg[pos].toInt() and 0xFF != MARKER) return count
            val marker = jpeg[pos + 1].toInt() and 0xFF
            // Fill bytes, and markers that stand alone (no length): skip one byte at a time.
            if (marker == MARKER) { pos++; continue }
            if (marker == SOS || marker == EOI) return count
            val length = ((jpeg[pos + 2].toInt() and 0xFF) shl 8) or (jpeg[pos + 3].toInt() and 0xFF)
            val end = pos + 2 + length
            if (length < 2 || end > jpeg.size) return count
            if (isPersonal(marker)) { onPersonal(pos, end, marker); count++ }
            pos = end
        }
        return count
    }
}
