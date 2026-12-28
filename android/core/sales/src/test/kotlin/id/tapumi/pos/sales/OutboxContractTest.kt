package id.tapumi.pos.sales

import id.tapumi.pos.api.generated.infrastructure.Serializer
import id.tapumi.pos.api.generated.models.OrderType
import id.tapumi.pos.api.generated.models.PaymentMethodCode
import id.tapumi.pos.api.generated.models.PushCashMovement
import id.tapumi.pos.api.generated.models.PushCashMovementKind
import id.tapumi.pos.api.generated.models.PushDiscountKind
import id.tapumi.pos.api.generated.models.PushOrder
import id.tapumi.pos.api.generated.models.PushOrderStatus
import id.tapumi.pos.api.generated.models.PushOverride
import id.tapumi.pos.api.generated.models.PushPinLockout
import id.tapumi.pos.api.generated.models.PushRefund
import id.tapumi.pos.api.generated.models.PushShift
import id.tapumi.pos.api.generated.models.PushShiftAdjustment
import id.tapumi.pos.db.CashMovementEntity
import id.tapumi.pos.db.OrderEntity
import id.tapumi.pos.db.OrderLineEntity
import id.tapumi.pos.db.OrderLineModifierEntity
import id.tapumi.pos.db.OverrideEntity
import id.tapumi.pos.db.PaymentEntity
import id.tapumi.pos.db.RefundEntity
import id.tapumi.pos.db.RefundLineEntity
import id.tapumi.pos.db.ShiftAdjustmentEntity
import id.tapumi.pos.db.ShiftEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Outbox payloads are sent as they are, so they must decode as the push contract (api/openapi.yaml). */
class OutboxContractTest {
    private val json = Serializer.kotlinxSerializationJson
    private val id = "0193b6a0-0000-7000-8000-000000000001"

    @Test
    fun paidOrderDecodesAsPushOrder() {
        val order =
            OrderEntity(
                id = id, shiftId = id, outletId = id, deviceId = id, staffId = id, status = OrderEntity.PAID,
                orderType = "dine_in", receiptNo = "K1-261201-001", queueNo = 1, businessDate = "2026-12-01",
                createdAtMillis = 1_000, updatedAtMillis = 2_000, closedAtMillis = 2_000,
                orderDiscountKind = "percent", orderDiscountValue = 1_000, orderDiscountApprovedBy = id,
                taxRateBp = 1_000, taxLabel = "PBJT", gross = 50_000, discountTotal = 5_000, subtotal = 45_000,
                tax = 4_500, total = 49_500, roundingAmount = -500, orderDiscountName = "Promo Senin"
            )
        val line =
            OrderLineEntity(
                id = id, orderId = id, position = 0, itemId = id, variantId = id, itemName = "Kopi Susu",
                variantName = "Regular", categoryName = "Kopi", unitPrice = 25_000, qty = 2, taxable = true,
                serviceApplies = true, gross = 50_000, orderDiscount = 5_000, net = 45_000
            )
        val mod = OrderLineModifierEntity(id, 0, id, id, id, "Gula", "Less", 0)
        val pay = PaymentEntity(id, id, id, "qris_static", 49_000, 49_000, 0, "REF1", id, 2_000)

        val dto = json.decodeFromString(PushOrder.serializer(), Outbox.order(order, listOf(line), listOf(mod), listOf(pay)))

        assertEquals(PushOrderStatus.paid, dto.status)
        assertEquals(OrderType.dine_in, dto.orderType)
        assertEquals(PushDiscountKind.percent, dto.orderDiscountKind)
        assertEquals("Promo Senin", dto.orderDiscountName)
        assertEquals(-500L, dto.roundingAmount)
        assertEquals(2L, dto.lines.single().qty)
        assertEquals("Less", dto.lines.single().modifiers.single().name)
        assertEquals(PaymentMethodCode.qris_static, dto.payments.single().method)
        assertNull(dto.voidedByStaffId)
    }

    @Test
    fun shiftCashAndOverrideDecode() {
        val shift =
            ShiftEntity(
                id = id, outletId = id, deviceId = id, openedByStaffId = id, openedAtMillis = 1_000,
                openingCash = 200_000, businessDate = "2026-12-01", closedByStaffId = id, closedAtMillis = 9_000,
                countedCash = 254_000, expectedCash = 255_000, difference = -1_000
            )
        assertEquals(-1_000L, json.decodeFromString(PushShift.serializer(), Outbox.shift(shift)).difference)

        val cash = CashMovementEntity(id, id, "out", 20_000, "Beli es batu", id, null, 3_000)
        assertEquals(PushCashMovementKind.out, json.decodeFromString(PushCashMovement.serializer(), Outbox.cash(cash)).kind)

        val ov = OverrideEntity(id, "void_order", id, id, id, "Salah input", 4_000)
        assertEquals("void_order", json.decodeFromString(PushOverride.serializer(), Outbox.override(ov)).action)
    }

    @Test
    fun shiftAdjustmentDecodes() {
        val row = ShiftAdjustmentEntity(id, id, id, id, -2_000, "Salah hitung", id, id, 6_000)
        val dto = json.decodeFromString(PushShiftAdjustment.serializer(), Outbox.adjustment(row))
        assertEquals(-2_000L, dto.amount)
        assertEquals("Salah hitung", dto.reason)
    }

    @Test
    fun pinLockoutDecodes() {
        val dto = json.decodeFromString(PushPinLockout.serializer(), Outbox.pinLockout(Outbox.PinLockout(id, id, id, id, 7_000, 907_000)))
        assertEquals(7_000L, dto.occurredAtMillis)
        assertEquals(907_000L, dto.lockedUntilMillis)
    }

    @Test
    fun refundDecodesAsPushRefund() {
        val refund = RefundEntity(id, id, id, id, id, "2026-12-02", "cash", 27_500, "", "Salah pesanan", id, id, 5_000)
        val dto = json.decodeFromString(PushRefund.serializer(), Outbox.refund(refund, listOf(RefundLineEntity(id, id, 1, 27_500))))
        assertEquals(27_500L, dto.amount)
        assertEquals(PaymentMethodCode.cash, dto.method)
        assertEquals("2026-12-02", dto.businessDate.toString())
        assertEquals(1L, dto.lines.single().qty)
    }
}
