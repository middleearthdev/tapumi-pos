package id.tapumi.pos.auth

/** Domain code reads time through this so tests control it (CLAUDE.md → Waktu). */
fun interface Clock {
    fun nowMillis(): Long

    companion object {
        val System = Clock { java.lang.System.currentTimeMillis() }
    }
}
