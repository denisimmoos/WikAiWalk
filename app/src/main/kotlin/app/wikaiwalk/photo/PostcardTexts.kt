package app.wikaiwalk.photo

import android.net.Uri
import app.wikaiwalk.core.photo.Photo
import app.wikaiwalk.core.photo.PostcardPlan
import app.wikaiwalk.core.photo.Spot
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.translate.Translation
import app.wikaiwalk.core.translate.Translations
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.WikiException
import app.wikaiwalk.core.wiki.WikipediaClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** What stands below the photo. */
data class PostcardText(
    val title: String,
    /** Null without internet, or when nobody has written anything about it. */
    val about: String? = null,
    val source: TextSource? = null,
    val isTranslated: Boolean = false,
    val moment: Moment = Moment(),
)

/** It must be named, because its licence asks for that. */
enum class TextSource { Wikipedia, OpenStreetMap }

/** A picture that waits to be sent. */
data class ReadyPostcard(val address: Uri, val title: String, val mapLink: String?, /** The one on it. */ val photo: Photo)

/** "Port of San Sebastián, Spain", unless the name says it already or nobody knows the [country]. */
internal fun withCountry(title: String, country: String?): String =
    if (country == null || title.contains(country, ignoreCase = true)) title else "$title, $country"

/** Finds the first sentences about each place, in the language of the user where that is possible without asking. */
class PostcardTexts(
    private val wikipedia: WikipediaClient,
    private val settings: SettingsKeeper,
    private val translations: Translations,
    /** The name of the country there. */
    private val countryAt: (Spot) -> String?,
) {
    /** Never fails. What takes too long is left out, so that the user doesn't wait for a description. */
    suspend fun of(plans: List<PostcardPlan>): List<Pair<PostcardPlan, PostcardText>> {
        val found = mutableMapOf<PostcardPlan, PostcardText>()
        withTimeoutOrNull(LONGEST_WAIT_MILLIS) { for (plan in plans) found[plan] = textOf(plan) }
        return plans.map { plan -> plan to (found[plan] ?: PostcardText(plan.title, plan.note)).let { text -> text.copy(title = withCountry(text.title, plan.country), moment = Moment(degrees = settings.user.value.global.degrees)) } }
    }

    private suspend fun withCountry(title: String, at: Spot?): String = withCountry(title, at?.let { withContext(Dispatchers.Default) { countryAt(it) } })

    private suspend fun textOf(plan: PostcardPlan): PostcardText {
        val article = plan.article ?: return PostcardText(plan.title, plan.note)
        val original = introductionOf(article)?.takeUnless { it.trimEnd('.').let { text -> text == plan.title || text == article.title } } ?: return PostcardText(plan.title, plan.note)
        val source = if (article.facts == null) TextSource.Wikipedia else TextSource.OpenStreetMap
        var translated: String? = null
        // It is on the phone already, or on Wi-Fi. Mobile data for it would need a question.
        withTimeoutOrNull(LONGEST_TRANSLATION_MILLIS) {
            translations.translate(original, article.language) { if (it is Translation.Done) translated = it.text }
        }
        return PostcardText(plan.title, translated ?: original, source, isTranslated = translated != null)
    }

    private suspend fun introductionOf(article: Article): String? = try {
        wikipedia.card(settings.effective.value, article).first().introduction?.ifBlank { null }
    } catch (_: WikiException) {
        null
    }

    private companion object {
        const val LONGEST_WAIT_MILLIS = 15_000L
        const val LONGEST_TRANSLATION_MILLIS = 5_000L
    }
}
