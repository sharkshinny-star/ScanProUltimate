package com.example.scanpro.intelligence

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslationEngineTest {

    /**
     * The `TranslateLanguage` constants of ML Kit Translate 17.0.3, read from the library's class (javap) on 2026-12-17.
     * The library is not on the unit-test classpath for the Play build, so the list is written out. Malayalam ("ml") is
     * not in it. When the library is upgraded, re-read its constants and update this set.
     */
    private val mlKitTags = setOf(
        "af", "sq", "ar", "be", "bg", "bn", "ca", "zh", "hr", "cs", "da", "nl", "en", "eo", "et", "fi", "fr", "gl", "ka",
        "de", "el", "gu", "ht", "he", "hi", "hu", "is", "id", "ga", "it", "ja", "kn", "ko", "lt", "lv", "mk", "mr", "ms",
        "mt", "no", "fa", "pl", "pt", "ro", "ru", "sk", "sl", "es", "sv", "sw", "tl", "ta", "te", "th", "tr", "uk", "ur",
        "vi", "cy"
    )

    @Test
    fun everyTargetIsALanguageMlKitCanTranslateInto() {
        val offered = TranslationEngine.commonTargets.map { it.languageTag }
        assertTrue(offered.all { it in mlKitTags })
        assertEquals(offered.size, offered.toSet().size)
    }

    @Test
    fun everyMlKitLanguageIsOffered() {
        assertEquals(mlKitTags, TranslationEngine.commonTargets.map { it.languageTag }.toSet())
    }

    @Test
    fun indianLanguagesAreOffered() {
        val offered = TranslationEngine.commonTargets.map { it.languageTag }
        listOf("hi", "ta", "te", "kn", "bn", "gu", "mr", "ur").forEach { assertTrue(it, it in offered) }
    }

    @Test
    fun labelsAreInTheDisplayLanguage() {
        val hindi = Locale.forLanguageTag("hi")
        assertEquals("English", TranslationEngine.labelFor("en", Locale.ENGLISH))
        assertEquals("Tamil", TranslationEngine.labelFor("ta", Locale.ENGLISH))
        assertNotEquals("Tamil", TranslationEngine.labelFor("ta", hindi))
        assertNotEquals("English", TranslationEngine.labelFor("en", hindi))
        assertNotEquals("Hindi", TranslationEngine.labelFor("hi", hindi))
    }

    @Test
    fun targetListKeepsPriorityLanguagesFirstAndNoDuplicates() {
        val list = TranslationEngine.targetsFor(Locale.ENGLISH).map { it.languageTag }
        assertEquals(listOf("en", "hi", "ta", "te", "kn"), list.take(5))
        assertEquals(list.size, list.toSet().size)
        assertEquals(TranslationEngine.commonTargets.size, list.size)
    }
}
