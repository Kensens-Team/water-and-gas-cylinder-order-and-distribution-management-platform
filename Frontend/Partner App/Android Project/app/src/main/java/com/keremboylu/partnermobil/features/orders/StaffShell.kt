package com.keremboylu.partnermobil.features.orders

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.keremboylu.partnermobil.R
import com.keremboylu.partnermobil.data.PartnerRole
import com.keremboylu.partnermobil.data.StoreAccess
import com.keremboylu.partnermobil.features.AppModel
import com.keremboylu.partnermobil.features.account.AccountScreen
import com.keremboylu.partnermobil.features.account.StaffScreen
import com.keremboylu.partnermobil.ui.Palette

enum class StaffTab(val label: Int, val icon: ImageVector) {
    Home(R.string.tab_home, Icons.Filled.Home),
    Orders(R.string.tab_orders, Icons.AutoMirrored.Filled.List),
    Deliveries(R.string.tab_deliveries, Icons.Filled.Place),
    Account(R.string.tab_account, Icons.Filled.AccountCircle),
}

sealed interface StaffRoute {
    data class Detail(val orderId: String) : StaffRoute
    data class Assign(val orderId: String) : StaffRoute
    data class Cancel(val orderId: String) : StaffRoute
    data object Manual : StaffRoute
    data object Staff : StaffRoute
}

/** Simple back stack for one tab. */
class StaffNavigator {
    val stack = mutableStateListOf<StaffRoute>()
    fun push(route: StaffRoute) { stack.add(route) }
    fun pop() { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }
}

/** Manager: Home, Orders, Deliveries, Account. Operator: Home, Orders, Account. */
@Composable
fun StaffShell(app: AppModel, store: StoreAccess) {
    val model = remember(store.storeId) { StoreModel(store, app.repository) }
    val navigator = remember { StaffNavigator() }
    var tabName by rememberSaveable { mutableStateOf(StaffTab.Home.name) }
    val tab = StaffTab.valueOf(tabName)
    val tabs = if (store.partnerRole == PartnerRole.Manager) StaffTab.entries
    else listOf(StaffTab.Home, StaffTab.Orders, StaffTab.Account)

    LaunchedEffect(model) { model.refresh() }
    LaunchedEffect(model) { model.autoRefresh() }
    BackHandler(enabled = navigator.stack.isNotEmpty()) { navigator.pop() }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            when (val route = navigator.stack.lastOrNull()) {
                null -> when (tab) {
                    StaffTab.Home ->
                        if (model.role == PartnerRole.Manager) ManagerHomeScreen(model, navigator) { tabName = it.name }
                        else OperatorHomeScreen(app, model, navigator) { tabName = it.name }
                    StaffTab.Orders -> OrdersScreen(model, navigator)
                    StaffTab.Deliveries -> DeliveriesScreen(model, navigator)
                    StaffTab.Account -> AccountScreen(app, store, onStaff = { navigator.push(StaffRoute.Staff) })
                }
                is StaffRoute.Detail -> OrderDetailScreen(model, route.orderId, navigator)
                is StaffRoute.Assign -> AssignCourierScreen(model, route.orderId, navigator)
                is StaffRoute.Cancel -> CancelOrderScreen(model, route.orderId, navigator)
                StaffRoute.Manual -> ManualOrderScreen(model, navigator)
                StaffRoute.Staff -> StaffScreen(model, navigator::pop)
            }
        }
        NavigationBar(containerColor = Palette.background, windowInsets = WindowInsets(0)) {
            tabs.forEach { item ->
                NavigationBarItem(
                    selected = item == tab,
                    onClick = {
                        navigator.stack.clear()
                        tabName = item.name
                    },
                    icon = { Icon(item.icon, contentDescription = null) },
                    label = { Text(stringResource(item.label)) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Palette.primary,
                        selectedTextColor = Palette.primary,
                        indicatorColor = Palette.softBlue,
                        unselectedIconColor = Palette.secondaryText,
                        unselectedTextColor = Palette.secondaryText,
                    ),
                )
            }
        }
    }

    model.actionError?.let { message ->
        AlertDialog(
            onDismissRequest = { model.actionError = null },
            title = { Text(stringResource(R.string.action_failed)) },
            text = { Text(stringResource(message)) },
            confirmButton = { TextButton({ model.actionError = null }) { Text(stringResource(R.string.ok)) } },
        )
    }
}
