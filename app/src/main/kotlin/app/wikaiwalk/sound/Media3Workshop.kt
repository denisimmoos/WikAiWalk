package app.wikaiwalk.sound

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.graphics.scale
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.AudioEncoderSettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import app.wikaiwalk.core.photo.SoundWorkshop
import app.wikaiwalk.core.photo.videoSize
import app.wikaiwalk.photo.PhotoFiles
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** With the encoders of the phone. */
@OptIn(UnstableApi::class)
class Media3Workshop(private val context: Context, private val photos: PhotoFiles, private val folder: File) : SoundWorkshop {
    override suspend fun louder(sound: File, gain: Float, to: File): Boolean {
        val louder = EditedMediaItem.Builder(MediaItem.fromUri(sound.toUri()))
            .setRemoveVideo(true)
            .setEffects(Effects(listOf(Louder(gain)), emptyList()))
            .build()
        return export(Composition.Builder(EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO)).addItem(louder).build()).build(), to) {}
    }

    override suspend fun video(address: String, sound: File, seconds: Int, to: File, onProgress: (Int) -> Unit): Boolean {
        val picture = withContext(Dispatchers.IO) { fittingPicture(address) } ?: return false
        return try {
            val shown = EditedMediaItem.Builder(MediaItem.Builder().setUri(picture.toUri()).setMimeType(MimeTypes.IMAGE_JPEG).setImageDurationMs(seconds.coerceAtLeast(1) * 1_000L).build())
                .setFrameRate(PICTURES_A_SECOND)
                .build()
            val heard = EditedMediaItem.Builder(MediaItem.fromUri(sound.toUri())).setRemoveVideo(true).build()
            val both = Composition.Builder(
                EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_VIDEO)).addItem(shown).build(),
                EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO)).addItem(heard).build(),
            ).build()
            export(both, to, onProgress)
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { picture.delete() }
        }
    }

    /** With sides that every encoder takes. */
    private fun fittingPicture(address: String): File? {
        val picture = photos.load(address, LOADED_SIDE) ?: return null
        return try {
            val (width, height) = videoSize(picture.width, picture.height)
            folder.mkdirs()
            val file = File.createTempFile("video", ".jpg", folder)
            val fitting = picture.scale(width, height)
            val isWritten = file.outputStream().use { fitting.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            if (fitting !== picture) fitting.recycle()
            file.takeIf { isWritten }
        } catch (e: IOException) {
            Log.w(TAG, "Can't write the picture for a video", e)
            null
        } catch (e: OutOfMemoryError) {
            Log.w(TAG, "Can't write the picture for a video", e)
            null
        } finally {
            picture.recycle()
        }
    }

    /** False when the phone can't do it. Nothing is left of an unfinished file. */
    private suspend fun export(what: Composition, to: File, onProgress: (Int) -> Unit): Boolean = withContext(Dispatchers.Main) {
        var isDone = false
        try {
            val encoders = DefaultEncoderFactory.Builder(context)
                .setRequestedAudioEncoderSettings(AudioEncoderSettings.Builder().setBitrate(SOUND_BITS).build())
                .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(PICTURE_BITS).build())
                .build()
            val transformer = Transformer.Builder(context)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setEncoderFactory(encoders)
                .build()
            isDone = coroutineScope {
                val watching = launch {
                    val progress = ProgressHolder()
                    while (isActive) {
                        delay(PROGRESS_MILLIS)
                        if (transformer.getProgress(progress) == Transformer.PROGRESS_STATE_AVAILABLE) onProgress(progress.progress)
                    }
                }
                suspendCancellableCoroutine { waiting ->
                    transformer.addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            if (waiting.isActive) waiting.resume(true)
                        }

                        override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                            Log.w(TAG, "Can't make the file", exportException)
                            if (waiting.isActive) waiting.resume(false)
                        }
                    })
                    waiting.invokeOnCancellation { context.mainExecutor.execute(transformer::cancel) }
                    transformer.start(what, to.path)
                }.also { watching.cancel() }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: RuntimeException) {
            // The encoders are different on every phone.
            Log.w(TAG, "Can't make the file", e)
        } finally {
            if (!isDone) withContext(NonCancellable + Dispatchers.IO) { to.delete() }
        }
        isDone
    }

    /** The finger on the button at the ends may be louder than what fits. It is cut off there and doesn't crackle. */
    internal class Louder(private val gain: Float) : BaseAudioProcessor() {
        override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
            if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
            return inputAudioFormat
        }

        override fun queueInput(inputBuffer: ByteBuffer) {
            val louder = replaceOutputBuffer(inputBuffer.remaining())
            while (inputBuffer.hasRemaining()) louder.putShort((inputBuffer.getShort() * gain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
            louder.flip()
        }
    }

    private companion object {
        const val TAG = "Media3Workshop"
        const val LOADED_SIDE = 1920

        /** The picture never changes, so few are enough, and a long sound is ready sooner. */
        const val PICTURES_A_SECOND = 10
        const val PICTURE_BITS = 1_000_000
        const val SOUND_BITS = 192_000
        const val PROGRESS_MILLIS = 200L
    }
}
