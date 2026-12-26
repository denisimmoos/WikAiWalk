package app.wikaiwalk.share

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.wikaiwalk.R
import app.wikaiwalk.core.places.heard
import app.wikaiwalk.core.places.starred
import app.wikaiwalk.core.settings.Profile
import app.wikaiwalk.core.share.PasswordCipher
import app.wikaiwalk.core.share.SharedFile
import app.wikaiwalk.ui.BigButton
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.CheckCard
import app.wikaiwalk.ui.ChoiceCard
import app.wikaiwalk.ui.Confirmation
import app.wikaiwalk.ui.GuideFace
import app.wikaiwalk.ui.InfoBox
import app.wikaiwalk.ui.Message
import app.wikaiwalk.ui.SheetAction
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.ui.TitledSheet
import app.wikaiwalk.ui.momentText

/** Lies over every page, because a file can be opened at any time. */
@Composable
fun ShareSheets(
    model: SharingViewModel,
    onDelete: (Profile) -> Unit,
    onProfilesAdded: (Int) -> Unit,
    onBackupImported: () -> Unit,
) = when (val sheet = model.sheet) {
    null -> Unit
    is ShareSheet.Menu -> TitledSheet(sheet.profile.name, model::close) {
        SheetAction(R.drawable.ic_clone, stringResource(R.string.clone), stringResource(R.string.clone_text)) { model.clone(sheet.profile) }
        SheetAction(R.drawable.ic_share, stringResource(R.string.share), stringResource(R.string.share_text)) { model.open(ShareSheet.Share(listOf(sheet.profile))) }
        // Those that come with the app always stay.
        if (sheet.profile.original == null) {
            SheetAction(R.drawable.ic_delete, stringResource(R.string.profile_delete_yes), stringResource(R.string.share_delete_text)) {
                model.open(ShareSheet.Delete(sheet.profile))
            }
        }
    }
    is ShareSheet.Delete -> Confirmation(
        stringResource(R.string.profile_delete_title, sheet.profile.name),
        stringResource(R.string.profile_delete_text),
        stringResource(R.string.profile_delete_yes),
        onYes = {
            model.close()
            onDelete(sheet.profile)
        },
        onNo = model::close,
    )
    is ShareSheet.Share -> TitledSheet(
        sheet.profiles.singleOrNull()?.let { stringResource(R.string.share_title, it.name) } ?: stringResource(R.string.share_all),
        model::close,
    ) {
        val isOne = sheet.profiles.size == 1
        FileName(SharedFile.nameOf(sheet.profiles))
        val hasPassword = model.password.isNotEmpty()
        PasswordField(model, stringResource(R.string.share_password), stringResource(if (hasPassword) R.string.password_forgotten else R.string.share_no_password))
        if (hasPassword) {
            InfoBox(R.drawable.ic_lock, stringResource(if (isOne) R.string.share_all_keys else R.string.share_all_keys_many), stringResource(R.string.share_all_keys_text), Brand.YellowSoft, Brand.Navy)
        } else {
            InfoBox(R.drawable.ic_unlocked, stringResource(if (isOne) R.string.share_only_profile else R.string.share_only_profiles), stringResource(if (isOne) R.string.share_only_profile_text else R.string.share_only_profiles_text), Brand.GreenSoft, Brand.Green)
        }
        YellowButton(
            stringResource(if (hasPassword) R.string.share_with else R.string.share_without),
            isBusy = model.isBusy, isOn = (!hasPassword || model.isPasswordLongEnough),
        ) { model.share(sheet.profiles) }
    }
    is ShareSheet.Locked -> TitledSheet(stringResource(R.string.import_password_title), model::close) {
        if (sheet.file.name.isNotBlank()) FileName(sheet.file.name)
        PasswordField(model, stringResource(R.string.import_password), hint = null, problem = stringResource(R.string.import_wrong).takeIf { sheet.wrong == model.password })
        YellowButton(stringResource(R.string.import_open), isBusy = model.isBusy, isOn = model.isPasswordLongEnough) { model.unlock(sheet.file) }
    }
    is ShareSheet.AddProfiles -> TitledSheet(
        sheet.single?.let { stringResource(R.string.import_add_title, it.name) } ?: stringResource(R.string.import_many_title, sheet.picked.size, sheet.content.profiles.size),
        model::close,
    ) {
        val single = sheet.single
        if (single != null) {
            if (single.words.isNotBlank()) Text(single.words, color = Brand.SecondText, maxLines = 6, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
        } else {
            SmallText(stringResource(R.string.import_many_text))
            for (profile in sheet.content.profiles) {
                val newName = sheet.newNames.getValue(profile.id)
                CheckCard(
                    profile.name,
                    when {
                        profile.id in sheet.here -> stringResource(R.string.import_here)
                        newName != profile.name -> stringResource(R.string.import_renamed, newName)
                        else -> stringResource(R.string.import_new)
                    },
                    profile.id in sheet.picked,
                ) { model.choose(sheet.copy(picked = if (it) sheet.picked + profile.id else sheet.picked - profile.id)) }
            }
        }
        when {
            sheet.content.keys.isEmpty() ->
                InfoBox(R.drawable.ic_unlocked, stringResource(if (single != null) R.string.share_only_profile else R.string.share_only_profiles), stringResource(R.string.import_no_keys), Brand.GreenSoft, Brand.Green)
            !sheet.hasOtherKeys ->
                InfoBox(R.drawable.ic_lock, stringResource(if (single != null) R.string.import_with_keys else R.string.share_all_keys_in), stringResource(R.string.import_with_keys_text), Brand.YellowSoft, Brand.Navy)
            else -> {
                Text(stringResource(R.string.import_keys_here), style = MaterialTheme.typography.titleSmall)
                ChoiceCard(stringResource(R.string.import_keep), stringResource(R.string.import_keep_text), !sheet.replacesKeys) { model.choose(sheet.copy(replacesKeys = false)) }
                ChoiceCard(stringResource(R.string.import_replace), stringResource(R.string.import_replace_text), sheet.replacesKeys) { model.choose(sheet.copy(replacesKeys = true)) }
            }
        }
        single?.let { sheet.newNames.getValue(it.id) }?.takeIf { it != single.name }?.let { SmallText(stringResource(R.string.import_copy, single.name, it)) }
        val count = sheet.picked.size
        YellowButton(
            when {
                single != null -> stringResource(R.string.import_add)
                count == 0 -> stringResource(R.string.import_none)
                else -> pluralStringResource(R.plurals.import_add_many, count, count)
            },
            isBusy = model.isBusy, isOn = count > 0,
        ) { model.add(sheet) { onProfilesAdded(count) } }
    }
    is ShareSheet.AddBackup -> TitledSheet(stringResource(R.string.backup_restore_title, momentText(sheet.content.madeAtMillis).replaceFirstChar { it.lowercase() }), model::close) {
        val content = sheet.content
        InfoBox(
            R.drawable.ic_unlocked,
            stringResource(R.string.backup_inside),
            stringResource(R.string.backup_inside_text, content.settings.profiles.size, content.keys.size, content.places.starred().size, content.places.heard().size),
            Brand.GreenSoft,
            Brand.Green,
        )
        if (!sheet.isPhoneNew) {
            Text(stringResource(R.string.backup_question), style = MaterialTheme.typography.titleSmall)
            ChoiceCard(stringResource(R.string.backup_add), stringResource(R.string.backup_add_text), !sheet.replacesAll) { model.choose(sheet.copy(replacesAll = false)) }
            ChoiceCard(stringResource(R.string.backup_replace), stringResource(R.string.backup_replace_text), sheet.replacesAll) { model.choose(sheet.copy(replacesAll = true)) }
        }
        if (sheet.replacesAll && !sheet.isPhoneNew) {
            BigButton(stringResource(if (model.isBusy) R.string.one_moment else R.string.backup_replace), { model.add(sheet, onBackupImported) }, Modifier.fillMaxWidth(), Brand.Red, enabled = !model.isBusy)
        } else {
            YellowButton(stringResource(if (sheet.isPhoneNew) R.string.backup_import else R.string.backup_add_button), isBusy = model.isBusy) { model.add(sheet, onBackupImported) }
        }
    }
    is ShareSheet.NewPassword -> TitledSheet(stringResource(R.string.backup_password_title), model::close) {
        SmallText(stringResource(R.string.backup_password_text))
        PasswordField(model, stringResource(R.string.backup_password), stringResource(R.string.backup_password_forgotten))
        if (sheet.isChange) SmallText(stringResource(R.string.backup_password_old))
        YellowButton(
            stringResource(if (sheet.next == null) R.string.backup_password_save else R.string.backup_password_next),
            isBusy = model.isBusy, isOn = model.isPasswordLongEnough,
        ) { model.savePassword(sheet.next) }
    }
    is ShareSheet.Problem -> TitledSheet(stringResource(sheet.title), model::close) {
        Message(stringResource(sheet.title), stringResource(sheet.text), face = GuideFace.Warning)
        YellowButton(stringResource(R.string.understood), isBusy = false, onClick = model::close)
    }
}

/** A password takes a few seconds, and nobody should think that the tap was lost. */
@Composable
private fun YellowButton(text: String, isBusy: Boolean, isOn: Boolean = true, onClick: () -> Unit) = BigButton(
    if (isBusy) stringResource(R.string.one_moment) else text,
    onClick,
    Modifier.fillMaxWidth().padding(top = 6.dp),
    Brand.Yellow,
    Brand.Navy,
    enabled = isOn && !isBusy,
)

@Composable
private fun FileName(name: String) = Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.small, color = Brand.Card) {
    Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_file), contentDescription = null, Modifier.size(20.dp), tint = Brand.Navy)
        Text(name, style = MaterialTheme.typography.titleSmall)
    }
}

