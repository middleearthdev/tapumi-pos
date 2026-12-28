package id.tapumi.pos.sync

import java.io.ByteArrayOutputStream
import java.security.KeyFactory
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.MGF1ParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource
import javax.crypto.spec.SecretKeySpec

/** Encrypts for Tapumi support only; backend/internal/support opens it: magic, key length, RSA-OAEP key, nonce, AES-256-GCM. */
object SupportEnvelope {
    val MAGIC = "TPX1".toByteArray()
    const val NONCE_BYTES = 12
    const val TAG_BITS = 128
    val OAEP = OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT)

    fun publicKey(pem: String): PublicKey {
        val der = pem.lines().filterNot { it.startsWith("-----") }.joinToString("")
        return KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(der)))
    }

    fun seal(
        plain: ByteArray,
        support: PublicKey,
        random: SecureRandom = SecureRandom()
    ): ByteArray {
        val key = ByteArray(32).also(random::nextBytes)
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        val rsa = Cipher.getInstance("RSA/ECB/OAEPPadding")
        rsa.init(Cipher.ENCRYPT_MODE, support, OAEP)
        val wrapped = rsa.doFinal(key)
        val aes = Cipher.getInstance("AES/GCM/NoPadding")
        aes.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
        aes.updateAAD(MAGIC)
        val out = ByteArrayOutputStream()
        out.write(MAGIC)
        out.write(wrapped.size shr 8)
        out.write(wrapped.size and 0xFF)
        out.write(wrapped)
        out.write(nonce)
        out.write(aes.doFinal(plain))
        return out.toByteArray()
    }
}
