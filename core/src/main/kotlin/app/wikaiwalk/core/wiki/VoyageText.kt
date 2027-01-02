package app.wikaiwalk.core.wiki

/** Of a travel guide, what a story can use. The rest is long, old soon, and the AI is paid by length. */
internal object VoyageText {
    fun short(article: String): String {
        val headings = PART.findAll(article).toList()
        val beginning = article.take(headings.firstOrNull()?.range?.first ?: article.length)
        val parts = headings.mapIndexedNotNull { i, heading ->
            val text = article.substring(heading.range.first, headings.getOrNull(i + 1)?.range?.first ?: article.length)
            if (heading.groupValues[1].trim().lowercase() in PRACTICAL) null else cut(text)
        }
        return (listOf(beginning) + parts).joinToString("\n").replace(POINT, " ")
    }

    /** Between two lines, so that no sentence ends in the middle. */
    private fun cut(text: String): String = if (text.length <= MOST_OF_A_PART) text else text.take(MOST_OF_A_PART).substringBeforeLast('\n')

    private const val MOST_OF_A_PART = 7_000
    private val PART = Regex("""^==([^=].*?)==\s*$""", RegexOption.MULTILINE)

    /** The numbers behind the signs of its map, latitude and longitude without a space. */
    private val POINT = Regex("""\u200B?\s*-?\d{1,3}\.\d{3,}-?\d{1,3}\.\d+\u200B?""")

    /** In the languages that the app has texts for. In others all of it stays. */
    private val PRACTICAL = setOf(
        "get in", "get around", "sleep", "connect", "cope", "go next", "work", "learn", "stay safe", "stay healthy", "buy",
        "anreise", "mobilität", "unterkunft", "post und telekommunikation", "praktische hinweise", "ausflüge", "arbeiten", "lernen", "sicherheit", "gesundheit", "einkaufen",
        "auslandsvertretungen", "literatur", "weblinks", "einzelnachweise",
        "aller", "circuler", "se loger", "communiquer", "gérer le quotidien", "aux environs", "travailler", "apprendre", "sécurité", "santé", "acheter",
        "come arrivare", "come spostarsi", "dove alloggiare", "come restare in contatto", "nei dintorni", "opportunità di lavoro", "opportunità di studio", "sicurezza", "situazione sanitaria", "acquisti",
        "llegar", "desplazarse", "dormir", "comunicaciones", "próximo destino", "alrededores", "trabajar", "aprender", "seguridad", "salud", "comprar",
    )
}
