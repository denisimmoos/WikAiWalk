package app.wikaiwalk.log

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat
import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class WalkLogFileTest {
    private val app: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun `is written, shared and deleted`() {
        val file = WalkLogFile(app)
        assertFalse(file.exists.value)
        file.append("# one")
        file.append("2,1.0,2.0,3")
        assertTrue(WalkLogFile(app).exists.value)

        val send = IntentCompat.getParcelableExtra(file.shareIntent("Share"), Intent.EXTRA_INTENT, Intent::class.java)!!
        val address = IntentCompat.getParcelableExtra(send, Intent.EXTRA_STREAM, Uri::class.java)!!
        val shared = app.contentResolver.openInputStream(address)!!.use { it.bufferedReader().readText() }
        assertEquals("# one\n2,1.0,2.0,3\n", shared)

        file.delete()
        assertFalse(file.exists.value)
    }
}
