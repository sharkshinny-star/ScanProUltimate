package com.example.scanpro.feature.tools.image

import android.content.Context
import android.net.Uri
import com.example.scanpro.imaging.PdfAddImageTools.Mark
import java.io.File
import java.util.UUID
import org.json.JSONObject

/**
 * A stamp or picture set up in Image or stamp and not added to the page yet, as kept with unfinished Edit PDF work. The
 * [pictureUri] is a copy in the work's own folder ([copyInto]): the picker's own address stops working once the app closes.
 */
internal data class MarkSetup(
    val kind: MarkKind, val preset: Int, val custom: String, val withDate: Boolean, val colour: Int, val outline: Boolean,
    val tilt: Boolean, val pictureUri: Uri?, val opacity: Float, val pagesMode: String, val range: String, val pose: MarkPose,
    val border: Mark.Border = Mark.Border()
) {
    fun encode(): String = JSONObject()
        .put("picture", kind == MarkKind.PICTURE).put("kind", kind.name).put("preset", preset).put("custom", custom).put("date", withDate).put("colour", colour)
        .put("outline", outline).put("tilt", tilt).put("uri", pictureUri?.toString().orEmpty()).put("opacity", opacity.toDouble())
        .put("pages", pagesMode).put("range", range)
        .put("x", pose.centreX.toDouble()).put("y", pose.centreY.toDouble()).put("width", pose.width.toDouble()).put("turn", pose.rotation.toDouble())
        .put("lineColour", border.colour).put("line", border.thicknessPt.toDouble()).put("inset", border.insetPt.toDouble()).put("double", border.double)
        .toString()

    companion object {
        /** Null when [json] cannot be read; a picture whose copy is gone is left out. */
        fun decode(json: String): MarkSetup? = runCatching {
            val o = JSONObject(json)
            fun number(key: String) = o.getDouble(key).toFloat()
            MarkSetup(
                // Kept before page borders came: only whether it was a picture.
                MarkKind.entries.firstOrNull { it.name == o.optString("kind") } ?: if (o.getBoolean("picture")) MarkKind.PICTURE else MarkKind.STAMP, o.getInt("preset"), o.getString("custom"), o.getBoolean("date"), o.getInt("colour"),
                o.getBoolean("outline"), o.getBoolean("tilt"),
                o.getString("uri").takeIf { it.isNotEmpty() }?.let(Uri::parse)?.takeIf { it.scheme != "file" || File(it.path.orEmpty()).isFile },
                number("opacity"), o.getString("pages"), o.getString("range"), MarkPose(number("x"), number("y"), number("width"), number("turn")),
                if (o.has("line")) Mark.Border(o.getInt("lineColour"), number("line"), number("inset"), o.getBoolean("double")) else Mark.Border()
            )
        }.getOrNull()

        /** A copy of [picked] in [folder], or [picked] itself when it cannot be copied. Call it off the main thread. */
        fun copyInto(folder: File, picked: Uri, context: Context): Uri {
            val copy = File(folder, "mark_${UUID.randomUUID()}")
            return runCatching {
                folder.mkdirs()
                context.contentResolver.openInputStream(picked)!!.use { input -> copy.outputStream().use { input.copyTo(it) } }
                Uri.fromFile(copy)
            }.getOrElse { copy.delete(); picked }
        }
    }
}
