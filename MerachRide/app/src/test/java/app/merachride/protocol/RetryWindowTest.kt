package app.merachride.protocol

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RetryWindowTest {

    @Test
    fun keepsTryingWithinTheLimit() {
        val w = RetryWindow(limitMs = 180_000)
        assertFalse(w.onFailure(0))
        assertFalse(w.onFailure(179_000))
    }

    @Test
    fun givesUpAfterTheLimitOfFailures() {
        // Issue #5: 15 failed attempts over 6 minutes against a sleeping bike.
        val w = RetryWindow(limitMs = 180_000)
        w.onFailure(0)
        assertTrue(w.onFailure(180_000))
    }

    @Test
    fun aSuccessRestartsTheClock() {
        val w = RetryWindow(limitMs = 180_000)
        w.onFailure(0)
        w.onSuccess()
        assertFalse(w.onFailure(200_000))
        assertTrue(w.onFailure(380_000))
    }
}
