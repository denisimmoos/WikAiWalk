package app.wikaiwalk.photo

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.wikaiwalk.WikAiWalkApplication
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.translate.Translation
import app.wikaiwalk.core.translate.Translations
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.WikiException
import app.wikaiwalk.core.wiki.WikipediaClient
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** The beginning of a Wikipedia article about an object. */
data class ObjectText(
    val article: Article,
    /** Null while Wikipedia is asked, and also when [isFailed]. */
    val introduction: String? = null,
    val isFailed: Boolean = false,
    /** Null when it is in the user's language already. */
    val translation: Translation? = null,
    /** The user wants the text as it was written. */
    val wantsOriginal: Boolean = false,
)

/** What the card of an object says before its story is told. It is free. */
class ObjectViewModel(private val wikipedia: WikipediaClient, private val settings: SettingsKeeper, private val translations: Translations) : ViewModel() {
    var text by mutableStateOf<ObjectText?>(null)
        private set
    private var loading: Job? = null

    /** The same one again tries again what has failed, or what was translated into another language. */
    fun show(article: Article) {
        val before = text?.takeIf { it.article.key == article.key }
        if (before?.introduction != null) return translate()
        if (before != null && !before.isFailed) return
        loading?.cancel()
        text = ObjectText(article)
        loading = viewModelScope.launch {
            val introduction = try {
                wikipedia.card(settings.effective.value, article).first().introduction
            } catch (_: WikiException) {
                null
            }
            text = text?.copy(introduction = introduction, isFailed = introduction == null)
            translateNow(mayUseMobileData = false)
        }
    }

    /** Only a tap of the user may load a language with mobile data. */
    fun translate(mayUseMobileData: Boolean = false) {
        loading?.cancel()
        loading = viewModelScope.launch { translateNow(mayUseMobileData) }
    }

    private suspend fun translateNow(mayUseMobileData: Boolean) {
        val now = text ?: return
        text = now.copy(translation = null)
        translations.translate(now.introduction ?: return, now.article.language, mayUseMobileData) { text = text?.copy(translation = it) }
    }

    fun showOriginal(isWanted: Boolean) {
        text = text?.copy(wantsOriginal = isWanted)
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as WikAiWalkApplication
                ObjectViewModel(app.wikipedia, app.settings, app.translations)
            }
        }
    }
}
