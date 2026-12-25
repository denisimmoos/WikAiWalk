package app.wikaiwalk

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo

/** From the map to a topic of the global settings, and there to a row. */
fun ComposeTestRule.openSettings(topic: String, vararg rows: String) {
    onNodeWithContentDescription("Global settings").performClick()
    openTopic(topic, *rows)
}

fun ComposeTestRule.openTopic(topic: String, vararg rows: String) {
    // A topic can have a row of the same name.
    onAllNodes(hasText(topic)).onFirst().performScrollTo().performClick()
    for (row in rows) onAllNodes(hasText(row)).onLast().performScrollTo().performClick()
}

/** Every page has the same round button. */
fun ComposeTestRule.close() = onNodeWithContentDescription("Close").performClick()
