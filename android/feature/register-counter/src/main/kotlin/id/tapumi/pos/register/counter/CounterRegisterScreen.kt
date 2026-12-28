package id.tapumi.pos.register.counter

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.tapumi.pos.db.CatalogDao
import id.tapumi.pos.db.OrderLineEntity
import id.tapumi.pos.db.OutletSettingsEntity
import id.tapumi.pos.db.ShiftEntity
import id.tapumi.pos.designsystem.NoticeBar
import id.tapumi.pos.designsystem.PillTone
import id.tapumi.pos.designsystem.PosColors
import id.tapumi.pos.designsystem.PosIcons
import id.tapumi.pos.designsystem.SoftButton
import id.tapumi.pos.money.Discount
import id.tapumi.pos.money.DiscountKind
import id.tapumi.pos.money.formatRupiah
import id.tapumi.pos.order.PaymentMethod
import id.tapumi.pos.register.CartPanel
import id.tapumi.pos.register.CatalogGrid
import id.tapumi.pos.register.DiscountDialog
import id.tapumi.pos.register.ItemDialog
import id.tapumi.pos.register.LineDialog
import id.tapumi.pos.register.ManagerApprovalDialog
import id.tapumi.pos.register.ManagerVerifier
import id.tapumi.pos.register.MenuSearchField
import id.tapumi.pos.register.MoveBillDialog
import id.tapumi.pos.register.NavRail
import id.tapumi.pos.register.OpenBillsPanel
import id.tapumi.pos.register.OpenShiftScreen
import id.tapumi.pos.register.OrdersBoard
import id.tapumi.pos.register.PaidInfo
import id.tapumi.pos.register.PaidScreen
import id.tapumi.pos.register.PastShiftsDialog
import id.tapumi.pos.register.PaymentScreen
import id.tapumi.pos.register.R as SharedR
import id.tapumi.pos.register.RailEntry
import id.tapumi.pos.register.ReceiptsPanel
import id.tapumi.pos.register.RefundSheet
import id.tapumi.pos.register.RegisterChrome
import id.tapumi.pos.register.RegisterHeader
import id.tapumi.pos.register.RegisterLayout
import id.tapumi.pos.register.RegisterPrinter
import id.tapumi.pos.register.SaleFinder
import id.tapumi.pos.register.ShiftPanel
import id.tapumi.pos.register.SplitBillDialog
import id.tapumi.pos.register.VoidDialog
import id.tapumi.pos.register.VoidItemSheet
import id.tapumi.pos.register.clockTime
import id.tapumi.pos.register.orderTypeLabel
import id.tapumi.pos.register.reasonText
import id.tapumi.pos.sales.CartItem
import id.tapumi.pos.sales.ItemDetail
import id.tapumi.pos.sales.RefundWhat
import id.tapumi.pos.sales.Refundable
import id.tapumi.pos.sales.Sales
import id.tapumi.pos.sales.ShiftSummary
import java.time.ZoneId
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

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
    finder: SaleFinder,
    chrome: RegisterChrome,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val policy = remember(settings) { sales.policy(settings) }
    val zone = remember(settings.timezone) { runCatching { ZoneId.of(settings.timezone) }.getOrDefault(ZoneId.systemDefault()) }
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
    var pastShifts by remember { mutableStateOf(false) }
    if (pastShifts) PastShiftsDialog(sales, staffId, verifier, zone, onDismiss = { pastShifts = false })
    val current = shift
    if (current == null) {
        Column(modifier.fillMaxSize()) {
            RegisterHeader(
                chrome.outletName,
                stringResource(SharedR.string.header_device, chrome.deviceCode),
                chrome.sync,
                chrome.unsent,
                chrome.onSettings
            )
            if (shiftLoaded) {
                OpenShiftScreen(staffName, error?.let { reasonText(it) }, onOpen = { cash ->
                    scope.launch { (sales.openShift(staffId, cash) as? Sales.Result.Refused)?.let { error = it.reason } }
                }, onPastShifts = { pastShifts = true })
            }
        }
        return
    }

    var tab by rememberSaveable { mutableStateOf(Tab.Register) }
    var orderId by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var receiptQuery by rememberSaveable { mutableStateOf("") }
    var scanned by remember { mutableStateOf<String?>(null) }
    var chargeNow by remember { mutableStateOf(false) }
    LaunchedEffect(current.id) { if (orderId == null) orderId = sales.currentDraft()?.id }
    val bills by sales.observeOpenBills().collectAsStateWithLifecycle(initialValue = emptyList())
    val billLines by sales.observeOpenBillLines().collectAsStateWithLifecycle(initialValue = emptyList())
    val queue by sales.observeKitchenQueue().collectAsStateWithLifecycle(initialValue = emptyList())
    val opened = clockTime(current.openedAtMillis, zone)

    Row(modifier.fillMaxSize()) {
        val entries = buildList {
            add(RailEntry(Tab.Register.name, stringResource(R.string.tab_register), PosIcons.Register))
            add(RailEntry(Tab.Bills.name, stringResource(R.string.tab_bills), PosIcons.Bills, bills.size))
            if (policy.usesQueue) add(RailEntry(Tab.Orders.name, stringResource(R.string.tab_orders), PosIcons.Orders, queue.size))
            add(RailEntry(Tab.Receipts.name, stringResource(R.string.tab_receipts), PosIcons.Receipts))
            add(RailEntry(Tab.Shift.name, stringResource(R.string.tab_shift), PosIcons.Shift))
        }
        NavRail(entries, tab.name, onSelect = {
            tab = Tab.valueOf(it)
            error = null
        }, staffName = staffName, onLock = chrome.onLock)
        Column(Modifier.weight(1f).fillMaxSize()) {
            RegisterHeader(
                chrome.outletName,
                stringResource(SharedR.string.header_shift, staffName, opened, chrome.deviceCode),
                chrome.sync,
                chrome.unsent,
                chrome.onSettings,
                search =
                if (tab == Tab.Register) {
                    { MenuSearchField(query, { query = it }, onSubmit = { scanned = it }) }
                } else if (tab == Tab.Receipts) {
                    {
                        MenuSearchField(
                            receiptQuery,
                            { receiptQuery = it },
                            onSubmit = {},
                            hint = stringResource(SharedR.string.receipts_search)
                        )
                    }
                } else {
                    null
                }
            )
            HorizontalDivider(color = PosColors.line)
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
                            sales, catalog, settings, policy, zone, staffId, verifier, printer, chrome, orderId,
                            query = query,
                            scanned = scanned,
                            onScanned = {
                                scanned = null
                                if (it) query = ""
                            },
                            chargeNow = chargeNow,
                            onChargeShown = { chargeNow = false },
                            onOrder = { orderId = it },
                            onMessage = { message = it }
                        )
                    Tab.Bills ->
                        OpenBillsPanel(
                            bills,
                            billLines,
                            sales::nowMillis,
                            policy.usesQueue,
                            onOpen = {
                                orderId = it
                                tab = Tab.Register
                            },
                            onCharge = {
                                orderId = it
                                chargeNow = true
                                tab = Tab.Register
                            }
                        )
                    Tab.Orders -> {
                        val queueLines by sales.observeKitchenQueueLines().collectAsStateWithLifecycle(initialValue = emptyList())
                        val queueMods by sales.observeKitchenQueueModifiers().collectAsStateWithLifecycle(initialValue = emptyList())
                        OrdersBoard(
                            queue,
                            queueLines,
                            queueMods,
                            nowMillis = sales::nowMillis,
                            onAdvance = { id -> scope.launch { sales.advancePrep(id) } },
                            onRevert = { id -> scope.launch { sales.revertPrep(id) } }
                        )
                    }
                    Tab.Receipts ->
                        Receipts(sales, policy, zone, current, receiptQuery, staffId, verifier, printer, finder, onMessage = {
                            message = it
                        })
                    Tab.Shift -> {
                        var refresh by remember { mutableStateOf(0) }
                        val live by produceState<ShiftSummary?>(null, current.id, bills.size, refresh) {
                            value = sales.shiftSummary(current.id)
                        }
                        var approval by remember { mutableStateOf<PendingApproval?>(null) }
                        val cashOutLabel = stringResource(SharedR.string.approval_cash_out)
                        val noSaleLabel = stringResource(SharedR.string.approval_no_sale)
                        val closedText = stringResource(R.string.shift_closed, "%s")
                        val closeSubtitle =
                            stringResource(SharedR.string.close_sub, staffName, chrome.deviceCode, opened, current.businessDate)
                        live?.let { s ->
                            ShiftPanel(
                                s,
                                policy.blindClose,
                                error?.let { reasonText(it) },
                                closeSubtitle,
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
                                },
                                onPastShifts = { pastShifts = true }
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
}

/** Receipts tab: this shift or the whole tablet, reprint, and refund with a manager PIN (docs/ORDERS.md → Refund). */
@Composable
private fun Receipts(
    sales: Sales,
    policy: id.tapumi.pos.order.RegisterPolicy,
    zone: ZoneId,
    shift: ShiftEntity,
    query: String,
    staffId: String,
    verifier: ManagerVerifier,
    printer: RegisterPrinter,
    finder: SaleFinder,
    onMessage: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var allShifts by rememberSaveable { mutableStateOf(false) }
    // a search looks through every shift: the customer rarely knows which one it was
    val history = allShifts || query.isNotBlank()
    val orders by remember(shift.id, history, query) {
        if (history) sales.observeHistory(query) else sales.observeClosedOrders(shift.id)
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    val refunded by remember { sales.observeRefunded() }.collectAsStateWithLifecycle(initialValue = emptyMap())
    var refunding by remember { mutableStateOf<Refundable?>(null) }
    var error by remember { mutableStateOf<Sales.Reason?>(null) }
    var approval by remember { mutableStateOf<PendingApproval?>(null) }
    val doneText = stringResource(SharedR.string.refund_done, "%1\$s", "%2\$s")
    val approvalText = stringResource(SharedR.string.refund_approval, "%s")
    var finding by remember { mutableStateOf(false) }
    var notice by remember(query) { mutableStateOf<String?>(null) }
    val problems =
        mapOf(
            SaleFinder.Outcome.NotFound to stringResource(SharedR.string.receipts_elsewhere_missing),
            SaleFinder.Outcome.Offline to stringResource(SharedR.string.receipts_elsewhere_offline),
            SaleFinder.Outcome.Failed to stringResource(SharedR.string.receipts_elsewhere_failed)
        )
    ReceiptsPanel(
        orders,
        refunded,
        zone,
        allShifts = history,
        onAllShifts = { allShifts = it },
        searching = query.isNotBlank(),
        onPrint = { id -> scope.launch { printer.receipt(id, copy = true) } },
        onRefund = { id ->
            if (!finding) {
                scope.launch {
                    error = null
                    notice = null
                    finding = true
                    val order = orders.firstOrNull { it.id == id }
                    // refunds given on another tablet are only known to the server
                    val asked = scope.async { finder.find(order?.receiptNo.orEmpty()) }
                    val ours = order?.deviceId == shift.deviceId
                    val outcome = if (ours) withTimeoutOrNull(OWN_SALE_WAIT_MILLIS) { asked.await() } else asked.await()
                    finding = false
                    // our own sale can always be refunded offline; another tablet's only with fresh figures
                    if (ours || outcome == SaleFinder.Outcome.Found) {
                        refunding = sales.refundable(id)
                    } else {
                        notice = problems[outcome]
                    }
                }
            }
        },
        onFindElsewhere = {
            scope.launch {
                finding = true
                notice = problems[finder.find(query)]
                finding = false
            }
        },
        finding = finding,
        notice = notice
    )
    refunding?.let { r ->
        RefundSheet(
            refundable = r,
            methods = policy.paymentMethods,
            error = error?.let { reasonText(it) },
            onRefund = { what, method, reference, reason ->
                fun run(approver: String?) {
                    scope.launch {
                        when (val res = sales.refund(r.order.id, what, method, reference, reason, staffId, approver)) {
                            is Sales.Result.Ok -> {
                                refunding = null
                                onMessage(doneText.format(formatRupiah(res.value.amount), r.order.receiptNo.orEmpty()))
                                scope.launch { printer.refund(res.value.id, cash = method == PaymentMethod.Cash) }
                            }
                            is Sales.Result.Refused ->
                                if (res.reason == Sales.Reason.NotManager) {
                                    val amount =
                                        when (what) {
                                            is RefundWhat.Amount -> what.amount
                                            is RefundWhat.Items -> r.amountFor(what.qtys)
                                        }
                                    approval = PendingApproval(approvalText.format(formatRupiah(amount))) { run(it) }
                                } else {
                                    error = res.reason
                                }
                        }
                    }
                }
                run(null)
            },
            onDismiss = { refunding = null }
        )
    }
    approval?.let { p ->
        ManagerApprovalDialog(p.action, verifier, onApproved = {
            approval = null
            p.retry(it.id)
        }, onDismiss = { approval = null })
    }
}

@Composable
private fun Sell(
    sales: Sales,
    catalog: CatalogDao,
    settings: OutletSettingsEntity,
    policy: id.tapumi.pos.order.RegisterPolicy,
    zone: ZoneId,
    staffId: String,
    verifier: ManagerVerifier,
    printer: RegisterPrinter,
    chrome: RegisterChrome,
    orderId: String?,
    query: String,
    scanned: String?,
    onScanned: (found: Boolean) -> Unit,
    chargeNow: Boolean,
    onChargeShown: () -> Unit,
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
    var moving by remember { mutableStateOf(false) }
    var splitting by remember { mutableStateOf(false) }
    var splitError by remember { mutableStateOf<Sales.Reason?>(null) }
    val presets by remember { sales.observeDiscountPresets() }.collectAsStateWithLifecycle(initialValue = emptyList())
    var voidingItem by remember { mutableStateOf<Pair<OrderLineEntity, Long>?>(null) }
    var paying by remember { mutableStateOf(false) }
    var payError by remember { mutableStateOf<Sales.Reason?>(null) }
    var approval by remember { mutableStateOf<PendingApproval?>(null) }
    var done by remember { mutableStateOf<PaidInfo?>(null) }
    var error by remember { mutableStateOf<Sales.Reason?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    val discountLabel = stringResource(SharedR.string.approval_discount)
    val voidOrderLabel = stringResource(SharedR.string.approval_void_order)
    val bannerText = stringResource(R.string.done_banner, "%1\$s", "%2\$s")
    val savedText = stringResource(R.string.bill_saved, "%s")
    val splitText = stringResource(SharedR.string.split_done, "%s")
    val notFoundText = stringResource(SharedR.string.barcode_not_found, "%s")
    val typeLabels = policy.orderTypes.associateWith { orderTypeLabel(it) }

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

    suspend fun pick(itemId: String) {
        val d = sales.itemDetail(itemId) ?: return
        val v = d.variants.singleOrNull()
        if (v != null && d.groups.isEmpty()) {
            detail = d
            add(CartItem(d.itemId, v.id, d.name, v.name, d.categoryName, v.price, d.taxable, d.serviceApplies))
        } else if (d.variants.isNotEmpty()) {
            detail = d
        }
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

    LaunchedEffect(scanned) {
        val code = scanned ?: return@LaunchedEffect
        val item = catalog.itemByBarcode(code)
        if (item != null) {
            notice = null
            pick(item.id)
        } else if (code.all(Char::isDigit)) {
            notice = notFoundText.format(code)
        }
        onScanned(item != null)
    }
    LaunchedEffect(notice) {
        if (notice != null) {
            delay(4000)
            notice = null
        }
    }
    LaunchedEffect(chargeNow, order?.id) {
        if (chargeNow && order != null && order?.id == orderId) {
            payError = null
            paying = true
            onChargeShown()
        }
    }
    val cartQty = remember(lines) { lines.groupBy { it.itemId }.mapValues { (_, l) -> l.sumOf { it.qty } } }

    RegisterLayout(
        catalog = {
            CatalogGrid(catalog, query, cartQty, onItem = { tile -> scope.launch { pick(tile.id) } })
        },
        cart = {
            Column(Modifier.fillMaxSize().background(Color.White)) {
                (error?.let { reasonText(it) } ?: notice)?.let {
                    Text(
                        it,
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
                    zone = zone,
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
                    },
                    onMove = { moving = true },
                    onSplit = {
                        splitError = null
                        splitting = true
                    }
                )
            }
        }
    )

    detail?.takeIf { it.variants.size > 1 || it.groups.isNotEmpty() }?.let { d ->
        // two quick taps swap the item under an open dialog; its choices must not carry over
        key(d.itemId) { ItemDialog(d, onAdd = ::add, onDismiss = { detail = null }) }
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
                DiscountTarget.Order -> o.orderDiscountKind?.let { Discount(discountKind(it), o.orderDiscountValue) }
                is DiscountTarget.Line -> target.line.discountKind?.let { Discount(discountKind(it), target.line.discountValue) }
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
        }, onDismiss = {
            discount = null
        }, presets = presets.filter { it.scope == if (target is DiscountTarget.Line) "line" else "order" }, onPreset = { id ->
            discount = null
            scope.launch { handle(sales.applyPreset(o.id, (target as? DiscountTarget.Line)?.line?.id, id)) }
        })
    }
    if (moving) {
        val o = order
        if (o == null) {
            moving = false
        } else {
            MoveBillDialog(o.customerName, onMove = { name ->
                moving = false
                scope.launch {
                    handle(sales.moveBill(o.id, name)) { moved -> moved.kitchen?.let { scope.launch { printer.kitchen(it) } } }
                }
            }, onDismiss = { moving = false })
        }
    }
    if (splitting) {
        val o = order
        if (o == null) {
            splitting = false
        } else {
            SplitBillDialog(o, lines, policy.requiresName, splitError?.let { reasonText(it) }, onSplit = { qtys, name ->
                scope.launch {
                    when (val r = sales.splitBill(o.id, qtys, name, staffId)) {
                        is Sales.Result.Ok -> {
                            splitting = false
                            onMessage(splitText.format(r.value.bill.receiptNo.orEmpty()))
                            r.value.kitchen?.let { scope.launch { printer.kitchen(it) } }
                        }
                        is Sales.Result.Refused -> splitError = r.reason
                    }
                }
            }, onDismiss = { splitting = false })
        }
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
        val o = order
        val label = listOfNotNull(o?.customerName?.takeIf { it.isNotBlank() }, o?.queueNo?.let { "#$it" }).joinToString(" · ")
        VoidItemSheet(
            line = line,
            orderLabel = label.ifBlank { o?.receiptNo.orEmpty() },
            requestedQty = qty,
            verifier = verifier,
            onVoid = { keep, reason, approver ->
                voidingItem = null
                scope.launch {
                    handle(sales.voidSentItem(line.id, line.orderId, keep, reason, staffId, approver.id)) { k ->
                        scope.launch { printer.kitchen(k) }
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
            PaymentScreen(
                order = o,
                lines = lines,
                payments = payments,
                methods = policy.paymentMethods,
                roundingUnit = settings.cashRoundingUnit.toLong(),
                roundingMode = settings.cashRoundingMode,
                error = payError?.let { reasonText(it) },
                onPay = { method, amount, ref ->
                    scope.launch {
                        when (val r = sales.pay(o.id, method, amount, ref, staffId)) {
                            is Sales.Result.Ok -> {
                                paying = false
                                onOrder(null)
                                val paid = r.value.order
                                val cash = sales.paidInCash(paid.id)
                                val kitchen = r.value.kitchen
                                scope.launch { printer.afterPay(paid.id, kitchen, paidCash = cash) }
                                val change = r.value.payment.changeAmount
                                val receipt = paid.receiptNo.orEmpty()
                                // the change must stay readable, so a register that locks always shows the paid screen first
                                if (policy.returnsAfterPay && !chrome.lockAfterSale) {
                                    onMessage(bannerText.format(receipt, formatRupiah(change)))
                                } else {
                                    done =
                                        PaidInfo(
                                            orderId = paid.id,
                                            receiptNo = receipt,
                                            method = r.value.payment.method,
                                            tendered = r.value.payment.tendered,
                                            change = change,
                                            queueNo = paid.queueNo.takeIf { policy.usesQueue },
                                            who =
                                            listOfNotNull(
                                                paid.customerName.takeIf { it.isNotBlank() },
                                                typeLabels[paid.orderType]
                                            ).joinToString(" · "),
                                            receiptPrinted = printer.autoPrint,
                                            drawerOpened = cash,
                                            kitchenSent = if (policy.usesQueue) kitchen != null else null
                                        )
                                }
                            }
                            is Sales.Result.Refused -> payError = r.reason
                        }
                    }
                },
                onDismiss = { paying = false },
                qrisImage = chrome.qrisImage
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
        val failure by printer.failure.collectAsStateWithLifecycle(initialValue = null)
        PaidScreen(
            d,
            printFailed = failure != null,
            onPrint = {
                // the first print of a manual receipt is the original, any later one says SALINAN
                done = d.copy(receiptPrinted = true)
                scope.launch { printer.receipt(d.orderId, copy = d.receiptPrinted) }
            },
            onNew = {
                done = null
                if (chrome.lockAfterSale) chrome.onLock()
            }
        )
    }
}

/** How long a refund of our own sale waits for the server before going on offline. */
private const val OWN_SALE_WAIT_MILLIS = 3_000L

private fun discountKind(code: String) = if (code == "percent") DiscountKind.Percent else DiscountKind.Amount

/** Shown while a print failed; the sale itself is already saved. */
@Composable
private fun PrintFailureBanner(printer: RegisterPrinter) {
    val failure by printer.failure.collectAsStateWithLifecycle(initialValue = null)
    val scope = rememberCoroutineScope()
    if (failure == null) return
    NoticeBar(
        stringResource(SharedR.string.print_failed),
        PillTone.Danger,
        Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp),
        icon = PosIcons.Printer
    ) {
        SoftButton(stringResource(SharedR.string.print_try_again), { scope.launch { printer.retry() } }, height = 40.dp)
        SoftButton(stringResource(SharedR.string.print_dismiss), printer::dismiss, height = 40.dp)
    }
}
