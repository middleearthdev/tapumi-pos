package id.tapumi.pos.register

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.tapumi.pos.db.CatalogDao
import id.tapumi.pos.db.CatalogTile
import id.tapumi.pos.db.CategoryEntity
import id.tapumi.pos.designsystem.CategoryTint
import id.tapumi.pos.designsystem.EmptyState
import id.tapumi.pos.designsystem.PosColors
import id.tapumi.pos.designsystem.UnavailableTint
import id.tapumi.pos.designsystem.categoryTint
import id.tapumi.pos.money.formatRupiah

private const val ALL = ""
private const val OTHER = "__other"

/** Category pills and item tiles read from Room only, so the menu shows offline; a search spans all categories. */
@Composable
fun CatalogGrid(
    catalog: CatalogDao,
    query: String,
    cartQty: Map<String, Long>,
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
    val index = remember(categories) { categories.withIndex().associate { it.value.id to it.index } }
    val q = query.trim()
    val shown =
        when {
            q.isNotEmpty() -> all.filter { it.name.contains(q, ignoreCase = true) }
            selected == ALL -> all.sortedBy { index[it.categoryId] ?: categories.size }
            else -> all.filter { it.categoryId == selected || (selected == OTHER && it.categoryId !in index) }
        }
    Column(modifier.fillMaxSize().padding(start = 24.dp, end = 20.dp, top = 16.dp)) {
        if (q.isEmpty()) {
            CategoryPills(categories, hasOther = all.any { it.categoryId !in index }, selected) { selected = it }
            Spacer(Modifier.height(12.dp))
        }
        if (shown.isEmpty()) {
            Text(
                stringResource(R.string.search_no_result, q),
                color = PosColors.muted,
                fontSize = 16.sp,
                modifier = Modifier.padding(top = 24.dp)
            )
            return@Column
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(160.dp),
            contentPadding = PaddingValues(bottom = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(shown, key = { it.id }) { tile ->
                val tint = if (!tile.available) UnavailableTint else categoryTint(index[tile.categoryId] ?: categories.size)
                ItemTile(tile, tint, cartQty[tile.id] ?: 0) { onItem(tile) }
            }
        }
    }
}

@Composable
private fun CategoryPills(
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
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(entries, key = { it.first }) { (id, name) ->
            val on = selected == id
            Button(
                onClick = { onSelect(id) },
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, if (on) PosColors.primary else PosColors.line),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (on) PosColors.primary else Color.White,
                    contentColor = if (on) Color.White else PosColors.primary
                ),
                contentPadding = PaddingValues(horizontal = 18.dp),
                modifier = Modifier.height(44.dp)
            ) { Text(name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
        }
    }
}

@Composable
private fun ItemTile(
    tile: CatalogTile,
    tint: CategoryTint,
    inCart: Long,
    onClick: () -> Unit
) {
    val unavailable = stringResource(R.string.catalog_unavailable)
    val inCartText = stringResource(R.string.cart_in_cart, inCart.toInt())
    val minPrice = tile.minPrice
    Card(
        onClick = onClick,
        enabled = tile.available,
        shape = RectangleShape,
        border = BorderStroke(1.dp, PosColors.line),
        colors = CardDefaults.cardColors(
            containerColor = Color.White,
            disabledContainerColor = Color(0xFFF4F3F8)
        ),
        modifier = Modifier.fillMaxWidth().height(140.dp).semantics {
            contentDescription =
                listOfNotNull(tile.name, unavailable.takeIf { !tile.available }, inCartText.takeIf { inCart > 0 }).joinToString(", ")
        }
    ) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxWidth().height(6.dp).background(tint.band))
                Box(
                    Modifier.padding(start = 16.dp, top = 12.dp).size(40.dp).background(tint.bg, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) { Text(initials(tile.name), color = tint.fg, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold) }
                Text(
                    tile.name,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 20.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = PosColors.ink,
                    modifier = Modifier.padding(start = 16.dp, end = 12.dp, top = 8.dp)
                )
                Spacer(Modifier.weight(1f))
                val price =
                    when {
                        !tile.available -> unavailable
                        minPrice == null -> ""
                        tile.variantCount > 1 -> stringResource(R.string.catalog_from, formatRupiah(minPrice))
                        else -> formatRupiah(minPrice)
                    }
                Text(
                    price,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (tile.available) PosColors.muted else PosColors.unavailable,
                    modifier = Modifier.padding(start = 16.dp, bottom = 12.dp)
                )
            }
            if (inCart > 0) {
                Box(
                    Modifier.align(
                        Alignment.TopEnd
                    ).padding(top = 14.dp, end = 12.dp).size(30.dp).background(PosColors.primary, CircleShape),
                    contentAlignment = Alignment.Center
                ) { Text(inCart.toString(), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

/** "Es Kopi Susu" → "EK"; the tile reads at a glance without photos. */
fun initials(name: String): String =
    name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }
