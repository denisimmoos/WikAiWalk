package app.wikaiwalk.core

/**
 * Where a panel goes when the finger lets go of it. The [edges] are its steps, the lowest panel first, as the distance
 * of its upper edge from the top of the screen. It began at the step [from], and its edge is [at] now. Each distance
 * longer than [far] counts, and so does a throw. A fast finger downwards has a positive [velocity].
 */
fun stepAfterDrop(from: Int, edges: List<Float>, at: Float, velocity: Float, far: Float, thrown: Float): Int {
    val moved = at - edges[from]
    val way = when {
        velocity > thrown -> -1
        velocity < -thrown -> 1
        moved > far -> -1
        moved < -far -> 1
        else -> return from
    }
    var to = (from + way).coerceIn(edges.indices)
    // A long pull can pass more than one step.
    while (to + way in edges.indices && (edges[to] - at) * way > far) to += way
    return to
}
