package app.merachride.history

import org.junit.Assert.assertEquals
import org.junit.Test

class RideTypesTest {
    private fun ride(id: String, start: Long, name: String? = null, key: String? = null) = RideRecord(
        id = id, startEpochMs = start, durationSec = 600, movingSec = 600, distanceM = 5000, energyKcal = 100,
        avgPowerW = null, maxPowerW = null, avgCadenceRpm = null, avgHeartRateBpm = null, maxHeartRateBpm = null,
        workoutName = name, workoutKey = key,
    )

    // Newest first, as the History tab stores them.
    private val rides = listOf(
        ride("6", 600, "8 / 12 Ramps", "ramps"),
        ride("5", 500),
        ride("4", 400, "Stairs", "stairs"),
        ride("3", 300, "8/12 ramps (old name)", "ramps"),
        ride("2", 200, "Quick Test"), // Saved before workout keys: grouped by name.
        ride("1", 100, "8 / 12 Ramps", "ramps"),
    )

    @Test
    fun optionsListAllThenTypesByCount() {
        val o = RideTypes.options(rides)
        assertEquals(listOf("All", "8 / 12 Ramps", "Free ride", "Quick Test", "Stairs"), o.map { it.label })
        assertEquals(listOf(6, 3, 1, 1, 1), o.map { it.count })
    }

    @Test
    fun aWorkoutIsLabelledByItsLatestName() {
        val ramps = RideTypes.options(rides).first { it.id == "workout:ramps" }
        assertEquals("8 / 12 Ramps", ramps.label) // Not the older "8/12 ramps (old name)".
    }

    @Test
    fun filterKeepsOrderAndMatchesCounts() {
        assertEquals(listOf("6", "3", "1"), RideTypes.filter(rides, "workout:ramps").map { it.id })
        assertEquals(listOf("5"), RideTypes.filter(rides, RideTypes.FREE_RIDE).map { it.id })
        assertEquals(listOf("2"), RideTypes.filter(rides, "workout:Quick Test").map { it.id })
        assertEquals(rides, RideTypes.filter(rides, RideTypes.ALL))
        for (o in RideTypes.options(rides)) assertEquals(o.count, RideTypes.filter(rides, o.id).size)
    }

    @Test
    fun noRidesIsJustAll() {
        assertEquals(listOf(RideTypes.Option(RideTypes.ALL, "All", 0)), RideTypes.options(emptyList()))
    }
}
