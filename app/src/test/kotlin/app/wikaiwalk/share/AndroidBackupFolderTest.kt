package app.wikaiwalk.share

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.TestApplication
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = TestApplication::class)
class AndroidBackupFolderTest {
    /** A cloud that needs some looks until it shows everything. */
    class SlowCloud : ContentProvider() {
        override fun onCreate() = true

        override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?): Cursor {
            looks++
            return MatrixCursor(arrayOf(Document.COLUMN_DISPLAY_NAME, Document.COLUMN_DOCUMENT_ID)).apply {
                addRow(arrayOf("new", "1"))
                if (looks > loadingLooks) addRow(arrayOf("old", "2"))
                extras = Bundle().apply { putBoolean(DocumentsContract.EXTRA_LOADING, looks <= loadingLooks) }
            }
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
    }

    private fun folder(loading: Int): AndroidBackupFolder {
        looks = 0
        loadingLooks = loading
        Robolectric.setupContentProvider(SlowCloud::class.java, "cloud.test")
        return AndroidBackupFolder(ApplicationProvider.getApplicationContext(), "content://cloud.test/tree/root", lookAgainMillis = 0)
    }

    @Test
    fun `a folder that is still loading after the last look is not complete`() {
        val folder = folder(loading = 100)
        assertEquals(listOf("new"), folder.names())
        assertFalse(folder.isWhole)
    }

    @Test
    fun `a folder that has loaded meanwhile is complete`() {
        val folder = folder(loading = 3)
        assertEquals(listOf("new", "old"), folder.names())
        assertTrue(folder.isWhole)
    }

    private companion object {
        var looks = 0
        var loadingLooks = 0
    }
}
