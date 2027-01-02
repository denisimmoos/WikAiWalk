package app.wikaiwalk.core.sights

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.AiStories
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.ai.FakeStoryModel
import app.wikaiwalk.core.ai.KeyCipher
import app.wikaiwalk.core.ai.KeyKeeper
import app.wikaiwalk.core.ai.MemoryKeySource
import app.wikaiwalk.core.settings.Profile
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.HttpAnswer
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest

class CountryGuideTest {
    private val store = MemoryTextStore()
    private val model = FakeStoryModel().apply { otherwise = FakeCountries::page }
    private val http = FakeHttpClient().apply { otherwise = FakeCountries::site }
    private val keys = KeyKeeper(store, KeyCipher(MemoryKeySource()))
    private val settings = SettingsKeeper(store) { "en" }
    private val ask = CountryAsk("CO", null, "de")

    private var isConnected = true
    private var renewal = CountryRenewal()
    private var now = 5L

    private fun TestScope.guide() = CountryGuide(CountrySources(http), AiStories({ model }, keys, store, settings), store, WallClock { now }, this, EmptyCoroutineContext, { isConnected }) { renewal }

    private fun TestScope.open(guide: CountryGuide, isNew: Boolean = false, what: CountryAsk = ask): CountryState {
        guide.open(what, "Likes", "Avoid", isNew)
        advanceUntilIdle()
        return assertNotNull(guide.states.value[what])
    }

    private fun saveKey() = keys.save(AiService.Claude.name, null, ApiKey.of("not-a-real-key-1234")!!)

    @Test
    fun `it is written once from both sources, and then kept`() = runTest {
        saveKey()
        val state = open(guide())
        assertEquals(CountryAnswer.WaterGood, state.info?.facts?.get(CountryFact.Water))
        assertEquals(listOf("https://en.wikivoyage.org/wiki/Sample", "https://www.gov.uk/foreign-travel-advice/colombia"), state.sources)
        assertEquals(5, state.writtenAtMillis)
        assertFalse(state.isWorking)
        // After a new start of the app, without internet.
        http.otherwise = { null }
        assertEquals(state, open(guide()))
        assertEquals(1, model.prompts.size)
    }

    @Test
    fun `the AI gets the sources in short, the language, and nothing of the profile`() = runTest {
        saveKey()
        settings.change { save(Profile(1, "Surfer", "Talk like a surfer dude")) }
        open(guide(), what = CountryAsk("CH", "fr", "de"))
        val prompt = model.prompts.single()
        for (wanted in listOf("Take off your hat.", "Cover your knees.", "1 August", "illegal to drink in the street & in parks")) assertTrue(wanted in prompt.material, wanted)
        for (unwanted in listOf("castle", "Old kings", "Thieves", "Late.", "Hat.jpg", "note", "drive on the left")) assertFalse(unwanted in prompt.material, unwanted)
        assertTrue("Write in German" in prompt.rules && "Likes" in prompt.rules && "people speak French" in prompt.task)
        assertFalse("surfer" in (prompt.rules + prompt.task + prompt.material).lowercase())
    }

    @Test
    fun `without a key nobody is asked`() = runTest {
        val state = open(guide())
        assertEquals(AiProblem.NoKey, state.problem)
        assertNull(state.info)
        assertTrue(http.requests.isEmpty() && model.prompts.isEmpty())
    }

    @Test
    fun `without the sources the AI must not guess`() = runTest {
        saveKey()
        http.otherwise = { null }
        val guide = guide()
        val state = open(guide)
        assertEquals(CountrySite.entries, state.missing)
        assertNull(state.info)
        assertTrue(model.prompts.isEmpty())
        // The next look at the page tries again.
        http.otherwise = FakeCountries::site
        assertNotNull(open(guide).info)
    }

