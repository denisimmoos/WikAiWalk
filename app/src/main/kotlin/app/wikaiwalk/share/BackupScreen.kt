package app.wikaiwalk.share

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.core.share.BackupPlan
import app.wikaiwalk.core.share.BackupProblem
import app.wikaiwalk.core.share.ComingPhotos
import app.wikaiwalk.core.share.PhotoProgress
import app.wikaiwalk.core.share.PhotoSizes
import app.wikaiwalk.core.share.ReturnProblem
import app.wikaiwalk.settings.SubScreen
import app.wikaiwalk.settings.ValueLine
import app.wikaiwalk.ui.BigButton
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.Message
import app.wikaiwalk.ui.MessageAction
import app.wikaiwalk.ui.Pill
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.ui.momentText

class BackupActions(
    val onNow: () -> Unit,
    val onDaily: (Boolean) -> Unit,
    val onFolder: () -> Unit,
    val onKeep: (Int) -> Unit,
    val onPassword: () -> Unit,
    val onImport: () -> Unit,
    val onRepair: (BackupProblem) -> Unit,
    val onPhotos: (Boolean) -> Unit,
    val onTours: (Boolean) -> Unit,
    val onSmaller: (Boolean) -> Unit,
    val onPhotoFolder: () -> Unit,
    val onForgetPhotos: () -> Unit,
)

/** Everything about the photos that the page shows. */
class BackupPhotos(
    val count: Int,
    val sizes: PhotoSizes?,
    val progress: PhotoProgress?,
    val coming: ComingPhotos,
    val work: PhotoWorkState,
)

@Composable
fun BackupScreen(plan: BackupPlan, photos: BackupPhotos, /** How many. */ tours: Int, isBusy: Boolean, actions: BackupActions, onClose: () -> Unit) =
    SubScreen(stringResource(R.string.backup_title), onClose, R.drawable.ic_save) {
        plan.problem?.let { BackupMessage(it, actions.onRepair) }
        if (photos.coming.photos.isNotEmpty()) Coming(photos.coming, photos.work, actions)
        SmallText(stringResource(if (plan.includesPhotos) R.string.backup_about_photos else R.string.backup_about))
        BigButton(
            stringResource(if (isBusy) R.string.backup_working else R.string.backup_now),
            actions.onNow,
            Modifier.fillMaxWidth(),
            Brand.Yellow,
            Brand.Navy,
            enabled = !isBusy,
        )
        SmallText(
            plan.lastMillis?.let { stringResource(R.string.backup_last, momentText(it, inSentence = true)) } ?: stringResource(R.string.backup_none),
            Modifier.align(Alignment.CenterHorizontally).semantics { liveRegion = LiveRegionMode.Polite },
        )
        photos.progress?.let {
            Progress(it.done, it.total)
            SmallText(stringResource(R.string.backup_photo_of, (it.done + 1).coerceAtMost(it.total), it.total), Modifier.align(Alignment.CenterHorizontally))
        }
        if (photos.work.waitsForWifi && photos.coming.photos.isEmpty()) SmallText(stringResource(R.string.backup_photos_wifi), Modifier.align(Alignment.CenterHorizontally))
        FolderCard(plan, isBusy, actions.onFolder)
        Surface(shape = MaterialTheme.shapes.medium, color = Brand.Card) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(
                    Modifier.fillMaxWidth().toggleable(plan.isDaily, enabled = !isBusy, role = Role.Switch, onValueChange = actions.onDaily).heightIn(min = 52.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.backup_daily), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Switch(plan.isDaily, onCheckedChange = null, colors = SwitchDefaults.colors(checkedTrackColor = Brand.Green))
                }
                if (plan.isDaily) {
                    HorizontalDivider()
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                        Text(stringResource(R.string.backup_keep), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Step("−", R.string.backup_fewer, plan.keep > BackupPlan.KEEPS.first) { actions.onKeep(plan.keep - 1) }
                        Text(
                            plan.keep.toString(),
                            Modifier.widthIn(min = 24.dp).semantics { liveRegion = LiveRegionMode.Polite },
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Step("+", R.string.backup_more, plan.keep < BackupPlan.KEEPS.last) { actions.onKeep(plan.keep + 1) }
                    }
                }
            }
        }
        PhotoCard(plan, photos, isBusy, actions)
        Surface(shape = MaterialTheme.shapes.medium, color = Brand.Card) {
            IncludeLine(
                stringResource(R.string.backup_tours),
                stringResource(if (tours == 0) R.string.backup_tours_none else if (plan.includesTours) R.string.backup_tours_on else R.string.backup_tours_off, pluralStringResource(R.plurals.tours, tours, tours)),
                plan.includesTours, isBusy, actions.onTours, Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        Surface(shape = MaterialTheme.shapes.medium, color = Brand.Card) {
            ValueLine(
                stringResource(R.string.import_password),
                stringResource(if (plan.password == null) R.string.backup_not_set else R.string.backup_change),
                Modifier.clickable(enabled = !isBusy, role = Role.Button, onClick = actions.onPassword).padding(horizontal = 16.dp),
            )
        }
        BigButton(stringResource(R.string.backup_import), actions.onImport, Modifier.fillMaxWidth(), Brand.Bubble, Brand.Navy, enabled = !isBusy)
    }

/** Always says where the backups are, because nobody has to choose a folder. */
@Composable
private fun FolderCard(plan: BackupPlan, isBusy: Boolean, onFolder: () -> Unit) =
    Surface(onFolder, Modifier.semantics { role = Role.Button }, enabled = !isBusy, shape = MaterialTheme.shapes.medium, color = Brand.Card, contentColor = Brand.Text) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).background(Brand.BlueSoft, CircleShape), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_folder), contentDescription = null, Modifier.size(22.dp), tint = Brand.Blue)
            }
            Column(Modifier.weight(1f)) {
                SmallText(stringResource(R.string.backup_folder))
                Text(if (plan.folder == null) stringResource(R.string.backup_folder_own) else plan.folderName, style = MaterialTheme.typography.titleMedium)
                SmallText(stringResource(if (plan.folder == null) R.string.backup_folder_own_text else R.string.backup_folder_chosen))
            }
            Text(stringResource(R.string.backup_change), color = Brand.BlueText, style = MaterialTheme.typography.titleSmall)
        }
    }

