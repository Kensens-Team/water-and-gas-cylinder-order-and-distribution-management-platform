package com.keremboylu.partnermobil.features.orders

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import com.keremboylu.partnermobil.R
import com.keremboylu.partnermobil.data.Format
import com.keremboylu.partnermobil.data.OrderAction
import com.keremboylu.partnermobil.data.OrderStatus
import com.keremboylu.partnermobil.data.PartnerOrder
import com.keremboylu.partnermobil.features.login.PartnerTextField
import com.keremboylu.partnermobil.ui.Card
import com.keremboylu.partnermobil.ui.EmptyState
import com.keremboylu.partnermobil.ui.InfoRow
import com.keremboylu.partnermobil.ui.InitialsAvatar
import com.keremboylu.partnermobil.ui.LinkButton
import com.keremboylu.partnermobil.ui.PageTitle
import com.keremboylu.partnermobil.ui.Palette
import com.keremboylu.partnermobil.ui.PrimaryButton
import com.keremboylu.partnermobil.ui.RadioCard
import com.keremboylu.partnermobil.ui.SecondaryButton
import com.keremboylu.partnermobil.ui.SectionTitle
import com.keremboylu.partnermobil.ui.StatusBadge
import com.keremboylu.partnermobil.ui.customerLabel
import com.keremboylu.partnermobil.ui.initials
import com.keremboylu.partnermobil.ui.paymentMethodText
import com.keremboylu.partnermobil.ui.paymentTitle
import com.keremboylu.partnermobil.ui.reasonText
import com.keremboylu.partnermobil.ui.reasonTitle
import com.keremboylu.partnermobil.ui.statusRes
import kotlinx.coroutines.launch

@Composable
fun BackColumn(onBack: () -> Unit, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        LinkButton("‹ " + stringResource(R.string.back), onBack)
        content()
    }
}

@Composable
fun CallButton(phone: String?) {
    if (phone.isNullOrBlank()) return
    val context = LocalContext.current
    val digits = phone.filter { it.isDigit() || it == '+' }
    LinkButton(stringResource(R.string.call_customer), {
        context.startActivity(Intent(Intent.ACTION_DIAL, "tel:$digits".toUri()))
    })
}

/**
 * MP06 / MP20 / MP28 · Order detail with one main action and the secondary ones below.
 * MP28's free status picker is replaced by "Undo last step" and "Cancel order", which the backend supports.
 */
