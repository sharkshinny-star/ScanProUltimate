package com.example.scanpro.a11y

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R132: every string used as a contentDescription exists in all six locales (the default and hi, kn, ml, ta, te), so a
 * screen reader never falls back to English or reads a missing name. Read from the source and the string files.
 */
class ContentDescriptionLocalesTest {
    private val locales = listOf("values", "values-hi", "values-kn", "values-ml", "values-ta", "values-te")

    private fun namesIn(folder: String): Set<String> {
        val dir = File("src/main/res/$folder")
        val names = HashSet<String>()
        dir.listFiles { f -> f.name.startsWith("strings") && f.name.endsWith(".xml") }?.forEach { file ->
            Regex("<string name=\"([^\"]+)\"").findAll(file.readText()).forEach { names += it.groupValues[1] }
            Regex("<plurals name=\"([^\"]+)\"").findAll(file.readText()).forEach { names += it.groupValues[1] }
        }
        return names
    }

    @Test fun everyContentDescriptionStringIsTranslated() {
        val used = HashMap<String, String>()
        File("src/main/java").walkTopDown().filter { it.extension == "kt" }.forEach { file ->
            val text = file.readText()
            // contentDescription = ...R.string.name... on one statement (up to the end of the line or the next argument).
            Regex("contentDescription\\s*=\\s*[^\\n]*?R\\.string\\.([A-Za-z0-9_]+)").findAll(text).forEach {
                used.putIfAbsent(it.groupValues[1], file.name)
            }
        }
        assertTrue("the scan found the contentDescription strings (${used.size})", used.size > 50)
        val missing = ArrayList<String>()
        for (locale in locales) {
            val have = namesIn(locale)
            used.forEach { (name, file) -> if (name !in have) missing += "$name (used in $file) is missing from $locale" }
        }
        assertTrue("${missing.size} contentDescription strings are not in every locale:\n" + missing.joinToString("\n"), missing.isEmpty())
    }
}
