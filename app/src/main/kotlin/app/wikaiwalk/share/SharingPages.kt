package app.wikaiwalk.share

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wikaiwalk.MainActivity
import app.wikaiwalk.Pages
import app.wikaiwalk.R
import app.wikaiwalk.core.settings.UserSettings
import app.wikaiwalk.settings.Toast
import kotlinx.coroutines.flow.first

/** Sharing and importing, which lies over every page, and the page for backups. */
internal class SharingPages(activity: MainActivity) : Pages(activity) {
    @Composable
    fun Sharing(user: UserSettings) {
        ShareSheets(
            sharing,
            onDelete = {
                keysOf(user.global.aiService).onProfileDeleted(it.id)
                options.delete(it)
            },
            onProfilesAdded = {
                // The first step lists them, and the keys are still to come.
                if (app.guidedStart.state.value.step != null) Unit else if (it == 1) options.onImported(Toast(R.string.toast_guide, options.user.value.chosen.name)) else options.onProfilesImported()
            },
            onBackupImported = {
                if (app.guidedStart.state.value.step != null) app.guidedStart.finish() else options.onImported(Toast(R.string.toast_imported))
            },
        )
        LaunchedEffect(sharing.outgoing) {
            sharing.outgoing?.let {
                sharing.onOutgoing()
                apps.open(SharedFiles.intentFor(it))
            }
        }
        LaunchedEffect(sharing.wantsFolder) {
            if (sharing.wantsFolder) {
                sharing.onFolderAsked()
                apps.chooseFolder(sharing.folderHint)
            }
        }
    }

    @Composable
    fun Backup() {
        val plan by sharing.plan.collectAsStateWithLifecycle()
        val all by photos.all.collectAsStateWithLifecycle()
        val progress by app.photoBackup.progress.collectAsStateWithLifecycle()
        val coming by app.photoReturn.state.collectAsStateWithLifecycle()
        val work by app.photoWork.state.collectAsStateWithLifecycle()
        // Not after each single one that comes back. Measuring opens some of them, which takes memory and time.
        LaunchedEffect(all.size, plan.includesPhotos, work.isBringingBack) { if (plan.includesPhotos && !work.isBringingBack) sharing.measurePhotos() }
        BackupScreen(
            plan,
            BackupPhotos(all.size, sharing.photoSizes, progress, coming, work),
            app.tours.all.collectAsStateWithLifecycle().value.size,
            sharing.isBusy,
            BackupActions(
                onNow = { sharing.backUp(BackupStep.Now) },
                onDaily = {
                    if (it) {
                        activity.askForWarnings()
                        sharing.backUp(BackupStep.Daily)
                    } else {
                        sharing.switchDaily(false)
                    }
                },
                onFolder = { sharing.chooseFolder() },
                onKeep = sharing::keep,
                onPassword = sharing::changePassword,
                onImport = apps::chooseFile,
                onRepair = sharing::repair,
                onPhotos = sharing::includePhotos,
                onTours = sharing::includeTours,
                onSmaller = sharing::chooseSize,
                onPhotoFolder = { sharing.chooseFolder(BackupStep.Photos) },
                onForgetPhotos = sharing::forgetPhotos,
            ),
            options::close,
        )
    }
}
