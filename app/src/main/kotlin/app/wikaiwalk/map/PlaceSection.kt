package app.wikaiwalk.map

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import app.wikaiwalk.PanelFold
import app.wikaiwalk.R
import app.wikaiwalk.ai.problemText
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.places.TappedState
import app.wikaiwalk.core.search.FactsState
import app.wikaiwalk.core.search.MapsLink
import app.wikaiwalk.core.search.WebLink
import app.wikaiwalk.core.sights.CountrySite
import app.wikaiwalk.core.translate.Translation
import app.wikaiwalk.core.voice.of
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.PlaceCard
import app.wikaiwalk.search.Bubbles
import app.wikaiwalk.search.Summary
import app.wikaiwalk.settings.SettingsRow
import app.wikaiwalk.translate.LanguageSwitch
import app.wikaiwalk.translate.TextIn
import app.wikaiwalk.translate.TranslationNotes
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.FloatingPill
import app.wikaiwalk.ui.GuideFace
import app.wikaiwalk.ui.LimitedFont
import app.wikaiwalk.ui.OnHold
import app.wikaiwalk.ui.Pill
import app.wikaiwalk.ui.RoundButton
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.ui.StarButton
import app.wikaiwalk.ui.name
import app.wikaiwalk.ui.softShadow
import app.wikaiwalk.voice.readingStyle
import app.wikaiwalk.wiki.whereabouts
import kotlin.math.min

/**
 * The picture of the chosen place, with the way back to the list and the ways out to other apps. It fills its
 * frame, so its edges are cut off. A tap shows all of it, and the frame never becomes higher than the panel.
 * Holding it fills the whole screen with it.
 */
