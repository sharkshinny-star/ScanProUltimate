package com.example.scanpro.intelligence

/**
 * The language a text is plainly written in, or null when it is not plain (F1024). Translate PDF asks this before it starts: the
 * translator's own language check comes with a part that may not be on the phone yet, and only runs once every page is read.
 * A null costs nothing: the translator still checks.
 */
object LanguageGuess {
    private val scripts = listOf(
        0x0C00..0x0C7F to "te", 0x0C80..0x0CFF to "kn", 0x0B80..0x0BFF to "ta", 0x0A80..0x0AFF to "gu", 0x0980..0x09FF to "bn",
        0x0E00..0x0E7F to "th", 0xAC00..0xD7A3 to "ko", 0x3040..0x30FF to "ja", 0x0900..0x097F to "hi"
    )

    /** Small words that every page of writing has, and that the other languages here do not share. */
    private val smallWords = mapOf(
        "en" to "the of and is are was were with that this for from have has be by not you your which will can",
        "fr" to "le les des et est une dans pour que qui sur avec pas vous nous sont aux cette du au",
        "es" to "el los las y es una por para que con del se su como más está son al pero",
        "de" to "der die das und ist nicht ein eine mit für auf den dem von zu sich werden wird auch",
        "it" to "il gli di che è una per con non sono della del nel alla anche più si dei",
        "pt" to "os as um uma para com não que do da dos das em são mais pelo foi ao",
        "nl" to "de het een en van is niet met voor op zijn aan dat deze wordt ook naar bij"
    ).mapValues { (_, words) -> words.split(' ').toSet() }

    private val marathi = setOf("आहे", "आणि", "आहेत", "नाही", "किंवा", "झाले", "करण्यात")
    private val hindi = setOf("है", "और", "हैं", "के", "में", "का", "की", "को", "से")

    fun of(text: String): String? {
        val letters = text.count { it.isLetter() }
        if (letters < 60) return null
        val (script, share) = scripts.map { (range, tag) -> tag to text.count { it.code in range && it.isLetter() } }.maxBy { it.second }
        if (share * 10 >= letters * 8) return if (script == "hi") devanagari(text) else script
        if (text.count { it.isLetter() && it.code < 0x250 } * 10 < letters * 9) return null
        val words = wordsOf(text)
        if (words.size < 25) return null
        val hits = smallWords.map { (tag, small) -> tag to words.count { it in small } }.sortedByDescending { it.second }
        val (best, count) = hits[0]
        // Forms and bills have few small words, so a tenth is enough, but no other language may come near.
        return best.takeIf { count * 10 >= words.size && count >= hits[1].second * 2 }
    }

    private fun devanagari(text: String): String? {
        val words = wordsOf(text)
        val mr = words.count { it in marathi }; val hi = words.count { it in hindi }
        return when {
            hi >= 3 && hi >= mr * 3 -> "hi"
            mr >= 3 && mr >= hi * 3 -> "mr"
            else -> null
        }
    }

    private fun wordsOf(text: String) = text.lowercase().split(Regex("[^\\p{L}\\p{M}]+")).filter { it.isNotEmpty() }
}
