package app.wikaiwalk.photo

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import app.wikaiwalk.core.photo.Photo
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class PhotoScreenTest {
    @get:Rule
    val screen = createComposeRule()

    /** Otherwise the photo that was just deleted could open again, when the phone is slow after a turn. */
    @Test
    fun `only a swipe reports another photo, not the photo that is there at first`() {
        val photos = listOf(Photo(1, "content://phone/1", 1), Photo(2, "content://phone/2", 2))
        val shown = mutableListOf<Long>()
        val actions = PhotoActions(
            onShare = {}, onPostcard = {}, onShown = { shown += it.id }, onHold = { _, _ -> }, onOpenPlace = {}, onOpenObject = {}, onFindPlace = {},
            onRemove = {}, onRecord = {}, onPlay = {}, onRemoveSound = {}, onShowOnMap = {}, onChangeName = {}, onName = { _, _ -> }, onNameByHand = {},
            onChangeDate = {}, onClose = {},
        )
        screen.setContent { PhotoScreen(photos, photos[0], { ShownPhoto() }, false, null, null, null, actions) }
        screen.waitForIdle()
        assertEquals(emptyList(), shown)
        screen.onNodeWithContentDescription("Next photo").performClick()
        screen.waitForIdle()
        assertEquals(listOf(2L), shown)
    }
}
