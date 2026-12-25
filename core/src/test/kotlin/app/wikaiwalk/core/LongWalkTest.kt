@file:OptIn(ExperimentalCoroutinesApi::class)

package app.wikaiwalk.core

import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.AiStories
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.ai.ClaudeStoryModel
import app.wikaiwalk.core.ai.CostMeter
import app.wikaiwalk.core.ai.FakeNetworkSource
import app.wikaiwalk.core.ai.GuardedStoryModel
import app.wikaiwalk.core.ai.KeyCipher
import app.wikaiwalk.core.ai.KeyKeeper
import app.wikaiwalk.core.ai.MemoryKeySource
import app.wikaiwalk.core.location.Position
import app.wikaiwalk.core.map.HeardPlaces
import app.wikaiwalk.core.places.nearestFirst
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.voice.FakeNarrator
import app.wikaiwalk.core.voice.StoryState
import app.wikaiwalk.core.voice.StoryTeller
import app.wikaiwalk.core.wiki.ArticleTexts
import app.wikaiwalk.core.wiki.FakeCountrySource
import app.wikaiwalk.core.wiki.HttpAnswer
import app.wikaiwalk.core.wiki.HttpClient
import app.wikaiwalk.core.wiki.NearbyArticles
import app.wikaiwalk.core.wiki.NearbyState
import app.wikaiwalk.core.wiki.WikipediaClient
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import java.io.IOException
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/** Four hours on foot through a made-up country, where every service fails now and then. */
class LongWalkTest {
    private val chance = Random(1)
    private var requests = 0

    /** A place every 100 m, each with 20,000 letters. One answer in five is a failure. */
    private val http = object : HttpClient {
        override suspend fun get(url: String, headers: Map<String, String>): HttpAnswer {
            requests++
            delay(200)
            failure()?.let { return it }
            Regex("ggscoord=([\\d.]+)").find(url)?.let { found ->
                val here = (found.groupValues[1].toDouble() / STEP).toInt()
                return HttpAnswer(200, (here - 9..here + 9).joinToString(",", """{"query":{"pages":[""", "]}}") {
                    """{"pageid":$it,"title":"Place $it","lastrevid":1,"fullurl":"https://x/$it","coordinates":[{"lat":${it * STEP},"lon":8.0}]}"""
                })
            }
            return HttpAnswer(200, """{"query":{"pages":[{"pageid":1,"extract":"${"This is an old house. ".repeat(900)}"}]}}""")
        }

        override suspend fun post(
            url: String, headers: Map<String, String>, body: String, onLine: suspend (String) -> Unit,
        ): HttpAnswer {
            requests++
            failure()?.let { return it }
            onLine("""data: {"type":"message_start","message":{"usage":{"input_tokens":5000,"output_tokens":1}}}""")
            repeat(50) {
                delay(100)
                onLine("""data: {"type":"content_block_delta","delta":{"type":"text_delta","text":"${"Look at this old house. ".repeat(2)}"}}""")
            }
            if (chance.nextInt(5) == 0) throw IOException("Connection lost")
            onLine("""data: {"type":"message_delta","delta":{"stop_reason":"end_turn"},"usage":{"output_tokens":700}}""")
            onLine("""data: {"type":"message_stop"}""")
            return HttpAnswer(200, "")
        }

        private suspend fun failure(): HttpAnswer? = when (chance.nextInt(15)) {
            0 -> throw IOException("No connection")
            1 -> HttpAnswer(listOf(429, 500, 503).random(chance), "<html>")
            2 -> HttpAnswer(200, "no answer the app knows").also { delay(30_000) }
            else -> null
        }
    }

    @Test
    fun `every story ends, and neither memory nor saved data keep growing`() = runTest(timeout = 2.minutes) {
        val store = MemoryTextStore()
        val settings = SettingsKeeper(store) { "en" }
        settings.change { copy(global = global.copy(aiLimitDollars = null)) }
        val keys = KeyKeeper(store, KeyCipher(MemoryKeySource()))
        keys.save(AiService.Claude.name, null, ApiKey.of("not-a-real-key-1234")!!)
        val time = WallClock { 1_800_000_000_000 + currentTime }
        val client = WikipediaClient(http)
        val narrator = FakeNarrator()
        val model = GuardedStoryModel(ClaudeStoryModel(http), CostMeter(store, time), FakeNetworkSource()) { settings.effective.value }
        val teller = StoryTeller(
            ArticleTexts(client, store) { settings.effective.value },
            AiStories({ model }, keys, store, settings),
            narrator, { currentTime }, backgroundScope,
        )
        val heard = HeardPlaces(store)
        val position = MutableStateFlow<Position?>(null)
        var nearby = NearbyState()
        backgroundScope.launch {
            NearbyArticles(client, store, { currentTime }, time, FakeCountrySource()) { settings.effective.value }
                .around(position.filterNotNull()).collect { nearby = it }
        }

        val sizes = mutableListOf<Int>()
        val memory = mutableListOf<Long>()
        val ends = mutableMapOf<String, Int>()
        for (minute in 0 until 240) {
            // 80 metres a minute, with a new position every 10 seconds.
            repeat(6) {
                val north = 47.0 + (minute * 6 + it) * 80.0 / 6 / 111_195
                position.value = Position(north, 8.0, 5.0, currentTime)
                delay(10_000)
            }
            if (minute % 4 == 0) {
                val here = position.value!!
                val place = nearestFirst(nearby.articles.orEmpty(), here.latitude, here.longitude).firstOrNull() ?: continue
                narrator.played.clear()
                teller.tell(place.article)
                delay(150_000)
                when (val state = teller.state.value) {
                    is StoryState.Speaking -> {
                        assertTrue(narrator.played.single().parts.toList().isNotEmpty())
                        heard.add(place.article)
                        narrator.finish()
                        delay(1)
                        assertTrue(teller.state.value is StoryState.Finished)
                        ends.merge(if (teller.ai.value.isRetold) "retold" else "plain", 1, Int::plus)
                    }
                    is StoryState.Failed -> ends.merge("${state.problem}", 1, Int::plus)
                    else -> error("After 2.5 minutes, the story is still $state")
                }
            }
            if (minute % 60 == 59) {
                sizes += store.texts.values.sumOf(String::length)
                System.gc()
                memory += Runtime.getRuntime().run { totalMemory() - freeMemory() }
            }
        }

        println("Stories $ends, $requests requests, saved letters $sizes, memory $memory")
        assertTrue(ends.getValue("retold") > 30 && ends.getValue("plain") > 0, "$ends")
        assertEquals(0, store.texts.keys.count { "broken" in it })
        // Nearby places, 30 articles, 100 stories: everything has its limit.
        assertTrue(sizes.last() < 2_000_000, "$sizes")
        assertTrue(memory.last() - memory[1] < 5_000_000, "$memory")
        assertTrue(requests < 1000, "$requests requests")
    }

    private companion object {
        /** 100 metres to the north, in degrees. */
        const val STEP = 0.0009
    }
}
