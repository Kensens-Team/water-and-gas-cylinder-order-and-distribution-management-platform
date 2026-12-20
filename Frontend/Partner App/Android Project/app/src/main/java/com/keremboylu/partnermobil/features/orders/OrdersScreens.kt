package com.keremboylu.partnermobil.features.orders

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.keremboylu.partnermobil.R
import com.keremboylu.partnermobil.data.Format
import com.keremboylu.partnermobil.data.OrderAction
import com.keremboylu.partnermobil.data.OrderStatus
import com.keremboylu.partnermobil.data.PartnerOrder
import com.keremboylu.partnermobil.ui.EmptyState
import com.keremboylu.partnermobil.ui.ErrorBanner
import com.keremboylu.partnermobil.ui.Palette
import com.keremboylu.partnermobil.ui.ScreenHeader
import com.keremboylu.partnermobil.ui.SecondaryButton
import com.keremboylu.partnermobil.ui.SectionTitle
import com.keremboylu.partnermobil.ui.StatusBadge
import com.keremboylu.partnermobil.ui.customerLabel
import com.keremboylu.partnermobil.ui.reasonText
import kotlinx.coroutines.launch

/** Order card. Tap opens details; long press shows quick actions (accessible alternative to dragging). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun OrderCard(order: PartnerOrder, courierName: String?, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier.fillMaxWidth()
            .border(1.dp, Palette.border, shape)
            .background(Palette.background, shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick, role = Role.Button)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("#${order.orderNumber}", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Palette.ink,
                modifier = Modifier.weight(1f))
            if (order.awaitingOnlinePayment) StatusBadge(stringResource(R.string.payment_pending), Palette.secondaryText)
            else StatusBadge(order.orderStatus)
        }
        Text("${customerLabel(order)} · ${order.itemsSummary}", color = Palette.ink, maxLines = 2)
        val meta = listOfNotNull(
            stringResource(if (order.isPhoneOrder) R.string.source_phone else R.string.source_app),
            Format.money(order.total),
            order.area?.takeIf { it.isNotBlank() },
            Format.time(order.createdAt).takeIf { it.isNotEmpty() },
            courierName,
        ).joinToString(" · ")
        Text(meta, fontSize = 13.sp, color = Palette.secondaryText)
        if (order.orderStatus == OrderStatus.DeliveryFailed || order.orderStatus == OrderStatus.Cancelled) {
            reasonText(order)?.let { Text(it, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Palette.danger) }
        }
    }
}

private enum class OrderFilter(val label: Int) {
    All(R.string.all), New(R.string.status_new), Preparing(R.string.status_preparing),
    OnTheWay(R.string.status_out_for_delivery), Delivered(R.string.status_delivered), Cancelled(R.string.status_cancelled);

    fun matches(order: PartnerOrder): Boolean = when (this) {
        All -> order.orderStatus != OrderStatus.Cancelled
        New -> order.orderStatus == OrderStatus.Pending
        Preparing -> order.orderStatus == OrderStatus.Confirmed || order.orderStatus == OrderStatus.Preparing
        OnTheWay -> order.orderStatus == OrderStatus.OutForDelivery || order.orderStatus == OrderStatus.DeliveryFailed
        Delivered -> order.orderStatus == OrderStatus.Delivered
        Cancelled -> order.orderStatus == OrderStatus.Cancelled
    }
}

/** MP04 / MP18 · Orders with status filters. */
@Composable
fun OrdersScreen(model: StoreModel, navigator: StaffNavigator) {
    val scope = rememberCoroutineScope()
    var filterName by rememberSaveable { mutableStateOf(OrderFilter.All.name) }
    val filter = OrderFilter.valueOf(filterName)
    var menuFor by remember { mutableStateOf<String?>(null) }
    var revertTarget by remember { mutableStateOf<PartnerOrder?>(null) }
    val orders = model.orders
    val filtered = orders.filter(filter::matches)

    RefreshableColumn(model.loading, { scope.launch { model.refresh() } }) {
        ScreenHeader(model.storeName, model.role, stringResource(R.string.tab_orders), stringResource(R.string.orders_subtitle))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OrderFilter.entries.forEach { item ->
                val selected = item == filter
                val count = orders.count(item::matches)
                Text(
                    if (item == OrderFilter.All) stringResource(item.label) else "${stringResource(item.label)} $count",
                    color = if (selected) androidx.compose.ui.graphics.Color.White else Palette.primary,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .background(if (selected) Palette.primary else Palette.softBlue, RoundedCornerShape(10.dp))
                        .combinedClickable(role = Role.Tab) { filterName = item.name }
                        .heightIn(min = 40.dp)
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .semantics { this.selected = selected },
                )
            }
        }
        if (model.role.managesOrders) {
            SecondaryButton(stringResource(R.string.new_phone_order), { navigator.push(StaffRoute.Manual) })
        }
        model.loadError?.let { ErrorBanner(stringResource(it)) { scope.launch { model.refresh() } } }
        SectionTitle(stringResource(R.string.tab_orders),
            stringResource(R.string.today_count, orders.count { Format.isToday(it.createdAt) }))
        if (filtered.isEmpty() && !model.loading) {
            EmptyState(stringResource(R.string.no_orders_here), stringResource(R.string.pull_to_refresh))
        }
        filtered.forEach { order ->
            Box {
                OrderCard(order, model.courierName(order), onLongClick = { menuFor = order.id }) {
                    navigator.push(StaffRoute.Detail(order.id))
                }
                DropdownMenu(expanded = menuFor == order.id, onDismissRequest = { menuFor = null }) {
                    quickAction(order)?.let { (label, action) ->
                        DropdownMenuItem(text = { Text(stringResource(label)) }, onClick = {
                            menuFor = null
                            scope.launch { model.perform(action, order) }
                        })
                    }
                    if (order.orderStatus.canRevert) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.undo_last_step)) }, onClick = {
                            menuFor = null
                            revertTarget = order
                        })
                    }
                    DropdownMenuItem(text = { Text(stringResource(R.string.open_details)) }, onClick = {
                        menuFor = null
                        navigator.push(StaffRoute.Detail(order.id))
                    })
                }
            }
        }
    }

    revertTarget?.let { order ->
        RevertDialog(order, onConfirm = {
            revertTarget = null
            scope.launch { model.perform(OrderAction.Revert(order.status), order) }
        }, onDismiss = { revertTarget = null })
    }
}

