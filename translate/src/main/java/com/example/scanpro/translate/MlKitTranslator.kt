package com.example.scanpro.translate

import android.app.DownloadManager
import android.os.SystemClock
import com.example.scanpro.intelligence.LanguagePackUse
import com.example.scanpro.intelligence.PackDownloadWatch
import com.google.mlkit.common.sdkinternal.MlKitContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    override suspend fun open(sample: String, targetTag: String, onDownload: (percent: Int?) -> Unit): TranslationSession {
        userRequire(sample.isNotBlank(), R.string.err_translation_no_text)
        val identifier = LanguageIdentification.getClient()
        val use = LanguagePackUse.begin()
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
                    if (missing) onDownload(null)
                    download(translator, onDownload)
                }
            } catch (error: Throwable) {
                translator?.close()
                throw error
            }
            return Session(source, identifier, translator, use)
        } catch (error: Throwable) {
            identifier.close()
            use.close()
            throw error
        }
    }

    /** Waits for the packs of [translator], for as long as their download gets on ([PackDownloadWatch]). */
    private suspend fun download(translator: com.google.mlkit.nl.translate.Translator, onDownload: (percent: Int?) -> Unit) = coroutineScope {
        val done = translator.downloadModelIfNeeded(DownloadConditions.Builder().build())
        val service = MlKitContext.getInstance().applicationContext.getSystemService(DownloadManager::class.java)
        val watch = PackDownloadWatch(SystemClock.elapsedRealtime())
        val watching = launch {
            while (true) {
                delay(WATCH_EVERY_MS)
                val state = withContext(Dispatchers.IO) { runCatching { service?.unfinished() }.getOrNull() }
                if (watch.stuck(state?.bytes, SystemClock.elapsedRealtime())) {
                    // Taken off the phone's list, or a second try would find it there and wait for the same one again. ML Kit's
                    // packs are the only downloads this app hands to the download service.
                    withContext(Dispatchers.IO) { runCatching { state?.ids?.takeIf { it.isNotEmpty() }?.let { service?.remove(*it.toLongArray()) } } }
                    userError(R.string.err_translation_pack_stuck)
                }
                if (state != null && state.total > 0) onDownload((state.bytes * 100 / state.total).toInt().coerceIn(0, 100))
            }
        }
        done.await()
        watching.cancel()
    }

    private class Unfinished(val ids: List<Long>, val bytes: Long, val total: Long)

    /** This app's downloads that are not finished yet, together; null when there are none. */
    private fun DownloadManager.unfinished(): Unfinished? {
        val asked = DownloadManager.Query().setFilterByStatus(DownloadManager.STATUS_PENDING or DownloadManager.STATUS_PAUSED or DownloadManager.STATUS_RUNNING)
        return query(asked)?.use { rows ->
            val ids = mutableListOf<Long>()
            var bytes = 0L
            var total = 0L
            while (rows.moveToNext()) {
                ids += rows.getLong(rows.getColumnIndexOrThrow(DownloadManager.COLUMN_ID))
                bytes += rows.getLong(rows.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)).coerceAtLeast(0)
                total += rows.getLong(rows.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)).coerceAtLeast(0)
            }
            if (ids.isEmpty()) null else Unfinished(ids, bytes, total)
        }
    }

    override suspend fun packs(): List<String> =
        RemoteModelManager.getInstance().getDownloadedModels(TranslateRemoteModel::class.java).await()
            .map { it.language }.filter { it != TranslateLanguage.ENGLISH }

    override suspend fun deletePack(tag: String) {
        val language = TranslateLanguage.fromLanguageTag(tag) ?: return
        RemoteModelManager.getInstance().deleteDownloadedModel(TranslateRemoteModel.Builder(language).build()).await()
    }

    private class Session(
        override val sourceTag: String,
        private val identifier: LanguageIdentifier,
        private val translator: com.google.mlkit.nl.translate.Translator?,
        private val use: AutoCloseable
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
            use.close()
        }
    }

    private companion object {
        const val WATCH_EVERY_MS = 1_000L
    }
}
