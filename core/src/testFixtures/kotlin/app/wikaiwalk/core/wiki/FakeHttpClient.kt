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
