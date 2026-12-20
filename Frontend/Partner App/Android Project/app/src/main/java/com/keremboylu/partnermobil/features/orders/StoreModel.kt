package com.keremboylu.partnermobil.features.orders

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.keremboylu.partnermobil.data.ApiException
import com.keremboylu.partnermobil.data.ManualOrder
import com.keremboylu.partnermobil.data.OrderAction
import com.keremboylu.partnermobil.data.OrderDetailResponse
import com.keremboylu.partnermobil.data.PartnerOrder
import com.keremboylu.partnermobil.data.PartnerRepository
import com.keremboylu.partnermobil.data.StaffMember
import com.keremboylu.partnermobil.data.StoreAccess
import com.keremboylu.partnermobil.data.Workspace
import com.keremboylu.partnermobil.ui.errorRes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * Workspace data for a manager or operator in one store.
 * A new instance is made for each store, so a late answer for the old store never lands here.
 */
class StoreModel(val store: StoreAccess, private val repository: PartnerRepository) {
    var workspace by mutableStateOf<Workspace?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    var loadError by mutableStateOf<Int?>(null)
        private set
    var actionError by mutableStateOf<Int?>(null)
    val busy = mutableStateMapOf<String, Boolean>()
    val details = mutableStateMapOf<String, OrderDetailResponse>()

    val role get() = store.partnerRole
    val storeName: String get() = workspace?.name ?: store.name
    val orders: List<PartnerOrder>
        get() = workspace?.orders.orEmpty().sortedByDescending { it.createdAt }

    fun order(id: String): PartnerOrder? = workspace?.orders?.firstOrNull { it.id == id }
    fun courierName(order: PartnerOrder): String? = workspace?.courier(order.courierUserId)?.displayName

    suspend fun refresh() {
        loading = true
        try {
            workspace = repository.workspace(store.storeId)
            loadError = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if ((e as? ApiException)?.kind != ApiException.Kind.Unauthorized) loadError = errorRes(e)
        } finally {
            loading = false
        }
    }

    /** No push notifications: reload every 20 seconds while the screen is open. */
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
            // The detail screen still shows the workspace data.
        }
    }

    suspend fun perform(action: OrderAction, order: PartnerOrder): Boolean {
        busy[order.id] = true
        return try {
            repository.perform(store.storeId, order.id, action)
            refresh()
            loadDetail(order)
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

    /** Pause taking orders for some minutes; 0 resumes. Manager only. */
    suspend fun pause(minutes: Int) {
        try {
            repository.pause(store.storeId, minutes)
            refresh()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            actionError = errorRes(e)
        }
    }

    /** Manager only: a one-time reset code for a courier or operator. */
    suspend fun resetLink(member: StaffMember): String? = try {
        repository.resetLink(store.storeId, member.userId)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        actionError = errorRes(e)
        null
    }

    suspend fun createManualOrder(order: ManualOrder) {
        repository.manualOrder(store.storeId, order)
        refresh()
    }
}
