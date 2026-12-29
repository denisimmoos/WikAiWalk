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
import androidx.compose.runtime.Composable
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
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.ui.BigButton
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.ChoiceCard
import app.wikaiwalk.ui.InfoBox
import app.wikaiwalk.ui.Message
import app.wikaiwalk.ui.SheetAction
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.ui.TitledSheet

/** They lie over every page. */
@Composable
fun PhotoSheets(model: PhotoViewModel, onCamera: (YourPlace?) -> Unit, onGallery: (YourPlace?) -> Unit) = when (val sheet = model.sheet) {
    null -> Unit
    is PhotoSheet.Add -> TitledSheet(sheet.place?.let { stringResource(R.string.photo_of, it.article.title) } ?: stringResource(R.string.photo_of_place), model::closeSheet) {
        SheetAction(R.drawable.ic_camera, stringResource(R.string.photo_take), stringResource(if (sheet.place == null) R.string.photo_take_text else R.string.photo_take_here)) { onCamera(sheet.place) }
        SheetAction(R.drawable.ic_photos, stringResource(R.string.photo_choose), stringResource(if (sheet.place == null) R.string.photo_choose_text else R.string.photo_choose_here)) { onGallery(sheet.place) }
        SmallText(stringResource(R.string.photo_private))
    }
    is PhotoSheet.Remove -> RemoveSheet(sheet.photos, { model.remove(sheet.photos, it) }, model::closeSheet)
    is PhotoSheet.Postcards -> PostcardSheet(sheet, model.isPreparing, model::postcard, model::sharePostcards, model::closeSheet)
    is PhotoSheet.Problem -> TitledSheet(stringResource(sheet.title), model::closeSheet) {
        Message(stringResource(sheet.title), stringResource(sheet.text))
        BigButton(stringResource(R.string.understood), model::closeSheet, Modifier.fillMaxWidth().padding(top = 6.dp), Brand.Yellow, Brand.Navy)
    }
}

/** Shows what will be sent, before the share menu of the phone opens. */
@Composable
private fun PostcardSheet(sheet: PhotoSheet.Postcards, isPreparing: Boolean, picture: suspend (ReadyPostcard) -> ShownPhoto, onShare: () -> Unit, onClose: () -> Unit) {
    val count = sheet.cards.size
    TitledSheet(pluralStringResource(R.plurals.postcards, count, count), onClose) {
        SmallText(stringResource(if (sheet.photos.isEmpty()) R.string.postcard_text else R.string.postcards_text))
        Box(Modifier.fillMaxWidth().background(Brand.Bubble, MaterialTheme.shapes.medium), Alignment.Center) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(12.dp), Arrangement.spacedBy(12.dp)) {
                for (card in sheet.cards) {
                    val shown by produceState(ShownPhoto(), card) { value = picture(card) }
                    val label = stringResource(R.string.postcard_of, card.title)
                    Box(Modifier.width(if (count == 1) 180.dp else 150.dp).heightIn(min = 200.dp), Alignment.TopCenter) {
                        shown.picture?.let { Image(it, label, Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth) }
                    }
                }
            }
        }
        when {
            sheet.photos.isNotEmpty() -> InfoBox(
                R.drawable.ic_photos, stringResource(R.string.postcards_all, sheet.photos.size + count),
                stringResource(R.string.postcards_photos, sheet.photos.size), Brand.Card, Brand.Navy,
            )
            sheet.cards.single().mapLink != null -> InfoBox(R.drawable.ic_place, stringResource(R.string.postcard_links), stringResource(R.string.postcard_links_text), Brand.GreenSoft, Brand.Green)
            else -> InfoBox(R.drawable.ic_info, stringResource(R.string.postcard_one_link), stringResource(R.string.postcard_one_link_text), Brand.Card, Brand.Navy)
        }
        BigButton(
            stringResource(if (isPreparing) R.string.photos_preparing else R.string.share), onShare, Modifier.fillMaxWidth().padding(top = 6.dp),
            Brand.Yellow, Brand.Navy, enabled = !isPreparing, icon = R.drawable.ic_share,
        )
    }
}

/** Only from the app, or from the phone too. */
@Composable
private fun RemoveSheet(photos: List<Photo>, onRemove: (isDeletedFromPhone: Boolean) -> Unit, onClose: () -> Unit) {
    val count = photos.size
    val own = photos.count { it.isOwn }
    TitledSheet(if (count == 1) stringResource(R.string.photo_remove_title) else pluralStringResource(R.plurals.photos_remove_title, count, count), onClose) {
        var isDeleted by rememberSaveable { mutableStateOf(false) }
        val stays = if (count == 1) stringResource(R.string.photo_remove_here_text) else stringResource(R.string.photos_remove_here_text)
        if (own > 0) {
            ChoiceCard(stringResource(R.string.photo_remove_here), stays, !isDeleted) { isDeleted = false }
            ChoiceCard(
                stringResource(if (count == 1) R.string.photo_remove_phone else R.string.photos_remove_phone),
                when {
                    count == 1 -> stringResource(R.string.photo_remove_phone_text)
                    own == count -> stringResource(R.string.photos_remove_phone_text)
                    else -> stringResource(R.string.photos_remove_phone_some, own, count)
                },
                isDeleted,
            ) { isDeleted = true }
            if (own < count) SmallText(stringResource(R.string.photos_remove_others))
        } else {
            SmallText(if (count == 1) stays else stays + " " + stringResource(R.string.photos_remove_not_own))
        }
        BigButton(
            when {
                count == 1 -> stringResource(if (isDeleted) R.string.photo_delete else R.string.photo_remove_yes)
                // The others only leave the app.
                isDeleted && own == count -> pluralStringResource(R.plurals.photos_delete, count, count)
                else -> pluralStringResource(R.plurals.photos_remove, count, count)
            },
            { onRemove(isDeleted) },
            Modifier.fillMaxWidth().padding(top = 6.dp),
            if (isDeleted) Brand.Red else Brand.Yellow,
            if (isDeleted) Color.White else Brand.Navy,
        )
    }
}
