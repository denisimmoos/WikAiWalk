package app.wikaiwalk.voice

import app.wikaiwalk.core.voice.Voice
import app.wikaiwalk.core.voice.VoiceResult
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Writes real sound files that hold only silence. The simulated phone plays them much faster than a real one. */
class SilentVoice(var millisPerPart: Int = 200, var result: (part: Int) -> VoiceResult = { VoiceResult.Done }) : Voice {
    val spoken = mutableListOf<String>()

    override suspend fun speakToFile(text: String, language: String, file: File): VoiceResult {
        val answer = result(spoken.size)
        spoken += text
        if (answer == VoiceResult.Done) file.writeBytes(silence())
        return answer
    }

    companion object {
        /** Long enough that a story doesn't end by itself during a test. */
        const val LONG = 600_000
    }

    private fun silence(): ByteArray {
        val rate = 16_000
        val bytes = rate * 2 * millisPerPart / 1000
        return ByteBuffer.allocate(44 + bytes).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()).putInt(36 + bytes).put("WAVEfmt ".toByteArray()).putInt(16)
            putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
            put("data".toByteArray()).putInt(bytes)
        }.array()
    }
}
