package app.wikaiwalk.photo

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.core.photo.Photo
import app.wikaiwalk.settings.SubScreen
import app.wikaiwalk.sound.lengthText
import app.wikaiwalk.ui.BigButton
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.CheckCard
import app.wikaiwalk.ui.GuideFace
import app.wikaiwalk.ui.InfoBox
import app.wikaiwalk.ui.Message
import app.wikaiwalk.ui.MessageAction
import app.wikaiwalk.ui.Pill
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.ui.Tick
import app.wikaiwalk.ui.TitledSheet
import app.wikaiwalk.walk.PhotoRow
import app.wikaiwalk.walk.Picture

class PictureActions(/** Null for none. */ val onChoose: (Photo?) -> Unit, val onCamera: () -> Unit, val onGallery: () -> Unit, val onClose: () -> Unit)

/** Asks for a picture, also when there is none of this place yet. */
@Composable
fun PictureSheet(wish: PlaceWish, photos: List<Photo>, thumbnail: suspend (Photo) -> ShownPhoto, actions: PictureActions) = TitledSheet(stringResource(R.string.place_card_picture), actions.onClose) {
    if (photos.isEmpty()) {
        SmallText(stringResource(R.string.place_card_no_photo))
        BigButton(stringResource(R.string.place_card_take), actions.onCamera, Modifier.fillMaxWidth().padding(top = 6.dp), Brand.Yellow, Brand.Navy, icon = R.drawable.ic_camera)
        BigButton(stringResource(R.string.place_card_choose), actions.onGallery, Modifier.fillMaxWidth(), Brand.BlueSoft, Brand.BlueText, icon = R.drawable.ic_photos)
    } else {
        SmallText(pluralStringResource(R.plurals.place_card_photos, photos.size, photos.size))
        var chosenId by rememberSaveable { mutableStateOf((wish.photo ?: photos.first()).id) }
        val chosen = photos.firstOrNull { it.id == chosenId } ?: photos.first()
        PhotoRow(photos, thumbnail) { photo, shown ->
            val isChosen = photo.id == chosen.id
            Box {
                Picture(
                    photo, shown,
                    Modifier.then(if (isChosen) Modifier.border(3.dp, Brand.Blue, MaterialTheme.shapes.small) else Modifier).selectable(isChosen, role = Role.RadioButton) { chosenId = photo.id },
                )
                Tick(isChosen, Modifier.align(Alignment.TopEnd).padding(5.dp), Color.White, Brand.FieldBorder)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(stringResource(R.string.place_card_take), actions.onCamera, color = Brand.BlueSoft)
            Pill(stringResource(R.string.place_card_choose), actions.onGallery, color = Brand.BlueSoft)
        }
        if (chosen.sound != null) InfoBox(R.drawable.ic_voice, stringResource(R.string.place_card_sound), stringResource(R.string.place_card_sound_text), Brand.Card, Brand.Navy)
        BigButton(stringResource(R.string.place_card_use), { actions.onChoose(chosen) }, Modifier.fillMaxWidth().padding(top = 6.dp), Brand.Yellow, Brand.Navy, icon = R.drawable.ic_check)
    }
    TextButton({ actions.onChoose(null) }, Modifier.align(Alignment.CenterHorizontally)) { Text(stringResource(R.string.place_card_without), style = MaterialTheme.typography.titleSmall) }
}

/** A voice needs a while, so the user sees how far it is and can stop it. */
@Composable
fun MakingSheet(making: Making, onCancel: () -> Unit) = TitledSheet(stringResource(R.string.place_card_making), onCancel, isBusy = true) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(GuideFace.Calm.picture), contentDescription = null, Modifier.size(64.dp))
        Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
            SmallText(stringResource(if (making is Making.Voice) R.string.place_card_making_voice else R.string.place_card_making_video))
            val part = when (making) {
                is Making.Voice -> if (making.of == 0) 0f else (making.part - 1f) / making.of
                is Making.Video -> making.percent / 100f
            }
            LinearProgressIndicator({ part }, Modifier.fillMaxWidth().height(8.dp).clip(CircleShape), color = Brand.Blue, trackColor = Brand.Track, drawStopIndicator = {})
            SmallText(
                when (making) {
                    is Making.Voice -> if (making.of == 0) "" else stringResource(R.string.place_card_part, making.part, making.of)
                    is Making.Video -> stringResource(R.string.place_card_percent, making.percent)
                },
            )
        }
    }
    BigButton(stringResource(R.string.cancel), onCancel, Modifier.fillMaxWidth().padding(top = 6.dp), Brand.Bubble, Brand.Navy)
}

