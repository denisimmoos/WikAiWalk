package app.wikaiwalk.core.wiki

import kotlin.test.Test
import kotlin.test.assertEquals

class LocalLanguagesTest {
    @Test
    fun `a phone and Wikipedia have different codes for a few languages`() {
        val codes = mapOf("nb-NO" to "no", "nn" to "no", "fil-PH" to "tl", "iw-IL" to "he", "in" to "id", "de-CH" to "de", "zh-Hans-CN" to "zh")
        assertEquals(codes, codes.mapValues { appLanguageOf(it.key) })
        for (code in listOf("no", "tl", "he", "de")) assertEquals(code, appLanguageOf(androidLanguageOf(code)))
    }
}
