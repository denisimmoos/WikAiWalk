package app.wikaiwalk

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.FakeNetworkSource
import app.wikaiwalk.core.ai.MemoryKeySource
import app.wikaiwalk.core.location.Distances
import app.wikaiwalk.core.map.Download
import app.wikaiwalk.core.map.FakeFileSource
import app.wikaiwalk.core.map.FileSource
import app.wikaiwalk.core.map.Point
import app.wikaiwalk.core.map.ReadWord
import app.wikaiwalk.core.settings.GuidedStart
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.walk.FakeSteps
import app.wikaiwalk.core.wiki.FakeCountrySource
import app.wikaiwalk.core.wiki.HttpAnswer
import app.wikaiwalk.core.wiki.HttpClient
import app.wikaiwalk.map.NameReader
import app.wikaiwalk.voice.SilentVoice
import java.io.IOException
import java.net.URLDecoder
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt

/** The real app with all its services, in a world with a sight every 110 metres. */
open class WorldApplication : WikAiWalkApplication() {
    override val showsOpening = false
    val world = MadeUpWorld()

    override fun onCreate() {
        super.onCreate()
        consent.give()
    }

    override val http: HttpClient get() = world
    override val files = object : FileSource {
        override suspend fun get(url: String, etag: String?): Download = world.picture()
    }
    override val phoneVoice = SilentVoice()
    override val store = MemoryTextStore().apply { write(GuidedStart.FILE, "{}") }
    override val keySource = MemoryKeySource()
    override val network = FakeNetworkSource()
    override val country = FakeCountrySource("US")

    /** Goes with the simulated clock of the phone. */
    override val wallClock = WallClock { START + clock.nowMillis() }
    override val stepSource = FakeSteps()
    override val usualDistances = Distances.Kilometres
    override fun phoneLanguage() = "en"

    /** Every second tap hits a name. */
    private val readings = AtomicInteger()
    override val nameReader = NameReader { picture ->
        if (readings.incrementAndGet() % 2 == 0) emptyList() else listOf(ReadWord("Other", Point(picture.width / 2.0, picture.height / 2.0), 100.0, 30.0))
    }

    companion object {
        const val START = 1_798_200_000_000 // 25 December 2026
    }
}

/** The forecast of OpenWeather: 40 steps of 3 hours, and rain from the third one, or from [firstRain], to the fourth. */
fun weatherSteps(from: Long, firstRain: Int = 3): String = (1..40).joinToString(",", """{"list":[""", "]}") {
    val (code, chance) = if (it in firstRain..4) 500 to 0.7 else if (it % 8 < 4) 801 to 0.2 else 803 to 0.0
    """{"dt":${from / 1000 + it * 10_800},"weather":[{"id":$code,"icon":"10d"}],"main":{"temp":${12 + it % 8}},"pop":$chance}"""
}

/** Every service the app asks, in the format of its documentation. It can be used from many threads. */
class MadeUpWorld : HttpClient {
    /** Says what goes wrong with a request, if anything does. */
    @Volatile
    var trouble: () -> Trouble? = { null }

    /** See [weatherSteps]. */
    @Volatile
    var firstRain = 3

    /** Lets an answer come later. */
    @Volatile
    var waitFor: suspend (url: String) -> Unit = {}

    val stories = AtomicInteger()

    enum class Trouble { NoConnection, Refused, TooMany, ServerError, WebPage, Nothing, OtherJson, HalfAnswer }

    override suspend fun get(url: String, headers: Map<String, String>): HttpAnswer {
        waitFor(url)
        return ask(url, "")
    }

    override suspend fun post(url: String, headers: Map<String, String>, body: String, onLine: suspend (String) -> Unit): HttpAnswer {
        val answer = ask(url, body)
        if (answer.status != 200) return answer
        for (line in answer.body.lines()) onLine(line)
        return answer.copy(body = "")
    }

    fun picture(): Download = when (trouble()) {
        null -> Download(200, FakeFileSource.PICTURE)
        Trouble.NoConnection -> throw IOException("No connection")
        Trouble.HalfAnswer -> Download(200, FakeFileSource.PICTURE.copyOf(30))
        Trouble.WebPage -> Download(200, "<html>".encodeToByteArray())
        Trouble.Nothing -> Download(200, ByteArray(0))
        else -> Download(503, ByteArray(0))
    }

