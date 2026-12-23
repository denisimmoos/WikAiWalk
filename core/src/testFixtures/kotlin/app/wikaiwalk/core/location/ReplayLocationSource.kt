package app.wikaiwalk.core.location

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Plays a walk from `resources/walks`. Each line is `second,latitude,longitude,accuracy`,
 * `second,off` or `second,on`. Lines with # are comments.
 */
class ReplayLocationSource(private val steps: List<Step>) : LocationSource {
    data class Step(val atMillis: Long, val event: LocationEvent)

    override fun events(): Flow<LocationEvent> = flow {
        var played = 0L
        for (step in steps) {
            delay(step.atMillis - played)
            played = step.atMillis
            emit(step.event)
        }
    }

    companion object {
        fun ofWalk(name: String): ReplayLocationSource {
            val file = "/walks/$name.csv"
            val stream = requireNotNull(ReplayLocationSource::class.java.getResourceAsStream(file)) { "No walk $file" }
            return ReplayLocationSource(
                stream.bufferedReader().readLines().filter { it.isNotBlank() && !it.startsWith("#") }.map(::parse),
            )
        }

        private fun parse(line: String): Step {
            val parts = line.split(",")
            val atMillis = parts[0].toLong() * 1000
            return Step(
                atMillis,
                when (parts[1]) {
                    "off" -> LocationEvent.SwitchedOff
                    "on" -> LocationEvent.SwitchedOn
                    else -> LocationEvent.Fix(
                        Position(parts[1].toDouble(), parts[2].toDouble(), parts[3].toDouble(), atMillis),
                    )
                },
            )
        }
    }
}
