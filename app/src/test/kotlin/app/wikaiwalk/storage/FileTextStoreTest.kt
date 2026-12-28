package app.wikaiwalk.storage

import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.FileNotFoundException
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class FileTextStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `keeps the last text and survives a folder that is gone`() {
        val store = FileTextStore(folder.root)
        assertNull(store.read("a.json"))
        store.write("a.json", "one")
        store.write("a.json", "zwei ü")
        assertEquals("zwei ü", FileTextStore(folder.root).read("a.json"))

        val blocked = FileTextStore(File(folder.newFile("file"), "inside"))
        assertFalse(blocked.write("a.json", "x"))
        assertNull(blocked.read("a.json"))
        assertFalse(blocked.exists("a.json"))
    }

    @Test
    fun `a file that can't be read is not the same as none, and is tried more than once`() {
        FileTextStore(folder.root).write("a.json", "one")
        var failures = 1
        val shaky = FileTextStore(folder.root) { if (failures-- > 0) throw FileNotFoundException("Too many open files") else it.readBytes() }
        assertEquals("one", shaky.read("a.json"))
        failures = 100
        assertNull(shaky.read("a.json"))
        assertTrue(shaky.exists("a.json"))
        assertFalse(shaky.exists("b.json"))
        assertTrue(shaky.setAside("a.json", "a-broken.json"))
        assertEquals("one", FileTextStore(folder.root).read("a-broken.json"))
    }
}
