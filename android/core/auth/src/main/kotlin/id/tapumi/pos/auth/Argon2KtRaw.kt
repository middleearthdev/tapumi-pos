package id.tapumi.pos.auth

import com.lambdapioneer.argon2kt.Argon2Kt
import com.lambdapioneer.argon2kt.Argon2Mode

/** Native argon2id; about 0.3–1 s on a cheap tablet at 64 MiB, so call it off the main thread. */
class Argon2KtRaw : Argon2Raw {
    private val argon2 by lazy { Argon2Kt() }

    override fun hash(
        pin: ByteArray,
        salt: ByteArray,
        iterations: Int,
        memoryKiB: Int,
        parallelism: Int,
        length: Int
    ): ByteArray =
        argon2
            .hash(
                mode = Argon2Mode.ARGON2_ID,
                password = pin,
                salt = salt,
                tCostInIterations = iterations,
                mCostInKibibyte = memoryKiB,
                parallelism = parallelism,
                hashLengthInBytes = length
            ).rawHashAsByteArray()
}
