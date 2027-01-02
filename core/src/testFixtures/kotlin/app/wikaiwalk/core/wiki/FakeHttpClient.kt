package app.wikaiwalk.core.wiki

import java.io.IOException

/** Gives the prepared answers in order and remembers what was asked. Null means no connection. */
class FakeHttpClient(vararg answers: HttpAnswer?) : HttpClient {
    private val answers = ArrayDeque(answers.toList())
    val requests = mutableListOf<String>()
    val bodies = mutableListOf<String>()
    val headers = mutableListOf<Map<String, String>>()

    /** Answers when nothing is prepared. Without it, such a request is a mistake of the test. */
    var otherwise: ((url: String) -> HttpAnswer?)? = null

    /** What Wikidata says about town and website. The app asks it at any time, so it doesn't use up an answer. */
    var placeName: (url: String) -> HttpAnswer? = { null }

    /** Answers of slow servers wait here. */
    var waitFor: suspend (url: String) -> Unit = {}

    fun add(answer: HttpAnswer?) {
        answers.addLast(answer)
    }

    fun addFirst(answer: HttpAnswer?) {
        answers.addFirst(answer)
    }

    override suspend fun get(url: String, headers: Map<String, String>): HttpAnswer {
        if ("property=P856" in url || "property=P131" in url) return placeName(url) ?: throw IOException("No connection")
        // The settings ask for the rates whenever the currency isn't the dollar.
        if (answers.isEmpty() && otherwise == null && "frankfurter" in url) return rates()
        requests += url
        this.headers += headers
        val answer = if (answers.isEmpty()) checkNotNull(otherwise) { "Unexpected request $url" }(url) else answers.removeFirst()
        waitFor(url)
        return answer ?: throw IOException("No connection")
    }

    /** A line [BREAK] in the prepared answer stands for a lost connection. */
    override suspend fun post(
        url: String,
        headers: Map<String, String>,
        body: String,
        onLine: suspend (String) -> Unit,
    ): HttpAnswer {
        bodies += body
        val answer = get(url, headers)
        if (answer.status != 200) return answer
        for (line in answer.body.lines()) if (line == BREAK) throw IOException("Connection lost") else onLine(line)
        return answer.copy(body = "")
    }

