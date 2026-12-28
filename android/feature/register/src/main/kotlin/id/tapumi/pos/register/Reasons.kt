package id.tapumi.pos.register

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import id.tapumi.pos.sales.Sales

/** Indonesian message for a refused register action. */
@Composable
fun reasonText(reason: Sales.Reason): String =
    stringResource(
        when (reason) {
            Sales.Reason.NotPaired -> R.string.reason_not_paired
            Sales.Reason.NoOpenShift -> R.string.reason_no_shift
            Sales.Reason.ShiftAlreadyOpen -> R.string.reason_shift_open
            Sales.Reason.OrderFinal -> R.string.reason_order_final
            Sales.Reason.OrderNotFound -> R.string.reason_order_missing
            Sales.Reason.EmptyOrder -> R.string.reason_empty
            Sales.Reason.NameRequired -> R.string.reason_name_required
            Sales.Reason.ReasonRequired -> R.string.reason_reason_required
            Sales.Reason.NoteRequired -> R.string.reason_note_required
            Sales.Reason.NotManager -> R.string.reason_manager
            Sales.Reason.InvalidAmount -> R.string.reason_amount
            Sales.Reason.NotEnough -> R.string.reason_not_enough
            Sales.Reason.NothingDue -> R.string.reason_nothing_due
            Sales.Reason.MethodDisabled -> R.string.reason_method
            Sales.Reason.ModifiersInvalid -> R.string.reason_modifiers
            Sales.Reason.PartlyPaid -> R.string.reason_partly_paid
            Sales.Reason.SentToKitchen -> R.string.reason_sent_to_kitchen
            Sales.Reason.NotPaid -> R.string.reason_not_paid
            Sales.Reason.MoreThanRefundable -> R.string.reason_more_than_refundable
            Sales.Reason.PresetGone -> R.string.reason_preset_gone
            Sales.Reason.SplitNothing -> R.string.reason_split_nothing
            Sales.Reason.SplitEverything -> R.string.reason_split_everything
            Sales.Reason.ShiftNotClosed -> R.string.reason_shift_not_closed
            Sales.Reason.NothingToCorrect -> R.string.reason_nothing_to_correct
        }
    )
