package com.example.scanpro.imaging

import android.graphics.Bitmap
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceGray
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.zip.Deflater

/**
 * A black-and-white page as a 1-bit, losslessly compressed picture for the PDF (F604), the way office scanners store
 * them. The B&W filter gives pure black and white, yet the page went into the PDF as a JPEG: about twelve times larger
 * on the bench (740 KB against 54 KB for a 1556 x 2200 text page at High) and with JPEG's ringing round every letter.
 * Only pages that really are two-tone take this path ([pack] says no to anything with colour or grey tones, such as
 * a B&W page with a blue signature on it); every other page keeps the JPEG path unchanged.
 */
internal object BilevelPdfImage {
    /** File name ending of a packed page in the export's scratch folder. */
    const val EXTENSION = "g1"

    /** A channel difference above this is colour, not JPEG noise on a grey pixel. */
    private const val MAX_CHROMA = 24

    /** Pixels between these are neither black nor white; a two-tone page has almost none after its JPEG round trip. */
    private const val DARK = 64
    private const val LIGHT = 191
    private const val MAX_MIDTONE_SHARE = 0.01

    /**
     * [bitmap] as deflated 1-bit rows (1 = white, as PDF's DeviceGray reads a 1-bit sample), or null when it is not a
     * two-tone picture. Reads the bitmap a band of rows at a time, so it needs no second full-size copy.
     */
    fun pack(bitmap: Bitmap): ByteArray? {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return null
        val rowBytes = (w + 7) / 8
        val bits = ByteArray(rowBytes * h)
        val band = 64
        val px = IntArray(w * band)
        var midtones = 0L
        var y = 0
        while (y < h) {
            val rows = minOf(band, h - y)
            bitmap.getPixels(px, 0, w, 0, y, w, rows)
            for (r in 0 until rows) {
                val base = (y + r) * rowBytes
                val offset = r * w
                for (x in 0 until w) {
                    val p = px[offset + x]
                    val red = p shr 16 and 0xFF
                    val green = p shr 8 and 0xFF
                    val blue = p and 0xFF
                    if (kotlin.math.abs(red - green) > MAX_CHROMA || kotlin.math.abs(green - blue) > MAX_CHROMA) return null
                    if (green in DARK..LIGHT) midtones++
                    if (green >= 128) bits[base + (x shr 3)] = (bits[base + (x shr 3)].toInt() or (0x80 shr (x and 7))).toByte()
                }
            }
            y += rows
        }
        if (midtones > MAX_MIDTONE_SHARE * w.toLong() * h) return null
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION)
        return try {
            deflater.setInput(bits)
            deflater.finish()
            val out = ByteArrayOutputStream(bits.size / 6 + 1024)
            val chunk = ByteArray(64 * 1024)
            while (!deflater.finished()) out.write(chunk, 0, deflater.deflate(chunk))
            out.toByteArray()
        } finally {
            deflater.end()
        }
    }

    /** Saves a packed page: its size, then the deflated rows. */
    fun save(file: File, width: Int, height: Int, deflated: ByteArray) {
        DataOutputStream(file.outputStream().buffered()).use { out ->
            out.writeInt(width)
            out.writeInt(height)
            out.write(deflated)
        }
    }

    /** The picture [save] wrote, for [doc]: 1 bit a pixel, grey, Flate. */
    fun load(doc: PDDocument, file: File): PDImageXObject =
        DataInputStream(file.inputStream().buffered()).use { input ->
            val width = input.readInt()
            val height = input.readInt()
            PDImageXObject(doc, input, COSName.FLATE_DECODE, width, height, 1, PDDeviceGray.INSTANCE)
        }
}
