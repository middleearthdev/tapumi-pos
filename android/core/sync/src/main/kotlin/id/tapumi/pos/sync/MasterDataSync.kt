package id.tapumi.pos.sync

import androidx.room.withTransaction
import id.tapumi.pos.api.generated.models.SyncPull
import id.tapumi.pos.auth.Clock
import id.tapumi.pos.db.CategoryEntity
import id.tapumi.pos.db.DiscountPresetEntity
import id.tapumi.pos.db.ItemEntity
import id.tapumi.pos.db.ItemModifierGroupEntity
import id.tapumi.pos.db.ModifierEntity
import id.tapumi.pos.db.ModifierGroupEntity
import id.tapumi.pos.db.PosDatabase
import id.tapumi.pos.db.StaffEntity
import id.tapumi.pos.db.SyncStateEntity
import id.tapumi.pos.db.VariantEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What the register header shows; never blocks the cashier. */
enum class SyncState { Idle, Running, Offline, Failed, Revoked }

/** Pulls master data page by page; each page and its cursor are written in one Room transaction. */
class MasterDataSync(
    private val db: PosDatabase,
    private val api: PosApi,
    private val clock: Clock,
    private val images: OutletImages? = null
) {
    private val mutex = Mutex()
    private val state = MutableStateFlow(SyncState.Idle)
    val status: StateFlow<SyncState> = state.asStateFlow()

    val lastPullMillis: Flow<Long?> = db.device().observeSyncValue(KEY_LAST_PULL).map { it?.toLongOrNull() }

    suspend fun cursor(): Long = db.device().syncValue(KEY_CURSOR)?.toLongOrNull() ?: 0

    /** Returns the final state; concurrent calls wait for the running pull instead of starting another. */
    suspend fun pull(): SyncState =
        mutex.withLock {
            val device = db.device().get() ?: return SyncState.Idle
            if (device.revoked) return SyncState.Revoked.also { state.value = it }
            state.value = SyncState.Running
            var cursor = cursor()
            repeat(MAX_PAGES) {
                when (val res = api.pull(cursor)) {
                    is ApiResult.Offline -> return SyncState.Offline.also { state.value = it }
                    is ApiResult.Problem -> {
                        if (res.code == "device_revoked") db.device().markRevoked()
                        val s = if (res.code == "device_revoked") SyncState.Revoked else SyncState.Failed
                        return s.also { state.value = it }
                    }

                    is ApiResult.Ok -> {
                        apply(res.value)
                        cursor = res.value.nextCursor
                        if (!res.value.hasMore) {
                            // a missing image never fails the pull; the next one tries again
                            images?.download()
                            return SyncState.Idle.also { state.value = it }
                        }
                    }
                }
            }
            SyncState.Failed.also { state.value = it }
        }

    internal suspend fun apply(page: SyncPull) {
        val now = clock.nowMillis()
        db.withTransaction {
            val catalog = db.catalog()
            page.outlet?.let { db.outletSettings().upsert(it.toEntity(now)) }

            val (deadCats, liveCats) = page.categories.partition { it.deleted }
            catalog.deleteCategories(deadCats.map { it.id })
            catalog.upsertCategories(liveCats.map { CategoryEntity(it.id, it.name, it.position) })

            // items come whole: their Varian and Tambahan links are replaced every time
            val itemIds = page.items.map { it.id }
            catalog.deleteVariantsOf(itemIds)
            catalog.deleteItemGroupsOf(itemIds)
            val (deadItems, liveItems) = page.items.partition { it.deleted }
            catalog.deleteItems(deadItems.map { it.id })
            catalog.upsertItems(
                liveItems.map {
                    ItemEntity(
                        id = it.id,
                        categoryId = it.categoryId,
                        name = it.name,
                        description = it.description,
                        sku = it.sku,
                        barcode = it.barcode,
                        taxable = it.taxable,
                        serviceApplies = it.serviceApplies,
                        position = it.position,
                        available = it.available
                    )
                }
            )
            catalog.upsertVariants(
                liveItems.flatMap { item -> item.variants.mapIndexed { i, v -> VariantEntity(v.id, item.id, v.name, v.price, i) } }
            )
            catalog.upsertItemGroups(
                liveItems.flatMap { item -> item.modifierGroupIds.mapIndexed { i, g -> ItemModifierGroupEntity(item.id, g, i) } }
            )

            val groupIds = page.modifierGroups.map { it.id }
            catalog.deleteModifiersOf(groupIds)
            val (deadGroups, liveGroups) = page.modifierGroups.partition { it.deleted }
            catalog.deleteGroups(deadGroups.map { it.id })
            catalog.upsertGroups(liveGroups.map { ModifierGroupEntity(it.id, it.name, it.minSelect, it.maxSelect, it.position) })
            catalog.upsertModifiers(
                liveGroups.flatMap { g -> g.modifiers.mapIndexed { i, m -> ModifierEntity(m.id, g.id, m.name, m.price, m.available, i) } }
            )

            val (deadPresets, livePresets) = page.discountPresets.partition { it.deleted }
            catalog.deleteDiscountPresets(deadPresets.map { it.id })
            catalog.upsertDiscountPresets(
                livePresets.map { DiscountPresetEntity(it.id, it.name, it.kind.value, it.`value`, it.scope.value, it.position) }
            )

            val (deadStaff, liveStaff) = page.staff.partition { it.deleted }
            db.staff().delete(deadStaff.map { it.id })
            db.staff().upsert(liveStaff.map { StaffEntity(it.id, it.name, it.role.value, it.pinHash, it.activationPending) })

            db.device().putSync(SyncStateEntity(KEY_CURSOR, page.nextCursor.toString()))
            db.device().putSync(SyncStateEntity(KEY_LAST_PULL, now.toString()))
        }
    }

    companion object {
        const val KEY_CURSOR = "pull_cursor"
        const val KEY_LAST_PULL = "last_pull_millis"

        // a full download of a 1.000-item menu is 2 pages at 500; 200 pages means something is wrong
        private const val MAX_PAGES = 200
    }
}
