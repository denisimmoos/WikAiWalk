package app.wikaiwalk.core.walk

import kotlinx.coroutines.flow.Flow

/** The step counter of the phone. */
interface StepSource {
    /** Not every phone has one. */
    val isThere: Boolean

    /** All steps since the phone was started, again and again while somebody collects it. Never fails: without a permission, nothing comes. */
    fun counts(): Flow<Long>
}

/** Makes the steps of one walk out of those since the phone was started. */
class StepMeter(steps: Int? = null) {
    /** Null as long as the phone has said nothing. */
    var steps = steps
        private set
    private var last: Long? = null

    fun on(count: Long) {
        val before = last
        last = count
        // After a new start of the phone it begins at 0 again, and what was counted before stays.
        val new = if (before == null || count < before) 0 else count - before
        steps = ((steps ?: 0) + new).coerceAtMost(MOST.toLong()).toInt()
    }

    /** During a pause, or without the permission. The steps until the next count don't belong to the walk. */
    fun rest() {
        last = null
    }

    private companion object {
        const val MOST = 1_000_000
    }
}
