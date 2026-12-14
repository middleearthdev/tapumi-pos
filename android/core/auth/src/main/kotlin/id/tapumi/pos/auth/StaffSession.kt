package id.tapumi.pos.auth

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class SignedInStaff(
    val id: String,
    val name: String,
    val role: String
)

/** The staff on the register, kept in memory only; the screen locks after idle time (docs/AUTH.md → Staf: PIN). */
class StaffSession(
    private val clock: Clock,
    private val idleMillis: Long = DEFAULT_IDLE_MILLIS
) {
    private val current = MutableStateFlow<SignedInStaff?>(null)
    val staff: StateFlow<SignedInStaff?> = current.asStateFlow()
    private var lastActivityMillis = 0L

    fun signIn(staff: SignedInStaff) {
        lastActivityMillis = clock.nowMillis()
        current.value = staff
    }

    fun lock() {
        current.value = null
    }

    fun touch() {
        lastActivityMillis = clock.nowMillis()
    }

    /** Locks when idle too long (outlet setting, default 5 minutes); returns true when it locked. */
    fun lockIfIdle(limitMillis: Long = idleMillis): Boolean {
        if (current.value != null && clock.nowMillis() - lastActivityMillis >= limitMillis) {
            lock()
            return true
        }
        return false
    }

    companion object {
        const val DEFAULT_IDLE_MILLIS = 5 * 60 * 1000L
    }
}
