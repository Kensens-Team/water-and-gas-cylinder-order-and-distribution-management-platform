package com.keremboylu.partnermobil.features.orders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.keremboylu.partnermobil.R
import com.keremboylu.partnermobil.data.Format
import com.keremboylu.partnermobil.data.OrderStatus
import com.keremboylu.partnermobil.data.PartnerRole
import com.keremboylu.partnermobil.features.AppModel
import com.keremboylu.partnermobil.ui.Card
import com.keremboylu.partnermobil.ui.CountRow
import com.keremboylu.partnermobil.ui.EmptyState
import com.keremboylu.partnermobil.ui.ErrorBanner
import com.keremboylu.partnermobil.ui.LinkButton
import com.keremboylu.partnermobil.ui.MetricCard
import com.keremboylu.partnermobil.ui.Palette
import com.keremboylu.partnermobil.ui.PrimaryButton
import com.keremboylu.partnermobil.ui.ScreenHeader
import com.keremboylu.partnermobil.ui.SectionTitle
import kotlinx.coroutines.launch

/** Pull to refresh + vertical scroll, used by every list screen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RefreshableColumn(refreshing: Boolean, onRefresh: () -> Unit, content: @Composable () -> Unit) {
    PullToRefreshBox(isRefreshing = refreshing, onRefresh = onRefresh, modifier = Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) { content() }
    }
}

/** MP03 · Manager overview. */
@Composable
fun ManagerHomeScreen(model: StoreModel, navigator: StaffNavigator, selectTab: (StaffTab) -> Unit) {
    val scope = rememberCoroutineScope()
    val orders = model.orders
    val today = orders.filter { Format.isToday(it.createdAt) }
    val pending = orders.count { it.orderStatus == OrderStatus.Pending }
    val onTheWay = orders.count { it.orderStatus == OrderStatus.OutForDelivery }
    val needsCourier = orders.count {
        (it.orderStatus == OrderStatus.Confirmed || it.orderStatus == OrderStatus.Preparing) && !it.hasCourier
    }
    val failed = orders.count { it.orderStatus == OrderStatus.DeliveryFailed }
    val lowStock = model.workspace?.products.orEmpty().count { it.stock?.isLow == true }
    val sales = today.filter { it.orderStatus == OrderStatus.Delivered }.sumOf { it.total ?: 0.0 }

    RefreshableColumn(model.loading, { scope.launch { model.refresh() } }) {
        ScreenHeader(model.storeName, model.role, stringResource(R.string.overview), stringResource(R.string.overview_subtitle))
        model.loadError?.let { ErrorBanner(stringResource(it)) { scope.launch { model.refresh() } } }
        StoreStatusCard(model)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricCard(stringResource(R.string.todays_orders), "${today.size}", Modifier.weight(1f))
            MetricCard(stringResource(R.string.awaiting_approval), "$pending", Modifier.weight(1f),
                note = if (pending > 0) stringResource(R.string.action_needed) else null, noteTint = Palette.warning)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricCard(stringResource(R.string.status_out_for_delivery), "$onTheWay", Modifier.weight(1f))
            MetricCard(stringResource(R.string.todays_sales), Format.money(sales), Modifier.weight(1f),
                note = stringResource(R.string.delivered_orders))
        }
        SectionTitle(stringResource(R.string.needs_action))
        Card {
            CountRow(pending, stringResource(R.string.new_orders), stringResource(R.string.awaiting_approval)) {
                selectTab(StaffTab.Orders)
            }
            HorizontalDivider(color = Palette.border)
            CountRow(needsCourier, stringResource(R.string.courier_assignment), stringResource(R.string.orders_without_courier),
                Palette.primary) { selectTab(StaffTab.Deliveries) }
            if (failed > 0) {
                HorizontalDivider(color = Palette.border)
                CountRow(failed, stringResource(R.string.status_delivery_failed), stringResource(R.string.try_again_or_cancel),
                    Palette.danger) { selectTab(StaffTab.Deliveries) }
            }
            if (lowStock > 0) {
                HorizontalDivider(color = Palette.border)
                CountRow(lowStock, stringResource(R.string.low_stock), stringResource(R.string.low_stock_subtitle))
            }
        }
        SectionTitle(stringResource(R.string.recent_orders), stringResource(R.string.all)) { selectTab(StaffTab.Orders) }
        RecentOrders(model, navigator)
    }
}

