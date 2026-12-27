package app.wikaiwalk.wiki

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.wiki.Article
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 37])
class PlaceItemTest {
    @get:Rule
    val screen = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `a picture is loaded as soon as a part of its row can be seen, and not before`() {
        val loaded = mutableListOf<String>()
        screen.setContent {
            val height = LocalWindowInfo.current.containerDpSize.height
            Column(Modifier.verticalScroll(rememberScrollState())) {
                // Each row is 80 dp high, so the second one is cut and the third one is outside.
                Spacer(Modifier.height(height - 120.dp))
                for (name in listOf("Whole", "Cut", "Outside")) {
                    val article = Article(id = name.length.toLong(), language = "en", title = name, latitude = 43.3, longitude = -1.9, url = "https://x", revision = 1, imageUrl = "https://x/$name.jpg")
                    PlaceItem(Place(article, 100.0), onSelect = {}, thumbnail = { loaded += it.title; null })
                }
            }
        }
        screen.waitForIdle()
        assertEquals(listOf("Whole", "Cut"), loaded)
    }
}
