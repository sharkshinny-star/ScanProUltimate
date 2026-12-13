package com.example.scanpro.core.speech

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.os.Bundle
import java.util.Locale

/** R154: splitting of recognised text into pieces the on-device speech engine accepts. Pure, so it is unit tested. */
object ReadAloudText {
    /** Android's limit is about 4000 characters per call ([TextToSpeech.getMaxSpeechInputLength]); stay well under it. */
    const val MAX_CHUNK = 3000

    /** Pieces of at most [max] characters, cut at a paragraph, line, sentence end or space, never mid-word unless a word is longer than [max]. */
    fun split(text: String, max: Int = MAX_CHUNK): List<String> {
        val out = mutableListOf<String>()
        var rest = text.trim()
        while (rest.isNotEmpty()) {
            if (rest.length <= max) { out += rest; break }
            val window = rest.substring(0, max)
            var cut = listOf("\n\n", "\n", ". ", "! ", "? ", "। ", " ").firstNotNullOfOrNull { sep ->
                window.lastIndexOf(sep).takeIf { it > max / 4 }?.plus(sep.length)
            } ?: max
            if (cut <= 0) cut = max
            out += rest.substring(0, cut).trim()
            rest = rest.substring(cut).trim()
        }
        return out.filter { it.isNotBlank() }
    }
}

/** R154: picks the voice language from the script of the text, so Hindi text is not read by an English voice. Pure, so it is unit tested. */
object ReadAloudLocale {
    private val byScript = mapOf(
        Character.UnicodeScript.DEVANAGARI to ("hi" to setOf("hi", "mr", "ne", "sa", "kok")),
        Character.UnicodeScript.KANNADA to ("kn" to setOf("kn")),
        Character.UnicodeScript.MALAYALAM to ("ml" to setOf("ml")),
        Character.UnicodeScript.TAMIL to ("ta" to setOf("ta")),
        Character.UnicodeScript.TELUGU to ("te" to setOf("te")),
        Character.UnicodeScript.BENGALI to ("bn" to setOf("bn", "as")),
        Character.UnicodeScript.GUJARATI to ("gu" to setOf("gu")),
        Character.UnicodeScript.GURMUKHI to ("pa" to setOf("pa")),
        Character.UnicodeScript.HANGUL to ("ko" to setOf("ko")),
        Character.UnicodeScript.ARABIC to ("ar" to setOf("ar", "fa", "ur")),
        Character.UnicodeScript.CYRILLIC to ("ru" to setOf("ru", "uk", "bg", "sr", "be", "kk", "mk")),
        Character.UnicodeScript.GREEK to ("el" to setOf("el")),
        Character.UnicodeScript.HEBREW to ("he" to setOf("he", "iw")),
        Character.UnicodeScript.THAI to ("th" to setOf("th")),
    )
    private val nonLatinLanguages = byScript.values.flatMap { it.second }.toSet() + setOf("ja", "zh")

    /** The language to speak [text] in: the phone's own locale when it already suits the dominant script, else a default for that script. */
    fun forText(text: String, phone: Locale): Locale {
        val counts = HashMap<Character.UnicodeScript, Int>()
        text.codePoints().filter { Character.isLetter(it) }.forEach { cp ->
            val script = Character.UnicodeScript.of(cp)
            counts[script] = (counts[script] ?: 0) + 1
        }
        if (counts.isEmpty()) return phone
        val kana = (counts[Character.UnicodeScript.HIRAGANA] ?: 0) + (counts[Character.UnicodeScript.KATAKANA] ?: 0)
        val han = counts[Character.UnicodeScript.HAN] ?: 0
        counts.remove(Character.UnicodeScript.HIRAGANA); counts.remove(Character.UnicodeScript.KATAKANA)
        // Japanese text mixes kana with Han; Han alone is Chinese.
        val japanese = kana > 0
        if (japanese) counts.remove(Character.UnicodeScript.HAN)
        val top = counts.maxByOrNull { it.value }
        val topCount = top?.value ?: 0
        val jaCount = if (japanese) kana + han else 0
        val phoneLang = phone.language
        if (japanese && jaCount >= topCount) return if (phoneLang == "ja") phone else Locale.JAPANESE
        top ?: return phone
        return when (top.key) {
            Character.UnicodeScript.HAN -> if (phoneLang == "zh") phone else Locale.CHINESE
            Character.UnicodeScript.LATIN, Character.UnicodeScript.COMMON -> if (phoneLang in nonLatinLanguages) Locale.ENGLISH else phone
            else -> byScript[top.key]?.let { (def, langs) -> if (phoneLang in langs) phone else Locale(def) } ?: phone
        }
    }
}

