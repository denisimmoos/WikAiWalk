package app.wikaiwalk.core.voice

/**
 * Which sentence of [part] is spoken when the [progress] of its sound is known, from 0 to 1. No voice says
 * when a sentence begins, so this takes it that a long sentence takes longer than a short one.
 */
fun spokenSentence(part: String, progress: Float): IntRange {
    val at = progress.coerceIn(0f, 1f) * part.length
    var start = 0
    for (sentence in SpeakableText.sentences(part)) {
        val first = part.indexOf(sentence, start)
        // The splitting may have changed the spaces. Then all of it counts.
        if (first < 0) return part.indices
        val end = first + sentence.length
        if (at < end || end >= part.trimEnd().length) return first until end
        start = end
    }
    return part.indices
}
