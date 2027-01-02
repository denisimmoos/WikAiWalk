package app.wikaiwalk

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.speech.tts.TextToSpeech
import android.util.Log
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.ui.platform.UriHandler
import androidx.core.net.toUri
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.search.MapsLink
import app.wikaiwalk.core.share.Backups
import app.wikaiwalk.settings.Toast

/** Everything that opens another app. When that is not possible, the user reads why. */
internal class OtherApps(activity: MainActivity) : Pages(activity) {
    /** Two quick taps on the button must not open two cameras, which would write into the same file. */
    var isCameraOpen = false

    fun open(page: Intent) {
        try {
            activity.startActivity(page)
        } catch (e: ActivityNotFoundException) {
            Log.w("OtherApps", "This phone has no app for this", e)
            options.toast = Toast(R.string.toast_no_app)
        } catch (e: SecurityException) {
            Log.w("OtherApps", "That app can't be opened from here", e)
            options.toast = Toast(R.string.toast_no_app)
        }
    }

    fun openLink(url: String) = open(Intent(Intent.ACTION_VIEW, url.toUri()))

    /** The number is filled in, and the user presses call. So nobody calls by accident, and the app needs no permission. */
    fun openPhone(number: String) = open(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)))

    fun openMaps(link: MapsLink) = try {
        activity.startActivity(Intent(Intent.ACTION_VIEW, link.app.toUri()).setPackage("com.google.android.apps.maps"))
    } catch (_: ActivityNotFoundException) {
        openLink(link.web)
    } catch (_: SecurityException) {
        openLink(link.web)
    }

    fun installVoice() = open(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA))

    /** The camera app of the phone, so WikAiWalk needs no permission for it. Only that app may write to the new file. */
    fun takePhoto(place: YourPlace?) {
        if (isCameraOpen) return
        val file = photos.forCamera(place) ?: return
        val camera = Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, file)
            .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        camera.clipData = ClipData.newRawUri(null, file)
        askForPhoto {
            activity.cameraQuestion.launch(camera)
            isCameraOpen = true
        }
    }

    /** Android's own list of photos. The app only gets the ones that are chosen there. */
    fun choosePhoto(place: YourPlace?) {
        photos.expect(place)
        val images = PickVisualMediaRequest(PickVisualMedia.ImageOnly)
        askForPhoto { if (place == null) activity.photoQuestion.launch(images) else activity.photosQuestion.launch(images) }
    }

    private fun askForPhoto(how: () -> Unit) = try {
        how()
    } catch (e: ActivityNotFoundException) {
        Log.w("OtherApps", "This phone has no app for photos", e)
        photos.onNoCamera()
    } catch (e: SecurityException) {
        Log.w("OtherApps", "The app for photos can't be opened", e)
        photos.onNoCamera()
    }

    /** Any type, because Android doesn't know the ending. */
    fun chooseFile() = askForFile { activity.fileQuestion.launch(arrayOf("*/*")) }

    /** The list of files opens where the backups are, also those from before the app was installed again. Without them, Android decides. */
    class OpenBackup(private val isThere: () -> Boolean) : OpenDocument() {
        override fun createIntent(context: Context, input: Array<String>) =
            super.createIntent(context, input).apply { if (isThere()) putExtra(DocumentsContract.EXTRA_INITIAL_URI, OWN_FOLDER) }
    }

    fun chooseFolder(hint: Uri?) =
        askForFile { activity.folderQuestion.launch(hint?.takeIf { DocumentsContract.isDocumentUri(activity, it) } ?: if (activity.app.ownBackupFolder.isDirectory) OWN_FOLDER else DOCUMENTS) }

    private fun askForFile(how: () -> Unit) = try {
        how()
    } catch (e: ActivityNotFoundException) {
        Log.w("OtherApps", "This phone has no file list", e)
        sharing.onNoFileList()
    } catch (e: SecurityException) {
        Log.w("OtherApps", "The file list can't be opened", e)
        sharing.onNoFileList()
    }

    /** For links inside a text, which would else say nothing when they can't be opened. */
    val links = object : UriHandler {
        override fun openUri(uri: String) = openLink(uri)
    }

    private companion object {
        /** Where the file list opens. Android refuses the folder above it and the downloads. */
        val DOCUMENTS: Uri = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Documents")
        val OWN_FOLDER: Uri = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Documents/${Backups.FOLDER}")
    }
}
