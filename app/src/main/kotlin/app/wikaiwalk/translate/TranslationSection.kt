package app.wikaiwalk.translate

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.core.translate.Translation
import app.wikaiwalk.settings.languageName
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.Pill
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.ui.softShadow
import java.util.Locale

/** Between the language of the profile and the original. */
@Composable
fun LanguageSwitch(translation: Translation, language: String, isOriginal: Boolean, onOriginal: (Boolean) -> Unit) = Surface(shape = CircleShape, color = Brand.Bubble) {
    Row(
        Modifier.height(IntrinsicSize.Min).padding(start = 12.dp, end = 4.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_translate), contentDescription = null, Modifier.padding(end = 4.dp).size(18.dp), tint = Brand.Navy)
        val own = if (translation is Translation.Working) stringResource(R.string.translation_working) else ownNameOf(language)
        Part(own, !isOriginal) { onOriginal(false) }
        Part(stringResource(R.string.translation_original), isOriginal) { onOriginal(true) }
    }
}

@Composable
private fun Part(text: String, isChosen: Boolean, onChoose: () -> Unit) = Box(
    // The whole height can be touched, not only the white part.
    Modifier.heightIn(min = 44.dp).fillMaxHeight().clip(CircleShape).selectable(isChosen, role = Role.RadioButton, onClick = onChoose).padding(vertical = 4.dp),
    contentAlignment = Alignment.Center,
) {
    Surface(
        (if (isChosen) Modifier.softShadow(3.dp) else Modifier).fillMaxHeight(),
        shape = CircleShape,
        color = if (isChosen) Color.White else Color.Transparent,
        contentColor = if (isChosen) Brand.Navy else Brand.SecondText,
    ) {
        Box(Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) { Text(text, maxLines = 1, style = MaterialTheme.typography.titleSmall) }
    }
}

/** As the people who speak it write it, for example "Deutsch". */
private fun ownNameOf(language: String): String =
    Locale.forLanguageTag(language).let { locale -> locale.getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) } }

/** Tells the screen reader which voice it needs. */
@Composable
fun TextIn(language: String, text: String) = Text(text, style = LocalTextStyle.current.copy(localeList = LocaleList(language)))

/** Why the original is there and not the translation, or that Google has translated it. */
@Composable
fun TranslationNotes(
    translation: Translation,
    isOriginal: Boolean,
    isArticle: Boolean,
    /** While the story is told in another language. */
    voice: String?,
    onRetry: () -> Unit,
    onOpenGoogle: () -> Unit,
) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    val from = languageName(translation.from)
    if (isOriginal) {
        SmallText(
            listOfNotNull(
                stringResource(if (isArticle) R.string.translation_original_from else R.string.translation_original_in, from),
                voice?.let { stringResource(R.string.translation_voice, languageName(it)) },
            ).joinToString(" "),
        )
    } else if (translation is Translation.Done) {
        TranslatedByGoogle(translation.from, isArticle, onOpenGoogle)
    }
    if (voice != null) return@Column
    when (translation) {
        is Translation.Done -> Unit
        is Translation.Working -> if (translation.isLoading) SmallText(stringResource(R.string.translation_loading, from))
        is Translation.Impossible -> SmallText(stringResource(R.string.translation_impossible, from))
        is Translation.NeedsLoading -> {
            SmallText(stringResource(R.string.translation_needs_loading, translation.megabytes))
            Pill(stringResource(R.string.translation_load), onRetry, color = Brand.Yellow)
        }
        is Translation.Failed -> {
            SmallText(stringResource(R.string.translation_failed))
            Pill(stringResource(R.string.translation_retry), onRetry)
        }
    }
}

/** Google wants its badge next to every translation, unchanged and with a link. The words above it name it for TalkBack. */
@Composable
fun TranslatedByGoogle(from: String, isArticle: Boolean, onOpenGoogle: () -> Unit) = Column(
    Modifier.clickable(role = Role.Button, onClick = onOpenGoogle).padding(vertical = 4.dp),
    Arrangement.spacedBy(6.dp),
) {
    SmallText(stringResource(if (isArticle) R.string.translation_from else R.string.translation_in, languageName(from)))
    Image(painterResource(R.drawable.google_translate_badge), contentDescription = null, Modifier.size(176.dp, 16.dp))
}
