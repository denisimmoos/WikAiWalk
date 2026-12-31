package app.wikaiwalk.voice

import app.wikaiwalk.TestApplication
import app.wikaiwalk.core.voice.Sound
import app.wikaiwalk.core.voice.VoiceSound
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.assertSame
import kotlin.test.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], application = TestApplication::class)
class SoundFileTest {
    /** Two seconds of 200 Hz. */
    private val tone = Sound(ShortArray(48_000) { (sin(it * 2 * PI * 200 / 24_000) * 9_000).toInt().toShort() }, 24_000)

    private val Sound.seconds get() = samples.size.toDouble() / samplesPerSecond
    private val Sound.waves get() = samples.asList().zipWithNext().count { (one, next) -> one < 0 && next >= 0 } / seconds

    @Test
    fun `a sound for others has the speed and the pitch of the profile`() {
        assertSame(tone, tone.tuned(VoiceSound()))
        val fast = tone.tuned(VoiceSound(speed = 1.25f))
        assertTrue(abs(fast.seconds - 1.6) < 0.05 && abs(fast.waves - 200) < 8, "${fast.seconds} ${fast.waves}")
        // Five half tones are a fourth: 200 becomes 267.
        val high = tone.tuned(VoiceSound(pitch = 5))
        assertTrue(abs(high.seconds - 2) < 0.05 && abs(high.waves - 267) < 10, "${high.seconds} ${high.waves}")
    }
}
