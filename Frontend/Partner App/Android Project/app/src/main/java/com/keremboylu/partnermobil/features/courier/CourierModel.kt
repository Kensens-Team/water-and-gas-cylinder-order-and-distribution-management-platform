package com.keremboylu.partnermobil.features.courier

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.keremboylu.partnermobil.data.ApiException
import com.keremboylu.partnermobil.data.Format
import com.keremboylu.partnermobil.data.OrderAction
import com.keremboylu.partnermobil.data.OrderDetailResponse
import com.keremboylu.partnermobil.data.OrderStatus
import com.keremboylu.partnermobil.data.PartnerOrder
import com.keremboylu.partnermobil.data.PartnerRepository
import com.keremboylu.partnermobil.data.StoreAccess
import com.keremboylu.partnermobil.ui.errorRes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** A courier's own tasks. Couriers cannot read the workspace (403), so this uses the orders list. */
class CourierModel(val store: StoreAccess, private val repository: PartnerRepository) {
    var tasks by mutableStateOf<List<PartnerOrder>>(emptyList())
        private set
    var history by mutableStateOf<List<PartnerOrder>>(emptyList())
        private set
    var loading by mutableStateOf(false)
        private set
    var loadError by mutableStateOf<Int?>(null)
        private set
    var actionError by mutableStateOf<Int?>(null)
    val busy = mutableStateMapOf<String, Boolean>()
    val details = mutableStateMapOf<String, OrderDetailResponse>()

    val deliveredToday: Int get() = history.count { Format.isToday(it.createdAt) }

    fun task(id: String): PartnerOrder? = tasks.firstOrNull { it.id == id } ?: history.firstOrNull { it.id == id }

    suspend fun refresh() {
        loading = true
        try {
            val page = repository.orders(store.storeId)
            tasks = page.items.filter { it.orderStatus.isOpenTask }.sortedWith(
                compareBy<PartnerOrder>({ it.routePosition ?: Int.MAX_VALUE }, { it.createdAt })
            )
            history = runCatching { repository.orders(store.storeId, status = "delivered", limit = 20).items }
                .getOrElse { page.items.filter { it.orderStatus == OrderStatus.Delivered } }
            loadError = null
            tasks.filter { it.id !in details }.forEach { loadDetail(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if ((e as? ApiException)?.kind != ApiException.Kind.Unauthorized) loadError = errorRes(e)
        } finally {
            loading = false
        }
    }

    suspend fun autoRefresh() {
        while (true) {
            delay(20_000)
            refresh()
        }
    }

    suspend fun loadDetail(order: PartnerOrder) {
        try {
            details[order.id] = repository.orderDetail(store.storeId, order.id)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    suspend fun perform(action: OrderAction, order: PartnerOrder): Boolean {
        busy[order.id] = true
        return try {
            repository.perform(store.storeId, order.id, action)
            refresh()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            actionError = errorRes(e)
            if ((e as? ApiException)?.isConflict == true) refresh()
            false
        } finally {
            busy.remove(order.id)
        }
    }
}
