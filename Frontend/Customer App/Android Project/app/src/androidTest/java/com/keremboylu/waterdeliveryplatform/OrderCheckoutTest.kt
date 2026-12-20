package com.keremboylu.waterdeliveryplatform.features.customeraccess

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.keremboylu.waterdeliveryplatform.R
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import java.io.IOException
import java.math.BigDecimal
import java.util.UUID

class OrderCheckoutTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @get:Rule val compose = createComposeRule()

    @Test fun priceChangeRequiresConfirmationAndNetworkRetryKeepsOriginalKey() {
        val place = Place(UUID.randomUUID(), "Test Ev", "Test Sokak", "")
        val draft = OrderDraft(UUID.randomUUID(), place.id, listOf(OrderDraft.Line(UUID.randomUUID(), 1)))
        val price = BigDecimal("10.50")
        val item = OrderLine(draft.items.first().productId, "Test su", "Test", 1, price, price)
        val returnedOrder = CustomerOrder(UUID.randomUUID(), 105, "Test Mağaza", "pending",
            "2026-12-20T08:00:00Z", place.name, place.street, listOf(item),
            listOf(CustomerOrder.Event("pending", "2026-12-20T08:00:00Z")), price, BigDecimal.ZERO, price)
        val keys = mutableListOf<UUID>()
        val quoteIds = mutableListOf<String>()
        var previews = 0
        val methods = mutableListOf<PaymentMethod?>()
        var placed: CustomerOrder? = null
        val service = object : OrderService {
            override suspend fun preview(token: String, draft: OrderDraft): OrderQuote {
                previews++
                methods += draft.payment
                return OrderQuote(draft.storeId, draft.addressId, "Test Mağaza", "quote-$previews",
                    listOf(item), price, BigDecimal.ZERO, price)
            }

            override suspend fun create(token: String, draft: OrderDraft, quoteId: String, key: UUID): CustomerOrder {
                keys += key
                quoteIds += quoteId
                return when (keys.size) {
                    1 -> throw ApiFailure(409, "quote_changed")
                    2 -> throw IOException()
                    else -> returnedOrder
                }
            }

            override suspend fun history(token: String, before: Long?) = OrderPage(emptyList(), null)
            override suspend fun latest(token: String): CustomerOrder? = null
            override suspend fun order(token: String, id: UUID) = returnedOrder
            override suspend fun reorder(token: String, id: UUID, addressId: UUID) = error("Unused")
            override suspend fun cancel(token: String, id: UUID) = error("Unused")
        }
        compose.setContent {
            OrderCheckout(service, "isolated-test", draft, place, {}, {}) { placed = it }
        }
        await("Test Mağaza")
        compose.runOnIdle { assertEquals(1, previews) }
        compose.onNodeWithText(context.getString(R.string.shop_documents_consent)).performClick()
        compose.onNodeWithText(context.getString(R.string.shop_place_order)).performClick()
        await(context.getString(R.string.order_error_quote_changed))
        compose.runOnIdle {
            assertEquals(2, previews)
            assertEquals(1, keys.size)
        }
        compose.onNodeWithText(context.getString(R.string.shop_place_order)).performClick()
        await(context.getString(R.string.shop_retry_confirmation))
        compose.onNodeWithText(context.getString(R.string.shop_retry_confirmation)).performClick()
        await(context.getString(R.string.shop_order_received_title))
        compose.runOnIdle {
            assertEquals(listOf("quote-1", "quote-2", "quote-2"), quoteIds)
            assertNotEquals(keys[0], keys[1])
            assertEquals(keys[1], keys[2])
            assertEquals(returnedOrder, placed)
            assertEquals(listOf(PaymentMethod.Cash, PaymentMethod.Cash), methods)
            val payload = draft.copy(payment = PaymentMethod.Cash).body("quote-2")
            assertEquals(setOf("storeId", "addressId", "paymentMethod", "items", "quoteId"), payload.keys().asSequence().toSet())
            assertEquals("cash", payload.getString("paymentMethod"))
        }
    }

    private fun await(text: String) = compose.waitUntil(10_000) {
        compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }
}
