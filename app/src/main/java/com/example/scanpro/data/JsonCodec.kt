package com.example.scanpro.data

import com.example.scanpro.model.AnnotationType
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import com.example.scanpro.model.OcrWord
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageAnnotation
import com.example.scanpro.model.PenInk
import org.json.JSONArray
import org.json.JSONObject

object JsonCodec {
    fun encodeWords(words: List<OcrWord>): String = JSONArray().apply {
        words.forEach { w ->
            put(JSONArray().put(w.text).put(w.left.toDouble()).put(w.top.toDouble()).put(w.right.toDouble()).put(w.bottom.toDouble()))
        }
    }.toString()

    fun decodeWords(raw: String?): List<OcrWord> = runCatching {
        if (raw.isNullOrBlank()) return@runCatching emptyList()
        val array = JSONArray(raw)
        buildList {
            for (index in 0 until array.length()) {
                val item = array.getJSONArray(index)
                add(OcrWord(item.getString(0), item.getDouble(1).toFloat(), item.getDouble(2).toFloat(), item.getDouble(3).toFloat(), item.getDouble(4).toFloat()))
            }
        }
    }.getOrDefault(emptyList())

    fun encodeStringList(items: List<String>): String = JSONArray().apply {
        items.forEach { put(it) }
    }.toString()

    fun decodeStringList(raw: String?): List<String> = runCatching {
        if (raw.isNullOrBlank()) return@runCatching emptyList()
        val array = JSONArray(raw)
        buildList {
            for (index in 0 until array.length()) {
                array.optString(index).trim().takeIf { it.isNotBlank() }?.let(::add)
            }
        }
    }.getOrDefault(emptyList())

    fun encodeCrop(crop: CropQuad): String = JSONObject().apply {
        put("tl", point(crop.topLeft))
        put("tr", point(crop.topRight))
        put("br", point(crop.bottomRight))
        put("bl", point(crop.bottomLeft))
        crop.topBow?.let { put("topBow", vector(it)) }
        crop.bottomBow?.let { put("bottomBow", vector(it)) }
        crop.leftBow?.let { put("leftBow", vector(it)) }
        crop.rightBow?.let { put("rightBow", vector(it)) }
        if (!crop.asSeen) put("shape", 1)
    }.toString()

    fun decodeCrop(raw: String?): CropQuad = runCatching {
        if (raw.isNullOrBlank()) return@runCatching CropQuad.DEFAULT
        val json = JSONObject(raw)
        val crop = CropQuad(
            topLeft = decodePoint(json.getJSONObject("tl")),
            topRight = decodePoint(json.getJSONObject("tr")),
            bottomRight = decodePoint(json.getJSONObject("br")),
            bottomLeft = decodePoint(json.getJSONObject("bl")),
            topBow = json.optJSONObject("topBow")?.let(::decodeVector),
            bottomBow = json.optJSONObject("bottomBow")?.let(::decodeVector),
            leftBow = json.optJSONObject("leftBow")?.let(::decodeVector),
            rightBow = json.optJSONObject("rightBow")?.let(::decodeVector)
        )
        // Saved before pages got their real proportions: drawn as it was, or its eraser strokes and turned marks would shift.
        crop.copy(asSeen = !json.has("shape") && !crop.isIdentity())
    }.getOrDefault(CropQuad.DEFAULT)

    fun encodeAdjustments(value: PageAdjustments): String = JSONObject().apply {
        put("brightness", value.brightness.toDouble())
        put("contrast", value.contrast.toDouble())
        put("saturation", value.saturation.toDouble())
        put("shadows", value.removeShadows)
        put("fingers", value.removeFingers)
        put("enhance", value.enhance)
        if (value.penInk != PenInk.NONE) put("ink", value.penInk.name)
    }.toString()

    /**
     * A page saved before auto-enhance existed (T50) has no "enhance" key, or nothing at all: it reads as off, so pages
     * already in the library keep exactly the look they had. New pages always write the key.
     */
    fun decodeAdjustments(raw: String?): PageAdjustments = runCatching {
        if (raw.isNullOrBlank()) return@runCatching LEGACY_ADJUSTMENTS
        val json = JSONObject(raw)
        PageAdjustments(
            brightness = json.optDouble("brightness", 0.0).toFloat(),
            contrast = json.optDouble("contrast", 1.0).toFloat(),
            saturation = json.optDouble("saturation", 1.0).toFloat(),
            removeShadows = json.optBoolean("shadows", false),
            removeFingers = json.optBoolean("fingers", false),
            // An old page may hold "enhance": true; pages no longer get that pass, so it is read as off.
            enhance = false,
            penInk = runCatching { PenInk.valueOf(json.optString("ink", PenInk.NONE.name)) }.getOrDefault(PenInk.NONE)
        ).normalized()
    }.getOrDefault(LEGACY_ADJUSTMENTS)

