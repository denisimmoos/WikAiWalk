package app.wikaiwalk.core.photo

/**
 * The number of a photo in the gallery of the phone. Only with it, Android can ask the user whether the app may delete a
 * photo that it hasn't taken itself. Null when the [address] doesn't tell it, for example for a photo that is only in a
 * cloud or belongs to another [user] of the phone.
 */
fun galleryNumber(address: String, user: Int): Long? {
    val picked = PICKED.matchEntire(address)
    if (picked != null && picked.groupValues[1] != user.toString()) return null
    return (picked?.groupValues?.get(2) ?: OTHERS.matchEntire(address)?.groupValues?.get(1))?.toLongOrNull()?.takeIf { it > 0 }
}

/** From Android's photo picker, with the number of the user first. A photo in a cloud has the name of another app in it. */
private val PICKED = Regex("content://media/picker(?:_get_content)?/(\\d+)/com\\.android\\.providers\\.media\\.photopicker/media/(\\d+)")

/** From the list of files, which older phones show instead, or from the gallery itself. */
private val OTHERS = Regex("content://(?:com\\.android\\.providers\\.media\\.documents/document/image(?::|%3A|%3a)|media/external(?:_primary)?/images/media/)(\\d+)")
