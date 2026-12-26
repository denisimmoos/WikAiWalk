package app.wikaiwalk.core.ai

import kotlin.random.Random

/** How a story begins, so that the guide doesn't introduce every place in the same way. */
enum class Opening(val text: String) {
    Look("something that can be seen here"),
    Question("a question to the listeners that the story then answers"),
    Surprise("the most surprising fact"),
    Past("a moment from the history of this place"),
    Name("the name of this place, and what it is"),
    Comparison("a comparison with something that the listeners know"),
    ;

    companion object {
        /** Never the same one twice in a row. */
        fun after(last: Opening?, random: Random = Random): Opening = (entries - setOfNotNull(last)).random(random)
    }
}
