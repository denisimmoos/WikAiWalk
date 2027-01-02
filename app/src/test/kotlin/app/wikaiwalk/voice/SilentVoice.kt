package app.wikaiwalk.voice

import app.wikaiwalk.core.voice.Voice
import app.wikaiwalk.core.voice.VoiceOption
import app.wikaiwalk.core.voice.VoiceResult
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Writes real sound files that hold only silence. */
class SilentVoice(var millisPerPart: Int = 200, var result: (part: Int) -> VoiceResult = { VoiceResult.Done }) : Voice {
    val spoken = mutableListOf<String>()
    /** These take only a moment, whatever [millisPerPart] says. */
    val shortTexts = mutableSetOf<String>()
    val voices = mutableListOf<String?>()
    val languages = mutableListOf<String>()
    /** Lets a test hold up the voice before a part. */
    var beforePart: suspend (part: Int) -> Unit = {}
    var options = listOf(
        VoiceOption("en-us-1", "US", 400, needsInternet = false),
        VoiceOption("en-gb-1", "GB", 500, needsInternet = true),
    )

    override suspend fun options(language: String) = if (language == "en") options else emptyList()

    override suspend fun speakToFile(text: String, language: String, file: File, voice: String?): VoiceResult {
        beforePart(spoken.size)
        val answer = result(spoken.size)
        // Before the test hears of it, and perhaps changes the length for the next one.
        val millis = if (text in shortTexts) 200 else millisPerPart
        voices += voice
        languages += language
        spoken += text
        if (answer == VoiceResult.Done) file.writeBytes(silence(millis))
        return answer
    }

    companion object {
        /** Long enough that a story doesn't end by itself during a test. */
        const val LONG = 60_000
    }

    private fun silence(millis: Int): ByteArray {
        // Small files. The simulated speaker takes all sound at once, so with bigger ones the player sometimes
        // waits for ever: it has used up what is loaded, and the loader thinks there is plenty ahead.
        val rate = 4_000
        val bytes = rate / 1000 * 2 * millis
        return ByteBuffer.allocate(44 + bytes).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()).putInt(36 + bytes).put("WAVEfmt ".toByteArray()).putInt(16)
            putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
            put("data".toByteArray()).putInt(bytes)
        }.array()
    }
}
