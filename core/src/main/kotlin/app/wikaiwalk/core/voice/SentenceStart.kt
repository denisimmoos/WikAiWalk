package app.wikaiwalk.core.voice

import kotlin.math.abs

/** The number of a [sentence] in its part, from 0, and when it begins. When the last one is over, it is the number after it. */
data class SentenceStart(val sentence: Int, val millis: Long)

/**
 * Finds the beginning of the sentence that is spoken at [atMillis] in the [sound] of [part]. No voice says
 * when a sentence begins, but every voice is silent for a moment before it. How long the sentences are tells
 * these pauses from those at a comma.
 */
fun sentenceStart(part: String, sound: Sound, atMillis: Long): SentenceStart {
    val loudness = loudnessOf(sound)
    val sentences = SpeakableText.sentences(part)
    val loud = loudness.sorted().getOrNull(loudness.size * 9 / 10) ?: return SentenceStart(0, 0)
    val isQuiet = BooleanArray(loudness.size) { loudness[it] <= loud * QUIET }
    val first = isQuiet.indexOf(false)
    val last = isQuiet.lastIndexOf(false)
    // Nothing to be heard, so no pause can be found either.
    if (first < 0) return SentenceStart(0, 0)
    val at = (atMillis / STEP_MILLIS).toInt()
    if (at > last) return SentenceStart(sentences.size, atMillis)

    val starts = startsOf(sentences, pausesIn(isQuiet, first, last), first, last)
    val (sentence, pause) = starts.lastOrNull { (_, pause) -> pause.first <= at } ?: return SentenceStart(0, 0)
    return SentenceStart(sentence, (pause.last + 1L) * STEP_MILLIS - minOf(LEAD_MILLIS, pause.count() * STEP_MILLIS / 2L))
}

private fun pausesIn(isQuiet: BooleanArray, first: Int, last: Int): List<IntRange> {
    val pauses = mutableListOf<IntRange>()
    var start = -1
    for (step in first..last) {
        if (isQuiet[step]) {
            if (start < 0) start = step
        } else {
            if (start >= 0 && step - start >= SHORTEST_PAUSE) pauses += start until step
            start = -1
        }
    }
    return pauses
}

/**
 * Gives each sentence after the first one its pause: a long one, close to where the sentence should begin. All are
 * chosen together, in their order. A sentence for which no pause fits is left out.
 */
private fun startsOf(sentences: List<String>, pauses: List<IntRange>, first: Int, last: Int): List<Pair<Int, IntRange>> {
    val letters = sentences.map(::lettersToSpeak)
    val all = letters.sum().coerceAtLeast(1)
    val expected = letters.runningFold(0, Int::plus).map { first + (last - first).toDouble() * it / all }
    // As long as a pause between two sentences usually is with this voice.
    val usual = pauses.map { it.count() }.sortedDescending().take(sentences.size - 1).let { it.getOrElse(it.size / 2) { 1 } }

    fun cost(sentence: Int, pause: IntRange): Double {
        val away = abs((pause.first + pause.last) / 2.0 - expected[sentence])
        return away * STEP_MILLIS / 1000 - LONG_COUNTS * minOf(1.0, pause.count().toDouble() / usual)
    }

    // costs[s][p] is the least for the sentences from s on with the pauses from p on.
    val costs = Array(sentences.size + 1) { DoubleArray(pauses.size + 1) }
    for (s in sentences.lastIndex downTo 1) {
        for (p in pauses.size downTo 0) {
            costs[s][p] = costs[s + 1][p]
            if (p < pauses.size) costs[s][p] = minOf(costs[s][p], costs[s][p + 1], costs[s + 1][p + 1] + cost(s, pauses[p]))
        }
    }
    val starts = mutableListOf<Pair<Int, IntRange>>()
    var s = 1
    var p = 0
    while (s < sentences.size && p < pauses.size) {
        when (costs[s][p]) {
            costs[s + 1][p + 1] + cost(s, pauses[p]) -> starts += s++ to pauses[p++]
            costs[s][p + 1] -> p++
            else -> s++
        }
    }
    return starts
}

private fun lettersToSpeak(sentence: String) = sentence.sumOf { if (it.isDigit()) LETTERS_PER_DIGIT else 1 }

/** For every [STEP_MILLIS]. */
private fun loudnessOf(sound: Sound): List<Float> {
    val perStep = sound.samplesPerSecond / 1000 * STEP_MILLIS
    if (perStep <= 0) return emptyList()
    return List(sound.samples.size / perStep) { step ->
        var sum = 0L
        for (sample in step * perStep until (step + 1) * perStep) sum += abs(sound.samples[sample].toInt())
        sum.toFloat() / perStep
    }
}

/** Not compressed. With two channels, [samplesPerSecond] counts the samples of both. */
class Sound(val samples: ShortArray, val samplesPerSecond: Int)

/** From a WAV file with 16 bits, as the voices of the phone write it. Null for everything else. */
fun soundOf(wav: ByteArray): Sound? {
    fun number(at: Int, bytes: Int) = (0 until bytes).fold(0) { sum, byte -> sum or ((wav[at + byte].toInt() and 0xFF) shl (8 * byte)) }
    fun name(at: Int) = String(wav, at, 4, Charsets.ISO_8859_1)
    if (wav.size < 12 || name(0) != "RIFF" || name(8) != "WAVE") return null
    var at = 12
    var perSecond = 0
    while (at + 8 <= wav.size) {
        val length = number(at + 4, 4)
        val content = at + 8
        if (name(at) == "fmt " && content + 16 <= wav.size) {
            if (number(content + 14, 2) != 16) return null
            perSecond = number(content + 4, 4) * number(content + 2, 2)
        } else if (name(at) == "data") {
            // A voice that didn't know the length before writes a wrong one.
            val bytes = if (length in 0..wav.size - content) length else wav.size - content
            return if (perSecond <= 0) null else Sound(ShortArray(bytes / 2) { number(content + 2 * it, 2).toShort() }, perSecond)
        }
        if (length < 0 || length > wav.size - content) return null
        at = content + length + length % 2
    }
    return null
}

private const val STEP_MILLIS = 10

/** In steps. Shorter ones are inside words. */
private const val SHORTEST_PAUSE = 10

/** Compared with the loud places. */
private const val QUIET = 0.04f

/** The voice begins softly, so a little of the pause is heard again too. */
private const val LEAD_MILLIS = 60L

/** In seconds. A pause of the usual length may be so far away from where it should be, one of half the length half as far. */
private const val LONG_COUNTS = 4.0

/** "1890" takes as long as a few words. */
private const val LETTERS_PER_DIGIT = 4
