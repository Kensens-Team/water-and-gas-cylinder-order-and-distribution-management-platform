package com.keremboylu.waterdeliveryplatform.features.customeraccess

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

internal data class CartLine(val store: Branch, val item: Product, val count: Int = 1)

internal class CustomerCart(context: Context, private val accountId: UUID?) {
    private val storage = context.getSharedPreferences("grad.customer.cart.v1", Context.MODE_PRIVATE)
    var lines by mutableStateOf(restore())
        private set

    fun replace(value: List<CartLine>) {
        lines = value
        accountId?.let { storage.edit().putString(it.toString(), JSONArray(value.map(::encode)).toString()).apply() }
    }

    private fun restore(): List<CartLine> = runCatching {
        val saved = accountId?.let { storage.getString(it.toString(), null) } ?: return emptyList()
        val rows = JSONArray(saved)
        List(rows.length()) { index ->
            val row = rows.getJSONObject(index)
            CartLine(
                Branch(UUID.fromString(row.getString("storeId")), row.getString("storeName"),
                    row.getBoolean("open"), "", row.optString("logo").takeIf(String::isNotBlank),
                    minutes = if (row.has("minutes")) row.getInt("minutes") else null),
                Product(row.getString("name"), row.getString("brand"), row.getInt("packCount"),
                    row.getInt("ml"), row.getString("price").toBigDecimal(), row.getString("productId"),
                    row.optString("image").takeIf(String::isNotBlank),
                    row.optString("description").takeIf(String::isNotBlank),
                    row.optString("category").takeIf(String::isNotBlank),
                    row.optBoolean("available", true),
                    grams = if (row.has("grams")) row.getInt("grams") else null),
                row.getInt("count")
            )
        }.filter { it.count > 0 }
    }.getOrDefault(emptyList())

    private fun encode(line: CartLine) = JSONObject()
        .put("storeId", line.store.id.toString()).put("storeName", line.store.name)
        .put("open", line.store.open).put("logo", line.store.logo)
        .put("productId", line.item.id).put("name", line.item.name).put("brand", line.item.brand)
        .put("price", line.item.price.toPlainString()).put("packCount", line.item.count)
        .put("ml", line.item.ml).put("image", line.item.image).put("description", line.item.description)
        .put("category", line.item.category).put("available", line.item.available).put("count", line.count)
        .apply { line.item.grams?.let { put("grams", it) } }
        .apply { line.store.minutes?.let { put("minutes", it) } }
}
