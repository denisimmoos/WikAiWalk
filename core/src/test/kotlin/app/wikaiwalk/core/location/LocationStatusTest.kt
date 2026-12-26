@file:OptIn(ExperimentalCoroutinesApi::class)

package app.wikaiwalk.core.location

import app.wikaiwalk.core.Clock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

class LocationStatusTest {
    private var status: LocationStatus? = null

    private fun TestScope.follow(source: LocationSource) {
        backgroundScope.launch { locationStatus(source, Clock { currentTime }).collect { status = it } }
    }

    private fun TestScope.goTo(second: Long) {
        advanceTimeBy(second * 1000 - currentTime)
        runCurrent()
    }

    @Test
    fun `a replayed walk goes through all situations`() = runTest {
        follow(ReplayLocationSource.ofWalk("promenade"))
        goTo(0)
        assertEquals(LocationStatus.Searching, status)
        goTo(4)
        assertEquals(24.0, assertIs<LocationStatus.Found>(status).position.accuracyMeters)
        goTo(9)
        val found = assertIs<LocationStatus.Found>(status)
        assertEquals(43.31703, found.position.latitude)
        assertEquals(0, found.ageSeconds, "in steps of ten seconds")
        goTo(10)
        assertEquals(LocationStatus.SwitchedOff, status)
        goTo(23)
        assertEquals(43.31660, assertIs<LocationStatus.Found>(status).position.latitude)
        goTo(82)
        assertEquals(50, assertIs<LocationStatus.Found>(status).ageSeconds)
        goTo(83)
        assertEquals(43.31660, assertIs<LocationStatus.Lost>(status).last?.latitude)
        goTo(100)
        assertEquals(43.31590, assertIs<LocationStatus.Found>(status).position.latitude)
    }

    @Test
    fun `without any position the search is called lost after a minute`() = runTest {
        follow(ReplayLocationSource(emptyList()))
        goTo(59)
        assertEquals(LocationStatus.Searching, status)
        goTo(60)
        assertEquals(LocationStatus.Lost(null), status)
    }

    @Test
    fun `switching the location on again gives the search a full minute`() = runTest {
        follow(
            ReplayLocationSource(
                listOf(
                    ReplayLocationSource.Step(0, LocationEvent.SwitchedOff),
                    ReplayLocationSource.Step(300_000, LocationEvent.SwitchedOn),
                ),
            ),
        )
        goTo(299)
        assertEquals(LocationStatus.SwitchedOff, status)
        goTo(359)
        assertEquals(LocationStatus.Searching, status)
        goTo(360)
        assertEquals(LocationStatus.Lost(null), status)
    }

    @Test
    fun `while the user stands still, there is hardly ever something new`() = runTest {
        val told = mutableListOf<LocationStatus>()
        val source = ReplayLocationSource.ofWalk("promenade")
        backgroundScope.launch { locationStatus(source) { currentTime }.collect { told += it } }
        // From 23 to 83 seconds no position comes.
        advanceTimeBy(24_000)
        val before = told.size
        advanceTimeBy(55_000)
        assertTrue(told.size - before <= 6, "$told")
    }
}
