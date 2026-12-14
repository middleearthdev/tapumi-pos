package id.tapumi.pos.register.counter

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.tapumi.pos.db.CatalogDao
import id.tapumi.pos.db.OrderEntity
import id.tapumi.pos.db.OrderLineEntity
import id.tapumi.pos.db.OutletSettingsEntity
import id.tapumi.pos.designsystem.PosColors
import id.tapumi.pos.money.Discount
import id.tapumi.pos.money.DiscountKind
import id.tapumi.pos.money.formatRupiah
import id.tapumi.pos.register.CartPanel
import id.tapumi.pos.register.CatalogGrid
import id.tapumi.pos.register.DiscountDialog
import id.tapumi.pos.register.ItemDialog
import id.tapumi.pos.register.LineDialog
import id.tapumi.pos.register.ManagerApprovalDialog
import id.tapumi.pos.register.ManagerVerifier
import id.tapumi.pos.register.OpenBillsPanel
import id.tapumi.pos.register.OpenShiftScreen
import id.tapumi.pos.register.PaymentDialog
import id.tapumi.pos.register.R as SharedR
import id.tapumi.pos.register.RegisterLayout
import id.tapumi.pos.register.RegisterPrinter
import id.tapumi.pos.register.ShiftPanel
import id.tapumi.pos.register.VoidDialog
import id.tapumi.pos.register.reasonText
import id.tapumi.pos.sales.CartItem
import id.tapumi.pos.sales.ItemDetail
import id.tapumi.pos.sales.Sales
import id.tapumi.pos.sales.ShiftSummary
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

private enum class Tab { Register, Bills, Orders, Receipts, Shift }

private sealed interface DiscountTarget {
    data object Order : DiscountTarget

    data class Line(
        val line: OrderLineEntity
    ) : DiscountTarget
}

/** A refused action waiting for a manager PIN; run again with the approver's id. */
private class PendingApproval(
    val action: String,
    val retry: (String) -> Unit
)

private data class Done(
    val orderId: String,
    val receiptNo: String,
    val queueNo: Int?,
    val change: Long
)

