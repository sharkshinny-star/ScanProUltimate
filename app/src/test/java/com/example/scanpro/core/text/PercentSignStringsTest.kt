package com.example.scanpro.core.text

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * "%%" becomes "%" only when a string is formatted with arguments. A string with no placeholder is shown as written, so
 * "100%%" would appear on the screen. Read straight from the string files of every language.
 */
class PercentSignStringsTest {
    private val placeholder = Regex("%(\\d+\\$)?[-#+0,(]*\\d*(\\.\\d+)?[a-zA-Z]")

    @Test fun stringsWithoutPlaceholdersDoNotDoubleThePercentSign() {
        var scanned = 0
        val wrong = ArrayList<String>()
        File("src/main/res").listFiles { f -> f.isDirectory && f.name.startsWith("values") }!!.sorted().forEach { folder ->
            folder.listFiles { f -> f.name.startsWith("strings") && f.name.endsWith(".xml") }!!.forEach { file ->
                Regex("<string name=\"([^\"]+)\"[^>]*>(.*?)</string>", RegexOption.DOT_MATCHES_ALL).findAll(file.readText()).forEach {
                    scanned++
                    val text = it.groupValues[2]
                    if ("%%" in text && !placeholder.containsMatchIn(text.replace("%%", ""))) wrong += "${folder.name}: ${it.groupValues[1]}"
                }
            }
        }
        assertTrue("the scan found the strings ($scanned)", scanned > 1000)
        assertEquals("strings that would show \"%%\" on the screen", emptyList<String>(), wrong)
    }
}
