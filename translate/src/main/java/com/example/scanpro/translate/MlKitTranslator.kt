package com.example.scanpro.translate

import com.example.scanpro.intelligence.TranslationRules
import com.example.scanpro.intelligence.TranslationSession
import com.example.scanpro.intelligence.Translator
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentifier
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import java.util.Locale
import kotlinx.coroutines.tasks.await
import com.example.scanpro.R
import com.example.scanpro.core.text.userError
import com.example.scanpro.core.text.userRequire

/**
 * The on-device ML Kit translator. Lives in the on-demand `translate` module and is created by name from
 * [com.example.scanpro.intelligence.TranslationFeature], so keep the class name and the no-argument
 * constructor (both are also pinned in the app's ProGuard rules).
 */
@Suppress("unused")
class MlKitTranslator : Translator {

    /**
     * Finds the document's language from [sample] on the phone. The language pack is downloaded once if it is missing
     * (the only use of the network); the text itself is never uploaded.
     */
    override suspend fun open(sample: String, targetTag: String, onDownload: () -> Unit): TranslationSession {
        userRequire(sample.isNotBlank(), R.string.err_translation_no_text)
        val identifier = LanguageIdentification.getClient()
        try {
            val detected = identifier.identifyLanguage(sample.take(12000)).await()
            userRequire(detected != "und", R.string.err_translation_unknown_language)
            val source = TranslateLanguage.fromLanguageTag(detected)
                ?: userError(R.string.err_translation_language_unsupported, detected)
            val target = TranslateLanguage.fromLanguageTag(targetTag)
                ?: userError(R.string.err_translation_target_unsupported)
            val translator = if (source == target) null else Translation.getClient(
                TranslatorOptions.Builder().setSourceLanguage(source).setTargetLanguage(target).build()
            )
            try {
                if (translator != null) {
                    val manager = RemoteModelManager.getInstance()
                    val missing = listOf(source, target).filter { it != TranslateLanguage.ENGLISH }
                        .any { !manager.isModelDownloaded(TranslateRemoteModel.Builder(it).build()).await() }
                    if (missing) onDownload()
                    translator.downloadModelIfNeeded(DownloadConditions.Builder().build()).await()
                }
            } catch (error: Throwable) {
                translator?.close()
                throw error
            }
            return Session(source, identifier, translator)
        } catch (error: Throwable) {
            identifier.close()
            throw error
        }
    }

    private class Session(
        override val sourceTag: String,
        private val identifier: LanguageIdentifier,
        private val translator: com.google.mlkit.nl.translate.Translator?
    ) : TranslationSession {
        override var leftInOtherLanguages = 0
            private set
        private val locale = Locale.forLanguageTag(sourceTag)
        /** Running heads and table words come again and again. */
        private val done = HashMap<String, String>()

        override suspend fun paragraph(text: String): String {
            val engine = translator ?: return text
            if (!TranslationRules.hasWords(text)) return text
            done[text]?.let { return it }
            if (text.count { it.isLetter() } >= TranslationRules.MIN_LANGUAGE_LETTERS) {
                val own = identifier.identifyLanguage(text).await()
                if (own != "und" && TranslateLanguage.fromLanguageTag(own) != sourceTag) {
                    // This model would turn another language into nonsense: leave it readable.
                    leftInOtherLanguages++
                    return text
                }
            }
            return TranslationRules.paragraph(text, locale) { engine.translate(it).await() }.also { done[text] = it }
        }

        override fun close() {
            identifier.close()
            translator?.close()
        }
    }
}
