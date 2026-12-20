package com.keremboylu.partnermobil.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

enum class PartnerRole {
    Manager, Operator, Courier, Unknown;

    /** Manager and operator run order operations; the courier only handles own tasks. */
    val managesOrders: Boolean get() = this == Manager || this == Operator

    companion object {
        fun from(raw: String?): PartnerRole = when (raw?.lowercase()) {
            "manager" -> Manager
            "operator" -> Operator
            "courier" -> Courier
            else -> Unknown
        }
    }
}

enum class OrderStatus {
    Pending, Confirmed, Preparing, OutForDelivery, DeliveryFailed, Delivered, Cancelled, Unknown;

    val isOpenTask: Boolean get() = this == Confirmed || this == Preparing || this == OutForDelivery || this == DeliveryFailed
    val canCancel: Boolean get() = this in setOf(Pending, Confirmed, Preparing, OutForDelivery, DeliveryFailed)
    val canRevert: Boolean get() = this in setOf(Confirmed, Preparing, OutForDelivery, DeliveryFailed, Delivered)

    companion object {
        fun from(raw: String?): OrderStatus = when (raw) {
            "pending" -> Pending
            "confirmed" -> Confirmed
            "preparing" -> Preparing
            "outForDelivery" -> OutForDelivery
            "deliveryFailed" -> DeliveryFailed
            "delivered" -> Delivered
            "cancelled" -> Cancelled
            else -> Unknown
        }
    }
}

enum class FailureReason(val api: String) {
    CustomerAbsent("customerAbsent"),
    CustomerUnreachable("customerUnreachable"),
    WrongAddress("wrongAddress"),
    Other("other"),
}

@Serializable
data class LoginRequest(val email: String, val password: String)

@Serializable
data class LoginResponse(val sessionToken: String, val expiresAtUtc: String, val email: String? = null)

@Serializable
data class SessionInfo(val expiresAtUtc: String? = null, val email: String? = null)

@Serializable
data class StoreAccess(val storeId: String, val name: String = "", val role: String? = null) {
    val partnerRole: PartnerRole get() = PartnerRole.from(role)
}

@Serializable
data class StoresResponse(val items: List<StoreAccess> = emptyList())

@Serializable
data class OrderItem(val productName: String? = null, val name: String? = null, val quantity: Int = 1) {
    val title: String get() = productName ?: name ?: ""
}

@Serializable
data class PartnerOrder(
    val id: String,
    val orderNumber: String = "",
    val source: String? = null,
    val status: String = "",
    val createdAtUtc: String? = null,
    val total: Double? = null,
    val courierUserId: String? = null,
    val assignmentId: String? = null,
    val routePosition: Int? = null,
    val method: String? = null,
    val paymentStatus: String? = null,
    val customer: String? = null,
    val customerKey: String? = null,
    val phoneLast4: String? = null,
    val area: String? = null,
    val items: List<OrderItem> = emptyList(),
    val reason: String? = null,
    val reasonNote: String? = null,
) {
    val orderStatus: OrderStatus get() = OrderStatus.from(status)
    val isPhoneOrder: Boolean get() = source == "phone"
    val hasCourier: Boolean get() = courierUserId != null
    val createdAt get() = Format.parse(createdAtUtc)
    val itemsSummary: String get() = items.joinToString(", ") { "${it.quantity} × ${it.title}" }
    val isCashOnDelivery: Boolean get() = method == "cash" || method == "cardOnDelivery"

    /** Online orders cannot be accepted before the customer pays. */
    val awaitingOnlinePayment: Boolean
        get() = method == "online" && paymentStatus != "paid" && orderStatus == OrderStatus.Pending
}

@Serializable
data class ServiceArea(val id: String, val name: String = "")

@Serializable
data class StaffMember(
    val userId: String,
    val role: String? = null,
    val isActive: Boolean = true,
    val displayTitle: String? = null,
    val firstName: String? = null,
    val lastName: String? = null,
    val email: String? = null,
) {
    val partnerRole: PartnerRole get() = PartnerRole.from(role)

    /** First + last name, else the part of the email before "@", else the title. */
    val displayName: String
        get() {
            val full = listOfNotNull(firstName, lastName).joinToString(" ").trim()
            if (full.isNotEmpty()) return full
            val local = email?.substringBefore("@")
            if (!local.isNullOrEmpty()) return local
            return displayTitle ?: ""
        }
}

@Serializable
data class ProductStock(val full: Int = 0, val empty: Int = 0, val threshold: Int = 0) {
    val isLow: Boolean get() = threshold > 0 && full <= threshold
}