/** Counter edition (docs/PRODUCT.md): order and pay first; the kitchen preset adds queue numbers and the Orders list. */
@Composable
fun CounterRegisterScreen(
    sales: Sales,
    catalog: CatalogDao,
    settings: OutletSettingsEntity,
    staffId: String,
    staffName: String,
    verifier: ManagerVerifier,
    printer: RegisterPrinter,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val policy = remember(settings) { sales.policy(settings) }
    val shift by sales.observeOpenShift().collectAsStateWithLifecycle(initialValue = null)
    var shiftLoaded by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(150)
        shiftLoaded = true
    }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<Sales.Reason?>(null) }
    LaunchedEffect(message) {
        if (message != null) {
            delay(4000)
            message = null
        }
    }
    val current = shift
    if (current == null) {
        if (shiftLoaded) {
            OpenShiftScreen(staffName, error?.let { reasonText(it) }, onOpen = { cash ->
                scope.launch { (sales.openShift(staffId, cash) as? Sales.Result.Refused)?.let { error = it.reason } }
            }, modifier)
        }
        return
    }

    var tab by rememberSaveable { mutableStateOf(Tab.Register) }
    var orderId by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(current.id) { if (orderId == null) orderId = sales.currentDraft()?.id }
    val bills by sales.observeOpenBills().collectAsStateWithLifecycle(initialValue = emptyList())
    val queue by sales.observeKitchenQueue().collectAsStateWithLifecycle(initialValue = emptyList())

    Column(modifier.fillMaxSize()) {
        val tabs = buildList {
            add(Tab.Register)
            add(Tab.Bills)
            if (policy.usesQueue) add(Tab.Orders)
            add(Tab.Receipts)
            add(Tab.Shift)
        }
        TabRow(selectedTabIndex = tabs.indexOf(tab).coerceAtLeast(0)) {
            tabs.forEach { t ->
                Tab(selected = tab == t, onClick = {
                    tab = t
                    error = null
                }, text = {
                    Text(
                        when (t) {
                            Tab.Register -> stringResource(R.string.tab_register)
                            Tab.Bills -> stringResource(R.string.tab_bills, bills.size)
                            Tab.Orders -> stringResource(R.string.tab_orders, queue.size)
                            Tab.Receipts -> stringResource(R.string.tab_receipts)
                            Tab.Shift -> stringResource(R.string.tab_shift)
                        }
                    )
                })
            }
        }
        message?.let {
            Text(
                it,
                color = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.fillMaxWidth().background(PosColors.success).padding(12.dp)
            )
        }
        PrintFailureBanner(printer)
        Box(Modifier.weight(1f)) {
            when (tab) {
                Tab.Register ->
                    Sell(
                        sales, catalog, settings, policy, staffId, verifier, printer, orderId,
                        onOrder = { orderId = it },
                        onMessage = { message = it }
                    )
                Tab.Bills ->
                    OpenBillsPanel(bills, onOpen = {
                        orderId = it
                        tab = Tab.Register
                    })
                Tab.Orders -> OrdersPanel(queue, onAdvance = { id -> scope.launch { sales.advancePrep(id) } })
                Tab.Receipts -> {
                    val closed by remember(current.id) { sales.observeClosedOrders(current.id) }
                        .collectAsStateWithLifecycle(initialValue = emptyList())
                    ReceiptsPanel(closed, onPrint = { id -> scope.launch { printer.receipt(id, copy = true) } })
                }
                Tab.Shift -> {
                    var refresh by remember { mutableStateOf(0) }
                    val live by produceState<ShiftSummary?>(null, current.id, bills.size, refresh) {
                        value = sales.shiftSummary(current.id)
                    }
                    var approval by remember { mutableStateOf<PendingApproval?>(null) }
                    val cashOutLabel = stringResource(SharedR.string.approval_cash_out)
                    val noSaleLabel = stringResource(SharedR.string.approval_no_sale)
                    val closedText = stringResource(R.string.shift_closed, "%s")
                    live?.let { s ->
                        ShiftPanel(
                            s,
                            policy.blindClose,
                            error?.let { reasonText(it) },
                            onCashMovement = { kind, amount, reason ->
                                fun run(approver: String?) {
                                    scope.launch {
                                        when (val r = sales.cashMovement(kind, amount, reason, staffId, approver)) {
                                            is Sales.Result.Ok -> {
                                                error = null
                                                refresh++
                                                printer.openDrawer(noSale = false)
                                            }
                                            is Sales.Result.Refused ->
                                                if (r.reason == Sales.Reason.NotManager) {
                                                    approval = PendingApproval(cashOutLabel) { run(it) }
                                                } else {
                                                    error = r.reason
                                                }
                                        }
                                    }
                                }
                                run(null)
                            },
                            onNoSale = { reason ->
                                approval =
                                    PendingApproval(noSaleLabel) { approver ->
                                        scope.launch {
                                            when (val r = sales.noSale(reason, staffId, approver)) {
                                                is Sales.Result.Ok -> {
                                                    error = null
                                                    printer.openDrawer(noSale = true)
                                                }
                                                is Sales.Result.Refused -> error = r.reason
                                            }
                                        }
                                    }
                            },
                            onClose = { counted, note ->
                                scope.launch {
                                    when (val r = sales.closeShift(staffId, counted, note)) {
                                        is Sales.Result.Ok -> {
                                            printer.shiftClosed(r.value.shift.id)
                                            error = null
                                            orderId = null
                                            tab = Tab.Register
                                            message = closedText.format(formatRupiah(r.value.shift.difference ?: 0))
                                        }
                                        is Sales.Result.Refused -> error = r.reason
                                    }
                                }
                            }
                        )
                    }
                    approval?.let { p ->
                        ManagerApprovalDialog(p.action, verifier, onApproved = {
                            approval = null
                            p.retry(it.id)
                        }, onDismiss = { approval = null })
                    }
                }
            }
        }
    }
}

