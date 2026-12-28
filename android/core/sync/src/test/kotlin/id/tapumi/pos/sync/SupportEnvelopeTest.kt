package id.tapumi.pos.sync

import java.io.File
import java.nio.ByteBuffer
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SupportEnvelopeTest {
    private fun open(
        file: ByteArray,
        key: PrivateKey
    ): String {
        val buf = ByteBuffer.wrap(file)
        val magic = ByteArray(4).also(buf::get)
        val wrapped = ByteArray(buf.short.toInt()).also(buf::get)
        val nonce = ByteArray(SupportEnvelope.NONCE_BYTES).also(buf::get)
        val body = ByteArray(buf.remaining()).also(buf::get)
        val rsa = Cipher.getInstance("RSA/ECB/OAEPPadding")
        rsa.init(Cipher.DECRYPT_MODE, key, SupportEnvelope.OAEP)
        val aes = Cipher.getInstance("AES/GCM/NoPadding")
        aes.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(rsa.doFinal(wrapped), "AES"),
            GCMParameterSpec(SupportEnvelope.TAG_BITS, nonce)
        )
        aes.updateAAD(magic)
        return String(aes.doFinal(body))
    }

    @Test
    fun onlyTheSupportKeyOpensIt() {
        val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val sealed = SupportEnvelope.seal("Kopi Susu é".toByteArray(), pair.public)
        assertEquals("Kopi Susu é", open(sealed, pair.private))
        sealed[sealed.size - 1] = (sealed.last().toInt() xor 1).toByte()
        assertThrows(AEADBadTagException::class.java) { open(sealed, pair.private) }
    }

    /** Sealed by the Go tool, which opens the same vector: tablet and support agree on the format. */
    @Test
    fun sharedVectorOpens() {
        val v = Json.parseToJsonElement(File(System.getProperty("pos.testdata"), "support_export_vector.json").readText()).jsonObject
        fun text(k: String) = v.getValue(k).jsonPrimitive.content
        val der = Base64.getDecoder().decode(text("testOnlyPrivateKey"))
        val key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(der))
        assertEquals(text("plain"), open(Base64.getDecoder().decode(text("sealed")), key))
    }

    @Test
    fun theKeyShippedInTheAppIsValid() {
        val pem = File(System.getProperty("pos.testdata"), "../android/app/src/main/assets/support_public_key.pem").readText()
        assertEquals("RSA", SupportEnvelope.publicKey(pem).algorithm)
    }
}
