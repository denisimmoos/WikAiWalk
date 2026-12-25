package app.wikaiwalk.ai

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.core.ai.AiProblem
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class ProblemTextTest {
    @Test
    fun `every cause has its own text`() {
        val app: Application = ApplicationProvider.getApplicationContext()
        val texts = AiProblem.entries.map { app.getString(reason(it), "Claude", "platform.claude.com") }
        assertEquals(texts.size, texts.toSet().size)
    }
}
