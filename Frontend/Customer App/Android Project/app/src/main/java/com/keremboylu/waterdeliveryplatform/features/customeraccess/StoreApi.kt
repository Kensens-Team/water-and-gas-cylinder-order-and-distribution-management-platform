package com.keremboylu.waterdeliveryplatform.features.customeraccess

import com.keremboylu.waterdeliveryplatform.R
import com.keremboylu.waterdeliveryplatform.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.math.BigDecimal
import java.util.UUID

internal data class Place(val id: UUID, val name: String, val street: String, val details: String, val area: String = "",
    val lat: Double? = null, val lon: Double? = null) {
    val label get() = "$name · ${area.ifBlank { street }}"
}
internal data class OpeningHours(val isoWeekday: Int, val startMinute: Int, val endMinute: Int)

internal data class Branch(val id: UUID, val name: String, val open: Boolean, val label: String, val logo: String?,
    val rating: Double? = null, val minutes: Int? = null, val hours: String? = null,
    val weekly: List<OpeningHours>? = null) {
    /** Today's hours as "09:00–23:00", s(R.string.shop_closed_today) if none, null when the API sent no hours. */
    val todayHours: String?
        get() {
            val week = weekly ?: return null
            val iso = java.time.LocalDate.now(java.time.ZoneId.of("Europe/Nicosia")).dayOfWeek.value
            val today = week.filter { it.isoWeekday == iso }.sortedBy { it.startMinute }
            if (today.isEmpty()) return s(R.string.shop_closed_today)
            fun clock(minute: Int) = String.format(java.util.Locale.ROOT, "%02d:%02d", (minute / 60) % 24, minute % 60)
            return today.joinToString(", ") { clock(it.startMinute) + "–" + clock(it.endMinute) }
        }

    val mey get() = name.contains("Mey Su", true)
    val info get() = listOfNotNull(minutes?.let { s(R.string.shop_average_minutes, it) }, hours).joinToString("  ·  ").ifBlank { openLabel }
}
internal data class Product(val name: String, val brand: String, val count: Int, val ml: Int, val price: BigDecimal,
    val id: String = name, val image: String? = null, val description: String? = null,
    val category: String? = null, val available: Boolean = true, val imagePng: String? = null,
    val grams: Int? = null) {
    val gas get() = category == "gas_cylinder"
    val size get() = grams?.let { BigDecimal(it).movePointLeft(3).stripTrailingZeros().toPlainString() + " kg" }
    val jug get() = when (category) {
        "jug" -> true
        "bottle" -> false
        else -> ml >= 10000 || name.contains("damacana", true)
    }
}
internal data class Catalog(val store: Branch, val items: List<Product>)
internal class ApiFailure(val status: Int, val code: String? = null, val body: JSONObject? = null) : Exception()

internal data class CustomerSnapshot(val accountId: UUID?, val places: List<Place>)

internal interface CustomerApi {
    suspend fun start(phone: String): String
    suspend fun verify(challenge: String, code: String): String
    suspend fun revoke(token: String) = Unit
    suspend fun addresses(token: String): List<Place>
    suspend fun session(token: String) = CustomerSnapshot(null, addresses(token))
    suspend fun districts(): List<Area>
    suspend fun regions(district: UUID): List<Area>
    suspend fun neighborhoods(region: UUID): List<Area>
    suspend fun search(text: String): List<SearchResult>
    suspend fun resolve(point: Point): Selection
    suspend fun save(token: String, draft: AddressDraft, point: Point, selection: Selection): Place
    suspend fun stores(token: String, address: Destination): List<Branch>
    suspend fun catalog(token: String, address: Destination, store: UUID): Catalog
}