/** The one forward step a long press offers, when it needs no extra input. */
private fun quickAction(order: PartnerOrder): Pair<Int, OrderAction>? {
    val assignment = order.assignmentId
    return when (order.orderStatus) {
        OrderStatus.Pending -> if (order.awaitingOnlinePayment) null else R.string.accept_order to OrderAction.Accept
        OrderStatus.Confirmed, OrderStatus.Preparing ->
            assignment?.let { R.string.start_delivery to OrderAction.Dispatch(it) }
        OrderStatus.OutForDelivery -> assignment?.let { R.string.mark_delivered to OrderAction.Deliver(it) }
        OrderStatus.DeliveryFailed -> assignment?.let { R.string.try_delivery_again to OrderAction.Dispatch(it) }
        else -> null
    }
}

fun revertMessage(status: OrderStatus): Int = when (status) {
    OrderStatus.Confirmed, OrderStatus.Preparing -> R.string.revert_to_new
    OrderStatus.OutForDelivery -> R.string.revert_to_preparing_keep_courier
    OrderStatus.DeliveryFailed -> R.string.revert_to_preparing
    else -> R.string.revert_delivery
}

@Composable
fun RevertDialog(order: PartnerOrder, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.undo_title)) },
        text = { Text(stringResource(revertMessage(order.orderStatus))) },
        confirmButton = { TextButton(onConfirm) { Text(stringResource(R.string.undo), color = Palette.danger) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** MP07 · Manager deliveries, grouped by what needs to happen next. */
@Composable
fun DeliveriesScreen(model: StoreModel, navigator: StaffNavigator) {
    val scope = rememberCoroutineScope()
    val orders = model.orders
    val preparing = orders.filter { it.orderStatus == OrderStatus.Confirmed || it.orderStatus == OrderStatus.Preparing }
    val groups = listOf(
        R.string.waiting_for_courier to preparing.filter { !it.hasCourier },
        R.string.ready_to_dispatch to preparing.filter { it.hasCourier },
        R.string.status_delivery_failed to orders.filter { it.orderStatus == OrderStatus.DeliveryFailed },
        R.string.status_out_for_delivery to orders.filter { it.orderStatus == OrderStatus.OutForDelivery },
    )
    RefreshableColumn(model.loading, { scope.launch { model.refresh() } }) {
        ScreenHeader(model.storeName, model.role, stringResource(R.string.tab_deliveries),
            stringResource(R.string.deliveries_subtitle))
        model.loadError?.let { ErrorBanner(stringResource(it)) { scope.launch { model.refresh() } } }
        if (groups.all { it.second.isEmpty() }) {
            EmptyState(stringResource(R.string.no_active_deliveries), stringResource(R.string.no_active_deliveries_message))
        }
        groups.forEach { (title, list) ->
            if (list.isNotEmpty()) {
                SectionTitle(stringResource(title), "${list.size}")
                list.forEach { order ->
                    OrderCard(order, model.courierName(order)) { navigator.push(StaffRoute.Detail(order.id)) }
                }
            }
        }
    }
}
