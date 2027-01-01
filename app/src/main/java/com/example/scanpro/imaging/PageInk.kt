package com.example.scanpro.imaging

import android.graphics.Bitmap
import com.tom_roush.pdfbox.contentstream.PDFStreamEngine
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.contentstream.operator.OperatorProcessor
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.cos.COSObject
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.function.PDFunction
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDColor
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDColorSpace
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceGray
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceRGB
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDGraphicsState
import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.IdentityHashMap
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * The colours of a PDF page as the page shows them, and as it writes them (F978).
 *
 * PDFBox for Android knows grey and RGB only. The colours of a print shop's PDF (CMYK, spot colours, ICC profiles) read as
 * something else there: white as black, cyan as red, a spot colour not at all. A changed line came back in that wrong colour.
 * [listen] makes a reader of a page see the right one, and [Inks] writes new words in the page's own ink for it.
 */
internal object PageInk {
    /** [reader] is told every colour the page sets, in any colour space. To be asked before it reads. */
    fun listen(reader: PDFStreamEngine) {
        val spaces = Spaces()
        for (lines in listOf(false, true)) {
            fun on(operator: String, colour: (List<COSBase>, PDResources?, PDColorSpace) -> PDColor?) =
                reader.addOperator(Setter(if (lines) operator.uppercase() else operator, lines, colour))
            on("g") { amounts, _, _ -> colourIn(PDDeviceGray.INSTANCE, amounts) }
            on("rg") { amounts, _, _ -> colourIn(PDDeviceRGB.INSTANCE, amounts) }
            on("k") { amounts, _, _ -> colourIn(CMYK, amounts) }
            on("cs") { name, resources, _ -> spaces.of(name.firstOrNull(), resources).initialColor }
            on("sc") { amounts, _, space -> colourIn(space, amounts) }
            on("scn") { amounts, _, space -> colourIn(space, amounts) }
        }
    }

    /** One of a page's colours: what it looks like on white paper ([rgb], 0xRRGGBB), and what the page writes for it. */
    data class Ink(val rgb: Int, val space: PDColorSpace, val amounts: List<Float>, val opacity: Float)

    /** The colour that is being filled with, or with [lines] the one lines are drawn in. What is behind it shows through a see-through one: white, as nearly always. */
    fun of(state: PDGraphicsState, lines: Boolean = false): Ink {
        val colour = if (lines) state.strokingColor else state.nonStrokingColor
        val opacity = (if (lines) state.alphaConstant else state.nonStrokeAlphaConstant).toFloat().coerceIn(0f, 1f)
        // A pattern has no colour of its own: words filled with one are taken for black, as before.
        if (colour.isPattern || colour.colorSpace == null) return Ink(0, PDDeviceRGB.INSTANCE, listOf(0f, 0f, 0f), opacity)
        val full = runCatching { colour.toRGB() and 0xFFFFFF }.getOrDefault(0)
        fun seen(shift: Int) = (((full shr shift) and 0xFF) * opacity + 255f * (1f - opacity)).roundToInt() shl shift
        return Ink(if (opacity == 1f) full else seen(16) or seen(8) or seen(0), colour.colorSpace, colour.components.toList(), opacity)
    }

    /** The inks a page's words are in, each counted by its letters: of two that look alike the one more words are in is written. */
    class Inks(used: Map<Ink, Int> = emptyMap()) {
        private val own = HashMap<Int, Ink>()
        private val states = HashMap<Float, PDExtendedGraphicsState>()

        init { for ((ink, _) in used.entries.sortedBy { it.value }) own[ink.rgb] = ink }

        /**
         * What [stream] fills next on [page], or with [lines] the lines it draws, is [rgb] (0xRRGGBB): in the page's own ink where
         * it has one of that colour. To be called with the graphics state saved: a see-through ink stays so until it is restored.
         */
        fun use(stream: PDPageContentStream, page: PDPage, rgb: Int, lines: Boolean = false) {
            own[rgb and 0xFFFFFF]?.let { return use(stream, page, it, lines) }
            plain(stream, rgb, lines)
        }

        /** The same for [ink], one of the page's own. */
        fun use(stream: PDPageContentStream, page: PDPage, ink: Ink, lines: Boolean = false) {
            val written = runCatching { ink.command(page, lines) }.getOrNull() ?: return plain(stream, ink.rgb, lines)
            @Suppress("DEPRECATION") stream.appendRawCommands(written)
            if (ink.opacity < 1f) stream.setGraphicsStateParameters(states.getOrPut(ink.opacity) {
                PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = ink.opacity; strokingAlphaConstant = ink.opacity }
            })
        }

