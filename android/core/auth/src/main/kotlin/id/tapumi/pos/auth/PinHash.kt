package id.tapumi.pos.auth

import java.security.MessageDigest
import java.util.Base64

/** Raw argon2id, swapped for BouncyCastle in JVM tests where the native library cannot load. */
fun interface Argon2Raw {
    fun hash(
        pin: ByteArray,
        salt: ByteArray,
        iterations: Int,
        memoryKiB: Int,
        parallelism: Int,
        length: Int
    ): ByteArray
}

/** Six digits, not all the same; same rule as the server's pin.Valid. */
fun isValidPin(pin: String): Boolean = pin.length == 6 && pin.all { it in '0'..'9' } && pin.toSet().size > 1

/** Checks a PIN against the server's PHC string $argon2id$v=19$m=…,t=…,p=…$salt$hash. */
class PinHasher(
    private val raw: Argon2Raw
) {
    fun verify(
        pin: String,
        phc: String
    ): Boolean {
        val parsed = parse(phc) ?: return false
        val got = raw.hash(pin.toByteArray(), parsed.salt, parsed.iterations, parsed.memoryKiB, parsed.parallelism, parsed.hash.size)
        return MessageDigest.isEqual(got, parsed.hash)
    }

    internal data class Phc(
        val memoryKiB: Int,
        val iterations: Int,
        val parallelism: Int,
        val salt: ByteArray,
        val hash: ByteArray
    )

    internal companion object {
        // the server never sends weaker parameters; a tampered hash with tiny costs is refused
        private const val MIN_MEMORY_KIB = 19 * 1024

        fun parse(phc: String): Phc? {
            val parts = phc.split('$')
            if (parts.size != 6 || parts[1] != "argon2id" || parts[2] != "v=19") return null
            val params =
                parts[3].split(',').associate {
                    val (k, v) = it.split('=', limit = 2).let { kv -> if (kv.size == 2) kv else return null }
                    k to (v.toIntOrNull() ?: return null)
                }
            val m = params["m"] ?: return null
            val t = params["t"] ?: return null
            val p = params["p"] ?: return null
            if (m < MIN_MEMORY_KIB || t < 1 || p < 1) return null
            return try {
                val dec = Base64.getDecoder()
                Phc(m, t, p, dec.decode(pad(parts[4])), dec.decode(pad(parts[5])))
            } catch (_: IllegalArgumentException) {
                null
            }
        }

        private fun pad(s: String) = s + "=".repeat((4 - s.length % 4) % 4)
    }
}
