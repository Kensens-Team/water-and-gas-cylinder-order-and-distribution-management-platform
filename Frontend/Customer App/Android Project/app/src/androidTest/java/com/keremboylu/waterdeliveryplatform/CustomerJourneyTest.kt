package com.keremboylu.waterdeliveryplatform.features.customeraccess
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.systemBarsPadding

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.keremboylu.waterdeliveryplatform.R
import java.util.UUID
import org.junit.*

class CustomerJourneyTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    @get:Rule val compose = createComposeRule()
    private val alias = "grad.journey.test"
    private val session = CustomerSession(context, alias)
    @Before fun init() = session.clear()
    @After fun cleanup() = session.clear()

    private fun text(id: Int) = compose.onNodeWithText(context.getString(id))
    private fun await(text: String) = compose.waitUntil(8000) {
        compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }

    @Test fun loginAddressCatalogAndRestore() {
        val pin = Point(35.1282, 33.936)
        val catalog = Localities.load(context)
        val district = catalog.districts.first { it.name == "Gazimağusa" }
        val branch = Branch(UUID.randomUUID(), "Test Bayi", true, "Açık", null)
        val otherBranch = Branch(UUID.randomUUID(), "İkinci Test Bayi", true, "Açık", null)
        val accountId = UUID.randomUUID()
        var saved: Place? = null
        val api = object : CustomerApi {
            override suspend fun districts() = catalog.districts
            override suspend fun regions(district: UUID) = catalog.children(district)
            override suspend fun neighborhoods(region: UUID) = catalog.children(region)
            override suspend fun start(phone: String): String {
                check(phone == "+905550000001")
                return "test"
            }
            override suspend fun verify(challenge: String, code: String): String {
                check(challenge == "test" && code == "654321")
                return "synthetic-session"
            }
            override suspend fun addresses(token: String): List<Place> {
                check(token == "synthetic-session")
                return listOfNotNull(saved)
            }
            override suspend fun session(token: String) = CustomerSnapshot(accountId, addresses(token))
            override suspend fun search(text: String) = listOf(SearchResult("Test Mahallesi", pin))
            override suspend fun resolve(point: Point) = Selection(district.id, null, null)
            override suspend fun save(token: String, draft: AddressDraft, point: Point, selection: Selection): Place {
                check(point == pin && selection.district == district.id && selection.region == catalog.children(district.id).first { it.name == "Akdoğan" }.id && draft.details == "Test blok")
                return Place(UUID.randomUUID(), draft.title, draft.street, draft.details).also { saved = it }
            }
            override suspend fun stores(token: String, address: Destination): List<Branch> {
                check(address == Destination.Saved(requireNotNull(saved)))
                return listOf(branch, otherBranch)
            }
            override suspend fun catalog(token: String, address: Destination, store: UUID): Catalog {
                val selected = if (store == branch.id) branch else otherBranch
                val name = if (selected == branch) "Test Su" else "İkinci Test Su"
                return Catalog(selected, listOf(Product(name, "Test", 1, 19000, 100.toBigDecimal())))
            }
        }
        var generation by mutableIntStateOf(0)
        compose.setContent {
            key(generation) { AccessFlow(AccessStep.Onboarding, Modifier.systemBarsPadding(), api = api, sessionAlias = alias) }
        }
        await(context.getString(R.string.onboarding_start))
        text(R.string.onboarding_start).performClick()
        compose.onNode(hasSetTextAction()).performTextInput("5550000001")
        text(R.string.access_send).performClick()
        compose.onNode(hasSetTextAction()).performTextInput("654321")
        text(R.string.access_verify).performClick()
        await(context.getString(R.string.access_add_address))
        compose.runOnIdle { generation++ }
        await(context.getString(R.string.access_add_address))
        text(R.string.access_add_address).performClick()
        text(R.string.address_region_search_hint).performClick()
        compose.onNode(hasSetTextAction()).performTextInput("Test")
        await("Test Mahallesi")
        compose.onNodeWithText("Test Mahallesi").performClick()
        text(R.string.address_use_location).performClick()
        await(context.getString(R.string.address_street))
        text(R.string.address_select).performScrollTo().performClick()
        compose.onNodeWithText("Akdoğan").performClick()
        await("Akdoğan")
        text(R.string.address_street).performScrollTo().performTextInput("Test sokak")
        text(R.string.address_building).performScrollTo().performTextInput("1")
        text(R.string.address_full).performScrollTo().performTextInput("Test blok")
        text(R.string.access_save).performClick()
        await(branch.name)
        compose.onNodeWithText(branch.name).performClick()
        await("Test Su")
        compose.onNodeWithContentDescription(context.getString(R.string.shop_add_to_cart_item, "Test Su")).performScrollTo().performClick()
        compose.onNodeWithTag("customer.tab.cart").performClick()
        compose.onNodeWithText("Test Su").assertExists()
        compose.runOnIdle { generation++ }
        await(branch.name)
        text(R.string.access_add_address).assertDoesNotExist()
        compose.onNodeWithTag("customer.tab.cart").performClick()
        compose.onNodeWithText("Test Su").assertExists()
        compose.onNodeWithTag("customer.tab.home").performClick()
        compose.onNodeWithText(otherBranch.name).performClick()
        await("İkinci Test Su")
        compose.onNodeWithContentDescription(context.getString(R.string.shop_add_to_cart_item, "İkinci Test Su")).performScrollTo().performClick()
        compose.onNodeWithText(context.getString(R.string.shop_cancel)).performClick()
        compose.onNodeWithTag("customer.tab.cart").performClick()
        compose.onNodeWithText("Test Su").assertExists()
        compose.onNodeWithTag("customer.tab.home").performClick()
        compose.onNodeWithContentDescription(context.getString(R.string.shop_add_to_cart_item, "İkinci Test Su")).performScrollTo().performClick()
        compose.onNodeWithText(context.getString(R.string.shop_replace_cart), ignoreCase = true).performClick()
        compose.onNodeWithTag("customer.tab.cart").performClick()
        compose.onNodeWithText("İkinci Test Su").assertExists()
        compose.onNodeWithText("Test Su").assertDoesNotExist()
        compose.onNodeWithContentDescription(context.getString(R.string.shop_decrease, "İkinci Test Su")).performClick()
        compose.onNodeWithText(context.getString(R.string.shop_cart_empty)).assertExists()
        compose.onNodeWithText(context.getString(R.string.shop_discover_dealers)).performClick()
        await(branch.name)
    }
}
