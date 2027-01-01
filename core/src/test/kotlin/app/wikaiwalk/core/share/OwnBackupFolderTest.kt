package app.wikaiwalk.core.share

import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OwnBackupFolderTest {
    private val documents = Files.createTempDirectory("documents").toFile()
    private val place = File(documents, "WikAiWalk")
    private val folder = OwnBackupFolder(place)

    @Test
    fun `the folder is made only when something is saved, and everything can be read again`() {
        assertEquals(emptyList(), folder.names())
        assertNull(folder.photos(isNeeded = false))
        assertFalse(place.exists())
        assertTrue(folder.write("one") { it.write("text".encodeToByteArray()) })
        assertEquals(listOf("one"), folder.names())
        assertEquals("text", folder.read("one") { it.readBytes().decodeToString() })
        assertNull(folder.read("two") { it.readBytes() })
        assertTrue(assertNotNull(folder.photos(isNeeded = true)).write("photo") { it.write(1) })
        assertEquals(listOf("photo"), folder.photos(isNeeded = false)?.names())
        folder.delete("one")
        assertEquals(listOf("WikAiWalk photos"), folder.names())
    }

    @Test
    fun `half a file doesn't stay, and a folder that can't be made is no crash`() {
        assertFalse(folder.write("half") { it.write(1); throw IOException("full") })
        assertEquals(emptyList(), folder.names())
        val blocked = OwnBackupFolder(File(File(documents, "file").apply { writeText("") }, "WikAiWalk"))
        assertFalse(blocked.write("one") { it.write(1) })
        assertNull(blocked.photos(isNeeded = true))
    }
}