    @Test
    fun `one source is enough, and the page knows that the other one is missing`() = runTest {
        saveKey()
        http.otherwise = { if ("wikivoyage" in it) HttpAnswer(429, "", "400") else FakeCountries.site(it) }
        val guide = guide()
        assertEquals(listOf(CountrySite.Wikivoyage), open(guide).missing)
        assertEquals(3, http.requests.size, "400 seconds are too long to wait, and it gets one more chance")
        // The user wants it complete. What has arrived isn't asked for again.
        http.otherwise = FakeCountries::site
        assertEquals(emptyList(), open(guide, isNew = true).missing)
        assertEquals(4, http.requests.size)
    }

    @Test
    fun `a page with only one source gets the other one by itself when it is opened again, once`() = runTest {
        saveKey()
        http.otherwise = { if ("wikivoyage" in it) HttpAnswer(503, "") else FakeCountries.site(it) }
        val first = open(guide())
        val guide = guide()
        assertEquals(first, open(guide), "it is still away, and the page stays")
        val asked = http.requests.size
        assertEquals(first, open(guide))
        assertEquals(1 to asked, model.prompts.size to http.requests.size, "no second try while the app runs")
        http.otherwise = FakeCountries::site
        isConnected = false
        assertEquals(first, open(guide()))
        isConnected = true
        // The AI fails, and the page stays without a word.
        model.fail(AiProblem.Unpaid)
        assertEquals(first, open(guide()))
        assertEquals(emptyList(), open(guide()).missing)
        assertEquals(2, open(guide()).sources.size)
        assertEquals(3, model.prompts.size)
    }

    @Test
    fun `a source that comes back a moment later costs no second page`() = runTest {
        saveKey()
        var broken = 2
        http.otherwise = { if ("wikivoyage" in it && broken-- > 0) null else FakeCountries.site(it) }
        assertEquals(2, open(guide()).sources.size)
        broken = 1
        http.otherwise = { if ("wikivoyage" in it && broken-- > 0) HttpAnswer(200, """{"error":{"code":"ratelimited"}}""") else FakeCountries.site(it) }
        assertEquals(2, open(guide(), what = ask.copy(country = "PE")).sources.size)
        assertEquals(2, model.prompts.size)
    }

    private val tips = "good: a\ngood: b\ngood: c\nbad: d\nbad: e\nbad: f\n"

    @Test
    fun `gaps are filled with one small question, but never laws`() = runTest {
        saveKey()
        model.answer(tips + "meet: Hands.\nwear: -\neat: -\ntradition: Big.\nlaw: -\nwater: -\nshops: Sunday closed.\nname: Christmas Day | Weihnachten")
        model.answer("eat: Round up.\nwater: -\nlaw: No gum.\nmeet: Something else.\ngood: one more")
        val info = open(guide()).info!!
        val small = model.prompts.last()
        assertTrue("eat: " in small.rules && "water: " in small.rules && "meet: " !in small.rules && "shops: " !in small.rules && "name: " !in small.rules && "3 x" !in small.rules)
        assertTrue("source" !in small.material)
        assertEquals("Round up." to "Hands.", info.topics[CustomsTopic.Eating] to info.topics[CustomsTopic.Meeting])
        assertTrue(CustomsTopic.Laws !in info.topics && CountryFact.Water !in info.facts && info.advice.size == 6)
        // What nobody knows isn't asked again.
        assertEquals(info, open(guide()).info)
        assertEquals(2, model.prompts.size)
    }