@Composable
private fun PhotoCard(plan: BackupPlan, photos: BackupPhotos, isBusy: Boolean, actions: BackupActions) = Surface(shape = MaterialTheme.shapes.medium, color = Brand.Card) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        val count = pluralStringResource(R.plurals.photos, photos.count, photos.count)
        IncludeLine(
            stringResource(R.string.backup_photos),
            when {
                photos.count == 0 -> stringResource(R.string.backup_photos_none)
                plan.includesPhotos -> stringResource(R.string.backup_photos_on, count)
                else -> stringResource(R.string.backup_photos_off, count)
            },
            plan.includesPhotos, isBusy, actions.onPhotos,
        )
        if (!plan.includesPhotos) return@Column
        HorizontalDivider()
        Row(Modifier.padding(vertical = 12.dp).height(IntrinsicSize.Min).selectableGroup(), Arrangement.spacedBy(8.dp)) {
            Size(R.string.backup_photos_smaller, photos.sizes?.smaller, plan.hasSmallerPhotos, !isBusy, Modifier.weight(1f)) { actions.onSmaller(true) }
            Size(R.string.backup_photos_original, photos.sizes?.original, !plan.hasSmallerPhotos, !isBusy, Modifier.weight(1f)) { actions.onSmaller(false) }
        }
        SmallText(stringResource(R.string.backup_photos_text), Modifier.padding(bottom = 8.dp))
    }
}

/** Something that is only in the backup when the user wants it. */
@Composable
private fun IncludeLine(title: String, text: String, isOn: Boolean, isBusy: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) = Row(
    modifier.fillMaxWidth().toggleable(isOn, enabled = !isBusy, role = Role.Switch, onValueChange = onChange).heightIn(min = 52.dp),
    Arrangement.spacedBy(12.dp),
    Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        SmallText(text)
    }
    Switch(isOn, onCheckedChange = null, colors = SwitchDefaults.colors(checkedTrackColor = Brand.Green))
}