enum class ReadAloudState { IDLE, STARTING, SPEAKING, UNAVAILABLE, LANGUAGE_MISSING }

/**
 * Speaks text with the phone's own text-to-speech engine. Nothing is sent anywhere by ScanPro; a voice that needs the
 * network is avoided when an installed one exists. The engine starts only when the user asks to listen.
 */
class ReadAloudController(context: Context, private val onState: (ReadAloudState) -> Unit) {
    private val app = context.applicationContext
    private var tts: TextToSpeech? = null
    private var pending: List<String>? = null
    private var remaining = 0
    /** Bumped by every speak and stop, so the late init callback of an engine that was already stopped does nothing. */
    private var generation = 0

    fun speak(text: String, locale: Locale = Locale.getDefault()) {
        val chosen = ReadAloudLocale.forText(text, locale)
        val chunks = ReadAloudText.split(text)
        if (chunks.isEmpty()) return
        stop()
        onState(ReadAloudState.STARTING)
        pending = chunks
        val mine = ++generation
        tts = TextToSpeech(app) { status ->
            if (mine != generation) return@TextToSpeech
            val engine = tts
            if (status != TextToSpeech.SUCCESS || engine == null) { onState(ReadAloudState.UNAVAILABLE); return@TextToSpeech }
            fun missing(code: Int) = code == TextToSpeech.LANG_MISSING_DATA || code == TextToSpeech.LANG_NOT_SUPPORTED
            var language = engine.setLanguage(chosen)
            // No voice for the text's script: fall back to the phone's language, so this is never worse than before.
            if (missing(language) && chosen.language != locale.language) language = engine.setLanguage(locale)
            if (missing(language)) {
                onState(ReadAloudState.LANGUAGE_MISSING); shutdown(); return@TextToSpeech
            }
            runCatching {
                engine.voices?.firstOrNull { it.locale == engine.voice?.locale && !it.isNetworkConnectionRequired && !it.features.contains("notInstalled") }
                    ?.let { engine.voice = it }
            }
            // Privacy: never hand the text to a voice that needs the network (it would leave the device).
            if (!isOfflineVoice(runCatching { engine.voice?.isNetworkConnectionRequired }.getOrNull())) {
                onState(ReadAloudState.UNAVAILABLE); shutdown(); return@TextToSpeech
            }
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = onState(ReadAloudState.SPEAKING)
                override fun onDone(utteranceId: String?) { if (--remaining <= 0) { onState(ReadAloudState.IDLE); shutdown() } }
                @Deprecated("Required override") override fun onError(utteranceId: String?) { onState(ReadAloudState.UNAVAILABLE); shutdown() }
            })
            val list = pending ?: return@TextToSpeech
            remaining = list.size
            list.forEachIndexed { i, chunk ->
                engine.speak(chunk, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, Bundle(), "scanpro-read-$i")
            }
        }
    }

    fun stop() { generation++; if (tts != null) { shutdown(); onState(ReadAloudState.IDLE) } }

    fun shutdown() {
        pending = null
        tts?.let { runCatching { it.stop(); it.shutdown() } }
        tts = null
    }
}

/** True when the chosen voice may speak: it is known to work offline (unknown counts as offline, as before). */
internal fun isOfflineVoice(networkRequired: Boolean?): Boolean = networkRequired != true
