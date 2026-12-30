package app.wikaiwalk.core.walk

import app.wikaiwalk.core.location.Position
import app.wikaiwalk.core.photo.Spot
import app.wikaiwalk.core.photo.metersTo
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/** Where the user has walked. Between two [lines] is a gap, in which nobody knows the way. */
@Serializable(with = WaySerializer::class)
data class Way(val lines: List<List<Spot>> = emptyList()) {
    val spots: List<Spot> get() = lines.flatten()

    fun with(spot: Spot, isAfterGap: Boolean): Way =
        if (isAfterGap || lines.isEmpty()) Way(lines.filter { it.isNotEmpty() } + listOf(listOf(spot))) else Way(lines.dropLast(1) + listOf(lines.last() + spot))
}

/** Each line as a short text, five letters or so for a point. A tour of some hours stays small. */
internal object WaySerializer : KSerializer<Way> {
    private val texts = ListSerializer(String.serializer())
    override val descriptor: SerialDescriptor = texts.descriptor
    override fun serialize(encoder: Encoder, value: Way) = encoder.encodeSerializableValue(texts, value.lines.map(::lineToText))
    override fun deserialize(decoder: Decoder) = Way(decoder.decodeSerializableValue(texts).map(::textToLine).filter { it.isNotEmpty() })
}

/** The [encoded polyline](https://developers.google.com/maps/documentation/utilities/polylinealgorithm) that many map apps use. It is exact to about a metre. */
internal fun lineToText(line: List<Spot>): String {
    val text = StringBuilder()
    var latitude = 0
    var longitude = 0
    fun add(change: Int) {
        var left = if (change < 0) (change shl 1).inv() else change shl 1
        while (left >= 0x20) {
            text.append((0x20 or (left and 0x1f)).plus(63).toChar())
            left = left ushr 5
        }
        text.append((left + 63).toChar())
    }
    for (spot in line) {
        val nextLatitude = (spot.latitude * EXACT).roundToInt()
        val nextLongitude = (spot.longitude * EXACT).roundToInt()
        add(nextLatitude - latitude)
        add(nextLongitude - longitude)
        latitude = nextLatitude
        longitude = nextLongitude
    }
    return text.toString()
}

/** What can't be read is left out, because a file may come from anywhere. */
internal fun textToLine(text: String): List<Spot> {
    val line = mutableListOf<Spot>()
    var at = 0
    fun next(): Int? {
        var value = 0
        var shift = 0
        while (at < text.length && shift <= 30) {
            val part = text[at++].code - 63
            if (part !in 0..63) return null
            value = value or ((part and 0x1f) shl shift)
            if (part < 0x20) return if (value and 1 != 0) (value ushr 1).inv() else value ushr 1
            shift += 5
        }
        return null
    }
    var latitude = 0
    var longitude = 0
    while (at < text.length) {
        latitude += next() ?: break
        longitude += next() ?: break
        line += Spot.of(latitude / EXACT, longitude / EXACT) ?: break
    }
    return line
}

private const val EXACT = 100_000.0

/**
 * Makes a calm line of the positions of the phone. Inexact ones are left out, small jumps are smoothed away, and
 * whoever stands still adds nothing. Without a position for a while, there is a gap that nobody guesses.
 */
class WayTracker(way: Way = Way(), meters: Double = 0.0) {
    var way = way
        private set
    var meters = meters
        private set

    /** Where the user probably is, and how sure that is, in metres. */
    private var here: Spot? = null
    private var doubt = 0.0
    private var seenMillis = 0L

    /** The last point of the line. */
    private var last: Spot? = null

    /** The way since [last] is not known. */
    private var isGap = way.lines.isNotEmpty()

    /** Grows with a very long way, so that the number of points stays small. */
    private var step = STEP_METERS
    private var jumps = 0

    /** During a pause. What the user walks until the next position isn't drawn. */
    fun rest() {
        here = null
        isGap = true
    }

    /** Whether the way has grown. */
    fun on(position: Position): Boolean {
        val accuracy = position.accuracyMeters
        if (accuracy > WORST_ACCURACY_METERS) return false
        val spot = Spot.of(position.latitude, position.longitude) ?: return false
        val seconds = (position.timeMillis - seenMillis) / 1_000.0
        if (here != null && seconds <= 0) return false
        val speed = position.course?.metersPerSecond
        if (here != null && seconds > GAP_SECONDS) rest()
        val before = here
        if (before != null && before.metersTo(spot) > FASTEST * seconds + accuracy + FREE_METERS) {
            // One wrong position, or the ones before were wrong.
            if (++jumps < BELIEVED_JUMPS) return false
            rest()
        }
        jumps = 0
        seenMillis = position.timeMillis
        val now = if (here == null) {
            doubt = accuracy
            spot
        } else {
            // The usual filter for such positions: an exact one counts much, an inexact one little.
            val moves = max(speed ?: USUAL_SPEED, SLOWEST_SPEED)
            val expected = doubt * doubt + seconds * moves * moves
            val share = expected / (expected + accuracy * accuracy)
            doubt = sqrt((1 - share) * expected)
            checkNotNull(before).towards(spot, share)
        }
        here = now
        val from = last
        if (from == null || isGap) {
            // After a rest at the same place, the line simply goes on.
            if (from != null && from.metersTo(now) <= max(step, accuracy)) isGap = false else add(now, isAfterGap = true)
            return from == null || last != from
        }
        val moved = from.metersTo(now)
        // Someone who stands can have positions that wander about. A long way proves that it isn't so.
        val least = when {
            speed == null -> max(step, accuracy * 2)
            speed < STANDING -> max(STANDING_METERS, accuracy * 1.5)
            else -> max(step, accuracy)
        }
        if (moved < least) return false
        meters += moved
        add(now, isAfterGap = false)
        return true
    }

    private fun add(spot: Spot, isAfterGap: Boolean) {
        way = way.with(spot, isAfterGap)
        last = spot
        isGap = false
        if (way.lines.sumOf { it.size } <= MOST_POINTS) return
        step *= 2
        way = Way(way.lines.map { line -> line.filterIndexed { index, _ -> index % 2 == 0 || index == line.lastIndex } })
    }

    private fun Spot.towards(other: Spot, share: Double) = Spot(
        latitude + (other.latitude - latitude) * share,
        longitude + ((other.longitude - longitude + 540).mod(360.0) - 180) * share,
    )

    companion object {
        const val STEP_METERS = 10.0
        const val WORST_ACCURACY_METERS = 30.0
        const val MOST_POINTS = 4_000

        /** Longer than the pause between two positions with the screen off. */
        private const val GAP_SECONDS = 60.0

        /** In metres per second, faster than any train on a walk. */
        private const val FASTEST = 70.0
        private const val FREE_METERS = 50.0
        private const val BELIEVED_JUMPS = 3
        private const val USUAL_SPEED = 1.5
        private const val SLOWEST_SPEED = 0.3
        private const val STANDING = 0.3
        private const val STANDING_METERS = 30.0
    }
}
