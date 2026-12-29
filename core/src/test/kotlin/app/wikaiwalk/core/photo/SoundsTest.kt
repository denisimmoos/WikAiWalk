package app.wikaiwalk.core.photo

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.storage.MemoryTextStore
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SoundsTest {
    private val folder: File = Files.createTempDirectory("sounds").toFile()
    private val store = MemoryTextStore()
    private val photos = Photos(store)
    private val files = SoundFiles(folder)
    private fun started() = Sounds(store, photos, files, WallClock { 5_000 })
    private val sounds = started()

    @AfterTest
    fun cleanUp() {
        folder.deleteRecursively()
    }

    private fun take(address: String) = photos.add(listOf(NewPhoto(address, 1, isOwn = true)), null).single()

    private fun soundOf(address: String) = photos.all.value.first { it.address == address }.sound

    @Test
    fun `a recorded sound stays with its photo, also after a new start`() {
        take("a")
        take("b")
        assertNotNull(sounds.begin("a")).writeBytes(recorded(24.2))
        assertEquals(24, sounds.finish()?.seconds)
        val sound = assertNotNull(Photos(store).all.value.first { it.address == "a" }.sound)
        assertEquals(5_000, sound.recordedAtMillis)
        assertTrue(files.isThere(sound.file))
        assertNull(soundOf("b"))
        assertEquals(listOf("a"), sounds.of(photos.all.value).map { it.address })
    }

    @Test
    fun `what was recorded until Android ended the app is still there`() {
        take("a")
        // The last piece was cut in the middle.
        assertNotNull(sounds.begin("a")).writeBytes(recorded(10.0) + recorded(0.1).copyOf(20))
        val sound = assertNotNull(started().rescue())
        assertEquals(10, sound.seconds)
        assertEquals(sound, soundOf("a"))
        assertNull(started().rescue(), "only once")
    }

    @Test
    fun `nothing is left of an empty one, of one that is thrown away, and without the photo`() {
        take("a")
        assertNotNull(sounds.begin("a"))
        assertNull(sounds.finish())
        assertNotNull(sounds.begin("a")).writeBytes(recorded(9.0))
        sounds.throwAway()
        assertNull(sounds.finish())
        assertNotNull(sounds.begin("gone")).writeBytes(recorded(9.0))
        assertNull(sounds.finish())
        assertNull(soundOf("a"))
        assertEquals(0, folder.list()?.size)
    }

    @Test
    fun `a new sound, a better file and removing leave no old file behind`() {
        val photo = take("a")
        assertNotNull(sounds.begin("a")).writeBytes(recorded(3.0))
        val first = assertNotNull(sounds.finish())
        assertNotNull(sounds.begin("a")).writeBytes(recorded(4.0))
        val second = assertNotNull(sounds.finish())
        assertFalse(files.isThere(first.file))
        val tooLate = assertNotNull(files.new("m4a")).apply { writeText("x") }
        assertFalse(sounds.replace("a", first, tooLate))
        assertFalse(tooLate.exists())
        val better = assertNotNull(files.new("m4a")).apply { writeText("x") }
        assertTrue(sounds.replace("a", second, better))
        assertEquals(better.name, soundOf("a")?.file)
        assertEquals(4, soundOf("a")?.seconds)
        assertEquals(1, folder.list()?.size)
        sounds.remove(photos.all.value.single { it.id == photo.id })
        assertNull(soundOf("a"))
        assertEquals(0, folder.list()?.size)
    }

    @Test
    fun `a list from elsewhere never leads out of the folder`() {
        assertEquals(File(folder, "keys.json"), files.of("../../keys.json"))
        assertEquals(folder, files.of(assertNotNull(files.putBack("../x/../../a/b") { it.write(1); true })).parentFile)
        assertNull(files.putBack("a.m4a") { it.write(1); false })
        assertEquals(1, folder.list()?.size)
    }

    @Test
    fun `quiet places get louder, but never so loud that they crackle`() {
        fun of(vararg peaks: Int) = Loudness().apply {
            // The finger on the button.
            repeat(5) { add(32_000) }
            peaks.forEach(::add)
            repeat(5) { add(32_000) }
        }
        assertEquals(4f, of(500, 7_250, 900).gain)
        assertEquals(8f, of(100, 40).gain, "or else only the noise of the microphone is loud")
        assertEquals(1f, of(32_767, 40).gain)
        assertFalse(of(25_000).isWorthIt)
        assertFalse(of(0, 0).isWorthIt)
        assertFalse(Loudness().isWorthIt)
    }

    @Test
    fun `the picture of a sound has as many parts as wanted, also of a short one`() {
        val loudness = Loudness()
        assertEquals(emptyList(), loudness.wave(3))
        listOf(10, 200, 50, 100, 0, 20).forEach(loudness::add)
        assertEquals(listOf(100, 50, 10), loudness.wave(3))
        assertEquals(12, loudness.wave(12).size)
    }

    @Test
    fun `a video is as large as every phone can make it, and keeps its shape`() {
        assertEquals(1600 to 1200, videoSize(4096, 3072))
        assertEquals(1200 to 1600, videoSize(3072, 4096))
        assertEquals(1440 to 1440, videoSize(3000, 3000))
        assertEquals(640 to 480, videoSize(640, 480))
        for ((width, height) in listOf(1590 to 1516, 9000 to 700, 41 to 3000)) videoSize(width, height).let { (w, h) ->
            assertEquals(0, w % 16 + h % 16)
            assertTrue(w * h <= 1920 * 1088)
        }
    }
}
