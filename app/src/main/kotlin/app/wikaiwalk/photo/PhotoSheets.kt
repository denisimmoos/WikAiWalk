package app.wikaiwalk.photo

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.ui.BigButton
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.ChoiceCard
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
    is PhotoSheet.Remove -> TitledSheet(stringResource(R.string.photo_remove_title), model::closeSheet) {
        var isDeleted by rememberSaveable { mutableStateOf(false) }
        if (sheet.photo.isOwn) {
            ChoiceCard(stringResource(R.string.photo_remove_here), stringResource(R.string.photo_remove_here_text), !isDeleted) { isDeleted = false }
            ChoiceCard(stringResource(R.string.photo_remove_phone), stringResource(R.string.photo_remove_phone_text), isDeleted) { isDeleted = true }
        } else {
            SmallText(stringResource(R.string.photo_remove_here_text))
        }
        BigButton(
            stringResource(if (isDeleted) R.string.photo_delete else R.string.photo_remove_yes),
            { model.remove(sheet.photo, isDeleted) },
            Modifier.fillMaxWidth().padding(top = 6.dp),
            if (isDeleted) Brand.Red else Brand.Yellow,
            if (isDeleted) Color.White else Brand.Navy,
        )
    }
    is PhotoSheet.Problem -> TitledSheet(stringResource(sheet.title), model::closeSheet) {
        Message(stringResource(sheet.title), stringResource(sheet.text))
        BigButton(stringResource(R.string.understood), model::closeSheet, Modifier.fillMaxWidth().padding(top = 6.dp), Brand.Yellow, Brand.Navy)
    }
}
