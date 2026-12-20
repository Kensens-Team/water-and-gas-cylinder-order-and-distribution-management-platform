package com.keremboylu.waterdeliveryplatform.features.customeraccess

import com.keremboylu.waterdeliveryplatform.R
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import java.util.UUID

internal interface OrderService {
    suspend fun preview(token: String, draft: OrderDraft): OrderQuote
    suspend fun create(token: String, draft: OrderDraft, quoteId: String, key: UUID): CustomerOrder
    suspend fun history(token: String, before: Long?): OrderPage
    suspend fun latest(token: String): CustomerOrder?
    suspend fun order(token: String, id: UUID): CustomerOrder
    suspend fun reorder(token: String, id: UUID, addressId: UUID): OrderQuote
    suspend fun cancel(token: String, id: UUID): CustomerOrder
    suspend fun sandboxPayment(token: String, id: UUID, approve: Boolean): SandboxResult =
        throw UnsupportedOperationException()
    /** Customer name from the session; null when it is not set yet. */
    suspend fun profileName(token: String): Pair<String, String>? = throw UnsupportedOperationException()
    suspend fun updateProfile(token: String, first: String, last: String): Unit = throw UnsupportedOperationException()
    /** Order line picture; works for products no longer on sale. */
    suspend fun productImage(token: String, id: UUID): ByteArray? = null
}

internal sealed interface SandboxResult {
    data class Paid(val order: CustomerOrder) : SandboxResult
    data class Declined(val order: CustomerOrder?) : SandboxResult
}

internal enum class PaymentMethod(val raw: String, private val titleRes: Int) {
    Cash("cash", R.string.payment_cash),
    CardOnDelivery("cardOnDelivery", R.string.payment_card),
    Online("online", R.string.payment_online);

    val title get() = s(titleRes)

    companion object {
        fun title(raw: String?) = (entries.firstOrNull { it.raw == raw } ?: Cash).title
    }
}

internal data class OrderDraft(
    val storeId: UUID, val addressId: UUID, val items: List<Line>, val payment: PaymentMethod? = null,
    val note: String? = null
) {
    data class Line(val productId: UUID, val quantity: Int)

    // The customer always picks the payment method. There is no default.
    fun body(quoteId: String? = null) = JSONObject()
        .put("storeId", storeId.toString()).put("addressId", addressId.toString())
        .put("paymentMethod", requireNotNull(payment).raw)
        .put("items", JSONArray(items.map {
            JSONObject().put("productId", it.productId.toString()).put("quantity", it.quantity)
        })).apply {
            if (quoteId != null) put("quoteId", quoteId)
            note?.trim()?.takeIf { it.isNotEmpty() }?.let { put("customerNote", it.take(500)) }
        }
}

internal data class OrderLine(
    val productId: UUID, val name: String, val brand: String, val quantity: Int,
    val unitPrice: BigDecimal, val lineTotal: BigDecimal
) {
    companion object {
        fun read(row: JSONObject) = OrderLine(
            row.uuid("productId"), row.getString("productName"), row.getString("brand"),
            row.getInt("quantity"), row.decimal("unitPrice"), row.decimal("lineTotal")
        )
    }
}

internal data class OrderQuote(
    val storeId: UUID, val addressId: UUID, val storeName: String, val quoteId: String,
    val items: List<OrderLine>, val subtotal: BigDecimal, val deposit: BigDecimal, val total: BigDecimal
) {
    companion object {
        fun read(row: JSONObject) = OrderQuote(
            row.uuid("storeId"), row.uuid("addressId"), row.getString("storeName"), row.getString("quoteId"),
            row.rows("items", OrderLine::read), row.decimal("subtotal"), row.decimal("depositTotal"),
            row.decimal("total")
        )
    }
}

