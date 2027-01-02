package id.tapumi.pos.sync

import id.tapumi.pos.api.generated.models.OutletSettings
import id.tapumi.pos.db.OutletSettingsEntity

internal fun OutletSettings.toEntity(nowMillis: Long) =
    OutletSettingsEntity(
        outletId = id,
        name = name,
        edition = edition.value,
        timezone = timezone.value,
        businessDayStartsAt = businessDayStartsAt,
        taxRateBp = taxRateBp,
        taxLabel = taxLabel,
        taxInclusive = taxInclusive,
        serviceRateBp = serviceRateBp,
        serviceTaxable = serviceTaxable,
        updatedAtMillis = nowMillis,
        address = address,
        cashRoundingUnit = cashRoundingUnit.value,
        cashRoundingMode = cashRoundingMode.value,
        manualDiscountLimitBp = manualDiscountLimitBp,
        receiptHeader = receiptHeader,
        receiptFooter = receiptFooter,
        taxNumber = taxNumber,
        counterPreset = counterPreset.value,
        orderTypes = orderTypes.joinToString(",") { it.value },
        orderName = orderName.value,
        paymentMethods = paymentMethods.joinToString(",") { it.value },
        cashOutLimit = cashOutLimit,
        blindClose = blindClose,
        idleLockMinutes = idleLockMinutes,
        pinPerTransaction = pinPerTransaction ?: false,
        qrisImageHash = qrisImageHash.orEmpty(),
        logoImageHash = logoImageHash.orEmpty(),
        receiptItemLayout = receiptItemLayout?.value ?: "compact"
    )
