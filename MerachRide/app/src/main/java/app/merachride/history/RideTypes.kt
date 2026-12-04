package app.merachride.history

/**
 * Groups rides by what was ridden, for the History tab's filter: a free ride, or a workout (by
 * [RideRecord.workoutKey], or by name for rides saved before keys existed). Pure Kotlin, unit-tested.
 */
object RideTypes {
    const val ALL = "all"
    const val FREE_RIDE = "free"

    /** A filter choice: [id] to select it, [label] to show, [count] rides of that type. */
    data class Option(val id: String, val label: String, val count: Int)

    /** The type id of [ride]. */
    fun idOf(ride: RideRecord): String {
        val key = ride.workoutKey ?: ride.workoutName ?: return FREE_RIDE
        return "workout:$key"
    }

    /**
     * "All" first, then each type ridden, most rides first (ties: alphabetical). A workout's label is the
     * name of its most recent ride, in case it was renamed. [rides] are newest first, as stored.
     */
    fun options(rides: List<RideRecord>): List<Option> {
        val groups = rides.groupBy(::idOf)
        val types = groups.map { (id, list) ->
            val label = if (id == FREE_RIDE) "Free ride" else list.maxBy { it.startEpochMs }.workoutName ?: "Workout"
            Option(id, label, list.size)
        }.sortedWith(compareByDescending<Option> { it.count }.thenBy { it.label.lowercase() })
        return listOf(Option(ALL, "All", rides.size)) + types
    }

    /** The rides of type [id] ([ALL] for every ride), in their original order. */
    fun filter(rides: List<RideRecord>, id: String): List<RideRecord> =
        if (id == ALL) rides else rides.filter { idOf(it) == id }
}
