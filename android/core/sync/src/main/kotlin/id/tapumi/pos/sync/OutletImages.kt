package id.tapumi.pos.sync

import id.tapumi.pos.api.generated.models.OutletImageKind
import id.tapumi.pos.db.OutletSettingsEntity
import id.tapumi.pos.db.PosDatabase
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/** The outlet's static QRIS and receipt logo, kept as files named by hash so they work offline. */
class OutletImages(
    private val dir: File,
    private val db: PosDatabase,
    private val api: PosApi
) {
    data class Files(
        val qris: File? = null,
        val logo: File? = null
    )

    private val downloads = MutableStateFlow(0)

    /** Only files matching the current settings: a replaced QRIS must never be shown again. */
    val files: Flow<Files> =
        combine(db.outletSettings().observe(), downloads) { s, _ -> s?.let(::resolve) ?: Files() }
            .distinctUntilChanged()
            .flowOn(Dispatchers.IO)

    suspend fun current(): Files = withContext(Dispatchers.IO) { db.outletSettings().get()?.let(::resolve) ?: Files() }

    private fun resolve(s: OutletSettingsEntity) =
        Files(
            file(OutletImageKind.qris, s.qrisImageHash)?.takeIf(File::exists),
            file(OutletImageKind.logo, s.logoImageHash)?.takeIf(File::exists)
        )

    private fun file(
        kind: OutletImageKind,
        hash: String
    ): File? = hash.takeIf(HASH::matches)?.let { File(dir, "${kind.value}-$it") }

    /** Fetches what the settings name and is not on disk yet, then drops what they no longer name. */
    suspend fun download() =
        withContext(Dispatchers.IO) {
            val s = db.outletSettings().get() ?: return@withContext
            val wanted =
                listOf(OutletImageKind.qris to s.qrisImageHash, OutletImageKind.logo to s.logoImageHash)
                    .mapNotNull { (kind, hash) -> file(kind, hash)?.let { Triple(kind, hash, it) } }
            for ((kind, hash, target) in wanted) {
                if (target.exists()) continue
                val image = (api.outletImage(kind) as? ApiResult.Ok)?.value ?: continue
                val bytes = runCatching { Base64.getDecoder().decode(image.data) }.getOrNull() ?: continue
                if (sha256(bytes) == hash) write(target, bytes)
            }
            val keep = wanted.map { it.third.name }
            dir.listFiles()?.filter { it.name !in keep }?.forEach { it.delete() }
            downloads.update { it + 1 }
        }

    private fun write(
        target: File,
        bytes: ByteArray
    ) {
        val part = File(dir, target.name + ".part")
        try {
            dir.mkdirs()
            part.writeBytes(bytes)
            part.renameTo(target)
        } catch (_: IOException) {
            // full storage: the next pull tries again
            part.delete()
        }
    }

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private companion object {
        val HASH = Regex("[0-9a-f]{64}")
    }
}
