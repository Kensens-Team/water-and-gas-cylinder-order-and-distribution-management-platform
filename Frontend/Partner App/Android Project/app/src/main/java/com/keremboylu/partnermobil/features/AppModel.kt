package com.keremboylu.partnermobil.features

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.keremboylu.partnermobil.R
import com.keremboylu.partnermobil.data.ApiClient
import com.keremboylu.partnermobil.data.ApiException
import com.keremboylu.partnermobil.data.Format
import com.keremboylu.partnermobil.data.PartnerRepository
import com.keremboylu.partnermobil.data.SessionStore
import com.keremboylu.partnermobil.data.StoreAccess
import com.keremboylu.partnermobil.data.StoredSession
import com.keremboylu.partnermobil.ui.errorRes
import kotlinx.coroutines.CancellationException
import java.time.Instant

/** Top-level state: signed out, picking a store, or working inside one store. */
class AppModel(private val sessionStore: SessionStore) {
    sealed interface Phase {
        data object Launching : Phase
        data class LaunchFailed(val message: Int) : Phase
        data object SignedOut : Phase
        data object LoadingStores : Phase
        data object StoreList : Phase
        data object NoStores : Phase
        data class InStore(val store: StoreAccess) : Phase
    }

    val repository = PartnerRepository(ApiClient())

    var phase by mutableStateOf<Phase>(Phase.Launching)
        private set
    /** One-time message for the sign-in screen, such as "session expired". */
    var notice by mutableStateOf<Int?>(null)
    var stores by mutableStateOf<List<StoreAccess>>(emptyList())
        private set
    var email by mutableStateOf<String?>(null)
        private set
    var storeError by mutableStateOf<Int?>(null)
        private set

    init {
        repository.api.onUnauthorized = { expireSession() }
    }

    suspend fun start() {
        val stored = sessionStore.load()
        val expires = Format.parse(stored?.expiresAtUtc)
        if (stored == null || expires == null || expires.isBefore(Instant.now())) {
            sessionStore.clear()
            phase = Phase.SignedOut
            return
        }
        repository.api.token = stored.sessionToken
        email = stored.email
        try {
            repository.session().email?.let { email = it }
            loadStores()
        } catch (error: CancellationException) {
            throw error
        } catch (error: ApiException) {
            if (error.kind == ApiException.Kind.Unauthorized) expireSession()
            else phase = Phase.LaunchFailed(errorRes(error))
        }
    }

    suspend fun signIn(address: String, password: String) {
        val response = repository.login(address, password)
        repository.api.token = response.sessionToken
        email = response.email ?: address
        sessionStore.store(StoredSession(response.sessionToken, response.expiresAtUtc, email))
        notice = null
        loadStores()
    }

    suspend fun loadStores() {
        phase = Phase.LoadingStores
        storeError = null
        try {
            stores = repository.stores()
            phase = when (stores.size) {
                0 -> Phase.NoStores
                1 -> Phase.InStore(stores.first())
                else -> Phase.StoreList
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            if ((error as? ApiException)?.kind == ApiException.Kind.Unauthorized) return
            storeError = errorRes(error)
            phase = Phase.NoStores
        }
    }

    fun select(store: StoreAccess) {
        phase = Phase.InStore(store)
    }

    fun switchStore() {
        if (stores.size > 1) phase = Phase.StoreList
    }

    suspend fun signOut() {
        if (repository.api.token != null) runCatching { repository.signOut() }
        clear()
        notice = null
        phase = Phase.SignedOut
    }

    fun expireSession() {
        clear()
        notice = R.string.session_expired
        phase = Phase.SignedOut
    }

    private fun clear() {
        sessionStore.clear()
        repository.api.token = null
        stores = emptyList()
        email = null
    }
}
