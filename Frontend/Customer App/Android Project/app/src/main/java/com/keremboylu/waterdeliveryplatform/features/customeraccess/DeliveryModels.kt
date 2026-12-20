package com.keremboylu.waterdeliveryplatform.features.customeraccess

import android.content.Context
import com.keremboylu.waterdeliveryplatform.R
import org.json.JSONArray
import org.json.JSONObject
import java.text.Collator
import java.util.Locale
import java.util.UUID

internal data class Point(val lat: Double, val lon: Double) {
    val query get() = "latitude=$lat&longitude=$lon"
}

internal sealed interface Destination {
    val query: String
    data class Nearby(val point: Point) : Destination { override val query get() = point.query }
    data class Saved(val place: Place) : Destination { override val query get() = "addressId=${place.id}" }
}

internal data class SearchResult(val name: String, val point: Point)
internal data class Area(val id: UUID, val name: String, val parent: UUID?)
internal data class Selection(val district: UUID, val region: UUID?, val neighborhood: UUID?) {
    fun district(id: UUID) = if (district == id) this else Selection(id, null, null)
    fun region(id: UUID?) = if (region == id) this else copy(region = id, neighborhood = null)
}

internal class Localities(rows: List<Area>) {
    private val byId = rows.associateBy { it.id }
    private val collator = Collator.getInstance(Locale.forLanguageTag("tr-TR"))
    private val children = rows.groupBy { it.parent }.mapValues { (_, entries) ->
        entries.sortedWith { a, b -> collator.compare(a.name, b.name) }
    }
    val districts = children[null].orEmpty()
    fun children(id: UUID?) = if (id == null) emptyList() else children[id].orEmpty()
    fun resolve(input: Selection): Selection {
        val candidate = input.region ?: byId[input.neighborhood]?.parent
        val region = candidate?.takeIf { byId[it]?.parent == input.district }
        return Selection(input.district, region,
            input.neighborhood?.takeIf { region != null && byId[it]?.parent == region })
    }

    suspend fun update(api: CustomerApi, next: Selection, previous: Selection?): Localities {
        val roots = if (previous == null) api.districts() else districts
        fun invalid(): Nothing = throw ApiFailure(400, "INVALID_LOCATION_HIERARCHY")
        if (roots.none { it.id == next.district }) invalid()
        val regions = if (next.district != previous?.district) api.regions(next.district) else children(next.district)
        val neighborhoods = when {
            next.region == null -> emptyList()
            regions.none { it.id == next.region } -> invalid()
            next.region != previous?.region -> api.neighborhoods(next.region)
            else -> children(next.region)
        }
        if (next.neighborhood != null && neighborhoods.none { it.id == next.neighborhood }) invalid()
        return Localities(roots + regions + neighborhoods)
    }

    companion object {
        fun load(context: Context): Localities {
            val rows = context.resources.openRawResource(R.raw.delivery_localities).bufferedReader().use {
                JSONArray(it.readText())
            }
            return Localities(List(rows.length()) {
                val row = rows.getJSONObject(it)
                Area(UUID.fromString(row.getString("id")), row.getString("name"),
                    if (row.isNull("parentId")) null else UUID.fromString(row.getString("parentId")))
            })
        }
    }
}

internal data class AddressDraft(
    val title: String, val street: String = "", val building: String = "",
    val floor: String = "", val unit: String = "", val details: String = ""
) {
    val valid get() = title.isNotBlank() && street.isNotBlank() && building.isNotBlank() &&
        title.trim().length <= 80 && street.trim().length <= 300 && details.trim().length <= 500 &&
        listOf(building, floor, unit).all { it.trim().length <= 30 }

    fun payload(point: Point, selection: Selection): JSONObject {
        require(valid)
        return JSONObject().apply {
            put("name", title.trim())
            put("streetAddress", street.trim())
            put("latitude", point.lat)
            put("longitude", point.lon)
            put("districtId", selection.district.toString())
            put("subdistrictId", selection.region?.toString())
            put("neighborhoodId", selection.neighborhood?.toString())
            put("buildingNumber", building.trim())
            if (floor.isNotBlank()) put("floor", floor.trim())
            if (unit.isNotBlank()) put("apartment", unit.trim())
            if (details.isNotBlank()) put("addressDetails", details.trim())
        }
    }
}