    @Test
    fun `a saved page that says something which is only true on some days is corrected with one small question`() = runTest {
        saveKey()
        model.answer(tips + "meet: Hands.\neat: Restaurants are closed.\ntradition: Big.\nwater: yes\nshops: Mostly closed\nname: Christmas Day | Weihnachten")
        model.fail(AiProblem.Unpaid)
        val first = open(guide())
        assertTrue(CountryFact.Shops !in first.info!!.facts && CustomsTopic.Eating !in first.info!!.topics, "wrong is worse than nothing")
        // As 0.98.2 has saved it.
        store.write(CountryGuide.FILE, store.read(CountryGuide.FILE)!!.replace(Regex("\"hasAskedGaps\":\\w+"), "\"isFilled\":true").let { if ("isFilled" in it) it else it.replace("\"writer\"", "\"isFilled\":true,\"writer\"") })
        model.answer("eat: Many restaurants are closed on Mondays.\nshops: sunday closed")
        val info = open(guide()).info!!
        assertEquals(CountryAnswer.SundayClosed to "Many restaurants are closed on Mondays.", info.facts[CountryFact.Shops] to info.topics[CustomsTopic.Eating])
        assertEquals(6, info.advice.size)
        val small = model.prompts.last()
        assertTrue("shops: " in small.rules && "water: " !in small.rules)
        open(guide())
        assertEquals(3, model.prompts.size)
    }

    @Test
    fun `what an article says about shops and tap water is found in every part, and goes with the small question`() = runTest {
        saveKey()
        val article = FakeCountries.WIKIVOYAGE.replace("A castle.", "A castle. Most [[Shop|shops]] are closed on Sundays. The '''tap water''' is fine in big towns. Shops sell hats.")
        http.otherwise = { if ("wikivoyage" in it) HttpAnswer(200, article) else FakeCountries.site(it) }
        model.answer(tips + "meet: Hands.\neat: Late.\ntradition: Big.\nwater: Mostly good\nshops: closed\nname: Christmas Day | Weihnachten")
        model.answer("water: not everywhere\nshops: sunday closed, midday break")
        val info = open(guide()).info!!
        for (prompt in model.prompts) assertTrue("Most shops are closed on Sundays." in prompt.material && "The tap water is fine in big towns." in prompt.material && "sell hats" !in prompt.material)
        assertTrue("Take off your hat" !in model.prompts.last().material)
        assertEquals(CountryAnswer.WaterPartly to true, info.facts[CountryFact.Water] to info.hasMiddayBreak)
        assertEquals(2 to 2, http.requests.size to model.prompts.size)
        assertEquals(info, open(guide()).info)
    }

    @Test
    fun `a sentence about shops keeps what it depends on`() {
        val article = "==Understand==\nOld.\n===Festivals===\nIn Ramadan people fast. Restaurants and shops stay closed by day.\n\n==Buy==\nA long break is from {{time|14:00}} to {{time|17:00}}. Then the shops open again."
        val hours = CountrySources.hoursOf(CountrySource(CountrySite.Wikivoyage, CountrySources.short(article), ""))
        assertEquals("Festivals: (in Ramadan) Restaurants and shops stay closed by day.\nBuy: A long break is from 14:00 to 17:00. Then the shops open again.", hours)
    }

    @Test
    fun `gaps that could not be filled are asked for the next time, and the page is saved before`() = runTest {
        saveKey()
        model.answer(tips + "meet: Hands.\neat: Late.\ntradition: Big.\nwater: yes\nshops: every day")
        model.fail(AiProblem.Unpaid)
        assertEquals(emptyMap(), open(guide()).info?.names)
        model.answer("name: Christmas Day | Weihnachten")
        assertEquals(mapOf("Christmas Day" to "Weihnachten"), open(guide()).info?.names)
        open(guide())
        assertEquals(3, model.prompts.size)
    }

    @Test
    fun `mothers and fathers get what no official page says from the AI, in the same question`() = runTest {
        saveKey()
        val info = open(guide()).info!!
        assertEquals(setOf(FamilyFact.Breastfeeding, FamilyFact.CarSeat), info.family.keys, "what the AI isn't sure of is missing")
        val rules = model.prompts.single().rules
        for (fact in FamilyFact.entries) assertTrue("\n${fact.key}: " in rules, fact.key)
        // The list in the app knows the rest. How people do it is always asked.
        open(guide(), what = ask.copy(country = "GB"))
        val british = model.prompts.last().rules
        assertTrue("\nfeed: " in british && "\nseat: " !in british && "\ntaxi: " !in british && "\ntrain: " !in british)
    }

