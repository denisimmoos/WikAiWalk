@file:OptIn(ExperimentalCoroutinesApi::class)

package app.wikaiwalk.core.walk

import app.wikaiwalk.core.location.Position
import app.wikaiwalk.core.photo.Photo
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.photo.Spot
import app.wikaiwalk.core.weather.Weather
import kotlinx.coroutines.delay
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

class WayRecorderTest {
    private val store = MemoryTextStore()
    private val tours = Tours(store)
    private val positions = MutableSharedFlow<Position>()
    private val steps = FakeSteps()
    private val countsSteps = MutableStateFlow(true)
    private var forgotten = 0
    private var sky: suspend (Spot) -> Weather? = { null }
    private val kursaal = Article(1, "en", "Kursaal", 0.0, 0.0, "https://x/1", 1)
    private val square = Article(2, "en", "Square", 0.001, 0.0, "https://x/2", 1)

    private fun TestScope.recorder(tours: Tours = this@WayRecorderTest.tours) = WayRecorder(
        positions, steps, countsSteps, store, tours, { currentTime }, { START + currentTime }, backgroundScope, { "Florence" }, { forgotten++ }, { sky(it) },
    )

    private suspend fun TestScope.walk(from: Int, to: Int) {
        for (meter in from..to step 20) {
            runCurrent()
            positions.emit(Position(meter / 111_195.0, 10.0, 4.0, currentTime))
            advanceTimeBy(14_000)
        }
        runCurrent()
    }

    @Test
    fun `draws a walk with its length, steps, minutes, places and the time of each`() = runTest {
        val recorder = recorder()
        steps.count.value = 5_000
        recorder.start()
        walk(0, 200)
        recorder.onTap(kursaal)
        val heardAt = START + currentTime
        advanceTimeBy(3_000) // The AI writes.
        recorder.onHeard(kursaal)
        steps.count.value = 5_270
        walk(220, 400)
        recorder.onHeard(square)
        recorder.onHeard(kursaal)
        val tour = assertNotNull(recorder.state.value.tour)
        assertTrue(tour.meters in 370.0..400.0, "${tour.meters}")
        assertEquals(270, tour.steps)
        recorder.ask()
        assertTrue(recorder.state.value.isOn) // A wrong tap loses nothing.
        val kept = assertNotNull(recorder.keep("  By the river "))
        assertEquals("By the river", kept.name)
        assertEquals("Florence", kept.town)
        assertEquals(currentTime, kept.walkedMillis)
        assertEquals(START, kept.startedAtMillis)
        assertEquals(listOf("Kursaal", "Square"), kept.stops.map { it.article.title })
        assertEquals(heardAt, kept.stops.first().heardAtMillis)
        assertEquals(listOf(kept.copy(way = kept.way)).map { it.id }, Tours(store).all.value.map { it.id })
        assertEquals(WayState(), recorder.state.value)
        runCurrent()
        assertEquals(0, positions.subscriptionCount.value)
    }

    @Test
    fun `an automatic tour is kept by itself, with the time when each story began, and rests during a pause`() = runTest {
        val recorder = recorder()
        recorder.onStart()
        recorder.onRun()
        walk(0, 100)
        recorder.onStory(kursaal)
        val began = START + currentTime
        advanceTimeBy(120_000)
        recorder.onTold(kursaal)
        recorder.onStory(square) // Skipped.
        recorder.onRest()
        runCurrent()
        assertEquals(0, positions.subscriptionCount.value)
        assertFalse(recorder.state.value.isByHand)
        val walked = recorder.state.value.tour?.walkedMillis
        advanceTimeBy(600_000)
        recorder.onRun()
        val id = assertNotNull(recorder.onEnd())
        val tour = tours.all.value.single()
        assertEquals(id, tour.id)
        assertTrue(tour.isAutomatic)
        assertEquals(walked, tour.walkedMillis)
        assertEquals(listOf(began), tour.stops.map { it.heardAtMillis })
        // More time after the end belongs to the same tour.
        recorder.onMore(id)
        recorder.onRun()
        recorder.onTold(square)
        assertEquals(id, recorder.onEnd())
        assertEquals(2, tours.all.value.single().stops.size)
    }

    @Test
    fun `a tour without a story leaves nothing, but a way that was already drawn is not lost`() = runTest {
        val recorder = recorder()
        recorder.onStart()
        recorder.onRun()
        assertNull(recorder.onEnd())
        assertEquals(WayState(), recorder.state.value)
        recorder.start()
        walk(0, 100)
        recorder.onStart()
        recorder.onRun()
        assertTrue(recorder.state.value.tour!!.isAutomatic)
        assertNull(recorder.onEnd())
        assertTrue(recorder.state.value.isAsking)
        assertTrue(recorder.state.value.isLongEnough)
        assertEquals(emptyList(), tours.all.value)
    }

    @Test
    fun `thrown away can be undone`() = runTest {
        val recorder = recorder()
        recorder.start()
        walk(0, 100)
        recorder.throwAway()
        assertNull(recorder.state.value.tour)
        assertNull(recorder().state.value.tour)
        recorder.undoThrow()
        assertTrue(recorder.state.value.isAsking)
        recorder.goOn()
        assertTrue(recorder.state.value.isByHand)
        assertFalse(recorder.state.value.isAsking)
    }

