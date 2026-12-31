package app.wikaiwalk.core.photo

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GalleryNumberTest {
    @Test
    fun `the number is found in what the phone gives for a chosen photo`() {
        assertEquals(1000000033, galleryNumber("content://media/picker/0/com.android.providers.media.photopicker/media/1000000033", 0))
        assertEquals(33, galleryNumber("content://media/picker/10/com.android.providers.media.photopicker/media/33", 10))
        assertEquals(33, galleryNumber("content://media/picker_get_content/0/com.android.providers.media.photopicker/media/33", 0))
        assertEquals(33, galleryNumber("content://com.android.providers.media.documents/document/image%3A33", 0))
        assertEquals(33, galleryNumber("content://media/external/images/media/33", 0))
        assertEquals(33, galleryNumber("content://media/external_primary/images/media/33", 0))
    }

    @Test
    fun `a photo of a cloud, of another user or of another app has none, so that never a wrong one is deleted`() {
        for (address in listOf(
            "content://media/picker/0/com.google.android.apps.photos.cloudpicker/media/33",
            "content://media/picker/10/com.android.providers.media.photopicker/media/33",
            "content://media/picker/0/com.android.providers.media.photopicker/media/33/more",
            "content://com.android.providers.media.documents/document/video%3A33",
            "content://10@com.android.providers.media.documents/document/image%3A33",
            "content://com.android.externalstorage.documents/document/primary%3A33",
            "content://media/external/video/media/33",
            "content://media/external/images/media",
            "content://media/external/images/media/0",
            "content://media/external/images/media/99999999999999999999",
            "",
        )) assertNull(galleryNumber(address, 0), address)
    }
}