@Serializable
data class Product(
    val id: String,
    val name: String = "",
    val brand: String? = null,
    val category: String? = null,
    val packCount: Int? = null,
    val unitVolumeMl: Int? = null,
    val unitWeightGrams: Int? = null,
    val priceTry: Double? = null,
    val isForSale: Boolean = true,
    val stock: ProductStock? = null,
) {
    val isGasCylinder: Boolean get() = category == "gas_cylinder"
    val title: String get() = listOfNotNull(brand, name).filter { it.isNotBlank() }.joinToString(" · ")

    /** "10 kg" for cylinders, "19 L" or "24 × 0.5 L" for water. */
    val sizeText: String?
        get() {
            unitWeightGrams?.takeIf { it > 0 }?.let { return Format.number(it / 1000.0) + " kg" }
            val ml = unitVolumeMl?.takeIf { it > 0 } ?: return null
            val litres = Format.number(ml / 1000.0) + " L"
            return if ((packCount ?: 1) > 1) "$packCount × $litres" else litres
        }
}

@Serializable
data class Workspace(
    val name: String? = null,
    val phoneNumber: String? = null,
    val isOpen: Boolean = true,
    val pausedUntilUtc: String? = null,
    val areas: List<ServiceArea> = emptyList(),
    val staff: List<StaffMember> = emptyList(),
    val products: List<Product> = emptyList(),
    val orders: List<PartnerOrder> = emptyList(),
) {
    val activeCouriers: List<StaffMember>
        get() = staff.filter { it.partnerRole == PartnerRole.Courier && it.isActive }

    fun courier(id: String?): StaffMember? = id?.let { courierId -> staff.firstOrNull { it.userId == courierId } }

    val pausedUntil get() = Format.parse(pausedUntilUtc)
    val isPaused: Boolean get() = pausedUntil?.let { it.isAfter(java.time.Instant.now()) } ?: false
}

@Serializable
data class OrdersPage(val items: List<PartnerOrder> = emptyList(), val nextBefore: String? = null)

@Serializable
data class TokenResponse(val token: String)

@Serializable
data class EmailResponse(val email: String? = null)

/** Order detail. The inner `order` object is read tolerantly because its full shape is not documented. */
@Serializable
data class OrderDetailResponse(
    val order: JsonElement = JsonNull,
    val source: String? = null,
    val courierUserId: String? = null,
    val assignmentId: String? = null,
    val guestName: String? = null,
    val guestPhone: String? = null,
) {
    private val fields: JsonObject? get() = order as? JsonObject

    val note: String? get() = fields?.text("note", "notes", "customerNote")

    val addressText: String?
        get() {
            val address = fields?.first("address", "deliveryAddress", "shippingAddress") ?: return null
            address.textValue()?.let { return it }
            val obj = address as? JsonObject ?: return null
            val parts = listOf(
                "name", "title", "streetAddress", "street", "line1", "buildingNumber", "floor", "apartment",
                "neighborhood", "area", "subdistrict", "district", "city", "directions", "description",
            ).mapNotNull { key -> obj[key]?.textValue() ?: (obj[key] as? JsonObject)?.text("name") }
            return parts.takeIf { it.isNotEmpty() }?.joinToString(", ")
        }

    data class Line(val name: String, val quantity: Int, val price: Double?)

    val lines: List<Line>
        get() = (fields?.first("items", "lines") as? JsonArray).orEmpty().mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            val name = item.text("productName", "name", "title") ?: return@mapNotNull null
            Line(
                name = name,
                quantity = item.number("quantity")?.toInt() ?: 1,
                price = item.number("lineTotal", "total", "totalTry", "priceTry", "unitPrice", "price"),
            )
        }

    data class HistoryEntry(val status: String, val at: String?, val reason: String?, val note: String?)

    val history: List<HistoryEntry>
        get() = (fields?.first("history", "statusHistory", "events") as? JsonArray).orEmpty().mapNotNull { element ->
            val entry = element as? JsonObject ?: return@mapNotNull null
            val status = entry.text("status", "toStatus", "name") ?: return@mapNotNull null
            HistoryEntry(status, entry.text("atUtc", "createdAtUtc", "changedAtUtc", "timestampUtc"),
                entry.text("reason"), entry.text("note"))
        }
}

private fun JsonObject.first(vararg keys: String): JsonElement? =
    keys.firstNotNullOfOrNull { key -> this[key]?.takeIf { it !is JsonNull } }

private fun JsonObject.text(vararg keys: String): String? =
    keys.firstNotNullOfOrNull { key -> this[key]?.textValue() }

private fun JsonObject.number(vararg keys: String): Double? =
    keys.firstNotNullOfOrNull { key -> (this[key] as? JsonPrimitive)?.let { it.doubleOrNull ?: it.contentOrNull?.toDoubleOrNull() } }

private fun JsonElement.textValue(): String? =
    (this as? JsonPrimitive)?.takeIf { this !is JsonNull }?.contentOrNull?.takeIf { it.isNotBlank() }
