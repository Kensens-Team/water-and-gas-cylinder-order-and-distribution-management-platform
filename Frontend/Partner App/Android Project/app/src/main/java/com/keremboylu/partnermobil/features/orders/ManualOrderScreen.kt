package com.keremboylu.partnermobil.features.orders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.keremboylu.partnermobil.R
import com.keremboylu.partnermobil.data.ApiException
import com.keremboylu.partnermobil.data.Format
import com.keremboylu.partnermobil.data.ManualOrder
import com.keremboylu.partnermobil.features.login.PartnerTextField
import com.keremboylu.partnermobil.ui.Card
import com.keremboylu.partnermobil.ui.ErrorBanner
import com.keremboylu.partnermobil.ui.FieldLabel
import com.keremboylu.partnermobil.ui.LinkButton
import com.keremboylu.partnermobil.ui.PageTitle
import com.keremboylu.partnermobil.ui.Palette
import com.keremboylu.partnermobil.ui.PrimaryButton
import com.keremboylu.partnermobil.ui.SecondaryButton
import com.keremboylu.partnermobil.ui.errorRes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.UUID

/** Turns "05xx…" or "5xx…" into +90 E.164; keeps an existing + prefix. */
fun toE164(input: String): String? {
    val digits = input.filter { it.isDigit() }
    if (input.trim().startsWith("+")) return if (digits.length >= 8) "+$digits" else null
    val local = digits.removePrefix("0")
    return if (local.length == 10) "+90$local" else null
}

@Composable
private fun <T> Picker(label: String, placeholder: String, items: List<T>, selected: T?, title: (T) -> String,
                       onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    FieldLabel(label)
    Box {
        SecondaryButton(selected?.let(title) ?: placeholder, { open = true }, tint = Palette.ink)
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            items.forEach { item ->
                DropdownMenuItem(text = { Text(title(item)) }, onClick = {
                    open = false
                    onSelect(item)
                })
            }
        }
    }
}

/** MP27 · Phone order. Area is required by the backend, though the Figma form does not show it. */
@Composable
fun ManualOrderScreen(model: StoreModel, navigator: StaffNavigator) {
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var address by rememberSaveable { mutableStateOf("") }
    var areaId by rememberSaveable { mutableStateOf<String?>(null) }
    var productId by rememberSaveable { mutableStateOf<String?>(null) }
    var quantity by rememberSaveable { mutableStateOf(1) }
    var method by rememberSaveable { mutableStateOf("cash") }
    var note by rememberSaveable { mutableStateOf("") }
    // One id per form, so a double tap cannot create two orders.
    val requestId = rememberSaveable { UUID.randomUUID().toString() }
    var submitting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }

    val workspace = model.workspace
    val products = workspace?.products.orEmpty().filter { it.isForSale }
    val areas = workspace?.areas.orEmpty()
    val product = products.firstOrNull { it.id == productId }
    val area = areas.firstOrNull { it.id == areaId }
    val e164 = toE164(phone)
    val canSubmit = name.isNotBlank() && e164 != null && address.isNotBlank() && area != null &&
        product?.priceTry != null && quantity > 0 && !submitting

    BackColumn(navigator::pop) {
        PageTitle(stringResource(R.string.phone_order), stringResource(R.string.phone_order_subtitle))
        if (workspace?.isOpen == false || workspace?.isPaused == true) ErrorBanner(stringResource(R.string.error_store_closed))

        FieldLabel(stringResource(R.string.customer_name))
        PartnerTextField(name, { name = it }, stringResource(R.string.name_placeholder))
        FieldLabel(stringResource(R.string.phone))
        PartnerTextField(phone, { phone = it }, "05xx xxx xx xx",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), isError = phone.isNotEmpty() && e164 == null)
        FieldLabel(stringResource(R.string.delivery_address))
        PartnerTextField(address, { address = it }, stringResource(R.string.address_placeholder), singleLine = false, minLines = 2)
        Picker(stringResource(R.string.area), stringResource(R.string.choose_area), areas, area, { it.name }) { areaId = it.id }
        Picker(stringResource(R.string.product), stringResource(R.string.choose_product), products, product, {
            listOfNotNull(it.title, it.sizeText, Format.money(it.priceTry)).joinToString(" · ")
        }) { productId = it.id }

        FieldLabel(stringResource(R.string.quantity))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LinkButton("−", { if (quantity > 1) quantity-- })
            Text("$quantity", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            LinkButton("+", { if (quantity < 50) quantity++ })
        }
        FieldLabel(stringResource(R.string.payment_method))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = method == "cash", onClick = { method = "cash" },
                label = { Text(stringResource(R.string.payment_cash)) })
            FilterChip(selected = method == "cardOnDelivery", onClick = { method = "cardOnDelivery" },
                label = { Text(stringResource(R.string.payment_card_on_delivery)) })
        }
        FieldLabel(stringResource(R.string.note_optional))
        PartnerTextField(note, { note = it }, stringResource(R.string.note_for_courier), singleLine = false)

        product?.priceTry?.let { price ->
            Card {
                Row(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.total), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text(Format.money(price * quantity), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        error?.let { ErrorBanner(stringResource(it)) }
        PrimaryButton(stringResource(R.string.create_order), {
            val chosen = product ?: return@PrimaryButton
            val price = chosen.priceTry ?: return@PrimaryButton
            val phoneNumber = e164 ?: return@PrimaryButton
            val areaChoice = area ?: return@PrimaryButton
            submitting = true
            error = null
            scope.launch {
                try {
                    model.createManualOrder(ManualOrder(
                        name = name.trim(), phone = phoneNumber, address = address.trim(), areaId = areaChoice.id,
                        productId = chosen.id, price = price, quantity = quantity,
                        note = note.trim().ifEmpty { null }, requestId = requestId, method = method,
                    ))
                    navigator.pop()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    error = errorRes(e)
                    if ((e as? ApiException)?.code == "quote_changed") model.refresh()
                } finally {
                    submitting = false
                }
            }
        }, enabled = canSubmit, loading = submitting)
    }
}