class PlaceCardState(
    val card: Bitmap?,
    val hasFailed: Boolean,
    /** The [card] shows what the user wishes now. */
    val isReady: Boolean,
    val hasLostVoice: Boolean,
    val isPlaying: Boolean,
    /** The length of the story, once it is known. */
    val seconds: Int?,
)

class PlaceCardActions(
    val onPicture: () -> Unit,
    val onStory: (Boolean) -> Unit,
    /** To what will be sent, or stops it. */
    val onListen: () -> Unit,
    /** To the place, for the first time. Null when that isn't possible now. */
    val onListenNow: (() -> Unit)?,
    val onSend: () -> Unit,
    val onAgain: () -> Unit,
    val onClose: () -> Unit,
)

/** Shows what is sent. */
@Composable
fun PlaceCardScreen(wish: PlaceWish, name: String, state: PlaceCardState, actions: PlaceCardActions) = SubScreen(
    stringResource(R.string.tour_card_title), actions.onClose, icon = null,
    footer = {
        BigButton(
            stringResource(if (state.isReady || state.hasFailed) R.string.share else R.string.photos_preparing), actions.onSend, Modifier.fillMaxWidth(), Brand.Yellow, Brand.Navy,
            enabled = state.isReady, icon = R.drawable.ic_share,
        )
    },
) {
    SmallText(stringResource(if (wish.photo == null) R.string.place_card_text_now else R.string.place_card_text))
    if (state.hasFailed) Message(stringResource(R.string.postcard_failed_title), stringResource(R.string.place_card_failed), MessageAction(stringResource(R.string.area_try_again), actions.onAgain))
    if (state.hasLostVoice) Message(
        stringResource(R.string.place_card_no_voice_title), stringResource(R.string.place_card_no_voice),
        MessageAction(stringResource(R.string.area_try_again), actions.onSend), MessageAction(stringResource(R.string.place_card_as_picture)) { actions.onStory(false) },
    )
    Box(Modifier.fillMaxWidth().background(Brand.Bubble, MaterialTheme.shapes.medium).padding(12.dp).heightIn(min = 200.dp), Alignment.Center) {
        if (state.card != null) Image(remember(state.card) { state.card.asImageBitmap() }, stringResource(R.string.postcard_of, name), Modifier.fillMaxWidth().widthIn(max = 520.dp), contentScale = ContentScale.FillWidth)
        else if (!state.hasFailed) SmallText(stringResource(R.string.tour_card_drawing))
    }
    Surface(actions.onPicture, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = Color.White, contentColor = Brand.Text, border = BorderStroke(1.dp, Brand.Line)) {
        Row(Modifier.padding(14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_photos), contentDescription = null, Modifier.size(24.dp), tint = Brand.Navy)
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.place_card_left), style = MaterialTheme.typography.titleSmall)
                SmallText(stringResource(if (wish.photo == null) R.string.place_card_left_guide else R.string.place_card_left_photo))
            }
            Icon(painterResource(R.drawable.ic_next), contentDescription = null, Modifier.size(20.dp), tint = Brand.Navy)
        }
    }
    if (wish.story == null) Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = Brand.Card) {
        Column(Modifier.padding(14.dp), Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(GuideFace.Calm.picture), contentDescription = null, Modifier.size(44.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.place_card_first), style = MaterialTheme.typography.titleSmall)
                    SmallText(stringResource(if (wish.isFromOther) R.string.place_card_first_other else R.string.place_card_first_text))
                }
            }
            actions.onListenNow?.let { Pill(stringResource(R.string.place_card_listen_now), it, color = Brand.BlueSoft) }
        }
    } else CheckCard(
        stringResource(R.string.place_card_tells), listOfNotNull(state.seconds?.let(::lengthText), stringResource(R.string.place_card_tells_text)).joinToString(". "), wish.hasStory,
        below = {
            if (wish.hasStory) Pill(stringResource(if (state.isPlaying) R.string.place_card_stop else R.string.place_card_listen), actions.onListen, Modifier.padding(start = 14.dp, end = 14.dp, bottom = 8.dp), color = Color.White)
        },
        onPick = actions.onStory,
    )
    InfoBox(
        R.drawable.ic_share, stringResource(if (wish.told == null) R.string.place_card_image else R.string.place_card_video),
        stringResource(if (wish.place.isOnlyName) R.string.place_card_links_name else if (wish.place.article.facts == null) R.string.place_card_links_wikipedia else R.string.place_card_links_map),
        Brand.Card, Brand.Navy,
    )
}
