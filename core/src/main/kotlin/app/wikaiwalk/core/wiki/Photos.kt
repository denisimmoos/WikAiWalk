package app.wikaiwalk.core.wiki

/**
 * Whether a file of Wikimedia, by its name, shows what the user sees. Maps, coats of arms and logos are
 * nearly always drawings (SVG, PNG, GIF), and some are scans that say so in their name.
 */
internal fun isPhoto(fileName: String): Boolean {
    if (fileName.substringAfterLast('.').lowercase() !in PHOTO_TYPES) return false
    val words = fileName.lowercase().split(Regex("[^\\p{L}]+"))
    return words.none { word -> word in DRAWINGS || DRAWING_ENDS.any { word.endsWith(it) } }
}

/** A small version of the image for lists, or null when there is no photo. */
fun Article.thumbnailUrl(): String? {
    val address = imageUrl?.substringBefore('?') ?: return null
    if (!isPhoto(address.substringAfterLast('/'))) return null
    // An image that is small already has no width in its address.
    return address.replace(Regex("/\\d+px-(?=[^/]*$)"), "/${THUMBNAIL_PIXELS}px-")
}

/** One of the few widths that Wikimedia keeps ready. */
private const val THUMBNAIL_PIXELS = 250
private val PHOTO_TYPES = setOf("jpg", "jpeg", "tif", "tiff", "webp")
private val DRAWINGS = setOf("map", "mapa", "mappa", "carte", "wappen", "arms", "blason", "escudo", "stemma", "logo", "locator")
private val DRAWING_ENDS = listOf("karte", "wappen", "lageplan", "stadtplan")