    @Test
    fun `after Android has ended the app, a walk asks and a tour is kept`() = runTest {
        val first = recorder()
        first.start()
        walk(0, 200)
        advanceTimeBy(60_000)
        runCurrent()
        val second = recorder()
        assertTrue(second.state.value.isAsking)
        assertFalse(second.state.value.isOn)
        assertTrue(second.state.value.tour!!.meters > 150)
        first.throwAway()
        first.onStart()
        first.onRun()
        first.onTold(kursaal)
        advanceTimeBy(61_000)
        val again = Tours(store)
        assertEquals(WayState(), recorder(again).state.value)
        assertEquals(listOf("Kursaal"), again.all.value.single().stops.map { it.article.title })
    }

    @Test
    fun `a walk that an automatic tour goes on with isn't lost when Android ends the app before the first story`() = runTest {
        val first = recorder()
        first.start()
        walk(0, 200)
        first.onStart()
        first.onRun()
        advanceTimeBy(61_000)
        val second = recorder(Tours(store))
        assertTrue(second.state.value.isAsking)
        assertTrue(second.state.value.tour!!.meters > 150)
    }

    @Test
    fun `a forgotten walk stops by itself and asks`() = runTest {
        val recorder = recorder()
        recorder.start()
        walk(0, 100)
        advanceTimeBy(Rest.LONG_MILLIS + 120_000)
        assertEquals(1, forgotten)
        assertTrue(recorder.state.value.isAsking)
        assertFalse(recorder.state.value.isOn)
        assertEquals(0, positions.subscriptionCount.value)
    }

    @Test
    fun `without a step counter or the wish for it, there are no steps`() = runTest {
        steps.isThere = false
        val recorder = recorder()
        recorder.start()
        walk(0, 60)
        assertNull(recorder.state.value.tour?.steps)
        steps.isThere = true
        countsSteps.value = false
        runCurrent()
        steps.count.value = 90
        runCurrent()
        assertNull(recorder.state.value.tour?.steps)
    }

    @Test
    fun `steps go on after a new start of the phone and rest during a pause`() {
        val meter = StepMeter()
        meter.on(1_000)
        assertEquals(0, meter.steps)
        meter.on(1_100)
        meter.on(20) // Started again.
        meter.on(50)
        assertEquals(130, meter.steps)
        meter.rest()
        meter.on(500)
        meter.on(510)
        assertEquals(140, meter.steps)
    }

    @Test
    fun `tours are renamed, removed and brought back, and know their photos`() {
        val old = Tour(1, isAutomatic = true, startedAtMillis = 1_000, endedAtMillis = 2_000)
        val new = Tour(2, isAutomatic = false, startedAtMillis = 5_000, endedAtMillis = 6_000)
        tours.put(old)
        tours.put(new)
        assertEquals(listOf(2L, 1L), tours.all.value.map { it.id })
        tours.rename(1, " Old town ")
        assertEquals("Old town", tours.all.value.last().name)
        val gone = assertNotNull(tours.remove(1))
        assertEquals(listOf(2L), Tours(store).all.value.map { it.id })
        tours.put(gone)
        assertEquals(listOf(2L, 1L), tours.all.value.map { it.id })
        val photos = listOf(1_999L, 1_000L, 3_000L).map { Photo(it, "p$it.jpg", it) }
        assertEquals(listOf(1_000L, 1_999L), gone.photosOf(photos).map { it.takenAtMillis })
        tours.takeOver(listOf(old, Tour(3, true, 9_000)), replacesAll = false)
        assertEquals(listOf(3L, 2L, 1L), tours.all.value.map { it.id })
        assertEquals("Old town", tours.all.value.last().name)
    }

    @Test
    fun `a broken file of tours is set aside`() {
        store.write(Tours.FILE, "[{")
        assertEquals(emptyList(), Tours(store).all.value)
        assertEquals("[{", store.read(Tours.BROKEN_FILE))
    }

    private companion object {
        const val START = 1_800_000_000_000
    }

    @Test
    fun `each place keeps the weather there of the moment when its story began`() = runTest {
        val church = kursaal.copy(id = 3, title = "Church", latitude = 0.002)
        val asked = mutableListOf<Double>()
        sky = { spot ->
            asked += spot.latitude
            // The second answer comes after the story is over.
            if (spot.latitude < 0.0015) delay(5_000)
            Weather(800, 20.0 + spot.latitude * 1_000)
        }
        val recorder = recorder()
        recorder.onStart()
        recorder.onRun()
        recorder.onStory(square)
        recorder.onStory(church)
        recorder.onStory(church)
        runCurrent()
        recorder.onTold(square)
        recorder.onTold(church)
        assertEquals(null, recorder.state.value.tour!!.stops.first().weather)
        advanceTimeBy(5_001)
        runCurrent()
        assertEquals(listOf(0.001, 0.002), asked)
        recorder.onEnd()
        assertEquals(listOf(21.0, 22.0), Tours(store).all.value.single().stops.map { it.weather?.celsius })
    }

    @Test
    fun `a late weather doesn't get into the next tour`() = runTest {
        sky = {
            delay(5_000)
            Weather(800, 20.0)
        }
        val recorder = recorder()
        recorder.onStart()
        recorder.onStory(square)
        runCurrent()
        recorder.onEnd()
        sky = { null }
        advanceTimeBy(1_000)
        recorder.onStart()
        recorder.onStory(square)
        recorder.onTold(square)
        advanceTimeBy(5_000)
        assertEquals(null, recorder.state.value.tour!!.stops.single().weather)
    }
}