internal class StoreApi(private val base: String = BuildConfig.GRAD_API_URL) : CustomerApi, OrderService {
    private suspend fun request(path: String, token: String? = null, body: JSONObject? = null,
                                method: String = if (body == null) "GET" else "POST", idempotencyKey: UUID? = null) =
        withContext(Dispatchers.IO) {
            require(base.startsWith("https://") || (BuildConfig.DEBUG && base.startsWith("http://127.0.0.1:")))
            val connection = URL(base.trimEnd('/') + path).openConnection() as HttpURLConnection
            try {
                connection.requestMethod = method
                idempotencyKey?.let { connection.setRequestProperty("Idempotency-Key", it.toString()) }
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 10000
                connection.readTimeout = 15000
                connection.useCaches = false
                if (BuildConfig.DEBUG && connection.url.protocol == "https" &&
                    connection.url.host == "grad.chatvit.app" && BuildConfig.GRAD_DEV_ACCESS_KEY.isNotEmpty()
                ) {
                    connection.setRequestProperty("X-Grad-Dev-Key", BuildConfig.GRAD_DEV_ACCESS_KEY)
                }
                if (token != null) connection.setRequestProperty("Authorization", "Bearer $token")
                if (body != null) {
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/json")
                    connection.outputStream.bufferedWriter().use { it.write(body.toString()) }
                }
                if (connection.responseCode !in 200..299) {
                    val error = runCatching {
                        connection.errorStream?.bufferedReader()?.use { JSONObject(it.readText()) }
                    }.getOrNull()
                    throw ApiFailure(connection.responseCode, error?.run { optString("error", optString("code")) }, error)
                }
                if (connection.responseCode == 204) return@withContext JSONObject()
                JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            } finally {
                connection.disconnect()
            }
        }

    private fun <T> JSONObject.items(parse: (JSONObject) -> T): List<T> {
        val array = getJSONArray("items")
        return List(array.length()) { parse(array.getJSONObject(it)) }
    }

    private fun JSONObject.text(key: String) = if (isNull(key)) null else getString(key).takeIf { it.isNotBlank() }

    private fun place(row: JSONObject) = Place(UUID.fromString(row.getString("id")),
        row.getString("name"), row.getString("streetAddress"), row.text("addressDetails").orEmpty(),
        listOfNotNull(row.text("neighborhoodName"), row.text("districtName")).joinToString(", "),
        row.optDouble("latitude").takeIf { it.isFinite() }, row.optDouble("longitude").takeIf { it.isFinite() })

    private fun branch(row: JSONObject) = StoreMockDetails.fill(Branch(UUID.fromString(row.getString("id")),
        row.getString("name"), row.getBoolean("isOpen"), row.getString("statusLabel"),
        row.text("logoUrl")?.takeIf { it.startsWith("https://") }, row.text("rating")?.toDoubleOrNull(),
        row.text("averageDeliveryMinutes")?.toIntOrNull(), row.text("workingHours"),
        row.optJSONArray("hours")?.let { list ->
            List(list.length()) { index ->
                val h = list.getJSONObject(index)
                OpeningHours(h.getInt("isoWeekday"), h.getInt("startMinute"), h.getInt("endMinute"))
            }
        }))

    override suspend fun start(phone: String) = request("/auth/phone/start",
        body = JSONObject().put("phoneNumber", phone)).getString("challengeId")

    override suspend fun verify(challenge: String, code: String) = request("/auth/phone/verify",
        body = JSONObject().put("challengeId", challenge).put("code", code)).getString("sessionToken")

    override suspend fun revoke(token: String) {
        request("/auth/session", token, method = "DELETE")
    }

    override suspend fun addresses(token: String): List<Place> = session(token).places

    override suspend fun session(token: String): CustomerSnapshot {
        val session = request("/auth/session", token)
        val accountId = UUID.fromString(session.getJSONObject("user").getString("id"))
        if (session.optString("nextStep") == "deliveryAddress") return CustomerSnapshot(accountId, emptyList())
        val rows = session.optJSONArray("addresses")
        val places = if (rows != null && rows.length() > 0) {
            List(rows.length()) { place(rows.getJSONObject(it)) }
        } else {
            request("/auth/addresses", token).items(::place)
        }
        return CustomerSnapshot(accountId, places)
    }