internal data class CustomerOrder(
    val id: UUID, val number: Long, val storeName: String, val status: String, val createdAt: String,
    val addressName: String, val addressText: String, val items: List<OrderLine>, val events: List<Event>,
    val subtotal: BigDecimal, val deposit: BigDecimal, val total: BigDecimal,
    val paymentMethod: String? = null, val paymentStatus: String? = null
) {
    val isFinished: Boolean
        get() = status in setOf("delivered", "cancelled", "rejected", "deliveryFailed")

    /** Online order still waiting for the sandbox payment step. */
    val needsPayment: Boolean
        get() = paymentMethod == PaymentMethod.Online.raw && status == "pending" &&
            paymentStatus in setOf("pending", "failed")

    data class Event(val status: String, val at: String, val reason: String? = null, val note: String? = null)

    companion object {
        fun read(row: JSONObject): CustomerOrder {
            val address = row.getJSONObject("address")
            val text = listOfNotNull(
                address.getString("streetAddress"),
                address.field("neighborhoodName"), address.field("subdistrictName"), address.field("districtName"),
                address.field("buildingNumber")?.let { s(R.string.order_address_building, it) },
                address.field("floor")?.let { s(R.string.order_address_floor, it) }, address.field("apartment")?.let { s(R.string.order_address_apartment, it) },
                address.field("addressDetails")
            ).joinToString(", ")
            return CustomerOrder(
                row.uuid("id"), row.getLong("orderNumber"), row.getString("storeName"),
                row.getString("status"), row.getString("createdAtUtc"),
                address.getString("name"), text, row.rows("items", OrderLine::read),
                row.rows("history") { Event(it.getString("status"), it.getString("atUtc"), it.field("reason"), it.field("note")) },
                row.decimal("subtotal"), row.decimal("depositTotal"), row.decimal("total"),
                row.field("paymentMethod"), row.field("paymentStatus")
            )
        }
    }
}

internal data class OrderPage(val items: List<CustomerOrder>, val nextBefore: Long?)

private fun JSONObject.uuid(name: String) = UUID.fromString(getString(name))
private fun JSONObject.decimal(name: String) = getString(name).toBigDecimal()
private fun JSONObject.field(name: String) = if (!has(name) || isNull(name)) null else getString(name).takeIf(String::isNotBlank)
private fun <T> JSONObject.rows(name: String, read: (JSONObject) -> T): List<T> {
    val rows = getJSONArray(name)
    return List(rows.length()) { read(rows.getJSONObject(it)) }
}

private val turkish = Locale.forLanguageTag("tr-TR")
private val displayDate = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
    .withZone(ZoneId.of("Europe/Nicosia"))

internal fun orderDate(utc: String) = runCatching { displayDate.withLocale(ShopText.locale).format(OffsetDateTime.parse(utc)) }
    .getOrDefault(s(R.string.order_no_date))

internal fun orderMoney(amount: BigDecimal) = NumberFormat.getNumberInstance(ShopText.locale)
    .apply { maximumFractionDigits = 2 }.format(amount) + " TL"

internal fun orderStatus(status: String) = when (status) {
    "pending" -> s(R.string.order_status_pending)
    "confirmed" -> s(R.string.order_status_confirmed)
    "preparing" -> s(R.string.order_status_preparing)
    "outForDelivery" -> s(R.string.order_status_out)
    "delivered" -> s(R.string.order_status_delivered)
    "cancelled" -> s(R.string.order_status_cancelled)
    "rejected" -> s(R.string.order_status_rejected)
    "deliveryFailed" -> s(R.string.order_status_failed)
    else -> s(R.string.order_status_unknown)
}

internal fun orderError(error: Exception): String = when ((error as? ApiFailure)?.code) {
    "store_closed" -> s(R.string.order_error_store_closed)
    "product_unavailable" -> s(R.string.order_error_product_unavailable)
    "address_not_found" -> s(R.string.order_error_address)
    "store_not_found" -> s(R.string.order_error_store_not_found)
    "order_not_found" -> s(R.string.order_error_not_found)
    "quote_changed" -> s(R.string.order_error_quote_changed)
    "cannot_cancel", "status_changed" -> s(R.string.order_error_status_changed)
    "invalid_order" -> s(R.string.order_error_invalid_order)
    "idempotency_conflict", "invalid_idempotency_key" -> s(R.string.order_error_idempotency)
    "payment_declined" -> s(R.string.order_error_payment_declined)
    "payment_not_pending" -> s(R.string.order_error_payment_not_pending)
    "payment_required" -> s(R.string.order_error_payment_required)
    else -> s(R.string.order_error_generic)
}

internal fun paymentStatus(status: String?) = when (status) {
    "unpaid" -> s(R.string.payment_status_unpaid)
    "pending" -> s(R.string.payment_status_pending)
    "paid" -> s(R.string.payment_status_paid)
    "failed" -> s(R.string.payment_status_failed)
    "refunded" -> s(R.string.payment_status_refunded)
    else -> null
}

internal fun orderReason(reason: String?) = when (reason) {
    "customerAbsent" -> s(R.string.order_reason_absent)
    "customerUnreachable" -> s(R.string.order_reason_unreachable)
    "wrongAddress" -> s(R.string.order_reason_wrong_address)
    "storeCancelled" -> s(R.string.order_reason_store)
    "other" -> s(R.string.order_reason_other)
    else -> null
}
