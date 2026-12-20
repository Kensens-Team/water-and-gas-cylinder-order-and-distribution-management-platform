package com.keremboylu.partnermobil.features.courier

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.keremboylu.partnermobil.R
import com.keremboylu.partnermobil.data.FailureReason
import com.keremboylu.partnermobil.data.Format
import com.keremboylu.partnermobil.data.OrderAction
import com.keremboylu.partnermobil.data.OrderStatus
import com.keremboylu.partnermobil.data.PartnerOrder
import com.keremboylu.partnermobil.data.StoreAccess
import com.keremboylu.partnermobil.features.AppModel
import com.keremboylu.partnermobil.features.account.AccountScreen
import com.keremboylu.partnermobil.features.login.PartnerTextField
import com.keremboylu.partnermobil.features.orders.BackColumn
import com.keremboylu.partnermobil.features.orders.CallButton
import com.keremboylu.partnermobil.features.orders.RefreshableColumn
import com.keremboylu.partnermobil.ui.Card
import com.keremboylu.partnermobil.ui.EmptyState
import com.keremboylu.partnermobil.ui.ErrorBanner
import com.keremboylu.partnermobil.ui.FieldLabel
import com.keremboylu.partnermobil.ui.InfoRow
import com.keremboylu.partnermobil.ui.MapPlaceholder
import com.keremboylu.partnermobil.ui.MetricCard
import com.keremboylu.partnermobil.ui.PageTitle
import com.keremboylu.partnermobil.ui.Palette
import com.keremboylu.partnermobil.ui.PrimaryButton
import com.keremboylu.partnermobil.ui.RadioCard
import com.keremboylu.partnermobil.ui.SectionTitle
import com.keremboylu.partnermobil.ui.StatusBadge
import com.keremboylu.partnermobil.ui.customerLabel
import com.keremboylu.partnermobil.ui.paymentMethodText
import com.keremboylu.partnermobil.ui.paymentTitle
import com.keremboylu.partnermobil.ui.reasonRes
import com.keremboylu.partnermobil.ui.reasonText
import com.keremboylu.partnermobil.ui.roleRes
import com.keremboylu.partnermobil.ui.statusRes
import kotlinx.coroutines.launch

private sealed interface CourierRoute {
    data class Detail(val orderId: String) : CourierRoute
    data class Confirm(val orderId: String) : CourierRoute
    data class Fail(val orderId: String) : CourierRoute
}

private enum class CourierTab(val label: Int) { Home(R.string.tab_home), Orders(R.string.tab_orders), Account(R.string.tab_account) }