    @Test
    fun `a page from before gets only the lines for mothers and fathers, once`() = runTest {
        saveKey()
        val first = open(guide())
        fun makeOld() = store.write(CountryGuide.FILE, store.read(CountryGuide.FILE)!!.replace(",\"hasFamily\":true", "").replace(Regex("""(feed|seat|taxi|train): [^\\"]*(\\n)?"""), ""))
        makeOld()
        model.fail(AiProblem.Unpaid)
        assertEquals(emptyMap(), open(guide()).info?.family)
        model.answer("feed: Mostly covered\nseat: -\ntaxi: Seldom\ntrain: -\nlaw: No gum.\ngood: one more")
        val info = open(guide()).info!!
        val small = model.prompts.last()
        assertTrue("\nfeed: " in small.rules && "\nmeet: " !in small.rules && "never say that something is a law" in small.rules && "source" !in small.material)
        assertEquals(first.info!!.copy(family = mapOf(FamilyFact.Breastfeeding to "Mostly covered", FamilyFact.TaxiSeat to "Seldom")), info)
        open(guide())
        assertEquals(3, model.prompts.size)
        assertEquals(2, http.requests.size)
    }

    @Test
    fun `a connection that breaks off while the AI writes costs no second question to the sites, and another language neither`() = runTest {
        saveKey()
        val guide = guide()
        model.fail(AiProblem.NoConnection, "meet: With a smile.\nwear: Half a")
        val state = open(guide)
        assertEquals(AiProblem.NoConnection, state.problem)
        assertNull(state.info, "half a page isn't a page")
        assertNull(open(guide()).takeIf { it.problem != null })
        assertNotNull(open(guide, what = ask.copy(language = "es")).info)
        assertEquals(2, http.requests.size)
    }

    @Test
    fun `without internet nothing is asked, and the text for another part of the country helps`() = runTest {
        saveKey()
        val first = open(guide(), what = CountryAsk("CH", "fr", "de"))
        isConnected = false
        val (requests, prompts) = http.requests.size to model.prompts.size
        val guide = guide()
        val second = open(guide, what = CountryAsk("CH", "it", "de"))
        assertEquals(first.info to AiProblem.NoConnection, second.info to second.problem)
        assertEquals(first, open(guide, what = CountryAsk("CH", "fr", "de")))
        assertNull(open(guide, what = CountryAsk("FR", null, "de")).info)
        assertEquals(requests to prompts, http.requests.size to model.prompts.size)
    }

    @Test
    fun `Wikivoyage gets the time that it asks for`() = runTest {
        saveKey()
        var busy = 1
        http.otherwise = { if ("wikivoyage" in it && busy-- > 0) HttpAnswer(429, "", "22") else FakeCountries.site(it) }
        assertEquals(emptyList(), open(guide()).missing)
        assertTrue(currentTime in 22_000..23_000)
    }

    @Test
    fun `too few tips are asked for once more, and only what is missing is taken`() = runTest {
        saveKey()
        model.answer("good: wave\ngood: smile\nbad: shout\nbad: push\nbad: spit\nbad: litter\nmeet: Hands.\neat: Late.\ntradition: Big.\nwater: yes\nshops: every day\nname: Christmas Day | Weihnachten")
        model.answer("good: say hello\ngood: one too many\nbad: not asked for")
        val info = open(guide()).info!!
        assertEquals(listOf("wave", "smile", "say hello"), info.advice.filter { it.isGood }.map { it.text })
        assertEquals(4, info.advice.count { !it.isGood })
        assertEquals(2, model.prompts.size)
        assertTrue("1 x good" in model.prompts.last().rules && "x bad" !in model.prompts.last().rules)
        // Without an answer, the page is still there.
        model.answer("good: wave\nmeet: Hands.")
        model.fail(AiProblem.Unpaid)
        assertEquals(1, open(guide(), isNew = true).info?.advice?.size)
    }

