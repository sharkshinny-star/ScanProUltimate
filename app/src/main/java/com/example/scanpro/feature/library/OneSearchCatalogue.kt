package com.example.scanpro.feature.library

import android.content.Context
import android.content.res.Resources
import com.example.scanpro.R
import com.example.scanpro.feature.settings.settingSearchIndex
import com.example.scanpro.feature.tools.TOOL_KEYWORDS
import com.example.scanpro.feature.tools.TOOL_SECTIONS
import com.example.scanpro.feature.tools.VIEWER_TOOL

/**
 * The tools and the settings rows the one box can find, in the language of [resources]: every tool the Tools tab's own
 * search knows (with the same plain-language keywords, so "join" finds Merge and "password" finds Protect) and every
 * settings row Settings' own search knows. Read from those two catalogues each time; nothing is stored.
 */
internal fun buildSearchCatalogue(context: Context, resources: Resources): SearchCatalogue {
    val tools = (TOOL_SECTIONS.flatMap { section -> section.tools.map { it to section.title } } + (VIEWER_TOOL to R.string.tools_section_convert))
        .distinctBy { it.first.id }
        .map { (tool, sectionTitle) ->
            val title = resources.getString(tool.title)
            val section = resources.getString(sectionTitle)
            SearchToolEntry(
                id = tool.id, title = title, section = section,
                name = title.lowercase() + " " + resources.getString(tool.label).lowercase(),
                rest = section.lowercase() + " " + TOOL_KEYWORDS[tool.id].orEmpty()
            )
        }
    val settings = settingSearchIndex(context, resources).map { SearchSettingEntry(it.title, it.subtitle, it.section, it.page?.name.orEmpty()) }
    return SearchCatalogue(tools, settings)
}
