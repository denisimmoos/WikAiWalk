package app.wikaiwalk.core.voice

/** A short text to compare voices with, in the language they speak. */
fun sampleText(language: String): String = SAMPLES[language] ?: COUNTING

/** Every voice reads digits in its own language. */
private const val COUNTING = "1, 2, 3, 4, 5, 6, 7, 8, 9, 10."

private val SAMPLES = mapOf(
    "en" to "Look up at the old tower. For three hundred years, a guard lived up there and watched over the town.",
    "de" to "Schau hinauf zum alten Turm. Dreihundert Jahre lang wohnte dort oben ein Wächter und passte auf die Stadt auf.",
    "fr" to "Regarde la vieille tour. Pendant trois cents ans, un gardien y a vécu et a veillé sur la ville.",
    "it" to "Guarda la vecchia torre. Per trecento anni un guardiano ha vissuto lassù e ha vegliato sulla città.",
    "es" to "Mira la vieja torre. Durante trescientos años, un guardián vivió allí arriba y cuidó de la ciudad.",
    "pt" to "Olha para a velha torre. Durante trezentos anos, um guarda viveu lá em cima e cuidou da cidade.",
    "nl" to "Kijk eens naar de oude toren. Driehonderd jaar lang woonde daar een wachter die over de stad waakte.",
)
