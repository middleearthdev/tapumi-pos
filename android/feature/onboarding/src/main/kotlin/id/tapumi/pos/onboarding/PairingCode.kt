package id.tapumi.pos.onboarding

/** Pairing codes from the QR (tapumipos-pair:CODE) or typed by hand; same rule as the server's NormalizeCode. */
object PairingCode {
    const val LENGTH = 6
    private const val PREFIX = "TAPUMIPOS-PAIR:"
    private const val ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"

    fun normalize(raw: String): String =
        raw
            .trim()
            .uppercase()
            .removePrefix(PREFIX)
            .filterNot { it == ' ' || it == '-' }

    /** A QR is accepted only when it is ours, so random QR codes in view are ignored. */
    fun fromQr(text: String): String? {
        if (!text.trim().uppercase().startsWith(PREFIX)) return null
        return normalize(text).takeIf(::isComplete)
    }

    fun isComplete(code: String): Boolean = code.length == LENGTH && code.all { it in ALPHABET }
}
