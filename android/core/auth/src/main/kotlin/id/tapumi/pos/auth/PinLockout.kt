package id.tapumi.pos.auth

/** Five wrong PINs lock a staff member on this device for 15 minutes (docs/OFFLINE_SYNC.md → PIN staf offline). */
object PinLockout {
    const val MAX_FAILURES = 5
    const val LOCK_MILLIS = 15 * 60 * 1000L

    data class State(
        val failures: Int,
        val lockedUntilMillis: Long
    )

    fun isLocked(
        state: State?,
        nowMillis: Long
    ): Boolean = state != null && nowMillis < state.lockedUntilMillis

    /** Failures counted after a lock ran out start again from zero. */
    fun onFailure(
        state: State?,
        nowMillis: Long
    ): State {
        val previous = if (state == null || (state.lockedUntilMillis in 1..nowMillis)) 0 else state.failures
        val failures = previous + 1
        return if (failures >= MAX_FAILURES) State(0, nowMillis + LOCK_MILLIS) else State(failures, 0)
    }

    fun remaining(state: State?): Int = MAX_FAILURES - (state?.failures ?: 0)
}
