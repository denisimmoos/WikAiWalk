package app.wikaiwalk.core.places

import app.wikaiwalk.core.map.HeardPlaces

/** What [HeardList.remove] took away, for an undo. */
class RemovedPlaces internal constructor(val places: List<YourPlace>, internal val pins: Set<String>)

/** Removes places from "Heard", together with their pins on the map. Stars and photos stay. It writes files, so never use it on the main thread. */
class HeardList(private val places: YourPlaces, private val pins: HeardPlaces) {
    /** By the keys of their articles. When none is left, no pin is left either, also not of a place that was heard too long ago for the list. */
    @Synchronized
    fun remove(keys: Set<String>): RemovedPlaces {
        val gone = places.forgetHeard(keys)
        val isEmpty = places.places.value.none { it.heardAtMillis != null }
        return RemovedPlaces(gone, pins.forget(if (gone.isNotEmpty() && isEmpty) pins.keys.value else gone.flatMap { it.otherKeys + it.article.key }.toSet()))
    }

    @Synchronized
    fun putBack(removed: RemovedPlaces) {
        places.putBack(removed.places)
        pins.putBack(removed.pins)
    }
}
