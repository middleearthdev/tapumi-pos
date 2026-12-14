package id.tapumi.pos.register

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.tapumi.pos.db.CatalogDao
import id.tapumi.pos.db.CatalogTile
import id.tapumi.pos.db.CategoryEntity
import id.tapumi.pos.designsystem.EmptyState
import id.tapumi.pos.designsystem.PosColors
import id.tapumi.pos.money.formatRupiah

private const val ALL = ""

/** Category chips and item tiles read from Room only, so the menu shows offline. */
@Composable
fun CatalogGrid(
    catalog: CatalogDao,
    onItem: (CatalogTile) -> Unit,
    modifier: Modifier = Modifier
) {
    val categories by catalog.observeCategories().collectAsStateWithLifecycle(initialValue = emptyList())
    val tiles by catalog.observeTiles().collectAsStateWithLifecycle(initialValue = null)
    var selected by rememberSaveable { mutableStateOf(ALL) }
    val all = tiles ?: return
    if (all.isEmpty()) {
        EmptyState(stringResource(R.string.catalog_empty_title), stringResource(R.string.catalog_empty_message), modifier)
        return
    }
    val known = remember(categories) { categories.map { it.id }.toSet() }
    val shown = if (selected == ALL) all else all.filter { it.categoryId == selected || (selected == OTHER && it.categoryId !in known) }
    Column(modifier.fillMaxSize()) {
        CategoryChips(categories, hasOther = all.any { it.categoryId == null || it.categoryId !in known }, selected) { selected = it }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(160.dp),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(shown, key = { it.id }) { tile -> ItemTile(tile) { onItem(tile) } }
        }
    }
}

private const val OTHER = "__other"

@Composable
private fun CategoryChips(
    categories: List<CategoryEntity>,
    hasOther: Boolean,
    selected: String,
    onSelect: (String) -> Unit
) {
    val entries = buildList {
        add(ALL to stringResource(R.string.catalog_all))
        categories.forEach { add(it.id to it.name) }
        if (hasOther) add(OTHER to stringResource(R.string.catalog_other))
    }
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(entries, key = { it.first }) { (id, name) ->
            FilterChip(selected = selected == id, onClick = { onSelect(id) }, label = { Text(name) })
        }
    }
}

@Composable
private fun ItemTile(
    tile: CatalogTile,
    onClick: () -> Unit
) {
    val unavailable = stringResource(R.string.catalog_unavailable)
    val minPrice = tile.minPrice
    Card(
        onClick = onClick,
        enabled = tile.available,
        modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp).semantics {
            if (!tile.available) {
                contentDescription =
                    "${tile.name}, $unavailable"
            }
        },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(tile.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            when {
                !tile.available -> Text(unavailable, color = PosColors.unavailable, style = MaterialTheme.typography.labelLarge)
                minPrice != null -> {
                    val price = formatRupiah(minPrice)
                    Text(
                        if (tile.variantCount >
                            1
                        ) {
                            stringResource(R.string.catalog_from, price)
                        } else {
                            price
                        },
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }
        }
    }
}
