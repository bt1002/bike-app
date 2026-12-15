package app.merachride.protocol

/**
 * Decides when to stop trying to reach the bike (issue #5): after [limitMs] of nothing but failed
 * attempts, e.g. because the bike went to sleep or was switched off. A successful connection starts the
 * clock again. Pure Kotlin, unit-tested.
 */
class RetryWindow(private val limitMs: Long = 3 * 60_000L) {
    private var failingSinceMs: Long? = null

    fun onSuccess() {
        failingSinceMs = null
    }

    /** Call after each failed attempt (or a dropped link). True means stop trying. */
    fun onFailure(nowMs: Long): Boolean {
        val since = failingSinceMs ?: nowMs.also { failingSinceMs = it }
        return nowMs - since >= limitMs
    }
}