/** Says below the field how many characters are missing, once there are some. */
@Composable
private fun PasswordField(model: SharingViewModel, label: String, hint: String?, problem: String? = null) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    var isVisible by remember { mutableStateOf(false) }
    val missing = PasswordCipher.LENGTHS.first - model.password.length
    // To open a file, only the right one counts.
    val short = if (hint != null && model.password.isNotEmpty() && missing > 0) pluralStringResource(R.plurals.password_short, missing, missing) else null
    val wrong = problem ?: short
    Text(label, Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.titleSmall)
    OutlinedSecureTextField(
        state = model.input,
        inputTransformation = InputTransformation.maxLengthTrim(PasswordCipher.LENGTHS.last),
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
        placeholder = { Text(stringResource(R.string.password_hint)) },
        trailingIcon = {
            val show = stringResource(R.string.password_show)
            IconToggleButton(isVisible, { isVisible = it }, Modifier.semantics { contentDescription = show }) {
                Icon(painterResource(R.drawable.ic_eye), contentDescription = null, Modifier.size(22.dp), tint = if (isVisible) Brand.Blue else Brand.SecondText)
            }
        },
        isError = wrong != null,
        textObfuscationMode = if (isVisible) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
        shape = MaterialTheme.shapes.small,
    )
    if (wrong != null) {
        Text(wrong, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = Brand.RedText, style = MaterialTheme.typography.bodySmall)
    } else if (hint != null) {
        SmallText(hint)
    }
}