@Composable
fun OrderDetailScreen(model: StoreModel, orderId: String, navigator: StaffNavigator) {
    val scope = rememberCoroutineScope()
    val order = model.order(orderId)
    var confirmRevert by remember { mutableStateOf(false) }
    var confirmDeliver by remember { mutableStateOf(false) }
    LaunchedEffect(orderId) { model.order(orderId)?.let { model.loadDetail(it) } }

    BackColumn(navigator::pop) {
        if (order == null) {
            EmptyState(stringResource(R.string.error_order_not_found), stringResource(R.string.order_missing_message))
            return@BackColumn
        }
        val detail = model.details[order.id]
        val busy = model.busy[order.id] == true

        PageTitle(stringResource(R.string.order_details), "#${order.orderNumber}")
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("#${order.orderNumber}", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Palette.ink,
                    modifier = Modifier.weight(1f))
                StatusBadge(order.orderStatus)
            }
            Text(stringResource(if (order.isPhoneOrder) R.string.phone_order else R.string.app_order), color = Palette.secondaryText)
            if (order.awaitingOnlinePayment) {
                Text(stringResource(R.string.error_payment_required), color = Palette.warning, fontWeight = FontWeight.SemiBold)
            }
            reasonText(order)?.let { Text(it, color = Palette.danger, fontWeight = FontWeight.SemiBold) }
        }

        SectionTitle(stringResource(R.string.customer))
        Card {
            InfoRow(stringResource(R.string.customer), detail?.guestName ?: customerLabel(order))
            CallButton(detail?.guestPhone)
            HorizontalDivider(color = Palette.border)
            InfoRow(stringResource(R.string.delivery_address),
                detail?.addressText ?: order.area ?: stringResource(R.string.loading))
            detail?.note?.let {
                HorizontalDivider(color = Palette.border)
                InfoRow(stringResource(R.string.note), it)
            }
            HorizontalDivider(color = Palette.border)
            InfoRow(stringResource(R.string.payment), "${paymentTitle(order)} · ${Format.money(order.total)}")
            model.courierName(order)?.let {
                HorizontalDivider(color = Palette.border)
                InfoRow(stringResource(R.string.courier), it)
            }
        }

        SectionTitle(stringResource(R.string.items))
        Card {
            val lines = detail?.lines.orEmpty()
            if (lines.isNotEmpty()) {
                lines.forEach { line ->
                    Row(Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f)) {
                            Text(line.name, fontWeight = FontWeight.SemiBold, color = Palette.ink)
                            Text(stringResource(R.string.pieces, line.quantity), fontSize = 13.sp, color = Palette.secondaryText)
                        }
                        line.price?.let { Text(Format.money(it), fontWeight = FontWeight.SemiBold) }
                    }
                }
            } else {
                order.items.forEach { item ->
                    Row(Modifier.fillMaxWidth()) {
                        Text(item.title, fontWeight = FontWeight.SemiBold, color = Palette.ink, modifier = Modifier.weight(1f))
                        Text("× ${item.quantity}", color = Palette.secondaryText)
                    }
                }
            }
            HorizontalDivider(color = Palette.border)
            Row(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.total), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(Format.money(order.total), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
        }

        val history = detail?.history.orEmpty()
        if (history.isNotEmpty()) {
            SectionTitle(stringResource(R.string.history))
            Card {
                history.forEach { entry ->
                    Row(Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(statusRes(OrderStatus.from(entry.status))), fontWeight = FontWeight.SemiBold)
                            reasonTitle(entry.reason)?.let { reason ->
                                Text(listOfNotNull(reason, entry.note).joinToString(" · "), fontSize = 13.sp,
                                    color = Palette.secondaryText)
                            }
                        }
                        Text(Format.dateTime(Format.parse(entry.at)), fontSize = 13.sp, color = Palette.secondaryText)
                    }
                }
            }
        }

        val assignment = order.assignmentId
        when (order.orderStatus) {
            OrderStatus.Pending -> PrimaryButton(stringResource(R.string.accept_order),
                { scope.launch { model.perform(OrderAction.Accept, order) } },
                enabled = !order.awaitingOnlinePayment, loading = busy)
            OrderStatus.Confirmed, OrderStatus.Preparing -> if (assignment != null) {
                PrimaryButton(stringResource(R.string.start_delivery),
                    { scope.launch { model.perform(OrderAction.Dispatch(assignment), order) } }, loading = busy)
                SecondaryButton(stringResource(R.string.change_courier), { navigator.push(StaffRoute.Assign(order.id)) })
            } else {
                PrimaryButton(stringResource(R.string.assign_courier), { navigator.push(StaffRoute.Assign(order.id)) },
                    enabled = !busy)
            }
            OrderStatus.OutForDelivery -> PrimaryButton(stringResource(R.string.mark_delivered), { confirmDeliver = true },
                enabled = assignment != null, loading = busy, tint = Palette.success)
            OrderStatus.DeliveryFailed -> if (assignment != null) {
                PrimaryButton(stringResource(R.string.try_delivery_again),
                    { scope.launch { model.perform(OrderAction.Dispatch(assignment), order) } }, loading = busy)
            }
            else -> Unit
        }
        if (order.orderStatus.canRevert) {
            SecondaryButton(stringResource(R.string.undo_last_step), { confirmRevert = true }, enabled = !busy)
        }
        if (order.orderStatus.canCancel) {
            SecondaryButton(stringResource(R.string.cancel_order), { navigator.push(StaffRoute.Cancel(order.id)) },
                enabled = !busy, tint = Palette.danger)
        }

        if (confirmRevert) {
            RevertDialog(order, onConfirm = {
                confirmRevert = false
                scope.launch { model.perform(OrderAction.Revert(order.status), order) }
            }, onDismiss = { confirmRevert = false })
        }
        if (confirmDeliver && assignment != null) {
            DeliverDialog(order, onConfirm = {
                confirmDeliver = false
                scope.launch { model.perform(OrderAction.Deliver(assignment), order) }
            }, onDismiss = { confirmDeliver = false })
        }
    }
}