/** With the space that it needs, once that is known. */
@Composable
private fun Size(@StringRes title: Int, bytes: Long?, isChosen: Boolean, isOn: Boolean, modifier: Modifier, onChoose: () -> Unit) = Surface(
    modifier.fillMaxHeight(),
    shape = MaterialTheme.shapes.small,
    color = Color.White,
    contentColor = Brand.Text,
    border = if (isChosen) BorderStroke(2.dp, Brand.Blue) else BorderStroke(1.dp, Brand.Line),
) {
    Column(Modifier.selectable(isChosen, isOn, Role.RadioButton, onClick = onChoose).heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 10.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
        SmallText(bytes?.let { stringResource(R.string.backup_photos_size, (it / 1_000_000).coerceAtLeast(1)) } ?: "")
    }
}

@Composable
private fun Progress(done: Int, total: Int) = LinearProgressIndicator(
    progress = { if (total == 0) 0f else done.toFloat() / total },
    modifier = Modifier.fillMaxWidth().height(8.dp),
    color = Brand.Blue,
    trackColor = Brand.AskOpen,
    gapSize = 0.dp,
    drawStopIndicator = {},
)

/** The photos of an imported backup, until the last one is back. */
@Composable
private fun Coming(coming: ComingPhotos, work: PhotoWorkState, actions: BackupActions) {
    val problem = coming.problem
    if (problem == null) {
        Progress(coming.back, coming.total)
        SmallText(comingText(coming, work))
    } else {
        Message(
            stringResource(R.string.photos_coming_title),
            comingText(coming, work),
            MessageAction(stringResource(R.string.backup_choose_folder), actions.onPhotoFolder),
            MessageAction(stringResource(R.string.photos_coming_forget), actions.onForgetPhotos),
        )
    }
}

/** Also for the last page of the guided start. */
@Composable
fun comingText(coming: ComingPhotos, work: PhotoWorkState): String {
    val left = coming.photos.size
    return when (coming.problem) {
        ReturnProblem.WrongFolder -> pluralStringResource(R.plurals.photos_coming_folder, left, left)
        ReturnProblem.Missing -> pluralStringResource(R.plurals.photos_coming_missing, left, left)
        ReturnProblem.NotSaved -> stringResource(R.string.photos_coming_full, coming.back, coming.total)
        null -> stringResource(if (work.waitsForWifi) R.string.photos_coming_wifi else R.string.photos_coming, coming.back, coming.total)
    }
}

@Composable
private fun Step(sign: String, @StringRes label: Int, isOn: Boolean, onClick: () -> Unit) {
    val description = stringResource(label)
    Pill(sign, onClick, Modifier.semantics { contentDescription = description }, isOn, Color.White)
}

/** Also on the start screen, because nobody looks at the backups every day. */
@Composable
fun BackupMessage(problem: BackupProblem, onRepair: (BackupProblem) -> Unit) = Message(
    stringResource(R.string.backup_failed_title),
    stringResource(textOf(problem)),
    MessageAction(
        stringResource(
            when (problem) {
                BackupProblem.NoPassword -> R.string.backup_password_title
                BackupProblem.PhotosNotSaved, BackupProblem.PhotosNotReadable, BackupProblem.NotComplete -> R.string.ai_again
                else -> R.string.backup_choose_folder
            },
        ),
    ) { onRepair(problem) },
)

@StringRes
fun textOf(problem: BackupProblem): Int = when (problem) {
    BackupProblem.NoFolder -> R.string.backup_failed_folder
    BackupProblem.NotWritten -> R.string.backup_failed_write
    BackupProblem.NoPassword -> R.string.backup_failed_password
    BackupProblem.NotComplete -> R.string.backup_failed_incomplete
    BackupProblem.PhotosNotSaved -> R.string.backup_failed_photos
    BackupProblem.PhotosNotReadable -> R.string.backup_failed_unreadable
}