/** MP17 · Operator home with the phone order shortcut. */
@Composable
fun OperatorHomeScreen(app: AppModel, model: StoreModel, navigator: StaffNavigator, selectTab: (StaffTab) -> Unit) {
    val scope = rememberCoroutineScope()
    val today = model.orders.filter { Format.isToday(it.createdAt) }
    val name = app.email?.substringBefore("@").orEmpty()

    RefreshableColumn(model.loading, { scope.launch { model.refresh() } }) {
        ScreenHeader(model.storeName, model.role,
            if (name.isEmpty()) stringResource(R.string.welcome) else stringResource(R.string.welcome_name, name))
        model.loadError?.let { ErrorBanner(stringResource(it)) { scope.launch { model.refresh() } } }
        PrimaryButton("+ " + stringResource(R.string.new_phone_order), { navigator.push(StaffRoute.Manual) })
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricCard(stringResource(R.string.todays_orders), "${today.size}", Modifier.weight(1f))
            MetricCard(stringResource(R.string.phone_orders), "${today.count { it.isPhoneOrder }}", Modifier.weight(1f))
        }
        SectionTitle(stringResource(R.string.recent_orders), stringResource(R.string.see_all)) { selectTab(StaffTab.Orders) }
        RecentOrders(model, navigator)
    }
}

@Composable
private fun RecentOrders(model: StoreModel, navigator: StaffNavigator) {
    val recent = model.orders.filter { it.orderStatus != OrderStatus.Cancelled }.take(5)
    if (recent.isEmpty()) {
        EmptyState(stringResource(R.string.no_orders_yet), stringResource(R.string.no_orders_yet_message))
    }
    recent.forEach { order ->
        OrderCard(order, model.courierName(order)) { navigator.push(StaffRoute.Detail(order.id)) }
    }
}

/** Open/paused state and the manager's pause control. */
@Composable
fun StoreStatusCard(model: StoreModel) {
    val scope = rememberCoroutineScope()
    var choosing by remember { mutableStateOf(false) }
    val workspace = model.workspace
    val paused = workspace?.isPaused == true
    val (label, tint) = when {
        workspace == null -> stringResource(R.string.loading) to Palette.secondaryText
        paused -> stringResource(R.string.orders_paused) to Palette.warning
        workspace.isOpen -> stringResource(R.string.open_for_orders) to Palette.success
        else -> stringResource(R.string.closed) to Palette.danger
    }
    Card {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) {
            androidx.compose.foundation.layout.Box(Modifier.size(10.dp).background(tint, CircleShape))
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(label, fontWeight = FontWeight.SemiBold, color = Palette.ink)
                if (paused) Text(stringResource(R.string.until_time, Format.time(workspace?.pausedUntil)), color = Palette.secondaryText)
            }
            if (model.role == PartnerRole.Manager && workspace != null) {
                if (paused) LinkButton(stringResource(R.string.resume), { scope.launch { model.pause(0) } })
                else LinkButton(stringResource(R.string.pause_orders), { choosing = true })
            }
        }
    }
    if (choosing) {
        AlertDialog(
            onDismissRequest = { choosing = false },
            title = { Text(stringResource(R.string.pause_title)) },
            text = {
                Column {
                    listOf(15, 30, 60, 120).forEach { minutes ->
                        TextButton({
                            choosing = false
                            scope.launch { model.pause(minutes) }
                        }) { Text(stringResource(R.string.minutes, minutes)) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton({ choosing = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
