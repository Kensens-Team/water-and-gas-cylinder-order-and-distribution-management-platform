package com.keremboylu.partnermobil.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.keremboylu.partnermobil.R
import com.keremboylu.partnermobil.data.ApiException
import com.keremboylu.partnermobil.data.FailureReason
import com.keremboylu.partnermobil.data.OrderStatus
import com.keremboylu.partnermobil.data.PartnerOrder
import com.keremboylu.partnermobil.data.PartnerRole

/** User-facing message for any failure, from the error codes in the handoff. */
@StringRes
fun errorRes(error: Throwable): Int {
    val api = error as? ApiException ?: return R.string.error_generic
    return when (api.kind) {
        ApiException.Kind.Configuration -> R.string.error_configuration
        ApiException.Kind.Network -> R.string.error_network
        ApiException.Kind.Decoding -> R.string.error_decoding
        ApiException.Kind.Unauthorized -> when (api.code) {
            "invalid_credentials" -> R.string.error_invalid_credentials
            null -> R.string.error_gateway
            else -> R.string.session_expired
        }
        ApiException.Kind.Server -> when (api.code) {
            "partner_forbidden" -> R.string.error_forbidden
            "order_not_found" -> R.string.error_order_not_found
            "assignment_changed", "status_changed", "invalid_transition" -> R.string.error_order_changed
            "already_assigned" -> R.string.error_already_assigned
            "courier_required" -> R.string.error_courier_required
            "invalid_courier" -> R.string.error_invalid_courier
            "store_closed" -> R.string.error_store_closed
            "quote_changed" -> R.string.error_quote_changed
            "payment_required" -> R.string.error_payment_required
            "invalid_reason" -> R.string.error_invalid_reason
            "invalid_reset" -> R.string.error_invalid_reset
            "invalid_invite" -> R.string.error_invalid_invite
            "account_exists" -> R.string.error_account_exists
            "invalid_request", "invalid_area", "invalid_hours", "invalid_balance", "invalid_login" -> R.string.error_invalid_fields
            else -> when {
                api.status == 429 -> R.string.error_rate_limited
                api.status == 403 && api.code == null -> R.string.error_gateway
                else -> R.string.error_generic
            }
        }
    }
}

@StringRes
fun roleRes(role: PartnerRole): Int = when (role) {
    PartnerRole.Manager -> R.string.role_manager
    PartnerRole.Operator -> R.string.role_operator
    PartnerRole.Courier -> R.string.role_courier
    PartnerRole.Unknown -> R.string.role_staff
}

@StringRes
fun statusRes(status: OrderStatus): Int = when (status) {
    OrderStatus.Pending -> R.string.status_new
    OrderStatus.Confirmed, OrderStatus.Preparing -> R.string.status_preparing
    OrderStatus.OutForDelivery -> R.string.status_out_for_delivery
    OrderStatus.DeliveryFailed -> R.string.status_delivery_failed
    OrderStatus.Delivered -> R.string.status_delivered
    OrderStatus.Cancelled -> R.string.status_cancelled
    OrderStatus.Unknown -> R.string.status_unknown
}

@StringRes
fun reasonRes(reason: FailureReason): Int = when (reason) {
    FailureReason.CustomerAbsent -> R.string.reason_customer_absent
    FailureReason.CustomerUnreachable -> R.string.reason_customer_unreachable
    FailureReason.WrongAddress -> R.string.reason_wrong_address
    FailureReason.Other -> R.string.reason_other
}

@Composable
fun reasonTitle(raw: String?): String? {
    if (raw.isNullOrEmpty()) return null
    if (raw == "storeCancelled") return stringResource(R.string.reason_store_cancelled)
    val reason = FailureReason.entries.firstOrNull { it.api == raw } ?: return raw
    return stringResource(reasonRes(reason))
}

@Composable
fun paymentMethodText(raw: String?): String = stringResource(
    when (raw) {
        "cash" -> R.string.payment_cash
        "cardOnDelivery" -> R.string.payment_card_on_delivery
        "online" -> R.string.payment_online
        else -> R.string.payment
    }
)

@Composable
fun paymentStatusText(raw: String?): String? = when (raw) {
    "unpaid" -> stringResource(R.string.payment_unpaid)
    "pending" -> stringResource(R.string.payment_pending)
    "paid" -> stringResource(R.string.payment_paid)
    "failed" -> stringResource(R.string.payment_failed)
    "refunded" -> stringResource(R.string.payment_refunded)
    else -> null
}

@Composable
fun paymentTitle(order: PartnerOrder): String =
    listOfNotNull(paymentMethodText(order.method), paymentStatusText(order.paymentStatus)).joinToString(" · ")

/** Name, else last 4 digits, else a short key. */
@Composable
fun customerLabel(order: PartnerOrder): String = when {
    !order.customer.isNullOrBlank() -> order.customer
    !order.phoneLast4.isNullOrEmpty() -> stringResource(R.string.customer_last4, order.phoneLast4)
    !order.customerKey.isNullOrEmpty() -> stringResource(R.string.customer_key, order.customerKey.take(6))
    else -> stringResource(R.string.customer)
}

@Composable
fun reasonText(order: PartnerOrder): String? {
    val title = reasonTitle(order.reason) ?: return null
    return if (order.reasonNote.isNullOrBlank()) title else "$title · ${order.reasonNote}"
}

fun initials(text: String): String =
    text.split(" ").filter { it.isNotBlank() }.take(2).mapNotNull { it.firstOrNull()?.uppercase() }
        .joinToString("").ifEmpty { "?" }
