package id.tapumi.pos.register

/** Asks the server for a sale by receipt number; the one register step that needs internet (docs/OFFLINE_SYNC.md → Online-only). */
fun interface SaleFinder {
    suspend fun find(receiptNo: String): Outcome

    enum class Outcome { Found, NotFound, Offline, Failed }
}
