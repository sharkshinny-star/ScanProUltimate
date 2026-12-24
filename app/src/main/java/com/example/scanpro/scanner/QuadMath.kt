package com.example.scanpro.scanner

import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint

internal fun quadCorners(crop: CropQuad) = listOf(crop.topLeft, crop.topRight, crop.bottomRight, crop.bottomLeft)

/**
 * Maps a crop outline onto the image after it is turned a quarter turn; corners keep their reading order and
 * each bent edge keeps its bend, moving to the side it now faces.
 */
internal fun rotateQuad(crop: CropQuad, clockwise: Boolean): CropQuad {
    fun cw(p: NormalizedPoint) = NormalizedPoint(1f - p.y, p.x)
    fun ccw(p: NormalizedPoint) = NormalizedPoint(p.y, 1f - p.x)
    // Bends are offsets, so they turn without the shift that positions need.
    fun cwBow(b: NormalizedPoint?) = b?.let { NormalizedPoint(-it.y, it.x) }
    fun ccwBow(b: NormalizedPoint?) = b?.let { NormalizedPoint(it.y, -it.x) }
    return if (clockwise) {
        CropQuad(
            cw(crop.bottomLeft), cw(crop.topLeft), cw(crop.topRight), cw(crop.bottomRight),
            topBow = cwBow(crop.leftBow), bottomBow = cwBow(crop.rightBow),
            leftBow = cwBow(crop.bottomBow), rightBow = cwBow(crop.topBow), asSeen = crop.asSeen
        )
    } else {
        CropQuad(
            ccw(crop.topRight), ccw(crop.bottomRight), ccw(crop.bottomLeft), ccw(crop.topLeft),
            topBow = ccwBow(crop.rightBow), bottomBow = ccwBow(crop.leftBow),
            leftBow = ccwBow(crop.topBow), rightBow = ccwBow(crop.bottomBow), asSeen = crop.asSeen
        )
    }
}

/**
 * Moves the edge between corners [a] and [b] by ([dx], [dy]) as one piece. The move is cut short where either end
 * would leave the image, so the edge keeps its length and angle instead of folding against the border. Ends that
 * are already outside (an outline saved by an older build) are never pushed further out.
 */
internal fun translateEdge(a: NormalizedPoint, b: NormalizedPoint, dx: Float, dy: Float): Pair<NormalizedPoint, NormalizedPoint> {
    fun limit(delta: Float, p: Float, q: Float): Float {
        val low = minOf(0f, -minOf(p, q))
        val high = maxOf(0f, 1f - maxOf(p, q))
        return if (delta.isNaN()) 0f else delta.coerceIn(low, high)
    }
    val mx = limit(dx, a.x, b.x)
    val my = limit(dy, a.y, b.y)
    return NormalizedPoint(a.x + mx, a.y + my) to NormalizedPoint(b.x + mx, b.y + my)
}

/** [crop] after [turns] quarter turns clockwise (negative: counter-clockwise); see [rotateQuad]. */
internal fun turnQuad(crop: CropQuad, turns: Int): CropQuad {
    var turned = crop
    repeat(((turns % 4) + 4) % 4) { turned = rotateQuad(turned, clockwise = true) }
    return turned
}

private fun bows(q: CropQuad) = listOf(q.topBow, q.bottomBow, q.leftBow, q.rightBow)

/**
 * "key|8 corner values" for a straight outline, plus 8 bend values when any edge is bent, plus "|s" when the outline
 * is cut as seen ([CropQuad.asSeen], F794), so turning the phone or a process restore keeps the shape it was cut in.
 */
internal fun encodeQuads(map: Map<String, CropQuad>): List<String> = map.map { (key, q) ->
    val corners = quadCorners(q).joinToString(",") { "${it.x},${it.y}" }
    val text = if (!q.isCurved) "$key|$corners"
    else "$key|$corners," + bows(q).joinToString(",") { "${it?.x ?: 0f},${it?.y ?: 0f}" }
    if (q.asSeen) "$text|$AS_SEEN_MARK" else text
}

private const val AS_SEEN_MARK = "s"

/** Reads one [encodeQuads] entry; strings saved before the as-seen marker existed come back with asSeen = false. */
internal fun decodeQuad(text: String): Pair<String, CropQuad>? = runCatching {
    val asSeen = text.endsWith("|$AS_SEEN_MARK")
    val body = if (asSeen) text.removeSuffix("|$AS_SEEN_MARK") else text
    // Values never hold "|", so the last one ends the key, whatever the key (a page URI) contains.
    require('|' in body)
    val key = body.substringBeforeLast('|')
    val n = body.substringAfterLast('|').split(",").map { it.toFloat() }
    fun bow(i: Int) = if (n.size >= 16 && (n[i] != 0f || n[i + 1] != 0f)) NormalizedPoint(n[i], n[i + 1]) else null
    key to CropQuad(
        NormalizedPoint(n[0], n[1]), NormalizedPoint(n[2], n[3]),
        NormalizedPoint(n[4], n[5]), NormalizedPoint(n[6], n[7]),
        topBow = bow(8), bottomBow = bow(10), leftBow = bow(12), rightBow = bow(14), asSeen = asSeen
    )
}.getOrNull()
