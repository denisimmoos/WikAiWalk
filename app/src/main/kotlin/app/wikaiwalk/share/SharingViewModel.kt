package app.wikaiwalk.share

import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.wikaiwalk.R
import app.wikaiwalk.WikAiWalkApplication
import app.wikaiwalk.core.settings.Profile
import app.wikaiwalk.core.share.BackupPlan
import app.wikaiwalk.core.share.BackupProblem
import app.wikaiwalk.core.share.FileResult
import app.wikaiwalk.core.share.PasswordCipher
import app.wikaiwalk.core.share.PhotoSizes
import app.wikaiwalk.core.share.ReturnProblem
import app.wikaiwalk.core.share.Shared
import app.wikaiwalk.core.share.SharedFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What stands in the sheet at the bottom of the screen. */
sealed interface ShareSheet {
    data class Menu(val profile: Profile) : ShareSheet
    data class Share(val profiles: List<Profile>) : ShareSheet
    data class Delete(val profile: Profile) : ShareSheet

    /** The file is known, but still locked. */
    data class Locked(val file: OpenedFile, val wrong: String? = null) : ShareSheet

    data class AddProfiles(
        val content: Shared.Profiles,
        /** What each will be called here. */
        val newNames: Map<Long, String>,
        /** Those that are the same on this phone. */
        val here: Set<Long>,
        val picked: Set<Long>,
        /** With a password, from version 0.48 or older. Such a file has keys, which are left out. */
        val isOld: Boolean,
    ) : ShareSheet {
        val single get() = content.profiles.singleOrNull()
    }

    data class AddBackup(
        val content: Shared.Everything,
        val replacesAll: Boolean = false,
        /** Nothing on this phone can get lost, so there is nothing to ask. */
        val isPhoneNew: Boolean = false,
    ) : ShareSheet

    /** Everything else is imported, but nobody knows where the photos are. It stays until there is a folder, or the user wants it later. */
    data class MissingPhotos(val count: Int) : ShareSheet

    /** For the backups. [next] is what the user wanted when the password was missing. */
    data class NewPassword(val next: BackupStep?, val isChange: Boolean = false) : ShareSheet
    data class Problem(@param:StringRes val title: Int, @param:StringRes val text: Int) : ShareSheet
}

enum class BackupStep {
    Now,
    Daily,

    /** Brings the photos of an imported backup back. */
    Photos,
}

/** Clones, shares and imports profiles, and makes backups. */
class SharingViewModel(private val app: WikAiWalkApplication) : ViewModel() {
    var sheet by mutableStateOf<ShareSheet?>(null)
        private set

    /** Only in memory, never in the state that Android may save to disk. */
    val input = TextFieldState()
    val password get() = input.text.toString()

    /** A password takes up to a few seconds. */
    var isBusy by mutableStateOf(false)
        private set

    /** A file that is ready for another app. */
    var outgoing by mutableStateOf<Uri?>(null)
        private set

    /** The user has to choose a folder. */
    var wantsFolder by mutableStateOf(false)
        private set
    private var afterFolder: BackupStep? = null

    /** The backup that was opened. */
    private var opened: Uri? = null

    /** The folder with the photos is where the opened backup is. Null for the folder of the app. */
    val folderHint get() = opened.takeIf { afterFolder == BackupStep.Photos }

    /** Null while they are worked out, and without photos. */
    var photoSizes by mutableStateOf<PhotoSizes?>(null)
        private set

    val plan: StateFlow<BackupPlan> = app.backups.plan

    val isPasswordLongEnough get() = password.length in PasswordCipher.LENGTHS

    fun open(next: ShareSheet) {
        input.clearText()
        sheet = next
    }

    fun close() {
        // What has begun can't be stopped halfway.
        if (isBusy) return
        input.clearText()
        sheet = null
    }

    fun clone(profile: Profile) = work {
        val isDone = withContext(Dispatchers.IO) { app.sharing.clone(profile) }
        finish(isDone)
    }

    fun share(profiles: List<Profile>) = work {
        val file = withContext(Dispatchers.IO) { app.sharedFiles.offer(SharedFile.nameOf(profiles), SharedFile.write(profiles)) }
        if (file == null) {
            sheet = ShareSheet.Problem(R.string.share_failed_title, R.string.share_failed_text)
        } else {
            sheet = null
            outgoing = file
        }
    }

