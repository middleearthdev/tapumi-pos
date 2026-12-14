package id.tapumi.pos.auth

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Same argon2id as the native library, in pure Java, for JVM tests. */
private val bouncyCastle =
    Argon2Raw { pin, salt, t, m, p, len ->
        val gen = Argon2BytesGenerator()
        gen.init(
            Argon2Parameters
                .Builder(Argon2Parameters.ARGON2_id)
                .withVersion(Argon2Parameters.ARGON2_VERSION_13)
                .withSalt(salt)
                .withIterations(t)
                .withMemoryAsKB(m)
                .withParallelism(p)
                .build()
        )
        ByteArray(len).also { gen.generateBytes(pin, it) }
    }

@Serializable
private data class Vector(
    val pin: String,
    val hash: String,
    val match: Boolean
)

class PinHashTest {
    @Test
    fun verifiesHashesMadeByTheServer() {
        val text = java.io.File(System.getProperty("pos.testdata"), "pin_vectors.json").readText()
        val vectors = Json.decodeFromString<List<Vector>>(text)
        val hasher = PinHasher(bouncyCastle)
        assertTrue(vectors.isNotEmpty())
        for (v in vectors) {
            assertEquals("${v.pin} vs ${v.hash}", v.match, hasher.verify(v.pin, v.hash))
        }
    }

    @Test
    fun refusesMalformedOrWeakHashes() {
        val hasher = PinHasher(bouncyCastle)
        assertFalse(hasher.verify("482915", "not-a-hash"))
        assertFalse(hasher.verify("482915", "\$argon2i\$v=19\$m=65536,t=3,p=1\$c2FsdHNhbHQ\$aGFzaA"))
        assertNull(PinHasher.parse("\$argon2id\$v=19\$m=8,t=1,p=1\$c2FsdHNhbHQ\$aGFzaA"))
        assertNull(PinHasher.parse("\$argon2id\$v=19\$m=65536,t=3\$c2FsdHNhbHQ\$aGFzaA"))
    }

    @Test
    fun pinRuleMatchesServer() {
        val cases =
            mapOf(
                "123456" to true,
                "000001" to true,
                "111111" to false,
                "12345" to false,
                "1234567" to false,
                "12a456" to false,
                "" to false
            )
        cases.forEach { (pin, want) -> assertEquals(pin, want, isValidPin(pin)) }
    }
}
