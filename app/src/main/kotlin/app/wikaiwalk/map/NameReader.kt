package app.wikaiwalk.map

import android.graphics.Bitmap
import android.util.Log
import androidx.core.graphics.createBitmap
import app.wikaiwalk.core.map.Point
import app.wikaiwalk.core.map.ReadWord
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.atan2
import kotlin.math.hypot

/** Reads the words in a picture of the map. The positions are pixels of the picture. */
fun interface NameReader {
    /** Loads what the first reading needs, so that the user doesn't have to wait for it. */
    suspend fun prepare() {}

    /** Never throws. Empty when nothing can be read. */
    suspend fun read(picture: Bitmap): List<ReadWord>
}

/** Google's ML Kit. Its model is in the app, so it works without internet, and the picture stays on the phone. */
class MlKitNameReader : NameReader {
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    override suspend fun prepare() {
        read(createBitmap(64, 64))
    }

    override suspend fun read(picture: Bitmap): List<ReadWord> = suspendCancellableCoroutine { waiting ->
        fun failed(e: Throwable) {
            Log.w("NameReader", "The map can't be read", e)
            if (waiting.isActive) waiting.resume(emptyList())
        }
        try {
            recognizer.process(InputImage.fromBitmap(picture, 0))
                .addOnSuccessListener { text -> if (waiting.isActive) waiting.resume(text.textBlocks.flatMap { it.lines }.flatMap { it.elements }.mapNotNull(::word)) }
                .addOnFailureListener { failed(it) }
        } catch (e: RuntimeException) {
            failed(e)
        } catch (e: LinkageError) {
            failed(e) // The reader is only in the app for phones with 64 bits.
        }
    }

    private fun word(word: Text.Element): ReadWord? {
        val corners = word.cornerPoints?.takeIf { it.size == 4 } ?: return null
        val (start, end, _, below) = corners
        return ReadWord(
            word.text,
            Point(corners.sumOf { it.x } / 4.0, corners.sumOf { it.y } / 4.0),
            width = hypot((end.x - start.x).toDouble(), (end.y - start.y).toDouble()),
            height = hypot((below.x - start.x).toDouble(), (below.y - start.y).toDouble()),
            angle = Math.toDegrees(atan2((end.y - start.y).toDouble(), (end.x - start.x).toDouble())),
        )
    }
}