    @Test
    fun `texts from before the better rules are written anew`() = runTest {
        saveKey()
        open(guide())
        store.write(CountryGuide.FILE, store.read(CountryGuide.FILE)!!.replace("\"version\":${CountryPrompt.VERSION}", "\"version\":1"))
        open(guide())
        assertEquals(2, model.prompts.size)
    }

    @Test
    fun `a country without a page isn't a failure`() = runTest {
        saveKey()
        http.otherwise = { if ("gov.uk" in it) HttpAnswer(404, "") else HttpAnswer(200, """{"query":{"pages":[{"title":"Sample","missing":true}]}}""") }
        val state = open(guide())
        assertTrue(state.info!!.isEmpty && state.missing.isEmpty() && model.prompts.isEmpty())
    }

    @Test
    fun `a failure of the AI keeps what was written before`() = runTest {
        saveKey()
        val guide = guide()
        val first = open(guide)
        model.fail(AiProblem.Unpaid)
        val second = open(guide, isNew = true)
        assertEquals(AiProblem.Unpaid, second.problem)
        assertEquals(first.info, second.info)
        model.answer("I can't help with that.")
        assertEquals(AiProblem.NoAnswer, open(guide, isNew = true).problem)
    }

    private fun days(days: Int) = days * 24 * 3_600_000L

    @Test
    fun `a text that is too old is written anew when it is opened, and not before`() = runTest {
        saveKey()
        val guide = guide()
        open(guide)
        now += days(14) - 1
        open(guide)
        open(guide())
        assertEquals(1, model.prompts.size)
        now++
        // Also when the app was open all the time. The sites are asked again too.
        assertEquals(now, open(guide).writtenAtMillis)
        assertEquals(2 to 4, model.prompts.size to http.requests.size)
        now += days(7)
        renewal = CountryRenewal(days = 7)
        open(guide())
        assertEquals(3, model.prompts.size)
    }

    @Test
    fun `an old text is gone while the new one is written, and comes back when that fails`() = runTest {
        saveKey()
        val first = open(guide())
        now += days(20)
        val guide = guide()
        isConnected = false
        val offline = open(guide)
        assertEquals(listOf(first.info, 5L, true, AiProblem.NoConnection), listOf(offline.info, offline.writtenAtMillis, offline.isEarlier, offline.problem))
        isConnected = true
        http.otherwise = { null }
        val silent = open(guide)
        assertEquals(listOf(first.info, true, CountrySite.entries), listOf(silent.info, silent.isEarlier, silent.missing))
        // The next look tries again, and nothing old is on the page meanwhile.
        http.otherwise = FakeCountries::site
        val seen = mutableListOf<CountryState>()
        val watch = launch(start = CoroutineStart.UNDISPATCHED) { guide.states.collect { seen += it.getValue(ask) } }
        val new = open(guide)
        watch.cancel()
        assertTrue(seen.drop(1).none { it.writtenAtMillis == 5L })
        assertEquals(listOf(now, false, null), listOf(new.writtenAtMillis, new.isEarlier, new.problem))
    }

    @Test
    fun `everything from before a moment is written anew with new sources, and undo costs nothing`() = runTest {
        saveKey()
        val guide = guide()
        open(guide)
        now += 1000
        renewal = CountryRenewal(sinceMillis = now)
        val before = http.requests.size
        renewal = CountryRenewal()
        open(guide)
        assertEquals(1 to before, model.prompts.size to http.requests.size)
        renewal = CountryRenewal(sinceMillis = now)
        open(guide)
        open(guide)
        assertEquals(2 to before + 2, model.prompts.size to http.requests.size)
    }

    @Test
    fun `almost every country has a page to read`() {
        assertTrue(CountrySources.countries.size > 230)
        assertTrue(CountrySources.countries.containsAll(setOf("CO", "GB", "XK", "TW", "CI")))
    }
}