    fun onOutgoing() {
        outgoing = null
    }

    /** It can come from another app at any time, also while something else is going on. */
    fun openFile(file: Uri) {
        viewModelScope.launch {
            job?.join()
            work {
                input.clearText()
                sheet = null
                opened = file
                val content = withContext(Dispatchers.IO) { app.sharedFiles.read(file) }
                if (content == null) sheet = ShareSheet.Problem(R.string.import_failed_title, R.string.import_unreadable) else read(content, null)
            }
        }
    }

    fun unlock(file: OpenedFile) = work { read(file, password) }

    private suspend fun read(file: OpenedFile, password: String?) {
        fun problem(text: Int) = ShareSheet.Problem(R.string.import_failed_title, text)
        sheet = when (val result = withContext(Dispatchers.IO) { SharedFile.read(file.text, password) }) {
            FileResult.Damaged -> problem(R.string.import_damaged)
            FileResult.TooNew -> problem(R.string.import_too_new)
            FileResult.NeedsPassword -> ShareSheet.Locked(file)
            FileResult.WrongPassword -> ShareSheet.Locked(file, wrong = password)
            is FileResult.Read -> when (val content = result.content) {
                is Shared.Profiles -> {
                    val here = content.profiles.filter(app.sharing::isHere).map { it.id }.toSet()
                    ShareSheet.AddProfiles(
                        content,
                        newNames = content.profiles.associate { it.id to app.sharing.nameFor(it) },
                        here = here,
                        // Whoever opens a single one wants it.
                        picked = if (content.profiles.size == 1) setOf(content.profiles.first().id) else content.profiles.map { it.id }.toSet() - here,
                        isOld = password != null,
                    )
                }
                is Shared.Everything -> isPhoneNew().let { ShareSheet.AddBackup(content, replacesAll = it, isPhoneNew = it) }
            }
        }
    }

    private suspend fun isPhoneNew(): Boolean {
        val start = app.guidedStart.state.value
        return start.step != null && !start.isAgain && app.settings.user.value.profiles.all { it.origin != null } &&
            withContext(Dispatchers.IO) { app.keys.all().isEmpty() }
    }

    fun choose(sheet: ShareSheet) {
        this.sheet = sheet
    }

    fun add(sheet: ShareSheet.AddProfiles, onDone: () -> Unit) = work {
        withContext(Dispatchers.IO) { app.sharing.import(sheet.content.only(sheet.picked)) }
        finish(isDone = true, onDone)
    }

    fun add(sheet: ShareSheet.AddBackup, onDone: () -> Unit) = work {
        val isDone = withContext(Dispatchers.IO) {
            if (sheet.replacesAll) app.sharing.replaceAll(sheet.content) else app.sharing.addMissing(sheet.content)
        }
        finish(isDone, onDone)
        if (isDone && sheet.content.photos.isNotEmpty()) bringPhotos(sheet)
    }

    /** They can lie where this phone makes its backups too. Otherwise the user has to say where. */
    private suspend fun bringPhotos(sheet: ShareSheet.AddBackup) {
        withContext(Dispatchers.IO) { app.photoReturn.expect(sheet.content.photos, sheet.replacesAll) }
        if (app.photoReturn.state.value.photos.isEmpty()) return
        val folder = plan.value.place
        if (withContext(Dispatchers.IO) { app.photoReturn.areIn(app.backupFolder(folder)) }) bringPhotosFrom(folder) else askForPhotos()
    }

    private suspend fun bringPhotosFrom(folder: String) {
        withContext(Dispatchers.IO) { app.photoReturn.lookIn(folder) }
        val work = app.photoWork.start()
        viewModelScope.launch {
            work.join()
            // A wrong folder is easily chosen, and the user is no longer where the message about it stands.
            if (sheet == null && app.photoReturn.state.value.problem == ReturnProblem.WrongFolder) askForPhotos()
        }
    }

    /** Says first what the folder is for. Android's list of folders doesn't. */
    private fun askForPhotos() {
        sheet = ShareSheet.MissingPhotos(app.photoReturn.state.value.photos.size)
    }

    fun forgetPhotos() = app.photoReturn.forget()

    fun includePhotos(isOn: Boolean) = app.backups.change { copy(includesPhotos = isOn) }

