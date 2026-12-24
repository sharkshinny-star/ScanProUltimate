package com.example.scanpro.imaging.doc

import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.awt.image.ConvolveOp
import java.awt.image.Kernel
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * Print as a scanner sees it, for [DocScanStyle]'s tests: known text set in a font file at a size in pixels, drawn four
 * times larger and averaged down (so each pixel holds the ink that falls on it, as a sensor's does, whatever the
 * desktop's own font hinting), then blurred, given grain and passed through JPEG as asked.
 */
internal object ScanPrint {
    const val PAPER = 238
    const val INK = 30

    /** How a scan spoils the print: Gaussian [blur] (pixels), grain of ± [noise] levels, JPEG at [jpeg] (0 to 1; null: none). */
    data class Wear(val name: String, val blur: Float = 0f, val noise: Int = 0, val jpeg: Float? = null)

    /** The carried font [name] (a file of `res/font`, without `.ttf`). */
    fun carried(name: String): Font = font(listOf("src/main/res/font/$name.ttf", "app/src/main/res/font/$name.ttf").map(::File).first { it.exists() })

    fun font(file: File): Font = Font.createFont(Font.TRUETYPE_FONT, file)

    /** [text] in [font] at [px] pixels to the em, as a grey image with its baseline at [baseline] and half an em of paper around it. */
    fun image(font: Font, px: Int, text: String, wear: Wear = Wear("clean"), left: Int = px / 2, baseline: Int = (px * 1.1f).roundToInt(), width: Int? = null, height: Int? = null): BufferedImage {
        val big = font.deriveFont(px * 4f)
        val probe = BufferedImage(1, 1, BufferedImage.TYPE_BYTE_GRAY).createGraphics()
        val advance = probe.getFontMetrics(big).stringWidth(text) / 4
        probe.dispose()
        val w = width ?: (advance + px)
        val h = height ?: (px * 1.6f).roundToInt()
        val large = BufferedImage(w * 4, h * 4, BufferedImage.TYPE_BYTE_GRAY)
        large.createGraphics().apply {
            color = Color(PAPER, PAPER, PAPER); fillRect(0, 0, w * 4, h * 4)
            setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON)
            color = Color(INK, INK, INK); setFont(big); drawString(text, left * 4, baseline * 4)
            dispose()
        }
        val src = large.raster
        var img = BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY)
        for (y in 0 until h) for (x in 0 until w) {
            var sum = 0
            for (dy in 0 until 4) for (dx in 0 until 4) sum += src.getSample(x * 4 + dx, y * 4 + dy, 0)
            img.raster.setSample(x, y, 0, (sum + 8) / 16)
        }
        return worn(img, wear)
    }

    /** [img] after [wear]. */
    fun worn(source: BufferedImage, wear: Wear): BufferedImage {
        var img = source
        if (wear.blur > 0f) {
            val radius = (wear.blur * 3).roundToInt().coerceAtLeast(1)
            val k = FloatArray(radius * 2 + 1) { exp(-((it - radius) * (it - radius)) / (2 * wear.blur * wear.blur)) }
            val sum = k.sum()
            for (i in k.indices) k[i] /= sum
            // The paper goes on past the edge: a border of it, so the blur has something to read there.
            val padded = BufferedImage(img.width + radius * 2, img.height + radius * 2, BufferedImage.TYPE_BYTE_GRAY)
            padded.createGraphics().apply { color = Color(PAPER, PAPER, PAPER); fillRect(0, 0, padded.width, padded.height); drawImage(img, radius, radius, null); dispose() }
            val across = ConvolveOp(Kernel(k.size, 1, k), ConvolveOp.EDGE_NO_OP, null).filter(padded, null)
            val down = ConvolveOp(Kernel(1, k.size, k), ConvolveOp.EDGE_NO_OP, null).filter(across, null)
            img = down.getSubimage(radius, radius, img.width, img.height).let { part ->
                BufferedImage(part.width, part.height, BufferedImage.TYPE_BYTE_GRAY).apply { createGraphics().apply { drawImage(part, 0, 0, null); dispose() } }
            }
        }
        if (wear.noise > 0) {
            var seed = 12345L
            for (y in 0 until img.height) for (x in 0 until img.width) {
                seed = seed * 6364136223846793005L + 1442695040888963407L
                val n = ((seed ushr 33) % (wear.noise * 2 + 1)).toInt() - wear.noise
                img.raster.setSample(x, y, 0, (img.raster.getSample(x, y, 0) + n).coerceIn(0, 255))
            }
        }
        wear.jpeg?.let { q -> img = ImageIO.read(ByteArrayInputStream(jpegBytes(img, q))) }
        return img
    }

    fun jpegBytes(img: BufferedImage, quality: Float): ByteArray {
        val writer = ImageIO.getImageWritersByFormatName("jpg").next()
        val out = ByteArrayOutputStream()
        ImageIO.createImageOutputStream(out).use { ios ->
            writer.output = ios
            writer.write(null, IIOImage(img, null, null), writer.defaultWriteParam.apply { compressionMode = ImageWriteParam.MODE_EXPLICIT; compressionQuality = quality })
        }
        writer.dispose()
        return out.toByteArray()
    }

    /** [img] as one grey sample per pixel. */
    fun raster(img: BufferedImage): DocScanPatch.Raster {
        val data = ByteArray(img.width * img.height)
        val grey = img.raster.numBands == 1
        for (y in 0 until img.height) for (x in 0 until img.width) {
            data[y * img.width + x] = (if (grey) img.raster.getSample(x, y, 0) else (img.getRGB(x, y) shr 8) and 0xFF).toByte()
        }
        return DocScanPatch.Raster(img.width, img.height, 1, 8, data)
    }

    /** The look [DocScanStyle] reads from [raster], taken whole as one line of [text]; null when it measures nothing. */
    fun look(raster: DocScanPatch.Raster, text: String): DocScanStyle.Look? = measure(raster, text)?.let(DocScanStyle::judge)

    fun measure(raster: DocScanPatch.Raster, text: String): DocScanStyle.Measure? {
        val letters = DocScanStyle.letters(text) ?: return null
        val box = DocScanPatch.Box(2, 2, raster.width - 2, raster.height - 2)
        val paper = DocScanPatch.paperColour(raster, box, 2)
        val ink = DocScanPatch.inkColour(raster, box, paper) ?: return null
        return DocScanStyle.measure(raster, box, paper, ink, letters)
    }
}
