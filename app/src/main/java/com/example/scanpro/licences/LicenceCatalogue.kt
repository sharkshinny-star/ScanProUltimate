package com.example.scanpro.licences

import android.content.Context
import org.json.JSONObject
import java.util.Locale

/** One library, font or native component and the full texts of its licence (F417). */
internal data class LicenceEntry(
    val id: String,
    val name: String,
    val version: String,
    val licence: String,
    val notice: String,
    val texts: List<LicenceText>
)

internal data class LicenceText(val id: String, val body: String)

/**
 * The offline licence catalogue, `assets/third_party/licence_catalog.json`, written by `tools/licence-catalog.py` from
 * `tools/licences/manifest.json`. Full texts are stored once and referenced by id. A catalogue that is missing, is not
 * schema 1, has no entries or has an entry without text is rejected whole rather than shown half-way.
 */
internal object LicenceCatalogue {
    const val ASSET = "third_party/licence_catalog.json"

    fun load(context: Context): List<LicenceEntry> =
        parse(context.assets.open(ASSET).bufferedReader(Charsets.UTF_8).use { it.readText() })

    fun parse(json: String): List<LicenceEntry> {
        val root = JSONObject(json)
        require(root.getInt("schema") == 1) { "Unsupported licence catalogue schema" }
        val textRows = root.getJSONObject("texts")
        val texts = textRows.keys().asSequence().associateWith { textRows.getString(it) }
        val rows = root.getJSONArray("entries")
        val entries = (0 until rows.length()).map { i ->
            val r = rows.getJSONObject(i)
            val ids = r.getJSONArray("texts")
            val resolved = (0 until ids.length()).map { j ->
                val id = ids.getString(j)
                LicenceText(id, requireNotNull(texts[id]) { "Missing licence text $id" })
            }
            require(resolved.isNotEmpty() && resolved.all { it.body.isNotBlank() }) { "No licence text for ${r.getString("id")}" }
            LicenceEntry(r.getString("id"), r.getString("name"), r.getString("version"), r.getString("licence"), r.optString("notice"), resolved)
        }
        require(entries.isNotEmpty()) { "Empty licence catalogue" }
        require(entries.map { it.id }.distinct().size == entries.size) { "Duplicate licence entry" }
        return entries.sortedBy { it.name.lowercase(Locale.ROOT) }
    }
}