    private fun ask(url: String, body: String): HttpAnswer = when (trouble()) {
        null -> HttpAnswer(200, answer(URLDecoder.decode(url, "UTF-8"), body))
        Trouble.NoConnection -> throw IOException("No connection")
        Trouble.Refused -> HttpAnswer(401, """{"error":{"message":"x"}}""")
        Trouble.TooMany -> HttpAnswer(429, "", retryAfter = "1")
        Trouble.ServerError -> HttpAnswer(503, "Busy")
        Trouble.WebPage -> HttpAnswer(200, "<html>Welcome to our hotel</html>")
        Trouble.Nothing -> HttpAnswer(200, "")
        Trouble.OtherJson -> HttpAnswer(200, """{"query":{"pages":[{}]},"entities":{"Q1":{}},"features":[{}],"results":[{}],"content":[]}""")
        Trouble.HalfAnswer -> answer(URLDecoder.decode(url, "UTF-8"), body).let { HttpAnswer(200, it.take(it.length / 2)) }
    }

    private fun answer(url: String, body: String): String = when {
        "ggscoord" in url -> {
            val (north, east) = url.substringAfter("ggscoord=").substringBefore('&').split('|').map { (it.toDouble() * 1000).roundToInt() }
            pages((-3..3).map { sight(north, east + it) })
        }
        "exintro" in url -> pages(listOf("""{"extract":"A sight. It is old.","pageimage":"Sight.jpg"}"""))
        "prop=extracts" in url -> pages(listOf("""{"extract":"${"It stands here. ".repeat(500)}"}"""))
        "prop=imageinfo" in url -> pages(
            listOf("""{"imageinfo":[{"thumburl":"https://x/960px-S.jpg","extmetadata":{"LicenseShortName":{"value":"CC0"}}}]}"""),
        )
        "property=P856" in url -> """{"claims":{}}"""
        "property=P131" in url -> """{"claims":{"P131":[{"mainsnak":{"datavalue":{"value":{"id":"Q1"}}},"rank":"normal"}]}}"""
        "wbgetclaims" in url -> "{}"
        "wbgetentities" in url -> url.substringAfter("ids=").substringBefore('&').let {
            """{"entities":{"$it":{"labels":{"en":{"value":"Town"}}}}}"""
        }
        "tavily" in url && "search" in url ->
            """{"results":[{"title":"Sight","url":"https://sight.example/","content":"${"Open daily. ".repeat(200)}"}]}"""
        "geoapify" in url -> """{"features":[{"properties":{"name":"Other","lat":43.3,"lon":-1.9,"place_id":"1","street":"Street","city":"Town","categories":["catering.cafe"],"datasource":{"raw":{}}}}]}"""
        "anthropic" in url -> claude(
            if ("The moments:" in body) {
                "Bye: Goodbye, my friend!"
            } else if ("sight.example" in body) {
                "SUMMARY [1] A quiet place.\nHOURS [1] Daily.\nNICE [1] Quiet in the morning."
            } else {
                "Story ${stories.incrementAndGet()}. " + "Look at this old sight, my friend. ".repeat(60)
            },
        )
        "frankfurter" in url -> """[{"date":"2026-12-24","base":"USD","quote":"EUR","rate":0.9}]"""
        "openweathermap" in url && "forecast" in url -> weatherSteps(WorldApplication.START, firstRain)
        "openweathermap" in url && "air_pollution" in url -> """{"list":[{"main":{"aqi":1}}]}"""
        "openweathermap" in url -> """{"weather":[{"id":804,"icon":"04n"}],"main":{"temp":11.2}}"""
        else -> "{}"
    }

    private fun pages(pages: List<String>) = """{"batchcomplete":true,"query":{"pages":${pages.joinToString(",", "[", "]")}}}"""

    private fun sight(north: Int, east: Int): String {
        val id = (north + 90_000) * 1_000_000L + east + 180_000
        return """{"pageid":$id,"title":"Sight $north $east","fullurl":"https://x/$id","lastrevid":1,"pageprops":{"wikibase_item":"Q$id"},
            "thumbnail":{"source":"https://x/thumb/640px-$id.jpg"},
            "coordinates":[{"lat":${north.asDegrees()},"lon":${east.asDegrees()},"type":"landmark"}]}"""
    }

    private fun Int.asDegrees() = String.format(Locale.ROOT, "%.3f", this / 1000.0)

    private fun claude(text: String) = buildString {
        appendLine("""data: {"type":"message_start","message":{"usage":{"input_tokens":5000,"output_tokens":1}}}""")
        for (piece in text.chunked(100)) {
            val json = piece.replace("\n", "\\n")
            appendLine("""data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"$json"}}""")
        }
        appendLine("""data: {"type":"message_delta","delta":{"stop_reason":"end_turn"},"usage":{"output_tokens":600}}""")
        appendLine("""data: {"type":"message_stop"}""")
    }
}
