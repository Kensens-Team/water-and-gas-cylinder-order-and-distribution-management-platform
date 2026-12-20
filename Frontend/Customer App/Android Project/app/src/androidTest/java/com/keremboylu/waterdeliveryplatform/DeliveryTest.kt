package com.keremboylu.waterdeliveryplatform.features.customeraccess

import androidx.test.platform.app.InstrumentationRegistry
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.Modifier
import com.keremboylu.waterdeliveryplatform.R
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class DeliveryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    @get:Rule val compose = createComposeRule()

    @Test fun sessionRoundTrip() {
        val session = CustomerSession(context, "grad.instrumentation")
        try {
            session.save("synthetic-session")
            assertEquals("synthetic-session", CustomerSession(context, "grad.instrumentation").restore())
        } finally { session.clear() }
        assertNull(session.restore())
    }

    @Test fun catalogAndPayload() {
        val areas = Localities.load(context)
        assertEquals(6, areas.districts.size)
        val district = areas.districts.first { it.name == "Gazimağusa" }
        val region = areas.children(district.id).first { it.name == "Gazimağusa" }
        val neighborhood = areas.children(region.id).first { it.name.startsWith("Karakol") }
        val resolved = areas.resolve(Selection(district.id, null, neighborhood.id))
        assertEquals(region.id, resolved.region)
        assertNull(resolved.region(null).neighborhood)
        assertNull(resolved.district(areas.districts.first { it.id != district.id }.id).region)
        val draft = AddressDraft("Ev", "Örnek Sokak", "8", "2", "3", " A blok ")
        val data = draft.payload(Point(35.1282, 33.936), resolved)
        assertEquals(neighborhood.id.toString(), data.getString("neighborhoodId"))
        assertEquals("A blok", data.getString("addressDetails"))
        assertFalse(data.has("userId"))
        assertFalse(draft.copy(details = "a".repeat(501)).valid)
        assertTrue(draft.copy(details = "a".repeat(500)).valid)
        assertFalse(Destination.Nearby(Point(1.0, 2.0)).query.contains("addressId"))
    }

    @Test fun formSelectsAndClears() {
        val areas = Localities.load(context)
        compose.setContent {
            var choice by remember { mutableStateOf(Selection(areas.districts.first { it.name == "Girne" }.id, null, null)) }
            var draft by remember { mutableStateOf(AddressDraft("Ev")) }
            Column(Modifier.verticalScroll(rememberScrollState())) {
                AddressForm(Point(35.1282, 33.936), areas, choice, { choice = it }, draft, { draft = it }, {})
            }
        }
        compose.onNodeWithText("Girne").performScrollTo().performClick()
        compose.onNodeWithText("Gazimağusa").performClick()
        compose.onNodeWithText(context.getString(R.string.address_select)).performClick()
        compose.onNodeWithText("Akdoğan").performClick()
        compose.onNodeWithText("Akdoğan").assertExists()
        compose.onNodeWithText("Gazimağusa").performClick()
        compose.onNodeWithText("Lefkoşa").performClick()
        compose.onNodeWithText("Akdoğan").assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.address_full)).performScrollTo().performTextInput("A blok")
        compose.onNodeWithText("A blok").assertExists()
    }

    @Test fun setupToMapAndSearch() {
        compose.setContent { DeliveryFlow(StoreApi(), "", Modifier, false, null, {}, {}, { _, _ -> }) }
        compose.onNodeWithText(context.getString(R.string.access_add_address)).performClick()
        compose.onNodeWithText(context.getString(R.string.address_region_search_hint)).performClick()
        compose.onNodeWithText(context.getString(R.string.address_search_title)).assertExists()
        compose.onNodeWithText(context.getString(R.string.access_back), substring = true).performClick()
        compose.onNodeWithText(context.getString(R.string.address_use_location)).assertExists()
    }
}