@Composable
fun DeliverDialog(order: PartnerOrder, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.mark_delivered_title)) },
        text = {
            Text(
                if (order.isCashOnDelivery && order.paymentStatus != "paid")
                    stringResource(R.string.collect_amount, Format.money(order.total), paymentMethodText(order.method))
                else stringResource(R.string.paid_online)
            )
        },
        confirmButton = { TextButton(onConfirm) { Text(stringResource(R.string.mark_delivered)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** MP08 · Choose a courier. */
@Composable
fun AssignCourierScreen(model: StoreModel, orderId: String, navigator: StaffNavigator) {
    val scope = rememberCoroutineScope()
    val order = model.order(orderId)
    var selected by remember { mutableStateOf(order?.courierUserId) }

    BackColumn(navigator::pop) {
        if (order == null) {
            EmptyState(stringResource(R.string.error_order_not_found), stringResource(R.string.order_missing_message))
            return@BackColumn
        }
        PageTitle(stringResource(R.string.assign_courier), stringResource(R.string.assign_courier_subtitle))
        Card {
            Text(stringResource(R.string.order_number, order.orderNumber), fontWeight = FontWeight.SemiBold)
            Text(listOfNotNull(customerLabel(order), order.area).joinToString(" · "), color = Palette.secondaryText)
        }
        SectionTitle(stringResource(R.string.available_couriers))
        val couriers = model.workspace?.activeCouriers.orEmpty()
        if (couriers.isEmpty()) EmptyState(stringResource(R.string.no_active_couriers), stringResource(R.string.no_active_couriers_message))
        couriers.forEach { courier ->
            RadioCard(
                title = courier.displayName,
                subtitle = stringResource(if (courier.userId == order.courierUserId) R.string.currently_assigned else R.string.role_courier),
                selected = selected == courier.userId,
                onClick = { selected = courier.userId },
                leading = { InitialsAvatar(initials(courier.displayName)) },
            )
        }
        val busy = model.busy[order.id] == true
        PrimaryButton(stringResource(R.string.assign_courier), {
            val courier = selected ?: return@PrimaryButton
            scope.launch {
                if (model.perform(OrderAction.Assign(courier, order.assignmentId), order)) navigator.pop()
            }
        }, enabled = selected != null && selected != order.courierUserId, loading = busy)
    }
}

/** Store cancellation. A reason note is required. */
@Composable
fun CancelOrderScreen(model: StoreModel, orderId: String, navigator: StaffNavigator) {
    val scope = rememberCoroutineScope()
    val order = model.order(orderId)
    var note by remember { mutableStateOf("") }

    BackColumn(navigator::pop) {
        if (order == null) {
            EmptyState(stringResource(R.string.error_order_not_found), stringResource(R.string.order_missing_message))
            return@BackColumn
        }
        val trimmed = note.trim()
        PageTitle(stringResource(R.string.cancel_order_title, order.orderNumber), stringResource(R.string.cancel_order_subtitle))
        Text(stringResource(R.string.reason), fontWeight = FontWeight.SemiBold)
        PartnerTextField(note, { note = it }, stringResource(R.string.cancel_reason_placeholder), singleLine = false, minLines = 3)
        Text("${trimmed.length}/500", fontSize = 12.sp, color = Palette.secondaryText)
        PrimaryButton(stringResource(R.string.cancel_order), {
            scope.launch {
                if (model.perform(OrderAction.Cancel(order.status, trimmed), order)) {
                    navigator.pop()
                    navigator.pop()
                }
            }
        }, enabled = trimmed.isNotEmpty() && trimmed.length <= 500, loading = model.busy[order.id] == true, tint = Palette.danger)
    }
}

@Composable
fun BusyIndicator() {
    CircularProgressIndicator(Modifier.padding(8.dp))
}
