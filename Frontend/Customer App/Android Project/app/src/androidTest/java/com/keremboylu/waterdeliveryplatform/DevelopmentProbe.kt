package com.keremboylu.waterdeliveryplatform.features.customeraccess

import kotlinx.coroutines.runBlocking
import org.junit.Test
class DevelopmentProbe {
    @Test fun readOnlyLocations() = runBlocking {
        org.junit.Assume.assumeTrue(androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("liveLocations") == "true")
        val api = StoreApi()
        try {
            check(api.search("Karakol").isNotEmpty())
            val selection = api.resolve(Point(35.1282, 33.936))
            val catalog = Localities(emptyList()).update(api, selection, null)
            check(catalog.districts.size == 6)
            check(catalog.children(selection.district).any { it.id == selection.region })
            check(catalog.children(selection.region).any { it.id == selection.neighborhood && it.name == "Surlariçi Mah" })
            Unit
        } catch (e: ApiFailure) { error("HTTP ${e.status}") }
    }
}