    private fun area(row: JSONObject) = Area(UUID.fromString(row.getString("id")), row.getString("name"),
        if (row.isNull("parentId")) null else UUID.fromString(row.getString("parentId")))

    override suspend fun districts() = request("/locations/districts").items(::area)
    override suspend fun regions(district: UUID) =
        request("/locations/subdistricts?districtId=$district").items(::area).filter { it.parent == district }
    override suspend fun neighborhoods(region: UUID) =
        request("/locations/neighborhoods?subdistrictId=$region").items(::area).filter { it.parent == region }

    override suspend fun search(text: String): List<SearchResult> {
        val q = java.net.URLEncoder.encode(text, "UTF-8")
        return request("/locations/search?q=$q").items { row ->
            if (row.isNull("latitude") || row.isNull("longitude")) null
            else SearchResult(row.getString("name"), Point(row.getDouble("latitude"), row.getDouble("longitude")))
        }.filterNotNull()
    }

    override suspend fun resolve(point: Point): Selection {
        val row = request("/locations/resolve?${point.query}")
        fun id(field: String) = row.optJSONObject(field)?.getString("id")?.let(UUID::fromString)
        val neighborhood = row.optJSONObject("neighborhood")
        val region = id("subdistrict") ?: neighborhood?.takeUnless { it.isNull("parentId") }
            ?.getString("parentId")?.let(UUID::fromString)
        return Selection(requireNotNull(id("district")), region, id("neighborhood"))
    }

    override suspend fun save(token: String, draft: AddressDraft, point: Point, selection: Selection): Place =
        place(request("/auth/addresses", token, draft.payload(point, selection)))

    override suspend fun stores(token: String, address: Destination) =
        request("/stores?${address.query}", token).items(::branch)

    override suspend fun catalog(token: String, address: Destination, store: UUID): Catalog {
        val result = request("/stores/$store/products?${address.query}&includeGas=true", token)
        return Catalog(branch(result.getJSONObject("store")), result.items {
            require(it.getString("currency") == "TRY")
            Product(it.getString("name"), it.getString("brand"), it.optInt("packCount", 1),
                if (it.isNull("unitVolumeMl")) 0 else it.optInt("unitVolumeMl", 0),
                it.getString("priceTry").toBigDecimal(), it.getString("id"),
                it.text("imageUrl")?.takeIf { url -> url.startsWith("https://") }, it.text("description"),
                it.text("category"), it.optBoolean("isAvailable", true), it.text("imagePng"),
                if (it.isNull("unitWeightGrams")) null else it.optInt("unitWeightGrams"))
        })
    }
    override suspend fun profileName(token: String): Pair<String, String>? {
        val user = request("/auth/session", token).getJSONObject("user")
        val first = user.text("firstName")?.trim().orEmpty()
        val last = user.text("lastName")?.trim().orEmpty()
        return if (first.isEmpty() || last.isEmpty()) null else first to last
    }

