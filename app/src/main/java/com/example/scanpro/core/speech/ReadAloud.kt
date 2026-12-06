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

    fun speak(text: String, locale: Locale = Locale.getDefault()) {
        val chunks = ReadAloudText.split(text)
        if (chunks.isEmpty()) return
        stop()
        onState(ReadAloudState.STARTING)
        pending = chunks
        tts = TextToSpeech(app) { status ->
            val engine = tts
            if (status != TextToSpeech.SUCCESS || engine == null) { onState(ReadAloudState.UNAVAILABLE); return@TextToSpeech }
            val language = engine.setLanguage(locale)
            if (language == TextToSpeech.LANG_MISSING_DATA || language == TextToSpeech.LANG_NOT_SUPPORTED) {
                onState(ReadAloudState.LANGUAGE_MISSING); shutdown(); return@TextToSpeech
            }
            runCatching {
                engine.voices?.firstOrNull { it.locale == engine.voice?.locale && !it.isNetworkConnectionRequired && !it.features.contains("notInstalled") }
                    ?.let { engine.voice = it }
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

    fun stop() { if (tts != null) { shutdown(); onState(ReadAloudState.IDLE) } }

    fun shutdown() {
        pending = null
        tts?.let { runCatching { it.stop(); it.shutdown() } }
        tts = null
    }
}
