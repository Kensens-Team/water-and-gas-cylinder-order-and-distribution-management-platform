package com.keremboylu.partnermobil.features.stores

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.keremboylu.partnermobil.R
import com.keremboylu.partnermobil.features.AppModel
import com.keremboylu.partnermobil.ui.Card
import com.keremboylu.partnermobil.ui.EmptyState
import com.keremboylu.partnermobil.ui.ErrorBanner
import com.keremboylu.partnermobil.ui.InitialsAvatar
import com.keremboylu.partnermobil.ui.PageTitle
import com.keremboylu.partnermobil.ui.Palette
import com.keremboylu.partnermobil.ui.PrimaryButton
import com.keremboylu.partnermobil.ui.SecondaryButton
import com.keremboylu.partnermobil.ui.initials
import com.keremboylu.partnermobil.ui.roleRes
import kotlinx.coroutines.launch

@Composable
fun StorePickerScreen(app: AppModel) {
    val scope = rememberCoroutineScope()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(40.dp))
        PageTitle(stringResource(R.string.choose_store), stringResource(R.string.choose_store_subtitle))
        app.stores.forEach { store ->
            Card(onClick = { app.select(store) }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    InitialsAvatar(initials(store.name))
                    Column(Modifier.weight(1f)) {
                        Text(store.name, fontWeight = FontWeight.SemiBold, color = Palette.ink)
                        Text(stringResource(roleRes(store.partnerRole)), color = Palette.secondaryText)
                    }
                    Text("›", color = Palette.secondaryText)
                }
            }
        }
        SecondaryButton(stringResource(R.string.sign_out), { scope.launch { app.signOut() } })
    }
}

@Composable
fun NoStoreScreen(app: AppModel) {
    val scope = rememberCoroutineScope()
    Column(
        Modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        val error = app.storeError
        if (error != null) ErrorBanner(stringResource(error))
        else EmptyState(stringResource(R.string.no_store_access), stringResource(R.string.no_store_access_message))
        PrimaryButton(stringResource(R.string.refresh), { scope.launch { app.loadStores() } })
        SecondaryButton(stringResource(R.string.sign_out), { scope.launch { app.signOut() } })
    }
}
