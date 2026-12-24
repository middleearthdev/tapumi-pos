package id.tapumi.pos.register

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.tapumi.pos.designsystem.ChoicePill
import id.tapumi.pos.designsystem.PosAlertDialog
import id.tapumi.pos.designsystem.PosColors
import id.tapumi.pos.designsystem.QtyStepper
import id.tapumi.pos.designsystem.SoftButton
import id.tapumi.pos.money.formatRupiah
import id.tapumi.pos.order.Modifiers
import id.tapumi.pos.sales.CartItem
import id.tapumi.pos.sales.ChosenModifier
import id.tapumi.pos.sales.ItemDetail

/** Choose a Varian and Tambahan; only shown when the item has a choice to make (docs/PRODUCT.md register rule). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ItemDialog(
    item: ItemDetail,
    onAdd: (CartItem) -> Unit,
    onDismiss: () -> Unit
) {
    var variantId by remember { mutableStateOf(item.variants.singleOrNull()?.id) }
    var chosen by remember {
        mutableStateOf(
            item.groups.associate { g ->
                g.id to (if (g.minSelect == 1 && g.maxSelect == 1) setOfNotNull(g.options.firstOrNull { it.available }?.id) else emptySet())
            }
        )
    }
    var qty by remember { mutableLongStateOf(1L) }
    var note by remember { mutableStateOf("") }
    val variant = item.variants.firstOrNull { it.id == variantId }
    val problems = Modifiers.validate(item.groups, chosen)
    val unit = variant?.let { Modifiers.unitPrice(it.price, item.groups, chosen) }
    PosAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(item.name, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(
                Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (item.variants.size > 1) {
                    Text(stringResource(R.string.item_variant), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = PosColors.ink)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        item.variants.forEach { v ->
                            ChoicePill(
                                selected = v.id == variantId,
                                onClick = { variantId = v.id },
                                label = { Text("${v.name.ifBlank { item.name }} · ${formatRupiah(v.price)}") }
                            )
                        }
                    }
                }
                item.groups.forEach { g ->
                    val rule =
                        when {
                            g.minSelect > 0 && g.maxSelect == 1 -> stringResource(R.string.item_pick_one)
                            g.minSelect > 0 -> stringResource(R.string.item_pick_range, g.minSelect, g.maxSelect)
                            g.maxSelect > 0 -> stringResource(R.string.item_pick_up_to, g.maxSelect)
                            else -> stringResource(R.string.item_optional)
                        }
                    Text("${g.name} · $rule", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = PosColors.ink)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        g.options.forEach { o ->
                            val label = if (o.price > 0) "${o.name} +${formatRupiah(o.price)}" else o.name
                            ChoicePill(
                                selected = o.id in chosen[g.id].orEmpty(),
                                enabled = o.available,
                                onClick = { chosen = chosen + (g.id to Modifiers.toggle(g, chosen[g.id].orEmpty(), o.id)) },
                                label = { Text(if (o.available) label else "$label · ${stringResource(R.string.catalog_unavailable)}") }
                            )
                        }
                    }
                }
                QtyStepper(
                    qty,
                    onMinus = { if (qty > 1) qty-- },
                    onPlus = { if (qty < 999) qty++ },
                    minusLabel = stringResource(R.string.qty_minus),
                    plusLabel = stringResource(R.string.qty_plus),
                    size = 52.dp
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(60) },
                    label = { Text(stringResource(R.string.item_note)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (variant == null) Text(stringResource(R.string.item_choose_variant), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            Button(
                enabled = variant != null && problems.isEmpty(),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.height(52.dp),
                onClick = {
                    val v = variant ?: return@Button
                    onAdd(
                        CartItem(
                            itemId = item.itemId,
                            variantId = v.id,
                            itemName = item.name,
                            variantName = v.name,
                            categoryName = item.categoryName,
                            variantPrice = v.price,
                            taxable = item.taxable,
                            serviceApplies = item.serviceApplies,
                            modifiers =
                            item.groups.flatMap { g ->
                                g.options.filter {
                                    it.id in chosen[g.id].orEmpty()
                                }.map { ChosenModifier(g.id, g.name, it.id, it.name, it.price) }
                            },
                            qty = qty,
                            note = note
                        )
                    )
                }
            ) { Text(stringResource(R.string.item_add, formatRupiah((unit ?: 0) * qty)), fontSize = 17.sp, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { SoftButton(stringResource(R.string.action_cancel), onDismiss, height = 52.dp) }
    )
}
