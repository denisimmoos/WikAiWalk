package app.wikaiwalk.photo

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.core.photo.Photo
import app.wikaiwalk.core.places.OwnNames
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.settings.NamedField
import app.wikaiwalk.sound.RecordingSheet
import app.wikaiwalk.sound.SoundChoice
import app.wikaiwalk.sound.SoundMark
import app.wikaiwalk.sound.SoundProblemSheet
import app.wikaiwalk.sound.SoundViewModel
import app.wikaiwalk.ui.BigButton
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.ChoiceCard
import app.wikaiwalk.ui.Confirmation
import app.wikaiwalk.ui.InfoBox
import app.wikaiwalk.ui.Message
import app.wikaiwalk.ui.SheetAction
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.ui.TitledSheet
import app.wikaiwalk.ui.name

/** They lie over every page. */
@Composable
fun PhotoSheets(model: PhotoViewModel, sounds: SoundViewModel, onCamera: (YourPlace?) -> Unit, onGallery: (YourPlace?) -> Unit, onSettings: () -> Unit, nameSheet: @Composable (PhotoSheet.Name) -> Unit) {
    sounds.recording?.let { RecordingSheet(it, sounds::stopAndKeep, sounds::throwAway) }
    sounds.problem?.let { SoundProblemSheet(it, onSettings, sounds::closeProblem) }
    PhotoSheet(model, sounds, onCamera, onGallery, nameSheet)
}

@Composable
private fun PhotoSheet(model: PhotoViewModel, sounds: SoundViewModel, onCamera: (YourPlace?) -> Unit, onGallery: (YourPlace?) -> Unit, nameSheet: @Composable (PhotoSheet.Name) -> Unit) = when (val sheet = model.sheet) {
    null -> Unit
    is PhotoSheet.Add -> TitledSheet(sheet.place?.let { stringResource(R.string.photo_of, it.article.name()) } ?: stringResource(R.string.photo_of_place), model::closeSheet) {
        SheetAction(R.drawable.ic_camera, stringResource(R.string.photo_take), stringResource(if (sheet.place == null) R.string.photo_take_text else R.string.photo_take_here)) { onCamera(sheet.place) }
        SheetAction(R.drawable.ic_photos, stringResource(R.string.photo_choose), stringResource(if (sheet.place == null) R.string.photo_choose_text else R.string.photo_choose_here)) { onGallery(sheet.place) }
        SmallText(stringResource(R.string.photo_private))
    }
    is PhotoSheet.Remove -> RemoveSheet(
        sheet.photos, sheet.photos.count(model::mayDelete), { model.remove(sheet.photos, it) },
        onRemoveSounds = {
            sounds.stopPlaying()
            model.removeSounds(sheet.photos)
        },
        onClose = model::closeSheet,
    )
    is PhotoSheet.RemoveSound -> Confirmation(
        stringResource(R.string.sound_remove_title), stringResource(R.string.sound_remove_text), stringResource(R.string.sound_remove),
        onYes = {
            sounds.stopPlaying()
            model.removeSounds(listOf(sheet.photo))
        },
        onNo = model::closeSheet,
    )
    is PhotoSheet.Sounds -> TitledSheet(pluralStringResource(R.plurals.photos_share, sheet.photos.size, sheet.photos.size), model::closeSheet, model.isPreparing) {
        val count = sheet.withSound.size
        SmallText(if (sheet.photos.size == 1) stringResource(R.string.sounds_one) else pluralStringResource(R.plurals.sounds_choose, count, count))
        SoundChoices(model, sounds, sheet.withSound)
        val videos = sheet.withSound.count { it.id in model.tickedSounds }
        InfoBox(R.drawable.ic_photos, mixText(sheet.photos.size - videos, videos), stringResource(if (videos == 0) R.string.sounds_none_text else R.string.sounds_video_text), Brand.Card, Brand.Navy)
        ShareButton(model, model::shareWithSounds)
    }
    is PhotoSheet.Postcards -> PostcardSheet(sheet, model, sounds)
    is PhotoSheet.Name -> nameSheet(sheet)
    is PhotoSheet.OwnName -> OwnNameSheet(sheet.photo, { model.giveName(sheet.photo, it) }, model::closeSheet)
    is PhotoSheet.Date -> PhotoDateSheet(sheet.photo, { model.giveDate(sheet.photo, it) }, model::closeSheet)
    is PhotoSheet.Problem -> TitledSheet(stringResource(sheet.title), model::closeSheet) {
        Message(stringResource(sheet.title), stringResource(sheet.text))
        BigButton(stringResource(R.string.understood), model::closeSheet, Modifier.fillMaxWidth().padding(top = 6.dp), Brand.Yellow, Brand.Navy)
    }
}