    // HttpURLConnection cannot send PATCH, so this call goes through OkHttp (already on the classpath via Coil).
    override suspend fun updateProfile(token: String, first: String, last: String): Unit = withContext(Dispatchers.IO) {
        require(base.startsWith("https://") || (BuildConfig.DEBUG && base.startsWith("http://127.0.0.1:")))
        val url = base.trimEnd('/') + "/auth/profile"
        val body = JSONObject().put("firstName", first).put("lastName", last).toString()
            .toRequestBody("application/json".toMediaType())
        val builder = okhttp3.Request.Builder().url(url).patch(body).header("Authorization", "Bearer $token")
        if (BuildConfig.DEBUG && url.startsWith("https://grad.chatvit.app/") && BuildConfig.GRAD_DEV_ACCESS_KEY.isNotEmpty())
            builder.header("X-Grad-Dev-Key", BuildConfig.GRAD_DEV_ACCESS_KEY)
        okhttp3.OkHttpClient.Builder().followRedirects(false).build().newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                val error = runCatching { JSONObject(response.body?.string().orEmpty()) }.getOrNull()
                throw ApiFailure(response.code, error?.optString("error"), error)
            }
        }
    }

    override suspend fun productImage(token: String, id: UUID): ByteArray? = withContext(Dispatchers.IO) {
        require(base.startsWith("https://") || (BuildConfig.DEBUG && base.startsWith("http://127.0.0.1:")))
        val connection = URL(base.trimEnd('/') + "/products/$id/image").openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 10000
            connection.readTimeout = 15000
            if (BuildConfig.DEBUG && connection.url.protocol == "https" &&
                connection.url.host == "grad.chatvit.app" && BuildConfig.GRAD_DEV_ACCESS_KEY.isNotEmpty()
            ) connection.setRequestProperty("X-Grad-Dev-Key", BuildConfig.GRAD_DEV_ACCESS_KEY)
            connection.setRequestProperty("Authorization", "Bearer $token")
            when (connection.responseCode) {
                in 200..299 -> connection.inputStream.use { it.readBytes() }
                401 -> throw ApiFailure(401)
                else -> null
            }
        } finally { connection.disconnect() }
    }

    override suspend fun preview(token: String, draft: OrderDraft) =
        OrderQuote.read(request("/orders/preview", token, draft.body()))

    override suspend fun create(token: String, draft: OrderDraft, quoteId: String, key: UUID) =
        CustomerOrder.read(request("/orders", token, draft.body(quoteId), idempotencyKey = key))

    override suspend fun history(token: String, before: Long?): OrderPage {
        val path = "/orders?limit=20" + (before?.let { "&before=$it" } ?: "")
        val response = request(path, token)
        return OrderPage(response.items(CustomerOrder::read),
            if (response.isNull("nextBefore")) null else response.getLong("nextBefore"))
    }

    override suspend fun latest(token: String): CustomerOrder? = try {
        CustomerOrder.read(request("/orders/latest", token))
    } catch (e: ApiFailure) {
        if (e.status == 404) null else throw e
    }

    override suspend fun order(token: String, id: UUID) = CustomerOrder.read(request("/orders/$id", token))

    override suspend fun reorder(token: String, id: UUID, addressId: UUID) = OrderQuote.read(
        request("/orders/$id/reorder", token, JSONObject().put("addressId", addressId.toString()))
    )

    override suspend fun cancel(token: String, id: UUID) =
        CustomerOrder.read(request("/orders/$id/cancel", token, method = "POST"))

    // Sandbox only: the body carries `outcome` and nothing else. No card data.
    override suspend fun sandboxPayment(token: String, id: UUID, approve: Boolean): SandboxResult = try {
        SandboxResult.Paid(CustomerOrder.read(request("/orders/$id/payment/sandbox", token,
            JSONObject().put("outcome", if (approve) "approve" else "decline"))))
    } catch (e: ApiFailure) {
        if (e.status != 402) throw e
        SandboxResult.Declined(e.body?.optJSONObject("order")?.let { runCatching { CustomerOrder.read(it) }.getOrNull() })
    }

}

/**
 * MOCK: Store API does not return rating or average delivery time yet.
 * Working hours come from `GET /stores`; the mock hours are used only when the API sends none.
 * These values only fill the Figma layout until the backend adds the fields.
 */
internal object StoreMockDetails {
    private val known = mapOf(
        "Firma A" to Triple(4.6, 28, "08.30–23.00"), "Firma B" to Triple(4.7, 38, "10.00–18.00"),
        "Firma C" to Triple(4.5, 32, "08.30–23.00"), "Firma D" to Triple(4.4, 35, "08.30–23.00"),
        "Firma E" to Triple(4.6, 30, "08.30–23.00"), "Firma F" to Triple(4.3, 40, "08.30–23.00")
    )

    fun fill(store: Branch): Branch {
        val values = known.entries.firstOrNull { store.name.contains(it.key, ignoreCase = true) }?.value
            ?: Triple(4.5, 30, "08.30–23.00")
        return store.copy(rating = store.rating ?: values.first, minutes = store.minutes ?: values.second,
            hours = store.todayHours ?: store.hours ?: values.third.replace('.', ':'))
    }
}
