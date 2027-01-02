package app.wikaiwalk.photo

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.core.photo.Thing
import app.wikaiwalk.core.translate.Translation
import app.wikaiwalk.legal.ReportLine
import app.wikaiwalk.translate.LanguageSwitch
import app.wikaiwalk.translate.TextIn
import app.wikaiwalk.translate.TranslationNotes
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.FloatingPill
import app.wikaiwalk.ui.RoundButton
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.voice.BackToVoice
import app.wikaiwalk.voice.StoryScroll
import app.wikaiwalk.voice.rememberStoryScroll

class ObjectActions(
    val onBack: () -> Unit,
    val onWebSearch: () -> Unit,
    /** Its Wikipedia article. */
    val onRead: () -> Unit,
    val onOriginal: (Boolean) -> Unit,
    /** The user has asked for it, so it may use mobile data. */
    val onTranslate: () -> Unit,
    val onOpenGoogleTranslate: () -> Unit,
    /** Null while there is no place for reports. */
    val onReport: (() -> Unit)?,
    /** Its spot on the main map. Null when nobody knows where the photo was taken. */
    val onShowOnMap: (() -> Unit)?,
)

/** The card of an object: the user's photo, what it is, and its story. */
@Composable
fun ObjectScreen(
    photo: ShownPhoto,
    thing: Thing,
    /** Null for an object without an article. */
    text: ObjectText?,
    /** The language of the user. */
    language: String,
    actions: ObjectActions,
    /** Listen and Ask, on the edge of the photo. */
    buttons: @Composable () -> Unit,
    /** What went wrong with its story, and what is told right now. */
    notices: @Composable () -> Unit,
    /** Takes the place of the text while it is told. */
    story: (@Composable () -> Unit)?,
    /** In place of everything below the photo, while the user asks something. */
    talk: (@Composable () -> Unit)?,
    /** Doesn't scroll away. */
    footer: (@Composable () -> Unit)?,
    /** What the page scrolls. It moves along with the voice. */
    reading: StoryScroll = rememberStoryScroll(),
) = Column(Modifier.fillMaxSize().background(Color.White).safeDrawingPadding().imePadding()) {
    Box(Modifier.weight(1f)) {
        Column(Modifier.verticalScroll(reading.scroll).onPlaced { reading.content = it }.padding(bottom = 20.dp), Arrangement.spacedBy(8.dp)) {
            val height = LocalWindowInfo.current.containerDpSize.height * if (talk == null) 0.45f else 0.25f
            Box(Modifier.fillMaxWidth()) {
                Box(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 10.dp, bottom = HALF_BUTTON).height(height).clip(MaterialTheme.shapes.large).background(Brand.Bubble).leadsToMap(actions.onShowOnMap)) {
                    photo.picture?.let { Image(it, stringResource(R.string.photo_yours), Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                    if (photo.isGone) Text(stringResource(R.string.photo_gone), Modifier.align(Alignment.Center).padding(horizontal = 70.dp))
                    RoundButton(R.drawable.ic_back, stringResource(R.string.back), actions.onBack, Modifier.padding(8.dp), iconColor = Brand.Navy, isRaised = true)
                    ShowOnMap(actions.onShowOnMap)
                    FloatingPill(R.drawable.ic_website, stringResource(R.string.link_search), actions.onWebSearch, Modifier.align(Alignment.BottomStart).padding(8.dp))
                }
                Row(Modifier.align(Alignment.BottomEnd).padding(end = 14.dp), Arrangement.spacedBy(10.dp)) { buttons() }
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), Arrangement.spacedBy(10.dp)) {
                if (talk != null) {
                    talk()
                    return@Column
                }
                Column {
                    Text(thing.name, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                    objectLine(thing).takeIf { it.isNotEmpty() }?.let { SmallText(it) }
                }
                notices()
                when {
                    story != null -> story()
                    text != null -> Beginning(text, language, actions)
                    else -> {
                        if (thing.about.isNotEmpty()) Text(thing.about)
                        ReportLine(stringResource(if (thing.isNamedOnSign) R.string.object_from_sign else R.string.object_from_ai), R.string.report_story, actions.onReport)
                    }
                }
            }
        }
        BackToVoice(reading)
    }
    footer?.invoke()
}

/** How its Wikipedia article begins. */
@Composable
private fun Beginning(text: ObjectText, language: String, actions: ObjectActions) {
    val translation = text.translation
    val done = (translation as? Translation.Done)?.takeUnless { text.wantsOriginal }
    if (translation != null && translation !is Translation.Impossible) LanguageSwitch(translation, language, done == null, actions.onOriginal)
    when {
        text.isFailed -> Text(stringResource(R.string.map_no_card))
        text.introduction == null -> SmallText(stringResource(R.string.nearby_searching))
        else -> {
            TextIn(done?.to ?: text.article.language, done?.text ?: text.introduction)
            translation?.let { TranslationNotes(it, isOriginal = done == null, isArticle = true, voice = null, actions.onTranslate, actions.onOpenGoogleTranslate) }
        }
    }
    SmallText(stringResource(R.string.object_from_wikipedia))
    Row(Modifier.heightIn(min = 40.dp).clickable(role = Role.Button, onClick = actions.onRead), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.read), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
    }
}

/** The buttons stand half on the photo. */
private val HALF_BUTTON = 36.dp