/** Nothing here needs the internet. */
@Composable
private fun OwnNameSheet(photo: Photo, onSave: (String) -> Unit, onClose: () -> Unit) {
    var name by rememberSaveable(photo.id) { mutableStateOf(photo.ownName.orEmpty()) }
    TitledSheet(stringResource(photo.nameAction), onClose) {
        NamedField(stringResource(R.string.photo_name_field), name, { name = it.take(OwnNames.LONGEST) })
        BigButton(stringResource(R.string.name_save), { onSave(name) }, Modifier.fillMaxWidth(), Brand.Yellow, Brand.Navy, enabled = name.isNotBlank())
    }
}

/** What the pencil does to a photo that nobody else knows. */
internal val Photo.nameAction get() = if (ownName == null) R.string.photo_name_give else R.string.name_change

/** Shows what will be sent, before the share menu of the phone opens. */
@Composable
private fun PostcardSheet(sheet: PhotoSheet.Postcards, model: PhotoViewModel, sounds: SoundViewModel) {
    val count = sheet.cards.size
    TitledSheet(pluralStringResource(R.plurals.postcards, count, count), model::closeSheet, model.isPreparing) {
        SmallText(stringResource(if (sheet.photos.isEmpty()) R.string.postcard_text else R.string.postcards_text))
        Box(Modifier.fillMaxWidth().background(Brand.Bubble, MaterialTheme.shapes.medium), Alignment.Center) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(12.dp), Arrangement.spacedBy(12.dp)) {
                for (card in sheet.cards) {
                    val shown by produceState(ShownPhoto(), card) { value = model.postcard(card) }
                    val label = stringResource(R.string.postcard_of, card.title)
                    Box(Modifier.width(if (count == 1) 180.dp else 150.dp).heightIn(min = 200.dp), Alignment.TopCenter) {
                        shown.picture?.let { Image(it, label, Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth) }
                        card.photo.sound?.takeIf { card.photo.id in model.tickedSounds }?.let { SoundMark(it, Modifier.align(Alignment.TopEnd).padding(10.dp)) }
                    }
                }
            }
        }
        if (sheet.withSound.isNotEmpty()) SoundChoices(model, sounds, sheet.withSound, if (sheet.photos.isEmpty()) stringResource(R.string.sound_send_too) else null)
        val videos = sheet.withSound.count { it.id in model.tickedSounds }
        when {
            sheet.photos.isNotEmpty() && videos > 0 -> InfoBox(
                R.drawable.ic_photos, mixText(sheet.photos.size + count - videos, videos), stringResource(R.string.postcards_videos), Brand.Card, Brand.Navy,
            )
            sheet.photos.isNotEmpty() -> InfoBox(
                R.drawable.ic_photos, stringResource(R.string.postcards_all, sheet.photos.size + count),
                stringResource(R.string.postcards_photos, sheet.photos.size), Brand.Card, Brand.Navy,
            )
            sheet.cards.single().mapLink != null -> InfoBox(R.drawable.ic_place, stringResource(R.string.postcard_links), stringResource(R.string.postcard_links_text), Brand.GreenSoft, Brand.Green)
            else -> InfoBox(R.drawable.ic_info, stringResource(R.string.postcard_one_link), stringResource(R.string.postcard_one_link_text), Brand.Card, Brand.Navy)
        }
        ShareButton(model, model::sharePostcards)
    }
}

/** For example "5 photos and 1 video". */
@Composable
private fun mixText(pictures: Int, videos: Int): String {
    val some = pluralStringResource(R.plurals.pictures, pictures, pictures)
    val others = pluralStringResource(R.plurals.videos, videos, videos)
    return if (videos == 0) some else if (pictures == 0) others else stringResource(R.string.pictures_and_videos, some, others)
}