    fun includeTours(isOn: Boolean) = app.backups.change { copy(includesTours = isOn) }

    fun chooseSize(isSmaller: Boolean) = app.backups.change { copy(hasSmallerPhotos = isSmaller) }

    /** Opens some photos, so only when the user looks at the backups. */
    suspend fun measurePhotos() {
        photoSizes = withContext(Dispatchers.IO) { app.photoBackup.sizes() }
    }

    private fun finish(isDone: Boolean, onDone: () -> Unit = {}) {
        input.clearText()
        sheet = if (isDone) null else ShareSheet.Problem(R.string.import_not_saved, R.string.import_not_saved_text)
        if (isDone) onDone()
    }

    /** Asks for the password first, if it is missing. */
    fun backUp(step: BackupStep) = work { go(step) }

    private suspend fun go(step: BackupStep) {
        when {
            plan.value.password == null -> open(ShareSheet.NewPassword(step))
            else -> {
                if (step == BackupStep.Daily) switchDaily(true)
                val problem = withContext(Dispatchers.IO) { app.backups.backUp(isDaily = step == BackupStep.Daily) }
                if (problem == null) app.photoWork.start()
            }
        }
    }

    fun changePassword() = open(ShareSheet.NewPassword(next = null, isChange = plan.value.password != null))

    fun savePassword(next: BackupStep?) = work {
        val secret = password
        val isSaved = withContext(Dispatchers.IO) { app.backups.setPassword(secret) }
        input.clearText()
        sheet = if (isSaved) null else ShareSheet.Problem(R.string.backup_password_lost, R.string.import_not_saved_text)
        if (isSaved && next != null) go(next)
    }

    /** What the message about a failed backup offers. */
    fun repair(problem: BackupProblem) {
        val step = if (plan.value.isDaily) BackupStep.Daily else BackupStep.Now
        if (problem.isOfPhotos) {
            app.photoWork.start()
            return
        }
        if (problem == BackupProblem.NotComplete) {
            work { go(step) }
            return
        }
        if (problem == BackupProblem.NoPassword) open(ShareSheet.NewPassword(step)) else chooseFolder(step)
    }

    fun chooseFolder(next: BackupStep? = null) {
        afterFolder = next
        wantsFolder = true
    }

    fun onFolderAsked() {
        wantsFolder = false
    }

    /** Android may have ended the app while the list of folders was open. Then nobody knows any more what the folder is for. */
    private suspend fun arePhotosIn(folder: String) = app.photoReturn.state.value.photos.isNotEmpty() &&
        withContext(Dispatchers.IO) { app.photoReturn.areIn(app.backupFolder(folder)) }

    /** Null when the user has gone back without one. */
    fun onFolder(folder: Uri?) {
        val next = afterFolder
        afterFolder = null
        if (folder == null) return
        work {
            val name = withContext(Dispatchers.IO) { app.keepBackupFolder(folder.toString()) }
            if (name == null) {
                sheet = ShareSheet.Problem(R.string.backup_folder_failed_title, R.string.backup_folder_failed)
            } else {
                // Whoever brings photos back to a new phone goes on with the backups there.
                if (next != BackupStep.Photos || plan.value.folder == null) app.backups.change { copy(folder = folder.toString(), folderName = name) }
                if (sheet is ShareSheet.MissingPhotos) sheet = null
                when {
                    next == BackupStep.Photos || next == null && arePhotosIn(folder.toString()) -> bringPhotosFrom(folder.toString())
                    next != null -> go(next)
                }
            }
        }
    }

    /** This phone has no app to choose a file or a folder. */
    fun onNoFileList() {
        sheet = ShareSheet.Problem(R.string.no_file_list_title, R.string.no_file_list)
    }

    fun switchDaily(isOn: Boolean) {
        app.backups.change { copy(isDaily = isOn) }
        BackupJob.schedule(app, isOn)
    }

    fun keep(count: Int) {
        if (count in BackupPlan.KEEPS) app.backups.change { copy(keep = count) }
    }

    private var job: Job? = null

    private fun work(what: suspend () -> Unit) {
        if (isBusy) return
        isBusy = true
        job = viewModelScope.launch {
            try {
                what()
            } finally {
                isBusy = false
            }
        }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer { SharingViewModel(this[APPLICATION_KEY] as WikAiWalkApplication) }
        }
    }
}
