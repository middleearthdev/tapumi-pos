package id.tapumi.pos.auth

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StaffSessionTest {
    @Test
    fun locksAfterIdleTime() {
        var now = 0L
        val session = StaffSession({ now }, idleMillis = 1000)
        session.signIn(SignedInStaff("s1", "Budi", "cashier"))
        now = 900
        assertFalse(session.lockIfIdle())
        session.touch()
        now = 1800
        assertFalse(session.lockIfIdle())
        now = 2000
        assertTrue(session.lockIfIdle())
        assertNull(session.staff.value)
    }

    @Test
    fun outletLimitOverridesTheDefault() {
        var now = 0L
        val session = StaffSession({ now })
        session.signIn(SignedInStaff("s1", "Budi", "cashier"))
        now = 60_000
        assertFalse(session.lockIfIdle(120_000))
        assertTrue(session.lockIfIdle(60_000))
    }
}