@Composable
private fun PlaceHeader(
    image: ImageBitmap?,
    name: String?,
    isWithoutImage: Boolean,
    isLow: Boolean,
    onBack: () -> Unit,
    onOpenMaps: () -> Unit,
    link: WebLink?,
    onOpenLink: (String) -> Unit,
    fold: PanelFold,
    onUnfold: () -> Unit,
    onHoldImage: () -> Unit = {},
    /** Null while nobody knows which place it is. */
    onShare: (() -> Unit)? = null,
    /** Next to the way back, while the name with its star is folded away. */
    star: (@Composable () -> Unit)? = null,
) = Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp)) {
    var wantsWhole by rememberSaveable(name, isLow) { mutableStateOf(false) }
    val isWhole = wantsWhole && !fold.isFolded
    val links: @Composable (Modifier) -> Unit = { modifier ->
        Row(modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 6.dp), Arrangement.spacedBy(4.dp), Alignment.Bottom) {
            onShare?.let { RoundButton(R.drawable.ic_share, stringResource(R.string.place_share, name.orEmpty()), it, iconColor = Brand.Navy, isRaised = true, size = 42.dp) }
            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)) {
                // Google knows hours, photos and reviews. It works at once, also when nobody knows what is there.
                FloatingPill(R.drawable.ic_google_maps, stringResource(R.string.link_google_maps), onOpenMaps)
                link?.let {
                    FloatingPill(R.drawable.ic_website, stringResource(if (it.isWebsite) R.string.link_website else R.string.link_search), { onOpenLink(it.url) })
                }
            }
        }
    }
    Box(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(Brand.Bubble)) {
        if (image != null) {
            val size = if (isWhole) {
                val screen = LocalWindowInfo.current.containerDpSize
                val highest = screen.height * if (screen.width > screen.height) 0.75f else 0.4f
                Modifier.align(Alignment.Center).fillMaxWidth().heightIn(max = highest)
            } else {
                Modifier.matchParentSize()
            }
            Image(
                image,
                name,
                size.combinedClickable(
                    onClickLabel = stringResource(if (fold.isFolded) R.string.panel_unfold else if (isWhole) R.string.map_image_less else R.string.map_image_whole),
                    onLongClickLabel = stringResource(R.string.map_image_full),
                    onLongClick = onHoldImage,
                ) {
                    if (fold.isFolded) onUnfold() else wantsWhole = !wantsWhole
                },
                contentScale = if (isWhole) ContentScale.Fit else ContentScale.Crop,
            )
        }
        if (isWithoutImage && !fold.isFolded) {
            Text(
                stringResource(R.string.map_no_image),
                Modifier.padding(start = 66.dp, top = 22.dp, end = 12.dp, bottom = 60.dp),
                color = Brand.SecondText,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Row(Modifier.padding(8.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
            RoundButton(R.drawable.ic_back, stringResource(R.string.back), onBack, iconColor = Brand.Navy, isRaised = true)
            if (fold.isFolded) {
                star?.let { Surface(Modifier.softShadow(), shape = CircleShape, color = Color.White) { it() } }
                if (image == null && name != null) {
                    Text(name, Modifier.padding(start = 6.dp), overflow = TextOverflow.Ellipsis, maxLines = 1, style = MaterialTheme.typography.titleSmall)
                }
            }
        }
        if (!isWhole || image == null) {
            val open = if (isLow || isWithoutImage) FOLDED_HEIGHT else 210.dp
            val height = Modifier.layout { links, limits ->
                val least = lerp(FOLDED_HEIGHT, open, fold.open()).roundToPx()
                val placeable = links.measure(limits.copy(minHeight = least))
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            }
            Box(Modifier.fillMaxWidth().then(height).padding(top = 56.dp), Alignment.BottomEnd) { links(Modifier) }
        }
    }
    // Here they hide nothing of the picture.
    if (isWhole && image != null) links(Modifier.align(Alignment.End).padding(top = 8.dp))
}

private val FOLDED_HEIGHT = 120.dp

/** Everything below the picture. */
@Composable
private fun Texts(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), Arrangement.spacedBy(10.dp), content = content)

/** What a tap on the map has found where there is no pin. */
@Composable
fun TappedSection(state: TappedState, onChoose: (Place) -> Unit, onOpenMaps: (MapsLink) -> Unit, onOpenSettings: () -> Unit, onClose: () -> Unit, fold: PanelFold, onUnfold: () -> Unit) {
    PlaceHeader(
        image = null,
        name = state.point.name ?: stringResource(R.string.tapped_title),
        isWithoutImage = false,
        isLow = true,
        onBack = onClose,
        onOpenMaps = { onOpenMaps(MapsLink.of(state.point.latitude, state.point.longitude, state.point.name)) },
        link = null,
        onOpenLink = {},
        fold = fold,
        onUnfold = onUnfold,
    )
    if (fold.isFolded) return
    Texts {
        Text(state.point.name ?: stringResource(R.string.tapped_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        when (state) {
            is TappedState.Asking -> Text(stringResource(R.string.tapped_asking))
            is TappedState.TooFar -> Text(stringResource(R.string.tapped_too_far))
            is TappedState.Nothing -> Text(stringResource(R.string.tapped_nothing))
            is TappedState.Found -> for (place in state.places) {
                Surface({ onChoose(place) }, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = Brand.Card) {
                    Text(
                        listOfNotNull(place.article.title, place.sight?.kind).joinToString(" · "),
                        Modifier.padding(16.dp),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
            is TappedState.Failed -> if (state.problem == AiProblem.NoKey) {
                Text(stringResource(R.string.tapped_no_key))
                Pill(stringResource(R.string.hours_add_key), onOpenSettings)
            } else {
                Text(stringResource(R.string.tapped_failed) + " " + problemText(state.problem, state.detail, AiService.Geoapify))
            }
        }
    }
}

/** What the user can do on the card of a place. Listen and Ask are the big buttons next to it. */
class PlaceActions(
    val onOpenArticle: (Article) -> Unit,
    val onOpenLink: (String) -> Unit,
    val onOpenMaps: () -> Unit,
    /** Reads the summary from the internet. */
    val onListen: (Article) -> Unit,
    /** Null when the internet search is on. */
    val onSwitchOnSearch: (() -> Unit)?,
    /** The profile has its own "no", so the global switch would change nothing. */
    val isSearchOffInProfile: Boolean,
    val onOpenSettings: (SettingsRow) -> Unit,
    val onBack: () -> Unit,
    /** Shows it on the full screen. */
    val onHoldImage: () -> Unit,
    val onStar: (Boolean) -> Unit,
    /** As a postcard. */
    /** Null for what has no postcard. */
    val onShare: (() -> Unit)?,
    val onOriginal: (Boolean) -> Unit,
    /** The user has asked for it, so it may use mobile data. */
    val onTranslate: () -> Unit,
) {
    fun openGoogleTranslate() = onOpenLink("https://translate.google.com")
}

/** The chosen place: picture, name, distance, bubbles, and below them the text. */
@Composable
fun PlaceSection(
    state: CardState,
    /** With the distance of now. */
    place: Place,
    /** Null for what can't be starred. */
    isStarred: Boolean?,
    /** Null when nothing was searched. */
    facts: FactsState?,
    link: WebLink,
    actions: PlaceActions,
    /** In place of everything below the picture, while the user asks something. */
    talk: (@Composable () -> Unit)?,
    /** What went wrong with its story. */
    notices: @Composable () -> Unit,
    /** Takes the place of the introduction while it is told. */
    story: (@Composable () -> Unit)?,
    /** The language of the user. */
    language: String,
    /** The whole article in its own language, when a translation of it is read aloud. */
    original: List<String>,
    /** The plain article is read as it is, for example because the translator had no language yet. */
    isToldInOriginal: Boolean,
    fold: PanelFold,
    onUnfold: () -> Unit,
    /** The photos of the user. */
    photos: @Composable () -> Unit = {},
    /** About the automatic tour. */
    hint: String? = null,
    /** The panel is high, for reading. */
    isLarge: Boolean = false,
) {
    val article = place.article
    val translation = state.translation
    // Without a translation there is only the original, but a story is in the user's language anyway.
    val isOriginal = translation != null && (if (story == null) state.wantsOriginal || translation !is Translation.Done else state.wantsOriginal || isToldInOriginal)
    PlaceHeader(
        image = state.image,
        name = article.name(),
        isWithoutImage = state.isWithoutImage,
        isLow = talk != null,
        onBack = actions.onBack,
        onOpenMaps = actions.onOpenMaps,
        link = link,
        onOpenLink = actions.onOpenLink,
        fold = fold,
        onUnfold = onUnfold,
        onHoldImage = actions.onHoldImage,
        onShare = actions.onShare,
    ) { isStarred?.let { StarButton(it, article.name(), actions.onStar, Modifier.size(44.dp)) } }
    if (fold.isFolded) return
    Texts {
        if (talk != null) {
            talk()
            return@Texts
        }
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(article.name(), Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                // Its picture ends where the text ends.
                isStarred?.let { StarButton(it, article.name(), actions.onStar, Modifier.offset(x = 10.dp)) }
            }
            // The switch moves to its own line when there is no room.
            FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
                SmallText(if (article.isVoyage) CountrySite.Wikivoyage.title else listOfNotNull(whereabouts(place).ifEmpty { null }, place.sight?.kind).joinToString(" · "), Modifier.padding(end = 8.dp))
                if (translation != null && translation !is Translation.Impossible) {
                    LanguageSwitch(translation, language, isOriginal) { wantsOriginal ->
                        actions.onOriginal(wantsOriginal)
                        // Then the story begins again, translated.
                        if (!wantsOriginal && story != null && isToldInOriginal && translation is Translation.Done) actions.onListen(article)
                    }
                }
            }
        }
        hint?.let { Text(it, color = Brand.BlueText, style = MaterialTheme.typography.titleSmall) }
        notices()
        photos()
        Bubbles(article.key, state.hours, facts, actions.onOpenSettings) {
            when {
                story == null -> Introduction(state, article, facts, isOriginal, isLarge, actions)
                isToldInOriginal && translation != null -> {
                    story()
                    TranslationNotes(translation, isOriginal = true, article.isFromWikipedia, voice = null, actions.onTranslate, actions::openGoogleTranslate)
                }
                isOriginal -> {
                    TextIn(article.language, original.ifEmpty { listOfNotNull(state.card?.introduction) }.joinToString(" "))
                    TranslationNotes(translation, isOriginal = true, article.isFromWikipedia, voice = language, actions.onTranslate, actions::openGoogleTranslate)
                }
                else -> story()
            }
        }
    }
}

@Composable
private fun Introduction(state: CardState, article: Article, facts: FactsState?, isOriginal: Boolean, isLarge: Boolean, actions: PlaceActions) {
    val card = state.card
    val done = (state.translation as? Translation.Done)?.takeUnless { isOriginal }

    @Composable
    fun Translated(introduction: String) {
        ProvideTextStyle(if (isLarge) readingStyle() else LocalTextStyle.current) { TextIn(done?.to ?: article.language, done?.text ?: introduction) }
        state.translation?.let {
            TranslationNotes(it, isOriginal, article.isFromWikipedia, voice = null, actions.onTranslate, actions::openGoogleTranslate)
        }
    }
    if (article.facts != null) {
        if (state.isTappedPoint) {
            // The map knows this at once. The rest comes from the internet.
            state.place.sight?.let { listOfNotNull(it.address, it.town) }?.takeIf { it.isNotEmpty() }?.let { Text(it.joinToString(", ")) }
            Summary(facts, actions.isSearchOffInProfile, actions.onSwitchOnSearch) { actions.onListen(article) }
        } else {
            // A small sight, with the little that OpenStreetMap knows about it.
            card?.introduction?.let { Translated(it) }
            Pill(stringResource(R.string.listen), { actions.onListen(article) }, color = Brand.Yellow)
        }
        Text(stringResource(R.string.guide_text))
        if (state.isTappedPoint) SmallText(stringResource(R.string.tapped_source))
    } else {
        when {
            state.isFailed -> Text(stringResource(R.string.map_no_card))
            card == null -> SmallText(stringResource(R.string.nearby_searching))
            card.introduction == null -> Text(stringResource(R.string.map_no_card))
            else -> Translated(card.introduction.orEmpty())
        }
    }
    Row(
        Modifier.heightIn(min = 40.dp).clickable(role = Role.Button) { actions.onOpenArticle(article) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(if (article.isVoyage) R.string.read_voyage else if (article.facts == null) R.string.read else R.string.read_map),
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.titleSmall,
        )
    }
    if (state.image != null && card != null) {
        SmallText(imageSource(card))
    }
}

/** Every image of Wikipedia needs its author and licence next to it. */
@Composable
internal fun imageSource(card: PlaceCard) = stringResource(R.string.map_image_source, listOfNotNull(card.author, card.licence).joinToString())

/** Listen, Pause, Guide or Ask. */
@Composable
fun ActionButton(
    text: String,
    onClick: () -> Unit,
    @DrawableRes icon: Int?,
    color: Color,
    modifier: Modifier = Modifier,
    /** In place of the icon, the friendly guide. */
    isGuide: Boolean = false,
    onHold: OnHold? = null,
) = LimitedFont {
    Surface(
        modifier.softShadow(8.dp).size(72.dp).clip(CircleShape)
            .combinedClickable(role = Role.Button, onLongClickLabel = onHold?.label, onLongClick = onHold?.action, onClick = onClick),
        shape = CircleShape,
        color = color,
        contentColor = Brand.Navy,
        border = BorderStroke(4.dp, Color.White),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            when {
                isGuide -> Image(painterResource(GuideFace.Calm.picture), contentDescription = null, Modifier.size(36.dp))
                icon != null -> Icon(painterResource(icon), contentDescription = null, Modifier.size(26.dp))
                else -> CircularProgressIndicator(Modifier.size(24.dp), color = Brand.Navy, strokeWidth = 3.dp)
            }
            Text(text, maxLines = 1, style = MaterialTheme.typography.labelSmall)
        }
    }
}

/** Smaller than its neighbours, and a little higher, so that it stays away from the picture below. */
@Composable
fun CameraButton(onClick: () -> Unit, onHold: () -> Unit) = RoundButton(
    R.drawable.ic_camera, stringResource(R.string.photo_take), onClick, Modifier.softShadow(8.dp), Brand.Navy, size = 54.dp, border = 4.dp,
    onHold = OnHold(stringResource(R.string.photo_hold), onHold),
)
