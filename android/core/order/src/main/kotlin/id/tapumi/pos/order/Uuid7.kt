package id.tapumi.pos.order

import java.security.SecureRandom

/** UUIDv7 (RFC 9562) made on the device for every transaction entity (CLAUDE.md rule 4). */
class Uuid7(
    private val nowMillis: () -> Long,
    private val random: SecureRandom = SecureRandom()
) {
    private var lastMillis = -1L
    private var counter = 0L

    /** Monotonic within this generator even when several ids share a millisecond. */
    @Synchronized
    fun next(): String {
        var ms = nowMillis()
        if (ms <= lastMillis) {
            ms = lastMillis
            counter++
            if (counter > 0xFFF) {
                ms = lastMillis + 1
                counter = 0
            }
        } else {
            counter = random.nextInt(0x400).toLong()
        }
        lastMillis = ms
        val hi = (ms shl 16) or 0x7000L or counter
        val lo = (random.nextLong() and 0x3FFFFFFFFFFFFFFFL) or Long.MIN_VALUE
        return format(hi, lo)
    }

    private fun format(
        hi: Long,
        lo: Long
    ): String {
        val h = "%016x".format(hi)
        val l = "%016x".format(lo)
        return "${h.substring(0, 8)}-${h.substring(8, 12)}-${h.substring(12, 16)}-${l.substring(0, 4)}-${l.substring(4)}"
    }
}
