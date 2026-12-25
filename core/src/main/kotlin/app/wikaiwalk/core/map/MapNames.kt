package app.wikaiwalk.core.map

import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** A word that was read in a picture of the map. [angle] is in degrees, clockwise, and 0 for a level one. */
data class ReadWord(val text: String, val middle: Point, val width: Double, val height: Double, val angle: Double = 0.0)

/** A name on the map, and where its middle is. */
data class ReadName(val text: String, val middle: Point)

/**
 * The name that a tap at [tap] means: the text under the finger, or the nearest one within [reach]. The
 * map writes a name in centred lines that are [lineSpacing] apart, and below its symbol. So a tap on the
 * symbol means the text below it, rather than the one above.
 */
fun nameAt(words: List<ReadWord>, tap: Point, reach: Double, lineSpacing: Double): ReadName? {
    // Numbers of houses are no names, but can be a part of one.
    val nearest = words.filter { word -> word.text.any(Char::isLetter) }
        .map { it to it.distanceTo(tap) }.filter { it.second <= reach }.minByOrNull { it.second }?.first ?: return null
    val turned = words.filter { abs(it.angle - nearest.angle) <= if (min(it.width, nearest.width) < it.height * SHORT) ANGLE_OF_SHORT else ANGLE }
        .map { Turned(it, nearest.angle) }
    val lines = turned.lines().filter { line -> line.words.any { it.word.text.count(Char::isLetter) >= FEWEST_LETTERS } }
    val name = mutableListOf(lines.firstOrNull { line -> line.words.any { it.word === nearest } } ?: return null)
    while (true) {
        name += lines.firstOrNull { other -> other !in name && name.any { it.isNextTo(other, lineSpacing) } } ?: break
    }
    val read = name.sortedBy { it.down }.flatMap { it.words }.map { it.word }
    return ReadName(read.joinToString(" ") { it.text }, Point(read.sumOf { it.middle.x } / read.size, read.sumOf { it.middle.y } / read.size))
}

/** From the edge of the word, and longer when the word is above. */
private fun ReadWord.distanceTo(tap: Point): Double {
    val finger = tap.turned(angle)
    val at = middle.turned(angle)
    val away = max(0.0, abs(finger.y - at.y) - height / 2)
    return hypot(max(0.0, abs(finger.x - at.x) - width / 2), if (finger.y > at.y) away * ABOVE else away)
}

/** So that text with this [angle] is level. */
private fun Point.turned(angle: Double): Point {
    val turn = Math.toRadians(-angle)
    return Point(x * cos(turn) - y * sin(turn), x * sin(turn) + y * cos(turn))
}

private class Turned(val word: ReadWord, angle: Double) {
    val at = word.middle.turned(angle)
    val left get() = at.x - word.width / 2
    val right get() = at.x + word.width / 2
}

private class ReadLine(val words: List<Turned>) {
    val down = words.sumOf { it.at.y } / words.size
    val middle = (words.first().left + words.last().right) / 2

    fun isNextTo(other: ReadLine, lineSpacing: Double) =
        abs(down - other.down) in lineSpacing * CLOSEST_LINE..lineSpacing * FURTHEST_LINE && abs(middle - other.middle) < lineSpacing * CENTRED
}

/** Words with no more than a space between them. */
private fun List<Turned>.lines(): List<ReadLine> {
    val lines = mutableListOf<MutableList<Turned>>()
    for (word in sortedBy { it.left }) {
        val line = lines.firstOrNull { line ->
            val last = line.last()
            val size = (last.word.height + word.word.height) / 2
            word.left - last.right < size * SPACE && abs(word.at.y - last.at.y) < size * SAME_LINE
        }
        if (line != null) line += word else lines += mutableListOf(word)
    }
    return lines.map(::ReadLine)
}

/**
 * Whether a [name] of OpenStreetMap is the one that was [read]. Single letters can be read wrong, and
 * the map shortens some names.
 */
fun isSameName(read: String, name: String): Boolean {
    val (short, long) = listOf(read, name).map(::plain).sortedBy { it.length }
    if (short.length >= SHORTEST_PART && short in long) return true
    return long.isNotEmpty() && differences(short, long) <= long.length / LETTERS_FOR_A_MISTAKE
}

/** Without accents, because dots on the map look like them. */
private fun plain(name: String) = Normalizer.normalize(name.lowercase(), Normalizer.Form.NFD).filter(Char::isLetterOrDigit)

/** How many letters must be changed, added or removed to get from one to the other. */
private fun differences(one: String, other: String): Int {
    var before = IntArray(other.length + 1) { it }
    for (i in one.indices) {
        val now = IntArray(other.length + 1)
        now[0] = i + 1
        for (j in other.indices) {
            now[j + 1] = minOf(now[j] + 1, before[j + 1] + 1, before[j] + if (one[i] == other[j]) 0 else 1)
        }
        before = now
    }
    return before.last()
}

private const val FEWEST_LETTERS = 2
private const val ABOVE = 2.0

/** The direction of a short word is hard to see. */
private const val SHORT = 2.0
private const val ANGLE = 8.0
private const val ANGLE_OF_SHORT = 16.0
private const val SPACE = 0.6
private const val SAME_LINE = 0.4
private const val CLOSEST_LINE = 0.7
private const val FURTHEST_LINE = 1.25
private const val CENTRED = 0.25
private const val SHORTEST_PART = 5
private const val LETTERS_FOR_A_MISTAKE = 5
