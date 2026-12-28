package id.tapumi.pos.sync

import androidx.room.withTransaction
import id.tapumi.pos.api.generated.models.DeviceSale
import id.tapumi.pos.api.generated.models.PushOrder
import id.tapumi.pos.api.generated.models.PushRefund
import id.tapumi.pos.db.OrderEntity
import id.tapumi.pos.db.OrderLineEntity
import id.tapumi.pos.db.OrderLineModifierEntity
import id.tapumi.pos.db.PaymentEntity
import id.tapumi.pos.db.PosDatabase
import id.tapumi.pos.db.RefundEntity
import id.tapumi.pos.db.RefundLineEntity
import id.tapumi.pos.db.SyncStates

/**
 * Brings a paid sale of the outlet with all its refunds from the server, so a receipt of another tablet can be refunded
 * here and one refunded elsewhere is not paid back twice (docs/OFFLINE_SYNC.md → Online-only).
 */
class SaleLookup(
    private val db: PosDatabase,
    private val api: PosApi
) {
    sealed interface Result {
        data class Found(
            val orderId: String
        ) : Result

        data object Offline : Result

        data object NotFound : Result

        data object Failed : Result
    }

    suspend fun fetch(receiptNo: String): Result {
        val no = receiptNo.trim().uppercase()
        if (no.isEmpty() || no.length > MAX_RECEIPT) return Result.NotFound
        return when (val res = api.findSale(no)) {
            is ApiResult.Offline -> Result.Offline
            is ApiResult.Problem -> if (res.status == NOT_FOUND) Result.NotFound else Result.Failed
            is ApiResult.Ok -> {
                if (store(res.value)) Result.Found(res.value.order.id) else Result.Failed
            }
        }
    }

    /** The sale belongs to a shift this device does not have, so it never counts in a local drawer; false when it cannot be kept. */
    internal suspend fun store(sale: DeviceSale): Boolean {
        val dao = db.sales()
        return db.withTransaction {
            // an unsent sale here can hold the same number after a conflict; it must not be replaced
            val holder = dao.orderByReceipt(sale.order.receiptNo)
            if (holder != null && holder.id != sale.order.id) return@withTransaction false
            if (dao.order(sale.order.id) == null) insertSale(sale.order)
            // refunds hang on a paid order only; a local bill still open here is ahead of what the server says
            if (dao.order(sale.order.id)?.status != OrderEntity.PAID) return@withTransaction false
            sale.refunds.filter { dao.refund(it.id) == null }.forEach { r ->
                dao.insertRefund(r.toEntity())
                dao.insertRefundLines(r.lines.map { RefundLineEntity(r.id, it.orderLineId, it.qty, it.amount) })
            }
            true
        }
    }

    private suspend fun insertSale(o: PushOrder) {
        val dao = db.sales()
        val paid = o.toEntity()
        // lines and Tambahan can only be added while the order is not final yet
        dao.insertOrder(paid.copy(status = OrderEntity.OPEN))
        dao.upsertLines(
            o.lines.map { l ->
                OrderLineEntity(
                    id = l.id,
                    orderId = o.id,
                    position = l.position,
                    itemId = l.itemId,
                    variantId = l.variantId,
                    itemName = l.itemName,
                    variantName = l.variantName,
                    categoryName = l.categoryName,
                    unitPrice = l.unitPrice,
                    qty = l.qty,
                    note = l.note,
                    taxable = l.taxable,
                    serviceApplies = l.serviceApplies,
                    discountKind = l.discountKind?.value,
                    discountValue = l.discountValue,
                    discountApprovedBy = l.discountApprovedBy,
                    gross = l.gross,
                    lineDiscount = l.lineDiscount,
                    orderDiscount = l.orderDiscount,
                    net = l.net,
                    kitchenQty = l.qty,
                    discountName = l.discountName.orEmpty()
                )
            }
        )
        dao.insertModifiers(
            o.lines.flatMap { l ->
                l.modifiers.mapIndexed { i, m ->
                    OrderLineModifierEntity(l.id, i, o.id, m.groupId, m.modifierId, m.groupName, m.name, m.price)
                }
            }
        )
        o.payments.forEach { p ->
            dao.insertPayment(
                PaymentEntity(
                    id = p.id,
                    orderId = o.id,
                    shiftId = p.shiftId,
                    method = p.method.value,
                    amount = p.amount,
                    tendered = p.tendered,
                    changeAmount = p.change,
                    reference = p.reference,
                    staffId = p.staffId,
                    occurredAtMillis = p.occurredAtMillis
                )
            )
        }
        dao.updateOrder(paid)
    }

    private fun PushOrder.toEntity() =
        OrderEntity(
            id = id,
            shiftId = shiftId,
            outletId = outletId,
            deviceId = deviceId,
            staffId = staffId,
            status = OrderEntity.PAID,
            orderType = orderType.value,
            customerName = customerName,
            receiptNo = receiptNo,
            queueNo = queueNo,
            businessDate = businessDate.toString(),
            createdAtMillis = createdAtMillis,
            updatedAtMillis = closedAtMillis ?: createdAtMillis,
            closedAtMillis = closedAtMillis,
            orderDiscountKind = orderDiscountKind?.value,
            orderDiscountValue = orderDiscountValue,
            orderDiscountApprovedBy = orderDiscountApprovedBy,
            taxRateBp = taxRateBp,
            taxLabel = taxLabel,
            taxInclusive = taxInclusive,
            serviceRateBp = serviceRateBp,
            serviceTaxable = serviceTaxable,
            gross = gross,
            discountTotal = discountTotal,
            subtotal = subtotal,
            service = service,
            tax = tax,
            total = total,
            roundingAmount = roundingAmount,
            syncState = SyncStates.SYNCED,
            orderDiscountName = orderDiscountName.orEmpty()
        )

    private fun PushRefund.toEntity() =
        RefundEntity(
            id = id,
            orderId = orderId,
            shiftId = shiftId,
            outletId = outletId,
            deviceId = deviceId,
            businessDate = businessDate.toString(),
            method = method.value,
            amount = amount,
            reference = reference,
            reason = reason,
            staffId = staffId,
            approvedByStaffId = approvedByStaffId,
            occurredAtMillis = occurredAtMillis,
            syncState = SyncStates.SYNCED
        )

    private companion object {
        const val MAX_RECEIPT = 20
        const val NOT_FOUND = 404
    }
}