@Composable
private fun Sell(
    sales: Sales,
    catalog: CatalogDao,
    settings: OutletSettingsEntity,
    policy: id.tapumi.pos.order.RegisterPolicy,
    staffId: String,
    verifier: ManagerVerifier,
    printer: RegisterPrinter,
    orderId: String?,
    onOrder: (String?) -> Unit,
    onMessage: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val order by remember(orderId) { orderId?.let(sales::observeOrder) ?: flowOf(null) }.collectAsStateWithLifecycle(initialValue = null)
    val lines by remember(orderId) {
        orderId?.let(sales::observeLines) ?: flowOf(emptyList())
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    val mods by remember(orderId) {
        orderId?.let(sales::observeModifiers) ?: flowOf(emptyList())
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    val payments by remember(orderId) {
        orderId?.let(sales::observePayments) ?: flowOf(emptyList())
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    var detail by remember { mutableStateOf<ItemDetail?>(null) }
    var editing by remember { mutableStateOf<OrderLineEntity?>(null) }
    var discount by remember { mutableStateOf<DiscountTarget?>(null) }
    var voiding by remember { mutableStateOf(false) }
    var voidingItem by remember { mutableStateOf<Pair<OrderLineEntity, Long>?>(null) }
    var paying by remember { mutableStateOf(false) }
    var payError by remember { mutableStateOf<Sales.Reason?>(null) }
    var approval by remember { mutableStateOf<PendingApproval?>(null) }
    var done by remember { mutableStateOf<Done?>(null) }
    var error by remember { mutableStateOf<Sales.Reason?>(null) }
    val discountLabel = stringResource(SharedR.string.approval_discount)
    val voidItemLabel = stringResource(SharedR.string.approval_void_item)
    val voidOrderLabel = stringResource(SharedR.string.approval_void_order)
    val bannerText = stringResource(R.string.done_banner, "%1\$s", "%2\$s")
    val savedText = stringResource(R.string.bill_saved, "%s")

    fun <T> handle(
        r: Sales.Result<T>,
        onOk: (T) -> Unit = {}
    ) {
        when (r) {
            is Sales.Result.Ok -> {
                error = null
                onOk(r.value)
            }
            is Sales.Result.Refused -> error = r.reason
        }
    }

    fun add(item: CartItem) {
        val groups = detail?.groups.orEmpty()
        detail = null
        scope.launch { handle(sales.addItem(orderId, staffId, item, groups)) { onOrder(it.id) } }
    }

    suspend fun changeQty(
        line: OrderLineEntity,
        qty: Long
    ) {
        val r = sales.setQty(line.id, line.orderId, qty)
        if (r is Sales.Result.Refused && r.reason == Sales.Reason.SentToKitchen) {
            voidingItem = line to qty
            return
        }
        handle(r) { if (it == null) onOrder(null) }
    }

    RegisterLayout(
        catalog = {
            CatalogGrid(catalog, onItem = { tile ->
                scope.launch {
                    val d = sales.itemDetail(tile.id) ?: return@launch
                    val v = d.variants.singleOrNull()
                    if (v != null && d.groups.isEmpty()) {
                        detail = d
                        add(CartItem(d.itemId, v.id, d.name, v.name, d.categoryName, v.price, d.taxable, d.serviceApplies))
                    } else if (d.variants.isNotEmpty()) {
                        detail = d
                    }
                }
            })
        },
        cart = {
            Column(Modifier.fillMaxSize()) {
                error?.let {
                    Text(
                        reasonText(it),
                        color = MaterialTheme.colorScheme.onError,
                        modifier = Modifier.fillMaxWidth().background(PosColors.unavailable).padding(12.dp)
                    )
                }
                CartPanel(
                    order = order,
                    lines = lines,
                    modifiers = mods,
                    payments = payments,
                    policy = policy,
                    onInfo = { type, name -> orderId?.let { id -> scope.launch { sales.setOrderInfo(id, type, name) } } },
                    onLine = { editing = it },
                    onQty = { line, qty -> scope.launch { changeQty(line, qty) } },
                    onDiscount = { discount = DiscountTarget.Order },
                    onSaveBill = {
                        val id = orderId ?: return@CartPanel
                        scope.launch {
                            handle(sales.saveOpenBill(id)) { saved ->
                                // the first save sends the whole bill, later saves only what was added since
                                saved.kitchen?.let { scope.launch { printer.kitchen(it) } }
                                onMessage(savedText.format(saved.order.customerName.ifBlank { saved.order.receiptNo.orEmpty() }))
                                onOrder(null)
                            }
                        }
                    },
                    onVoid = { voiding = true },
                    onCharge = {
                        payError = null
                        paying = true
                    }
                )
            }
        }
    )

    detail?.takeIf { it.variants.size > 1 || it.groups.isNotEmpty() }?.let { d ->
        ItemDialog(d, onAdd = ::add, onDismiss = { detail = null })
    }
    editing?.let { line ->
        LineDialog(
            title = line.itemName,
            note = line.note,
            onNote = { note ->
                editing = null
                scope.launch { handle(sales.setLineNote(line.id, line.orderId, note)) }
            },
            onDiscount = {
                editing = null
                discount = DiscountTarget.Line(line)
            },
            onRemove = {
                editing = null
                scope.launch { changeQty(line, 0) }
            },
            onDismiss = { editing = null }
        )
    }
    discount?.let { target ->
        val o = order ?: return@let
        val current =
            when (target) {
                DiscountTarget.Order -> o.orderDiscountKind?.let {
                    Discount(
                        if (it ==
                            "percent"
                        ) {
                            DiscountKind.Percent
                        } else {
                            DiscountKind.Amount
                        },
                        o.orderDiscountValue
                    )
                }
                is DiscountTarget.Line ->
                    target.line.discountKind?.let {
                        Discount(
                            if (it ==
                                "percent"
                            ) {
                                DiscountKind.Percent
                            } else {
                                DiscountKind.Amount
                            },
                            target.line.discountValue
                        )
                    }
            }
        val title =
            when (target) {
                DiscountTarget.Order -> stringResource(SharedR.string.discount_order_title)
                is DiscountTarget.Line -> stringResource(SharedR.string.discount_line_title, target.line.itemName)
            }
        DiscountDialog(title, current, onApply = { d ->
            discount = null
            fun run(approver: String?) {
                scope.launch {
                    val r =
                        when (target) {
                            DiscountTarget.Order -> sales.setOrderDiscount(o.id, d, staffId, approver)
                            is DiscountTarget.Line -> sales.setLineDiscount(target.line.id, o.id, d, staffId, approver)
                        }
                    if (r is Sales.Result.Refused && r.reason == Sales.Reason.NotManager) {
                        approval = PendingApproval(discountLabel) { run(it) }
                    } else {
                        handle(r)
                    }
                }
            }
            run(null)
        }, onDismiss = { discount = null })
    }
    if (voiding) {
        val o = order
        VoidDialog(numbered = o?.receiptNo != null, onVoid = { reason ->
            voiding = false
            val id = o?.id ?: return@VoidDialog
            fun run(approver: String?) {
                scope.launch {
                    val r = sales.void(id, reason, staffId, approver)
                    if (r is Sales.Result.Refused && r.reason == Sales.Reason.NotManager) {
                        approval = PendingApproval(voidOrderLabel) { run(it) }
                        return@launch
                    }
                    handle(r) {
                        onOrder(null)
                        scope.launch { sales.kitchenCancel(id)?.let { printer.kitchen(it) } }
                    }
                }
            }
            run(null)
        }, onDismiss = { voiding = false })
    }
    voidingItem?.let { (line, qty) ->
        VoidDialog(
            numbered = true,
            title = stringResource(SharedR.string.void_item_title),
            message = stringResource(SharedR.string.void_item_help, line.itemName, line.kitchenQty.toInt()),
            confirm = stringResource(SharedR.string.void_item_confirm),
            onVoid = { reason ->
                voidingItem = null
                approval =
                    PendingApproval(voidItemLabel) { approver ->
                        scope.launch {
                            handle(sales.voidSentItem(line.id, line.orderId, qty, reason, staffId, approver)) { k ->
                                scope.launch { printer.kitchen(k) }
                            }
                        }
                    }
            },
            onDismiss = { voidingItem = null }
        )
    }
    if (paying) {
        val o = order
        if (o == null) {
            paying = false
        } else {
            val remaining = o.total - payments.sumOf { it.amount }
            PaymentDialog(
                remaining = remaining,
                methods = policy.paymentMethods,
                roundingUnit = settings.cashRoundingUnit.toLong(),
                roundingMode = settings.cashRoundingMode,
                error = payError?.let { reasonText(it) },
                onPay = { method, amount, ref ->
                    scope.launch {
                        when (val r = sales.pay(o.id, method, amount, ref, staffId)) {
                            is Sales.Result.Ok ->
                                if (r.value.settled) {
                                    paying = false
                                    onOrder(null)
                                    val paidId = r.value.order.id
                                    val cash = sales.paidInCash(paidId)
                                    val kitchen = r.value.kitchen
                                    scope.launch { printer.afterPay(paidId, kitchen, paidCash = cash) }
                                    val change = r.value.payment.changeAmount
                                    val receipt = r.value.order.receiptNo.orEmpty()
                                    if (policy.returnsAfterPay) {
                                        onMessage(bannerText.format(receipt, formatRupiah(change)))
                                    } else {
                                        done = Done(paidId, receipt, r.value.order.queueNo, change)
                                    }
                                } else {
                                    payError = null
                                }
                            is Sales.Result.Refused -> payError = r.reason
                        }
                    }
                },
                onDismiss = { paying = false }
            )
        }
    }
    approval?.let { p ->
        ManagerApprovalDialog(p.action, verifier, onApproved = {
            approval = null
            p.retry(it.id)
        }, onDismiss = { approval = null })
    }
    done?.let { d ->
        DoneDialog(
            d.receiptNo,
            d.queueNo.takeIf { policy.usesQueue },
            d.change,
            onPrint = if (printer.autoPrint) null else ({ scope.launch { printer.receipt(d.orderId, copy = false) } }),
            onNew = { done = null }
        )
    }
}

@Composable
private fun DoneDialog(
    receiptNo: String,
    queueNo: Int?,
    change: Long,
    onPrint: (() -> Unit)?,
    onNew: () -> Unit
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onNew,
        title = { Text(stringResource(R.string.done_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                queueNo?.let {
                    Text(stringResource(R.string.done_queue), style = MaterialTheme.typography.bodyMedium)
                    Text("#$it", style = MaterialTheme.typography.displayMedium)
                }
                Text(
                    if (change > 0) stringResource(R.string.done_change, formatRupiah(change)) else stringResource(R.string.done_no_change),
                    style = MaterialTheme.typography.headlineSmall
                )
                Text(stringResource(R.string.done_receipt, receiptNo), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { androidx.compose.material3.Button(onClick = onNew) { Text(stringResource(R.string.done_new)) } },
        dismissButton = {
            onPrint?.let {
                androidx.compose.material3.OutlinedButton(onClick = it) { Text(stringResource(SharedR.string.print_receipt)) }
            }
        }
    )
}

/** Kitchen preset order list: Diproses → Siap → Diambil, readable from across the counter. */
@Composable
private fun OrdersPanel(
    queue: List<id.tapumi.pos.db.OrderEntity>,
    onAdvance: (String) -> Unit
) {
    if (queue.isEmpty()) {
        id.tapumi.pos.designsystem.EmptyState(stringResource(R.string.orders_title), stringResource(R.string.orders_empty))
        return
    }
    Row(Modifier.fillMaxSize().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        listOf("preparing" to R.string.orders_preparing, "ready" to R.string.orders_ready).forEach { (status, title) ->
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(title), style = MaterialTheme.typography.headlineSmall)
                queue.filter { it.prepStatus == status }.forEach { o ->
                    androidx.compose.material3.Card(onClick = { onAdvance(o.id) }, modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Text("#${o.queueNo ?: 0}", style = MaterialTheme.typography.headlineMedium)
                            Column(Modifier.weight(1f)) {
                                Text(o.customerName.ifBlank { o.receiptNo.orEmpty() }, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    stringResource(if (status == "preparing") R.string.orders_mark_ready else R.string.orders_picked_up),
                                    color = PosColors.primary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Paid and voided orders of this shift, newest first; reprints say SALINAN (docs/ORDERS.md → Struk). */
@Composable
private fun ReceiptsPanel(
    orders: List<id.tapumi.pos.db.OrderEntity>,
    onPrint: (String) -> Unit
) {
    if (orders.isEmpty()) {
        id.tapumi.pos.designsystem.EmptyState(stringResource(R.string.tab_receipts), stringResource(R.string.receipts_empty))
        return
    }
    Column(
        Modifier.fillMaxSize().padding(24.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        orders.forEach { o ->
            androidx.compose.material3.Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(o.receiptNo.orEmpty(), style = MaterialTheme.typography.titleMedium)
                        Text(
                            listOfNotNull(
                                o.customerName.takeIf { it.isNotBlank() },
                                stringResource(R.string.receipts_void).takeIf { o.status == OrderEntity.VOIDED }
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Text(formatRupiah(o.total + o.roundingAmount), style = MaterialTheme.typography.titleMedium)
                    androidx.compose.material3.OutlinedButton(onClick = {
                        onPrint(o.id)
                    }) { Text(stringResource(SharedR.string.print_receipt)) }
                }
            }
        }
    }
}

/** Shown while a print failed; the sale itself is already saved. */
@Composable
private fun PrintFailureBanner(printer: RegisterPrinter) {
    val failure by printer.failure.collectAsStateWithLifecycle(initialValue = null)
    val scope = rememberCoroutineScope()
    if (failure == null) return
    Row(
        Modifier.fillMaxWidth().background(PosColors.unavailable).padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
    ) {
        Text(stringResource(SharedR.string.print_failed), color = MaterialTheme.colorScheme.onError, modifier = Modifier.weight(1f))
        androidx.compose.material3.TextButton(onClick = { scope.launch { printer.retry() } }) {
            Text(stringResource(SharedR.string.print_try_again), color = MaterialTheme.colorScheme.onError)
        }
        androidx.compose.material3.TextButton(onClick = printer::dismiss) {
            Text(stringResource(SharedR.string.print_dismiss), color = MaterialTheme.colorScheme.onError)
        }
    }
}