/** With how far it is, because a long sound takes a while. */
@Composable
private fun ShareButton(model: PhotoViewModel, onShare: () -> Unit) = BigButton(
    model.videoProgress?.let { stringResource(R.string.sounds_preparing, it) } ?: stringResource(if (model.isPreparing) R.string.photos_preparing else R.string.share),
    onShare, Modifier.fillMaxWidth().padding(top = 6.dp),
    Brand.Yellow, Brand.Navy, enabled = !model.isPreparing, icon = R.drawable.ic_share,
)

/** Each with a tick. A single one can have a [title] of its own. */
@Composable
private fun SoundChoices(model: PhotoViewModel, sounds: SoundViewModel, withSound: List<Photo>, title: String? = null) {
    DisposableEffect(Unit) { onDispose(sounds::stopPlaying) }
    if (withSound.size > 1) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.sounds), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        val areAll = withSound.all { it.id in model.tickedSounds }
        TextButton({ model.tickAllSounds(withSound) }) { Text(stringResource(if (areAll) R.string.photos_select_none else R.string.photos_select_all)) }
    }
    for (photo in withSound) SoundChoice(
        photo, title ?: photo.title(), model::thumbnail, photo.id in model.tickedSounds, sounds.playing?.address == photo.address, { model.tickSound(photo) }, { sounds.toggle(photo) },
    )
}

private enum class Removal { FromApp, FromPhone, OnlySound }

/** Only from the app, or from the phone too. Or only what was to be heard, and then the photos stay. */
@Composable
private fun RemoveSheet(photos: List<Photo>, /** So many can be deleted from the phone. */ deletable: Int, onRemove: (isDeletedFromPhone: Boolean) -> Unit, onRemoveSounds: () -> Unit, onClose: () -> Unit) {
    val count = photos.size
    val sounds = photos.count { it.sound != null }
    TitledSheet(if (count == 1) stringResource(R.string.photo_remove_title) else pluralStringResource(R.plurals.photos_remove_title, count, count), onClose) {
        var removal by rememberSaveable { mutableStateOf(Removal.FromApp) }
        val isDeleted = removal == Removal.FromPhone
        val stays = if (count == 1) stringResource(R.string.photo_remove_here_text) else stringResource(R.string.photos_remove_here_text)
        ChoiceCard(stringResource(R.string.photo_remove_here), stays, removal == Removal.FromApp) { removal = Removal.FromApp }
        if (deletable > 0) ChoiceCard(
            stringResource(if (count == 1) R.string.photo_remove_phone else R.string.photos_remove_phone),
            when {
                count == 1 -> stringResource(R.string.photo_remove_phone_text)
                deletable == count -> stringResource(R.string.photos_remove_phone_text)
                else -> stringResource(R.string.photos_remove_phone_some, deletable, count)
            },
            isDeleted,
        ) { removal = Removal.FromPhone }
        if (sounds > 0) ChoiceCard(
            pluralStringResource(R.plurals.sounds_remove_only, sounds, sounds), stringResource(if (count == 1) R.string.sound_remove_only_text else R.string.sounds_remove_only_text), removal == Removal.OnlySound,
        ) { removal = Removal.OnlySound }
        when {
            deletable == 0 -> SmallText(stringResource(if (count == 1) R.string.photo_remove_not_possible else R.string.photos_remove_not_possible))
            deletable < count -> SmallText(stringResource(R.string.photos_remove_others))
        }
        if (sounds > 0 && removal != Removal.OnlySound) SmallText(stringResource(R.string.sounds_go_too))
        BigButton(
            when {
                removal == Removal.OnlySound -> pluralStringResource(R.plurals.sounds_remove, sounds, sounds)
                count == 1 -> stringResource(if (isDeleted) R.string.photo_delete else R.string.photo_remove_yes)
                // The others only leave the app.
                isDeleted && deletable == count -> pluralStringResource(R.plurals.photos_delete, count, count)
                else -> pluralStringResource(R.plurals.photos_remove, count, count)
            },
            { if (removal == Removal.OnlySound) onRemoveSounds() else onRemove(isDeleted) },
            Modifier.fillMaxWidth().padding(top = 6.dp),
            if (removal == Removal.FromApp) Brand.Yellow else Brand.Red,
            if (removal == Removal.FromApp) Brand.Navy else Color.White,
        )
    }
}
