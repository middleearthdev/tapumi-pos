package id.tapumi.pos.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PinLockoutTest {
    @Test
    fun fiveFailuresLockForFifteenMinutes() {
        var state: PinLockout.State? = null
        val now = 1_000_000L
        repeat(4) {
            state = PinLockout.onFailure(state, now)
            assertFalse(PinLockout.isLocked(state, now))
        }
        assertEquals(1, PinLockout.remaining(state))
        state = PinLockout.onFailure(state, now)
        assertTrue(PinLockout.isLocked(state, now))
        assertTrue(PinLockout.isLocked(state, now + PinLockout.LOCK_MILLIS - 1))
        assertFalse(PinLockout.isLocked(state, now + PinLockout.LOCK_MILLIS))
    }

    @Test
    fun countingRestartsAfterTheLockEnds() {
        val after = PinLockout.State(0, 5_000)
        val next = PinLockout.onFailure(after, 6_000)
        assertEquals(1, next.failures)
        assertEquals(0, next.lockedUntilMillis)
    }
}
