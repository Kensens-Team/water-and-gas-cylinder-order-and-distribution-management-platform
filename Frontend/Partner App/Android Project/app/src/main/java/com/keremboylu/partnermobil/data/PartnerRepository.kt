package com.keremboylu.partnermobil.data

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * The order transitions from the handoff. Bodies carry exactly the documented fields:
 * the server rejects unknown ones.
 */
sealed class OrderAction(val name: String) {
    data object Accept : OrderAction("accept")
    data class Assign(val courierUserId: String, val expectedAssignmentId: String?) : OrderAction("assign")
    data class Dispatch(val assignmentId: String) : OrderAction("dispatch")
    data class Deliver(val assignmentId: String) : OrderAction("deliver")
    data class Fail(val assignmentId: String, val reason: FailureReason, val note: String?) : OrderAction("fail")
    data class Revert(val expectedStatus: String) : OrderAction("revert")
    data class Cancel(val expectedStatus: String, val note: String) : OrderAction("cancel")

    fun body(): JsonObject? = when (this) {
        Accept -> null
        is Assign -> buildJsonObject {
            put("courierUserId", courierUserId)
            expectedAssignmentId?.let { put("expectedAssignmentId", it) }
        }
        is Dispatch -> buildJsonObject { put("assignmentId", assignmentId) }
        is Deliver -> buildJsonObject { put("assignmentId", assignmentId) }
        is Fail -> buildJsonObject {
            put("assignmentId", assignmentId)
            put("reason", reason.api)
            note?.trim()?.takeIf { it.isNotEmpty() }?.let { put("note", it) }
        }
        is Revert -> buildJsonObject { put("expectedStatus", expectedStatus) }
        is Cancel -> buildJsonObject {
            put("expectedStatus", expectedStatus)
            put("note", note.trim())
        }
    }
}

data class ManualOrder(
    val name: String,
    val phone: String,
    val address: String,
    val areaId: String,
    val productId: String,
    /** The unit price shown on screen; the server checks it against the current price. */
    val price: Double,
    val quantity: Int,
    val note: String?,
    val requestId: String,
    val method: String,
)

/** Typed calls on top of [ApiClient]. */
class PartnerRepository(val api: ApiClient) {
    suspend fun login(email: String, password: String): LoginResponse =
        api.post("partner/auth/login", buildJsonObject {
            put("email", email)
            put("password", password)
        }, authorized = false).decode()

    suspend fun session(): SessionInfo = api.get("partner/auth/session").decode()

    suspend fun signOut() {
        api.delete("partner/auth/session")
    }

    suspend fun resetPassword(token: String, password: String): EmailResponse =
        api.post("partner/auth/reset", buildJsonObject {
            put("token", token)
            put("password", password)
        }, authorized = false).decode()

    suspend fun activate(token: String, name: String, password: String): EmailResponse =
        api.post("partner/auth/activate", buildJsonObject {
            put("token", token)
            put("name", name)
            put("password", password)
        }, authorized = false).decode()

    suspend fun stores(): List<StoreAccess> = api.get("partner/stores").decode<StoresResponse>().items

    suspend fun workspace(storeId: String): Workspace = api.get("partner/stores/$storeId/workspace").decode()

    suspend fun orders(storeId: String, status: String? = null, limit: Int = 50): OrdersPage =
        api.get(
            "partner/stores/$storeId/orders",
            buildMap {
                put("limit", limit.toString())
                status?.let { put("status", it) }
            },
        ).decode()

    suspend fun orderDetail(storeId: String, orderId: String): OrderDetailResponse =
        api.get("partner/stores/$storeId/orders/$orderId").decode()

    suspend fun perform(storeId: String, orderId: String, action: OrderAction) {
        api.post("partner/stores/$storeId/orders/$orderId/${action.name}", action.body())
    }

    suspend fun pause(storeId: String, minutes: Int) {
        api.post("partner/stores/$storeId/workspace/pause", buildJsonObject { put("minutes", minutes) })
    }

    suspend fun resetLink(storeId: String, userId: String): String =
        api.post("partner/stores/$storeId/workspace/reset", buildJsonObject { put("staff", userId) })
            .decode<TokenResponse>().token

    suspend fun manualOrder(storeId: String, order: ManualOrder) {
        api.post("partner/stores/$storeId/workspace/manual", buildJsonObject {
            put("name", order.name)
            put("phone", order.phone)
            put("address", order.address)
            put("area", order.areaId)
            put("productId", order.productId)
            put("price", JsonPrimitive(order.price))
            put("quantity", order.quantity)
            order.note?.let { put("note", it) }
            put("requestId", order.requestId)
            put("method", order.method)
        })
    }
}