    companion object {
        /** Made up in the format of Geoapify's documentation: a cathedral that also has an article, and a statue that has none. */
        fun sights(): HttpAnswer = HttpAnswer(
            200,
            """{"type":"FeatureCollection","features":[
            {"type":"Feature","properties":{"name":"Catedral del Buen Pastor","lat":43.3168,"lon":-1.9815,"opening_hours":"Mo-Fr 09:00-13:00; PH off",
            "categories":["tourism","tourism.sights","tourism.sights.place_of_worship","tourism.sights.place_of_worship.cathedral"],
            "datasource":{"sourcename":"openstreetmap","raw":{"osm_id":1234,"osm_type":"w","wikipedia":"en:San Sebastián Cathedral"}}},"geometry":{"type":"Point","coordinates":[-1.98,43.3]}},
            {"type":"Feature","properties":{"name":"Statue of a whale","lat":43.3175,"lon":-1.9825,"new_field":[1],
            "categories":["tourism","tourism.attraction","tourism.attraction.artwork","tourism.attraction.artwork.statue"],
            "datasource":{"sourcename":"openstreetmap","raw":{"osm_id":99,"osm_type":"n","start_date":1998}}}},
            {"type":"Feature","properties":{"name":"Anna Example","lat":43.3175,"lon":-1.9825,
            "datasource":{"raw":{"osm_id":98,"osm_type":"n","memorial":"stolperstein"}}}},
            {"type":"Feature","properties":{"lat":43.3175,"lon":-1.9825,"datasource":{"raw":{"osm_id":97,"osm_type":"n"}}}}
            ]}""",
        )

        /** Made up in the format of Geoapify's documentation, for the kind in the [url]: a bench at 43 m, water at about 100 m, and toilets from 110 m on, of which one is private. Pharmacies and the others have names and opening hours. */
        fun amenities(url: String): HttpAnswer {
            fun one(north: Double, raw: String = "", name: String? = null) =
                """{"type":"Feature","properties":{${if (name == null) "" else "\"name\":\"$name\","}"lat":${43.3172 + north / 111_195},"lon":-1.9821,"place_id":"51aa","categories":["amenity"],"datasource":{"sourcename":"openstreetmap","raw":{"osm_id":7,"osm_type":"n"$raw}}}}"""
            if ("geocode/reverse" in url) return HttpAnswer(200, """{"type":"FeatureCollection","features":[{"type":"Feature","properties":{"lat":43.3172,"lon":-1.9821,"country":"Spain","country_code":"es"}}]}""")
            val all = when {
                // The one without the word can't be trusted.
                "conditions=wheelchair.yes" in url -> listOf(one(-700.0, ""","wheelchair":"yes" """), one(300.0), one(110.0, ""","fee":"no","wheelchair":"yes","changing_table":"yes" """))
                "amenity.toilet.changing_table" in url -> listOf(
                    one(-900.0, ""","changing_table":"yes","changing_table:location":"female_toilet" """), one(110.0, ""","fee":"no","wheelchair":"yes","changing_table":"yes","changing_table:location":"female_toilet; male_toilet" """),
                    one(20.0, ""","changing_table":"no" """), one(30.0, ""","changing_table":"limited" """), one(400.0),
                )
                "amenity.toilet" in url -> listOf(
                    one(-150.0, ""","fee":"0.50","wheelchair":"no","opening_hours":"Mo-Su 09:00-21:00" """), one(110.0, ""","fee":"no","wheelchair":"yes","changing_table":"yes" """),
                    one(50.0, ""","access":"private" """), one(60.0, ""","access":"employees" """), one(180.0, ""","access":"customers" """),
                )
                "amenity.drinking_water" in url -> listOf(one(100.0))
                "service.financial.atm" in url -> listOf(one(70.0, ""","operator":"Sample Bank","opening_hours":"24/7" """), one(-165.0))
                "healthcare.pharmacy" in url -> listOf(
                    one(90.0, ""","opening_hours":"Mo-Fr 08:00-17:00" """, "Corner Pharmacy"), one(-120.0, ""","opening_hours":"Mo-Su 08:00-20:00" """, "Sample Pharmacy"),
                    one(-140.0, name = "Blue Pharmacy"), one(200.0, ""","opening_hours":"Mo-Fr 09:00-18:00 \"only in summer\"" """, "Garden Pharmacy"),
                )
                "healthcare.hospital" in url -> listOf(one(4_200.0, ""","emergency":"yes","opening_hours":"Mo-Su 14:00-16:00" """, "Sample Hospital"), one(-6_000.0, name = "Clinic by the Sea"))
                "service.police" in url -> listOf(one(-300.0, ""","opening_hours":"24/7" """, "City Police"), one(250.0))
                else -> listOf(one(43.0), one(-60.0))
            }
            return HttpAnswer(200, """{"type":"FeatureCollection","features":[${all.joinToString(",")}]}""")
        }

        /** Made up in the format of Geoapify's documentation: a restaurant, and a bar next to it if [withBar]. */
        fun restaurant(withBar: Boolean = false): HttpAnswer {
            val bar = """,{"type":"Feature","properties":{"name":"Blue Bar","lat":43.3179,"lon":-1.9821,"categories":["catering","catering.bar"],
                "datasource":{"raw":{"osm_id":502,"osm_type":"n"}}}}"""
            return HttpAnswer(
                200,
                """{"type":"FeatureCollection","features":[{"type":"Feature","properties":{"name":"Golden Fork","lat":43.3178,"lon":-1.9821,
                "street":"Example Street","housenumber":"5","city":"Example Town","place_id":"51ff","opening_hours":"24/7",
                "categories":["catering","catering.restaurant","catering.restaurant.italian"],
                "datasource":{"raw":{"osm_id":501,"osm_type":"n"}}}}${if (withBar) bar else ""}]}""",
            )
        }

        /** Made up in the format of Frankfurter's documentation. */
        fun rates(): HttpAnswer = HttpAnswer(
            200,
            """[{"date":"2026-12-24","base":"USD","quote":"CHF","rate":0.8},{"date":"2026-12-24","base":"USD","quote":"EUR","rate":0.9}]""",
        )

        const val BREAK = "<connection lost>"

        /** The real answer about author and licence, to which the address of the image is added. */
        fun licence(imageUrl: String): HttpAnswer = saved("licence-kursaal-en").let {
            it.copy(body = it.body.replaceFirst("\"extmetadata\"", "\"thumburl\":\"$imageUrl\",\"extmetadata\""))
        }

        /** A real answer of Wikipedia from `resources/wikipedia`. */
        fun saved(name: String): HttpAnswer {
            val file = "/wikipedia/$name.json"
            val stream = requireNotNull(FakeHttpClient::class.java.getResourceAsStream(file)) { "No answer $file" }
            return HttpAnswer(200, stream.bufferedReader().readText())
        }
    }
}
