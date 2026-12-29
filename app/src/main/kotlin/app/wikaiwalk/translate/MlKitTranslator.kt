package app.wikaiwalk.translate

import android.util.Log
import app.wikaiwalk.core.translate.Translator
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import com.google.mlkit.nl.translate.Translator as Client

/** Google's ML Kit. The text stays on the phone, and only the languages are loaded. English is always there. */
class MlKitTranslator : Translator {
    /** Each one takes a lot of memory, so there are only a few. */
    private val clients = object : LinkedHashMap<Pair<String, String>, Client>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<Pair<String, String>, Client>): Boolean =
            (size > MAX_CLIENTS).also { if (it) eldest.value.close() }
    }

    override suspend fun missing(from: String, to: String): Int? {
        val languages = listOf(known(from) ?: return null, known(to) ?: return null) - TranslateLanguage.ENGLISH
        return languages.distinct().count { language ->
            result("look for $language") { RemoteModelManager.getInstance().isModelDownloaded(TranslateRemoteModel.Builder(language).build()) } != true
        }
    }

    override suspend fun load(from: String, to: String): Boolean {
        val client = client(from, to) ?: return false
        // Whether mobile data may be used was decided before. The answer itself is empty.
        result("load $from and $to") { client.downloadModelIfNeeded(DownloadConditions.Builder().build()).continueWith { it.isSuccessful } }
        return missing(from, to) == 0
    }

    override suspend fun translate(text: String, from: String, to: String): String? {
        val client = client(from, to) ?: return null
        return result("translate from $from to $to") { client.translate(text) }?.takeIf { it.isNotBlank() }
    }

    private fun known(language: String) = TranslateLanguage.fromLanguageTag(language.substringBefore('-'))

    private fun client(from: String, to: String): Client? {
        val source = known(from) ?: return null
        val target = known(to) ?: return null
        return try {
            synchronized(clients) {
                clients[source to target] ?: Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(source).setTargetLanguage(target).build())
                    .also { clients[source to target] = it }
            }
        } catch (e: RuntimeException) {
            Log.w(TAG, "The translator doesn't start", e)
            null
        } catch (e: LinkageError) {
            Log.w(TAG, "The translator isn't made for this phone", e)
            null
        }
    }

    private suspend fun <T : Any> result(what: String, start: () -> Task<T>): T? = suspendCancellableCoroutine { waiting ->
        fun failed(e: Throwable) {
            Log.w(TAG, "Can't $what", e)
            if (waiting.isActive) waiting.resume(null)
        }
        try {
            start()
                .addOnSuccessListener { if (waiting.isActive) waiting.resume(it) }
                .addOnFailureListener { failed(it) }
                .addOnCanceledListener { if (waiting.isActive) waiting.resume(null) }
        } catch (e: RuntimeException) {
            failed(e)
        } catch (e: LinkageError) {
            failed(e) // The translator is only in the app for phones with 64 bits.
        }
    }

    private companion object {
        const val TAG = "MlKitTranslator"
        const val MAX_CLIENTS = 2
    }
}