        private fun Ink.command(page: PDPage, lines: Boolean): String {
            val numbers = amounts.joinToString(" ", transform = ::number)
            fun operator(name: String) = if (lines) name.uppercase() else name
            return when (space) {
                PDDeviceGray.INSTANCE -> "$numbers ${operator("g")}\n"
                PDDeviceRGB.INSTANCE -> "$numbers ${operator("rg")}\n"
                CMYK -> "$numbers ${operator("k")}\n"
                else -> {
                    val name = ByteArrayOutputStream().also { page.resources.add(space).writePDF(it) }.toString("US-ASCII")
                    "$name ${operator("cs")} $numbers ${operator("scn")}\n"
                }
            }
        }
    }

    /** What [stream] fills next, or with [lines] the lines it draws, is [rgb] (0xRRGGBB), whatever the page's own inks are. */
    fun plain(stream: PDPageContentStream, rgb: Int, lines: Boolean = false) {
        val numbers = listOf(16, 8, 0).joinToString(" ") { number(((rgb shr it) and 0xFF) / 255f) }
        // Written out whole: PDFBox leaves the colour space out where it thinks that it is set already, and it does not see these.
        @Suppress("DEPRECATION") stream.appendRawCommands("$numbers ${if (lines) "RG" else "rg"}\n")
    }

    private fun number(value: Float): String = BigDecimal(value.toDouble()).setScale(5, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

    private class Setter(private val operator: String, private val lines: Boolean, private val colour: (List<COSBase>, PDResources?, PDColorSpace) -> PDColor?) : OperatorProcessor() {
        override fun getName(): String = operator

        override fun process(operator: Operator, operands: MutableList<COSBase>) {
            val state = context.graphicsState
            val space = (if (lines) state.strokingColorSpace else state.nonStrokingColorSpace) ?: PDDeviceGray.INSTANCE
            val set = runCatching { colour(operands, context.resources, space) }.getOrNull() ?: return
            if (lines) { state.strokingColorSpace = set.colorSpace; state.strokingColor = set }
            else { state.nonStrokingColorSpace = set.colorSpace; state.nonStrokingColor = set }
        }
    }

    /** [amounts] of [space], or the pattern they name; null when there are too few. */
    private fun colourIn(space: PDColorSpace, amounts: List<COSBase>): PDColor? {
        val pattern = amounts.lastOrNull() is COSName
        if (!pattern && (amounts.size < space.numberOfComponents || amounts.any { it !is COSNumber })) return null
        return PDColor(COSArray().apply { addAll(amounts) }, if (pattern) PATTERN else space)
    }

    /** A colour space that PDFBox does not know: how many amounts it has, those it starts with, and what they look like (red, green, blue). */
    private class Space(private val item: COSBase, private val first: FloatArray, private val look: (FloatArray) -> FloatArray) : PDColorSpace() {
        override fun getName(): String = "Own"
        override fun getNumberOfComponents(): Int = first.size
        override fun getDefaultDecode(bitsPerComponent: Int): FloatArray = FloatArray(first.size * 2) { (it % 2).toFloat() }
        override fun getInitialColor(): PDColor = PDColor(first, this)
        override fun toRGB(value: FloatArray): FloatArray = look(value.copyOf(first.size)).let { rgb -> FloatArray(3) { rgb[it].coerceIn(0f, 1f) } }
        override fun toRGBImage(raster: Bitmap): Bitmap = raster
        override fun getCOSObject(): COSBase = item
    }

    private val CMYK: PDColorSpace = Space(COSName.getPDFName("DeviceCMYK"), floatArrayOf(0f, 0f, 0f, 1f), ::printed)
    private val PATTERN: PDColorSpace = Space(COSName.PATTERN, FloatArray(0)) { FloatArray(3) }

    /** The colour spaces a page names, each looked at once. */
    private class Spaces {
        private val known = IdentityHashMap<COSBase, PDColorSpace>()

        fun of(name: COSBase?, resources: PDResources?): PDColorSpace {
            device(name)?.let { return it }
            val item = (resources?.cosObject?.getDictionaryObject(COSName.COLORSPACE) as? COSDictionary)?.getItem(name as? COSName) ?: return PDDeviceGray.INSTANCE
            return known.getOrPut(item) { runCatching { read(item, 0) }.getOrNull() ?: PDDeviceGray.INSTANCE }
        }

        private fun device(name: COSBase?): PDColorSpace? = when ((name as? COSName)?.name) {
            "DeviceGray", "CalGray", "G" -> PDDeviceGray.INSTANCE
            "DeviceRGB", "CalRGB", "RGB" -> PDDeviceRGB.INSTANCE
            "DeviceCMYK", "CMYK" -> CMYK
            "Pattern" -> PATTERN
            else -> null
        }

        /** The colour space that [item] describes; null when it cannot be read. */
        private fun read(item: COSBase?, depth: Int): PDColorSpace? {
            val base = (item as? COSObject)?.`object` ?: item
            device(base)?.let { return it }
            val parts = (base as? COSArray)?.takeIf { it.size() > 0 && depth < 4 } ?: return null
            if (parts.size() == 1) return read(parts.get(0), depth + 1)
            return when ((parts.getObject(0) as? COSName)?.name) {
                "CalGray" -> Space(item!!, FloatArray(1), ::grey)
                "CalRGB" -> Space(item!!, FloatArray(3)) { it }
                "Lab" -> Space(item!!, FloatArray(3), ::lab)
                "ICCBased" -> when ((parts.getObject(1) as? COSStream)?.getInt(COSName.N)) {
                    1 -> Space(item!!, FloatArray(1), ::grey)
                    3 -> Space(item!!, FloatArray(3)) { it }
                    4 -> Space(item!!, FloatArray(4), ::printed)
                    else -> null
                }
                // One or more spot inks, with the function that says which mix of another space looks like them.
                "Separation", "DeviceN" -> {
                    val other = read(parts.get(2), depth + 1) ?: return null
                    val mix = PDFunction.create(parts.getObject(3))
                    val inks = (parts.getObject(1) as? COSArray)?.size() ?: 1
                    Space(item!!, FloatArray(inks) { 1f }) { other.toRGB(mix.eval(it)) }
                }
                "Indexed" -> {
                    val other = read(parts.get(1), depth + 1) ?: return null
                    val n = other.numberOfComponents
                    val table = when (val t = parts.getObject(3)) {
                        is COSString -> t.bytes
                        is COSStream -> t.createInputStream().use { it.readBytes() }
                        else -> return null
                    }
                    Space(item!!, FloatArray(1)) { at ->
                        val from = at[0].toInt().coerceIn(0, table.size / n - 1) * n
                        other.toRGB(FloatArray(n) { (table[from + it].toInt() and 0xFF) / 255f })
                    }
                }
                "Pattern" -> PATTERN
                else -> null
            }
        }
    }

    private fun grey(amounts: FloatArray): FloatArray = FloatArray(3) { amounts[0] }

    /** Lightness and two colour axes, seen in daylight. */
    private fun lab(amounts: FloatArray): FloatArray {
        val m = (amounts[0] + 16f) / 116f
        fun part(v: Float) = if (v >= 6f / 29f) v * v * v else 108f / 841f * (v - 4f / 29f)
        val x = 0.9505f * part(m + amounts[1] / 500f)
        val y = part(m)
        val z = 1.089f * part(m - amounts[2] / 200f)
        fun shown(v: Float) = if (v <= 0.0031308f) v * 12.92f else 1.055f * v.toDouble().pow(1 / 2.4).toFloat() - 0.055f
        return floatArrayOf(shown(3.2406f * x - 1.5372f * y - 0.4986f * z), shown(-0.9689f * x + 1.8758f * y + 0.0415f * z), shown(0.0557f * x - 0.204f * y + 1.057f * z))
    }

    /** Cyan, magenta, yellow and black as the pictures of a page show them: [SHOWN], and evenly in between. */
    private fun printed(inks: FloatArray): FloatArray {
        val out = FloatArray(3)
        for (corner in 0 until 16) {
            var weight = 1f
            var at = 0
            for (i in 0 until 4) {
                val amount = inks[i].coerceIn(0f, 1f) * 2f
                val low = minOf(amount.toInt(), 1)
                val high = (corner shr i) and 1
                weight *= if (high == 1) amount - low else 1f - (amount - low)
                at = at * 3 + low + high
            }
            if (weight > 0f) for (c in 0 until 3) out[c] += weight * ((SHOWN[at] shr (16 - 8 * c)) and 0xFF) / 255f
        }
        return out
    }

    /**
     * What none, half and all of each ink looks like (black changes fastest, then yellow, magenta and cyan), measured on the
     * engine Android draws PDF pages with: the full inks and white exactly, the half ones to fit those in between best.
     */
    private val SHOWN: IntArray by lazy {
        ("ffffff96979b231f20fff5a09a9260242306fff1019c8f05191a00f2a2c0905d762b0210f59979915c48220200f59725915a03210300ed028c900555" +
            "150000ea205a8d032e1c0000ee1d238d08041700005ccdf4387c94001c2a7bc79a43796000160989c34648761f0019008b80ba545076020010937f7a" +
            "574f4a020001987d3d584d1500010092308e5c01560300079331605c09340300009636355a0e0c02000000aeef006d9300042400a79b006960000f0b" +
            "00a54f006a2d0004000072ba004273000015076f7c00424c0000010a6f4500411f0001002e309211085c000001393864130e37000000363539151113" +
            "000000")
            .chunked(6) { it.toString().toInt(16) }.toIntArray()
    }
}
