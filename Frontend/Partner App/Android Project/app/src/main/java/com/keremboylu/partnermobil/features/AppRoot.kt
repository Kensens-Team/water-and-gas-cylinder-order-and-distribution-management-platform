package com.keremboylu.partnermobil.features

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.keremboylu.partnermobil.R
import com.keremboylu.partnermobil.features.courier.CourierShell
import com.keremboylu.partnermobil.features.login.LoginFlow
import com.keremboylu.partnermobil.features.orders.StaffShell
import com.keremboylu.partnermobil.features.stores.NoStoreScreen
import com.keremboylu.partnermobil.features.stores.StorePickerScreen
import com.keremboylu.partnermobil.data.PartnerRole
import com.keremboylu.partnermobil.ui.EmptyState
import com.keremboylu.partnermobil.ui.ErrorBanner
import com.keremboylu.partnermobil.ui.PrimaryButton
import com.keremboylu.partnermobil.ui.SecondaryButton
import kotlinx.coroutines.launch

@Composable
fun AppRoot(app: AppModel) {
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { app.start() }

    when (val phase = app.phase) {
        AppModel.Phase.Launching, AppModel.Phase.LoadingStores ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        is AppModel.Phase.LaunchFailed -> Column(
            Modifier.fillMaxSize().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        ) {
            ErrorBanner(stringResource(phase.message))
            PrimaryButton(stringResource(R.string.try_again), { scope.launch { app.start() } })
            SecondaryButton(stringResource(R.string.sign_out), { scope.launch { app.signOut() } })
        }
        AppModel.Phase.SignedOut -> LoginFlow(app)
        AppModel.Phase.StoreList -> StorePickerScreen(app)
        AppModel.Phase.NoStores -> NoStoreScreen(app)
        is AppModel.Phase.InStore -> key(phase.store.storeId) {
            // Keyed by store: changing store drops the old state and cancels its requests.
            when (phase.store.partnerRole) {
                PartnerRole.Manager, PartnerRole.Operator -> StaffShell(app, phase.store)
                PartnerRole.Courier -> CourierShell(app, phase.store)
                PartnerRole.Unknown -> Column(Modifier.fillMaxSize().padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
                    EmptyState(stringResource(R.string.unsupported_role), stringResource(R.string.unsupported_role_message))
                    SecondaryButton(stringResource(R.string.sign_out), { scope.launch { app.signOut() } })
                }
            }
        }
    }
}
