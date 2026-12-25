package app.wikaiwalk.core.places

/** The small picture on the pin of a place. */
enum class Symbol {
    /** Nothing is known, so the pin only has a dot. */
    Place,
    Castle, Church, Square, Building, Beach, Water, Park, Cafe,
}

/**
 * What stands there, from the short description of a place in Wikipedia or in OpenStreetMap, or else from
 * its name. A wrong symbol would be worse than none, so only clear words count.
 */
fun symbolOf(language: String, vararg texts: String?): Symbol {
    for (text in texts) {
        // "Museum in the castle of Turin" is about a museum, so only the words before "in" count.
        val subject = text?.lowercase()?.split(SUBJECT_END, limit = 2)?.first() ?: continue
        val words = WORD.findAll(subject).map { it.value }.toList()
        // A "church square" is a square: in English and German the last word says what it is.
        val ordered = if (language in LAST_WORD_DECIDES) words.reversed() else words
        ordered.firstNotNullOfOrNull(::symbolOfWord)?.let { return it }
    }
    return Symbol.Place
}

private fun symbolOfWord(word: String): Symbol? = WORDS.entries.firstOrNull { (_, known) ->
    known.any { if (it.startsWith("*")) word.endsWith(it.drop(1)) else word == it }
}?.key

private val LAST_WORD_DECIDES = setOf("en", "de")
private val SUBJECT_END =
    Regex("[,;(]| (?:in|of|with|mit|at|on|near|im|am|an|auf|bei|von|der|des|de|du|del|della|dell|di|en|dans|à|nel|nella) ")
private val WORD = Regex("[\\p{L}-]+")

/** English, German, French, Italian and Spanish. A word with a star also counts at the end of a longer one. */
private val WORDS = mapOf(
    Symbol.Cafe to words("café cafe coffee restaurant bar pub bakery *restaurant *café gasthaus gasthof *bäckerei boulangerie ristorante trattoria panetteria restaurante panadería"),
    Symbol.Beach to words("beach *strand plage spiaggia playa"),
    Symbol.Church to words(
        "church cathedral chapel abbey monastery basilica convent priory *kirche *kapelle *kloster dom *münster *kathedrale *basilika stift " +
            "église cathédrale chapelle abbaye monastère basilique couvent collégiale chiesa cattedrale duomo cappella abbazia monastero convento " +
            "iglesia catedral capilla abadía monasterio ermita",
    ),
    Symbol.Castle to words(
        "castle fortress fort citadel tower fortification *schloss *burg *festung *turm *burgruine stadttor stadtmauer " +
            "château forteresse citadelle tour castello fortezza torre rocca castillo fortaleza alcázar",
    ),
    Symbol.Square to words("square plaza marketplace *platz marktplatz place piazza piazzale plaça"),
    Symbol.Park to words(
        "park garden gardens forest hill mountain cemetery *park *garten *wald *hügel *berg *friedhof jardin parc forêt colline montagne cimetière " +
            "giardino parco bosco collina monte cimitero jardín parque bosque colina montaña cementerio",
    ),
    Symbol.Water to words(
        "river lake bay fountain bridge harbour harbor port canal waterfall stream *fluss *see *bach *bucht *brunnen *brücke *hafen *kanal *wasserfall " +
            "rivière fleuve lac baie fontaine pont cascade fiume lago baia fontana ponte porto cascata río bahía fuente puente puerto cascada",
    ),
    Symbol.Building to words(
        "building museum house hall palace theatre theater station school hotel skyscraper library stadium hospital university opera gallery centre center " +
            "auditorium synagogue mosque temple mansion villa *haus *museum *theater *bahnhof *schule *halle *palais *bibliothek *gebäude *villa " +
            "*universität *stadion *synagoge *moschee *hotel musée maison théâtre gare école palais hôtel bibliothèque immeuble bâtiment " +
            "museo casa teatro stazione scuola palazzo biblioteca edificio estación escuela palacio",
    ),
)

private fun words(text: String) = text.split(' ').toSet()