/** Courier: Home, Orders, Account. */
@Composable
fun CourierShell(app: AppModel, store: StoreAccess) {
    val model = remember(store.storeId) { CourierModel(store, app.repository) }
    val stack = remember { mutableStateListOf<CourierRoute>() }
    var tabName by rememberSaveable { mutableStateOf(CourierTab.Home.name) }
    val tab = CourierTab.valueOf(tabName)
    val push: (CourierRoute) -> Unit = { stack.add(it) }
    val pop: () -> Unit = { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }

    LaunchedEffect(model) { model.refresh() }
    LaunchedEffect(model) { model.autoRefresh() }
    BackHandler(enabled = stack.isNotEmpty()) { pop() }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            when (val route = stack.lastOrNull()) {
                null -> when (tab) {
                    CourierTab.Home -> CourierHome(app, model) { push(CourierRoute.Detail(it)) }
                    CourierTab.Orders -> CourierOrders(model) { push(CourierRoute.Detail(it)) }
                    CourierTab.Account -> AccountScreen(app, store, onStaff = null)
                }
                is CourierRoute.Detail -> CourierTaskDetail(model, route.orderId, pop,
                    onConfirm = { push(CourierRoute.Confirm(route.orderId)) },
                    onFail = { push(CourierRoute.Fail(route.orderId)) })
                is CourierRoute.Confirm -> DeliveryConfirm(model, route.orderId, pop)
                is CourierRoute.Fail -> DeliveryFailed(model, route.orderId, pop)
            }
        }
        NavigationBar(containerColor = Palette.background, windowInsets = WindowInsets(0)) {
            CourierTab.entries.forEach { item ->
                NavigationBarItem(
                    selected = item == tab,
                    onClick = {
                        stack.clear()
                        tabName = item.name
                    },
                    icon = {
                        Icon(when (item) {
                            CourierTab.Home -> Icons.Filled.Home
                            CourierTab.Orders -> Icons.AutoMirrored.Filled.List
                            CourierTab.Account -> Icons.Filled.AccountCircle
                        }, contentDescription = null)
                    },
                    label = { Text(stringResource(item.label)) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Palette.primary, selectedTextColor = Palette.primary,
                        indicatorColor = Palette.softBlue,
                        unselectedIconColor = Palette.secondaryText, unselectedTextColor = Palette.secondaryText,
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

/** MP29 · Courier home: next task, counts and the active list. */
@Composable
private fun CourierHome(app: AppModel, model: CourierModel, open: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val name = app.email?.substringBefore("@").orEmpty()
    RefreshableColumn(model.loading, { scope.launch { model.refresh() } }) {
        PageTitle(
            if (name.isEmpty()) stringResource(R.string.welcome) else stringResource(R.string.welcome_name, name),
            "${model.store.name} · ${stringResource(roleRes(model.store.partnerRole))}",
        )
        model.loadError?.let { ErrorBanner(stringResource(it)) { scope.launch { model.refresh() } } }
        model.tasks.firstOrNull()?.let { next ->
            Column(
                Modifier.fillMaxWidth()
                    .background(Palette.primary, RoundedCornerShape(16.dp))
                    .clickable(role = Role.Button) { open(next.id) }
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(stringResource(R.string.next_order) + " ›", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text("#${next.orderNumber} · ${stringResource(statusRes(next.orderStatus))}", color = Color.White)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricCard(stringResource(R.string.active_orders), "${model.tasks.size}", Modifier.weight(1f))
            MetricCard(stringResource(R.string.delivered_today), "${model.deliveredToday}", Modifier.weight(1f))
        }
        SectionTitle(stringResource(R.string.active_orders))
        TaskList(model, model.tasks, open)
    }
}

/** MP30 / MP34 · Active tasks and delivered history. */
@Composable
private fun CourierOrders(model: CourierModel, open: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var showsHistory by rememberSaveable { mutableStateOf(false) }
    RefreshableColumn(model.loading, { scope.launch { model.refresh() } }) {
        PageTitle(stringResource(R.string.my_orders), stringResource(R.string.my_orders_subtitle))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !showsHistory, onClick = { showsHistory = false }, label = { Text(stringResource(R.string.active)) })
            FilterChip(selected = showsHistory, onClick = { showsHistory = true }, label = { Text(stringResource(R.string.status_delivered)) })
        }
        model.loadError?.let { ErrorBanner(stringResource(it)) { scope.launch { model.refresh() } } }
        TaskList(model, if (showsHistory) model.history else model.tasks, open)
    }
}

@Composable
private fun TaskList(model: CourierModel, orders: List<PartnerOrder>, open: (String) -> Unit) {
    if (orders.isEmpty() && !model.loading) {
        EmptyState(stringResource(R.string.nothing_here), stringResource(R.string.courier_empty_message))
    }
    orders.forEach { order ->
        Card(onClick = { open(order.id) }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("#${order.orderNumber}", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Palette.ink)
                order.routePosition?.let {
                    Text("  " + stringResource(R.string.stop_number, it), fontSize = 12.sp, color = Palette.primary,
                        fontWeight = FontWeight.SemiBold)
                }
                Box(Modifier.weight(1f))
                StatusBadge(order.orderStatus)
            }
            Text(listOfNotNull(customerLabel(order), order.area).joinToString(" · "), color = Palette.ink)
            Text(order.itemsSummary, fontSize = 13.sp, color = Palette.secondaryText)
            model.details[order.id]?.addressText?.let { Text(it, fontSize = 13.sp, color = Palette.secondaryText, maxLines = 2) }
            if (order.isCashOnDelivery && order.paymentStatus != "paid") {
                Text(stringResource(R.string.collect_short, Format.money(order.total), paymentMethodText(order.method)),
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Palette.warning)
            }
            if (order.orderStatus == OrderStatus.DeliveryFailed) {
                reasonText(order)?.let { Text(it, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Palette.danger) }
            }
        }
    }
}

/** MP31 · Task detail with the courier's main action. */
@Composable
private fun CourierTaskDetail(model: CourierModel, orderId: String, onBack: () -> Unit,
                              onConfirm: () -> Unit, onFail: () -> Unit) {
    val scope = rememberCoroutineScope()
    val order = model.task(orderId)
    LaunchedEffect(orderId) { model.task(orderId)?.let { model.loadDetail(it) } }

    BackColumn(onBack) {
        if (order == null) {
            EmptyState(stringResource(R.string.error_order_not_found), stringResource(R.string.no_longer_assigned))
            return@BackColumn
        }
        val detail = model.details[order.id]
        val busy = model.busy[order.id] == true
        PageTitle(stringResource(R.string.order_details),
            "#${order.orderNumber} · ${stringResource(statusRes(order.orderStatus))}")
        Card {
            InfoRow(stringResource(R.string.customer), detail?.guestName ?: customerLabel(order))
            CallButton(detail?.guestPhone)
            InfoRow(stringResource(R.string.delivery_address), detail?.addressText ?: order.area ?: stringResource(R.string.loading))
            detail?.note?.let { InfoRow(stringResource(R.string.note), it) }
            InfoRow(stringResource(R.string.items), order.itemsSummary)
            InfoRow(stringResource(R.string.payment), "${paymentTitle(order)} · ${Format.money(order.total)}")
            reasonText(order)?.let { InfoRow(stringResource(R.string.last_attempt), it) }
        }
        MapPlaceholder(order.area ?: stringResource(R.string.map_coming_soon))
        val assignment = order.assignmentId
        when (order.orderStatus) {
            OrderStatus.Confirmed, OrderStatus.Preparing -> PrimaryButton(stringResource(R.string.start_delivery), {
                assignment?.let { scope.launch { model.perform(OrderAction.Dispatch(it), order) } }
            }, enabled = assignment != null, loading = busy)
            OrderStatus.OutForDelivery -> {
                PrimaryButton(stringResource(R.string.mark_delivered), onConfirm, loading = busy, tint = Palette.success)
                PrimaryButton(stringResource(R.string.could_not_deliver), onFail, enabled = !busy, tint = Palette.warning)
            }
            OrderStatus.DeliveryFailed -> PrimaryButton(stringResource(R.string.try_again), {
                assignment?.let { scope.launch { model.perform(OrderAction.Dispatch(it), order) } }
            }, enabled = assignment != null, loading = busy)
            else -> Unit
        }
    }
}

/** MP32 · Delivery confirmation: what to collect and which empties to take back. */
@Composable
private fun DeliveryConfirm(model: CourierModel, orderId: String, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val order = model.task(orderId)
    BackColumn(onBack) {
        if (order == null) {
            EmptyState(stringResource(R.string.error_order_not_found), stringResource(R.string.no_longer_assigned))
            return@BackColumn
        }
        // 19 L jugs and gas cylinders are exchanged: one empty back per item.
        val empties = order.items.filter {
            val name = it.title.lowercase()
            "19" in name || "kg" in name || "tüp" in name || "cylinder" in name
        }.sumOf { it.quantity }
        PageTitle(stringResource(R.string.confirm_delivery), "#${order.orderNumber}")
        Card {
            if (order.isCashOnDelivery && order.paymentStatus != "paid") {
                InfoRow(stringResource(R.string.collect), "${Format.money(order.total)} · ${paymentMethodText(order.method)}")
            } else {
                InfoRow(stringResource(R.string.payment), paymentTitle(order))
            }
            InfoRow(stringResource(R.string.items), order.itemsSummary)
            if (empties > 0) InfoRow(stringResource(R.string.empties_to_take_back), "$empties")
        }
        val assignment = order.assignmentId
        PrimaryButton(stringResource(R.string.delivered), {
            if (assignment != null) scope.launch {
                if (model.perform(OrderAction.Deliver(assignment), order)) onBack()
            }
        }, enabled = assignment != null, loading = model.busy[order.id] == true, tint = Palette.success)
    }
}

/** MP33 · Could not deliver: a reason, and a note that is required for "Other". */
@Composable
private fun DeliveryFailed(model: CourierModel, orderId: String, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val order = model.task(orderId)
    var reason by remember { mutableStateOf<FailureReason?>(null) }
    var note by remember { mutableStateOf("") }
    BackColumn(onBack) {
        if (order == null) {
            EmptyState(stringResource(R.string.error_order_not_found), stringResource(R.string.no_longer_assigned))
            return@BackColumn
        }
        val trimmed = note.trim()
        val chosen = reason
        val canSubmit = chosen != null && order.assignmentId != null && trimmed.length <= 500 &&
            (chosen != FailureReason.Other || trimmed.isNotEmpty())
        PageTitle(stringResource(R.string.could_not_deliver), stringResource(R.string.could_not_deliver_subtitle))
        FailureReason.entries.forEach { item ->
            RadioCard(stringResource(reasonRes(item)), selected = reason == item, onClick = { reason = item })
        }
        FieldLabel(stringResource(if (chosen == FailureReason.Other) R.string.note_required else R.string.note_optional))
        PartnerTextField(note, { note = it }, stringResource(R.string.what_happened), singleLine = false, minLines = 2,
            isError = chosen == FailureReason.Other && trimmed.isEmpty())
        PrimaryButton(stringResource(R.string.report), {
            val assignment = order.assignmentId
            if (chosen != null && assignment != null) scope.launch {
                if (model.perform(OrderAction.Fail(assignment, chosen, trimmed), order)) onBack()
            }
        }, enabled = canSubmit, loading = model.busy[order.id] == true, tint = Palette.warning)
    }
}
