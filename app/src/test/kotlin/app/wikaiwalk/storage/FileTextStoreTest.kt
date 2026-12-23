package app.wikaiwalk.storage

import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNull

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
        blocked.write("a.json", "x")
        assertNull(blocked.read("a.json"))
    }
}