    /** What a page saved before auto-enhance (or with unreadable adjustments) gets: untouched, enhance off. */
    private val LEGACY_ADJUSTMENTS = PageAdjustments.DEFAULT.copy(enhance = false)

    fun encodeAnnotations(items: List<PageAnnotation>): String = JSONArray().apply {
        items.forEach { annotation ->
            put(JSONObject().apply {
                put("id", annotation.id)
                put("type", annotation.type.name)
                put("x", annotation.x.toDouble())
                put("y", annotation.y.toDouble())
                put("w", annotation.width.toDouble())
                put("h", annotation.height.toDouble())
                put("rotation", annotation.rotationDegrees.toDouble())
                put("text", annotation.text)
                put("asset", annotation.assetPath)
                put("opacity", annotation.opacity.toDouble())
                put("color", annotation.color)
                annotation.background?.let { put("bg", it) }
                if (annotation.strokes.isNotEmpty()) {
                    // Each stroke as a flat [x, y, x, y, …] array: an eraser stroke can have hundreds of points.
                    put("strokes", JSONArray().apply {
                        annotation.strokes.forEach { stroke ->
                            put(JSONArray().apply { stroke.forEach { put(it.x.toDouble()); put(it.y.toDouble()) } })
                        }
                    })
                    put("brush", annotation.brushSize.toDouble())
                }
            })
        }
    }.toString()

    fun decodeAnnotations(raw: String?): List<PageAnnotation> {
        if (raw.isNullOrBlank()) return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        // Decode per item so one corrupt entry cannot drop (and later overwrite) every annotation.
        return (0 until array.length()).mapNotNull { index ->
            runCatching {
                val item = array.getJSONObject(index)
                PageAnnotation(
                    id = item.optString("id"),
                    type = runCatching { AnnotationType.valueOf(item.optString("type")) }
                        .getOrDefault(AnnotationType.TEXT),
                    x = item.optDouble("x", 0.1).toFloat(),
                    y = item.optDouble("y", 0.1).toFloat(),
                    width = item.optDouble("w", 0.3).toFloat(),
                    height = item.optDouble("h", 0.1).toFloat(),
                    rotationDegrees = item.optDouble("rotation", 0.0).toFloat(),
                    text = item.optString("text"),
                    assetPath = item.optString("asset"),
                    opacity = item.optDouble("opacity", 1.0).toFloat(),
                    color = item.optInt("color", PageAnnotation.DEFAULT_TEXT_COLOR),
                    background = if (item.has("bg")) item.optInt("bg") else null,
                    strokes = decodeStrokes(item.optJSONArray("strokes")),
                    brushSize = item.optDouble("brush", 0.0).toFloat().coerceIn(0f, MAX_BRUSH)
                )
            }.getOrNull()
        }
    }

    /** Wider than any brush offered: a brush is a share of the page width, so a tighter crop makes it a bigger share. */
    private const val MAX_BRUSH = 4f

    private fun decodeStrokes(array: JSONArray?): List<List<NormalizedPoint>> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val flat = array.optJSONArray(index) ?: return@mapNotNull null
            (0 until flat.length() / 2).map { i ->
                NormalizedPoint(flat.optDouble(2 * i, 0.0).toFloat(), flat.optDouble(2 * i + 1, 0.0).toFloat()).clamped()
            }.takeIf { it.isNotEmpty() }
        }
    }

    private fun point(point: NormalizedPoint) = JSONObject().apply {
        put("x", point.x.toDouble())
        put("y", point.y.toDouble())
    }

    // Bows are offsets, not positions, so unlike points they may be negative; they are only kept within reason.
    private fun vector(point: NormalizedPoint) = point(point)

    private fun decodeVector(json: JSONObject) = NormalizedPoint(
        x = json.optDouble("x", 0.0).toFloat().coerceIn(-0.5f, 0.5f),
        y = json.optDouble("y", 0.0).toFloat().coerceIn(-0.5f, 0.5f)
    )

    private fun decodePoint(json: JSONObject) = NormalizedPoint(
        x = json.optDouble("x", 0.0).toFloat(),
        y = json.optDouble("y", 0.0).toFloat()
    ).clamped()
}
