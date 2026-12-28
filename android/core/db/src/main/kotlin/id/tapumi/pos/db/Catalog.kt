package id.tapumi.pos.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Master data pulled from the server; the device never edits it except availability later (docs/OFFLINE_SYNC.md). */
@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val position: Int
)

@Entity(tableName = "items", indices = [Index("categoryId")])
data class ItemEntity(
    @PrimaryKey val id: String,
    val categoryId: String?,
    val name: String,
    val description: String,
    val sku: String,
    val barcode: String,
    val taxable: Boolean,
    val serviceApplies: Boolean,
    val position: Int,
    val available: Boolean
)

/** Price in whole rupiah, never a float (CLAUDE.md rule 1). */
@Entity(tableName = "variants", indices = [Index("itemId")])
data class VariantEntity(
    @PrimaryKey val id: String,
    val itemId: String,
    val name: String,
    val price: Long,
    val position: Int
)

@Entity(tableName = "modifier_groups")
data class ModifierGroupEntity(
    @PrimaryKey val id: String,
    val name: String,
    val minSelect: Int,
    val maxSelect: Int,
    val position: Int
)

@Entity(tableName = "modifiers", indices = [Index("groupId")])
data class ModifierEntity(
    @PrimaryKey val id: String,
    val groupId: String,
    val name: String,
    val price: Long,
    val available: Boolean,
    val position: Int
)

@Entity(tableName = "item_modifier_groups", primaryKeys = ["itemId", "groupId"], indices = [Index("groupId")])
data class ItemModifierGroupEntity(
    val itemId: String,
    val groupId: String,
    val position: Int
)

/** A discount the owner allows without a manager PIN; value is basis points for percent, else rupiah. */
@Entity(tableName = "discount_presets")
data class DiscountPresetEntity(
    @PrimaryKey val id: String,
    val name: String,
    val kind: String,
    val value: Long,
    val scope: String,
    val position: Int
)

/** An item for the register grid with its cheapest Varian. */
data class CatalogTile(
    val id: String,
    val categoryId: String?,
    val name: String,
    val available: Boolean,
    val minPrice: Long?,
    val variantCount: Int
)

@Dao
interface CatalogDao {
    @Query("SELECT * FROM categories ORDER BY position, name, id")
    fun observeCategories(): Flow<List<CategoryEntity>>

    @Query(
        """
        SELECT i.id, i.categoryId, i.name, i.available, MIN(v.price) AS minPrice, COUNT(v.id) AS variantCount
        FROM items i LEFT JOIN variants v ON v.itemId = i.id
        GROUP BY i.id
        ORDER BY i.position, i.name, i.id
        """
    )
    fun observeTiles(): Flow<List<CatalogTile>>

    @Query("SELECT * FROM discount_presets ORDER BY position, name, id")
    fun observeDiscountPresets(): Flow<List<DiscountPresetEntity>>

    @Query("SELECT * FROM discount_presets WHERE id = :id")
    suspend fun discountPreset(id: String): DiscountPresetEntity?

    @Upsert
    suspend fun upsertDiscountPresets(rows: List<DiscountPresetEntity>)

    @Query("DELETE FROM discount_presets WHERE id IN (:ids)")
    suspend fun deleteDiscountPresets(ids: List<String>)

    @Query("DELETE FROM discount_presets")
    suspend fun clearDiscountPresets()

    @Query("SELECT COUNT(*) FROM items")
    suspend fun itemCount(): Int

    @Query("SELECT * FROM items WHERE id = :id")
    suspend fun item(id: String): ItemEntity?

    @Query("SELECT * FROM items WHERE barcode = :barcode AND barcode != '' LIMIT 1")
    suspend fun itemByBarcode(barcode: String): ItemEntity?

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun category(id: String): CategoryEntity?

    @Query("SELECT * FROM variants WHERE itemId = :itemId ORDER BY position, name, id")
    suspend fun variantsOf(itemId: String): List<VariantEntity>

    @Query(
        """
        SELECT g.* FROM modifier_groups g JOIN item_modifier_groups l ON l.groupId = g.id
        WHERE l.itemId = :itemId ORDER BY l.position, g.position, g.name
        """
    )
    suspend fun groupsOf(itemId: String): List<ModifierGroupEntity>

    @Query("SELECT * FROM modifiers WHERE groupId IN (:groupIds) ORDER BY position, name, id")
    suspend fun modifiersIn(groupIds: List<String>): List<ModifierEntity>

    @Upsert
    suspend fun upsertCategories(rows: List<CategoryEntity>)

    @Query("DELETE FROM categories WHERE id IN (:ids)")
    suspend fun deleteCategories(ids: List<String>)

    @Upsert
    suspend fun upsertItems(rows: List<ItemEntity>)

    @Query("DELETE FROM items WHERE id IN (:ids)")
    suspend fun deleteItems(ids: List<String>)

    @Query("DELETE FROM variants WHERE itemId IN (:itemIds)")
    suspend fun deleteVariantsOf(itemIds: List<String>)

    @Upsert
    suspend fun upsertVariants(rows: List<VariantEntity>)

    @Query("DELETE FROM item_modifier_groups WHERE itemId IN (:itemIds)")
    suspend fun deleteItemGroupsOf(itemIds: List<String>)

    @Upsert
    suspend fun upsertItemGroups(rows: List<ItemModifierGroupEntity>)

    @Upsert
    suspend fun upsertGroups(rows: List<ModifierGroupEntity>)

    @Query("DELETE FROM modifier_groups WHERE id IN (:ids)")
    suspend fun deleteGroups(ids: List<String>)

    @Query("DELETE FROM modifiers WHERE groupId IN (:groupIds)")
    suspend fun deleteModifiersOf(groupIds: List<String>)

    @Upsert
    suspend fun upsertModifiers(rows: List<ModifierEntity>)

    @Query("DELETE FROM categories")
    suspend fun clearCategories()

    @Query("DELETE FROM items")
    suspend fun clearItems()

    @Query("DELETE FROM variants")
    suspend fun clearVariants()

    @Query("DELETE FROM modifier_groups")
    suspend fun clearGroups()

    @Query("DELETE FROM modifiers")
    suspend fun clearModifiers()

    @Query("DELETE FROM item_modifier_groups")
    suspend fun clearItemGroups()
}
