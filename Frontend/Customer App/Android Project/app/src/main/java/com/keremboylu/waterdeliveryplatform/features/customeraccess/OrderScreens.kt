package com.keremboylu.waterdeliveryplatform.features.customeraccess

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.keremboylu.waterdeliveryplatform.BuildConfig
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.keremboylu.waterdeliveryplatform.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.util.UUID

// Sepeti onayla → C07 / C08 → C09 → C5 → C0

@Composable
internal fun CheckoutFlow(
    service: OrderService, token: String, draft: OrderDraft, address: Place, storeWindow: String?,
    details: Map<String, String>, account: String?, maskedPhone: String?, needsProfile: Boolean,
    dismiss: () -> Unit, expired: () -> Unit, placed: (CustomerOrder) -> Unit
) {
    BindShopText()
    var step by remember { mutableIntStateOf(if (needsProfile) 0 else 2) }
    when (step) {
        0 -> Dialog(dismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            InfoPrompt(dismiss) { step = 1 }
        }
        1 -> ShopDialog(dismiss) { ProfileForm(account, maskedPhone, dismiss, service, token) { step = 2 } }
        else -> OrderCheckout(service, token, draft, address, dismiss, expired, storeWindow, details, account,
            maskedPhone, placed)
    }
}

/** C07 · Bilgi teyidi alt paneli. */
@Composable
private fun InfoPrompt(close: () -> Unit, next: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Grad.ink.copy(alpha = 0.48f))
        .clickable(remember { MutableInteractionSource() }, null, onClickLabel = s(R.string.shop_close), onClick = close),
        contentAlignment = Alignment.BottomCenter) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)).background(Color.White)
            .clickable(remember { MutableInteractionSource() }, null) {}
            .navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 12.dp)) {
            Box(Modifier.padding(top = 10.dp).size(39.dp, 4.dp).background(Grad.line, CircleShape).align(Alignment.CenterHorizontally))
            Row(Modifier.fillMaxWidth().padding(top = 11.dp), verticalAlignment = Alignment.Top) {
                Text(s(R.string.shop_delivery_info), Modifier.padding(top = 10.dp).height(29.dp).background(Grad.softBlue, RoundedCornerShape(9.dp))
                    .wrapContentHeight(Alignment.CenterVertically).padding(horizontal = 10.dp),
                    color = Grad.blue, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Grad.softBlue)
                    .clickable(onClickLabel = s(R.string.shop_close), onClick = close), contentAlignment = Alignment.Center) {
                    Text("×", color = Grad.blue, fontSize = 23.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Text(s(R.string.shop_one_step_left), Modifier.padding(top = 11.dp), color = Grad.ink, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text(s(R.string.shop_info_prompt_detail), Modifier.padding(top = 12.dp),
                color = Grad.muted, fontSize = 16.sp, lineHeight = 23.sp, fontWeight = FontWeight.Medium)
            GradPrimaryButton(s(R.string.shop_check_my_info), Modifier.padding(top = 24.dp), action = next)
        }
    }
}

/** C08 · Müşteri bilgileri. */
@Composable
private fun ProfileForm(account: String?, maskedPhone: String?, back: () -> Unit, service: OrderService? = null,
                        token: String = "", next: () -> Unit) {
    val context = LocalContext.current
    val store = remember { CustomerProfileStore(context, account) }
    var first by remember { mutableStateOf(store.name?.first.orEmpty()) }
    var last by remember { mutableStateOf(store.name?.second.orEmpty()) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(token) {
        if (service == null || token.isEmpty()) return@LaunchedEffect
        val name = try { service.profileName(token) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
        if (name != null && first.isEmpty() && last.isEmpty()) { first = name.first; last = name.second }
    }
    val firstFocus = remember { FocusRequester() }
    val lastFocus = remember { FocusRequester() }
    Column(Modifier.fillMaxSize().imePadding()) {
        GradNavBar(s(R.string.shop_customer_info), back)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Text(s(R.string.shop_check_your_info), Modifier.padding(top = 39.dp), fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Text(s(R.string.shop_profile_detail), Modifier.padding(top = 15.dp),
                color = Grad.muted, fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium)
            NameField(s(R.string.shop_first_name), s(R.string.shop_first_name_hint), first, { first = it }, firstFocus, Modifier.padding(top = 27.dp), ImeAction.Next) {
                lastFocus.requestFocus()
            }
            NameField(s(R.string.shop_last_name), s(R.string.shop_last_name_hint), last, { last = it }, lastFocus, Modifier.padding(top = 17.dp), ImeAction.Done) {}
            Column(Modifier.padding(top = 21.dp).fillMaxWidth().heightIn(min = 80.dp)
                .background(Grad.verifiedSurface, RoundedCornerShape(15.dp)).padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterVertically)) {
                Text(s(R.string.shop_verified_phone), color = Grad.verifiedText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(maskedPhone ?: "+90 5XX XXX XX XX", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
            error?.let { Text(it, Modifier.padding(top = 14.dp), color = Grad.closedText, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
        }
        GradPrimaryButton(s(R.string.shop_continue_to_payment), Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp), enabled = !saving) {
            when {
                first.isBlank() -> firstFocus.requestFocus()
                last.isBlank() -> lastFocus.requestFocus()
                // PATCH /auth/profile; the local copy only pre-fills the form next time.
                else -> scope.launch {
                    saving = true
                    error = null
                    try {
                        if (service != null && token.isNotEmpty()) service.updateProfile(token, first.trim(), last.trim())
                        store.save(first.trim(), last.trim())
                        next()
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { error = s(R.string.shop_profile_save_failed) }
                    finally { saving = false }
                }
            }
        }
    }
}

@Composable
private fun NameField(label: String, hint: String, value: String, change: (String) -> Unit, focus: FocusRequester,
                      modifier: Modifier, action: ImeAction, onAction: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        BasicTextField(value, { change(it.take(60)) },
            Modifier.fillMaxWidth().height(55.dp).focusRequester(focus).onFocusChanged { focused = it.isFocused }
                .gradCard(14.dp, if (focused) Grad.blue else Grad.line).padding(horizontal = 14.dp)
                .semantics { contentDescription = label },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = Grad.ink, fontSize = 16.sp, fontWeight = FontWeight.Medium),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = action),
            keyboardActions = KeyboardActions { onAction() },
            decorationBox = { input ->
                Box(Modifier.fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) Text(hint, color = Grad.muted, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    input()
                }
            })
    }
}

// C09 · Ödeme

@Composable
internal fun OrderCheckout(
    service: OrderService, token: String, draft: OrderDraft, address: Place,
    dismiss: () -> Unit, expired: () -> Unit, storeWindow: String? = null, details: Map<String, String> = emptyMap(),
    account: String? = null, maskedPhone: String? = null, placed: (CustomerOrder) -> Unit
) {
    BindShopText()
    val context = LocalContext.current
    var payment by remember { mutableStateOf(PaymentMethod.Cash) }
    var quote by remember { mutableStateOf<OrderQuote?>(null) }
    var order by remember { mutableStateOf<CustomerOrder?>(null) }
    var requestKey by remember { mutableStateOf<UUID?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var tracking by remember { mutableStateOf(false) }
    var agreed by remember { mutableStateOf(false) }
    var prefs by remember { mutableStateOf(DeliveryPreferences.load(context, account)) }
    var document by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val locked = busy || requestKey != null

    suspend fun loadQuote(keepError: Boolean = false) {
        if (busy) return
        busy = true
        if (!keepError) error = null
        try { quote = service.preview(token, draft.copy(payment = payment, note = prefs.note)) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { if ((e as? ApiFailure)?.status == 401) expired() else error = orderError(e) }
        finally { busy = false }
    }

    suspend fun submit(current: OrderQuote) {
        if (busy) return
        busy = true
        error = null
        val key = requestKey ?: UUID.randomUUID()
        requestKey = key
        try {
            val result = service.create(token, draft.copy(payment = payment, note = prefs.note), current.quoteId, key)
            requestKey = null
            order = result
            placed(result)
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            val failure = e as? ApiFailure
            when {
                failure?.status == 401 -> expired()
                failure != null && failure.status in setOf(400, 403, 404, 409, 422) -> {
                    requestKey = null
                    error = orderError(failure)
                    if (failure.code == "quote_changed") {
                        quote = null
                        busy = false
                        loadQuote(keepError = true)
                    } else if (failure.code == "idempotency_conflict") {
                        quote = null
                    }
                }
                else -> error = s(R.string.shop_order_result_unknown)
            }
        } finally { busy = false }
    }

    LaunchedEffect(draft, payment) { quote = null; loadQuote() }
    ShopDialog(if (locked) null else dismiss) {
        val current = order
        when {
            current != null && current.needsPayment && !tracking -> Column(Modifier.fillMaxSize()) {
                GradNavBar(s(R.string.shop_online_payment))
                SandboxPayment(service, token, current, expired) { order = it; tracking = true }
            }
            current != null && tracking -> OrderDetail(service, token, current, expired, reorder = null,
                backTitle = s(R.string.shop_home_page), back = dismiss)
            current != null -> OrderPlaced(current, service, token) { tracking = true }
            else -> Column(Modifier.fillMaxSize()) {
                GradNavBar(s(R.string.shop_payment), dismiss.takeIf { !locked })
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
                    .padding(top = 18.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    CheckoutCard {
                        Row(verticalAlignment = Alignment.Bottom) {
                            CardTitle(s(R.string.shop_delivery_address), Modifier.weight(1f))
                            maskedPhone?.let { Text(it, fontSize = 12.sp, color = Grad.muted, fontWeight = FontWeight.Medium) }
                        }
                        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            AddressMapThumb(address)
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(address.name + " · " + address.area.substringBefore(",").ifBlank { address.street },
                                    fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
                                Text(listOf(address.street, address.details).filter { it.isNotBlank() }.joinToString(", "),
                                    fontSize = 13.sp, color = Grad.muted, fontWeight = FontWeight.Medium, lineHeight = 17.sp)
                                address.area.substringAfter(",", "").trim().takeIf { it.isNotBlank() }?.let {
                                    Text(it, fontSize = 13.sp, color = Grad.muted, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                    }
                    CheckoutCard {
                        CardTitle(s(R.string.shop_order_summary))
                        val preview = quote
                        when {
                            preview != null -> {
                                Text(listOfNotNull(preview.storeName, storeWindow?.takeIf { it.isNotBlank() }).joinToString(" · "),
                                    Modifier.padding(top = 4.dp), fontSize = 13.sp, color = Grad.muted, fontWeight = FontWeight.Medium)
                                Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    preview.items.forEach { item ->
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                            Box(Modifier.size(38.dp, 57.dp).background(Grad.softBlue, RoundedCornerShape(8.dp)),
                                                contentAlignment = Alignment.Center) {
                                                ProductPicture(service, token, item.productId, lineArt(item.name),
                                                    Modifier.size(27.dp, 49.dp))
                                            }
                                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                                Text("${item.quantity} × " + item.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                                Text(details[item.productId.toString().lowercase()] ?: item.brand, fontSize = 12.sp,
                                                    color = Grad.muted, fontWeight = FontWeight.Medium)
                                            }
                                        }
                                    }
                                }
                                HorizontalDivider(Modifier.padding(top = 14.dp), color = Grad.line)
                                Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    TotalRow(s(R.string.shop_subtotal), orderMoney(preview.subtotal))
                                    if (preview.deposit > BigDecimal.ZERO) TotalRow(s(R.string.shop_deposit), orderMoney(preview.deposit))
                                    TotalRow(s(R.string.shop_delivery), if (ShopMock.deliveryIsFree) s(R.string.shop_free) else "—")
                                }
                            }
                            busy -> Box(Modifier.fillMaxWidth().padding(vertical = 20.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = Grad.blue)
                            }
                            else -> Text(s(R.string.shop_summary_failed), Modifier.padding(top = 6.dp), fontSize = 13.sp,
                                color = Grad.muted, fontWeight = FontWeight.Medium)
                        }
                    }
                    CheckoutCard {
                        CardTitle(s(R.string.shop_payment_method))
                        Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            PaymentMethod.entries.forEach { method ->
                                val chosen = payment == method
                                Row(Modifier.fillMaxWidth().heightIn(min = 45.dp)
                                    .gradCard(10.dp, if (chosen) Grad.blue else Grad.line, if (chosen) Grad.selectedSurface else Grad.surface)
                                    .semantics { selected = chosen }
                                    .clickable(enabled = !locked, role = Role.RadioButton) { payment = method }
                                    .padding(horizontal = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(method.title, Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    if (chosen) Text("✓", color = Grad.blue, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        if (payment == PaymentMethod.Online) Text(s(R.string.shop_test_payment_detail),
                            Modifier.padding(top = 8.dp), fontSize = 12.sp, color = Grad.muted, fontWeight = FontWeight.Medium)
                    }
                    CheckoutCard {
                        CardTitle(s(R.string.shop_delivery_preferences))
                        Preference(s(R.string.shop_leave_at_door), s(R.string.shop_leave_at_door_detail), prefs.leaveAtDoor, Modifier.padding(top = 14.dp)) {
                            prefs = prefs.copy(leaveAtDoor = it); prefs.save(context, account)
                        }
                        HorizontalDivider(Modifier.padding(vertical = 9.dp), color = Grad.line)
                        Preference(s(R.string.shop_no_bell), s(R.string.shop_no_bell_detail), prefs.noBell) {
                            prefs = prefs.copy(noBell = it); prefs.save(context, account)
                        }
                    }
                    CheckoutCard {
                        CardTitle(s(R.string.shop_order_documents))
                        listOf(s(R.string.shop_preliminary_form), s(R.string.shop_distance_contract)).forEachIndexed { index, title ->
                            Text(title, Modifier.padding(top = if (index == 0) 8.dp else 0.dp).heightIn(min = 30.dp)
                                .clickable(role = Role.Button) { document = title }.wrapContentHeight(Alignment.CenterVertically),
                                color = Grad.blue, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Text(s(R.string.shop_documents_draft), Modifier.padding(top = 2.dp), fontSize = 12.sp,
                            color = Grad.muted, fontWeight = FontWeight.Medium)
                    }
                    error?.let { Text(it, color = Grad.closedText, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
                }
                Column(Modifier.fillMaxWidth().background(Color.White).padding(start = 20.dp, end = 20.dp, bottom = 6.dp)) {
                    HorizontalDivider(color = Grad.line)
                    Row(Modifier.padding(top = 6.dp).heightIn(min = 44.dp).fillMaxWidth()
                        .semantics(mergeDescendants = true) { selected = agreed }
                        .clickable(role = Role.Checkbox) { agreed = !agreed },
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                        GradCheckbox(agreed, 23.dp, 6.dp, Grad.blue)
                        Text(s(R.string.shop_documents_consent), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.width(100.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(s(R.string.shop_total), fontSize = 12.sp, color = Grad.muted, fontWeight = FontWeight.Medium)
                            Text(quote?.let { orderMoney(it.total) } ?: "—", fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                        val preview = quote
                        when {
                            busy -> Box(Modifier.weight(1f).height(54.dp).background(Grad.softBlue, RoundedCornerShape(14.dp)),
                                contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp), color = Grad.blue) }
                            preview == null -> GradPrimaryButton(s(R.string.shop_refresh_preview), Modifier.weight(1f)) {
                                scope.launch { loadQuote() }
                            }
                            else -> GradPrimaryButton(if (requestKey == null) s(R.string.shop_place_order) else s(R.string.shop_retry_confirmation),
                                Modifier.weight(1f), enabled = agreed) { scope.launch { submit(preview) } }
                        }
                    }
                }
            }
        }
    }
    document?.let { title ->
        ShopDialog({ document = null }) {
            Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                GradTextBack(s(R.string.shop_back)) { document = null }
                Text(title, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                // MOCK: Sözleşme metinleri backend'den gelmiyor.
                Text(s(R.string.shop_document_missing), fontSize = 15.sp, color = Grad.muted, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun CheckoutCard(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().gradCard().padding(start = 15.dp, end = 15.dp, top = 13.dp, bottom = 17.dp), content = content)
}

@Composable
private fun CardTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.semantics { heading() }, fontSize = 19.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun TotalRow(title: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(title, Modifier.weight(1f), fontSize = 14.sp, color = Grad.muted, fontWeight = FontWeight.Medium)
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun Preference(title: String, detail: String, checked: Boolean, modifier: Modifier = Modifier, change: (Boolean) -> Unit) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(detail, fontSize = 12.sp, color = Grad.muted, fontWeight = FontWeight.Medium)
        }
        GradSwitch(checked, title, change)
    }
}

// C5 · Siparişin alındı

@Composable
private fun OrderPlaced(order: CustomerOrder, service: OrderService? = null, token: String = "", track: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Text(order.storeName + "   /   #${order.number}", Modifier.padding(top = 14.dp), color = Grad.blue,
                fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(s(R.string.shop_order_received_title), Modifier.padding(top = 18.dp).semantics { heading() }, fontSize = 29.sp, fontWeight = FontWeight.Bold)
            Box(Modifier.padding(top = 2.dp).fillMaxWidth().height(232.dp), contentAlignment = Alignment.Center) {
                ProductPicture(service, token, order.items.firstOrNull()?.productId,
                    lineArt(order.items.firstOrNull()?.name.orEmpty()), Modifier.fillMaxWidth().height(188.dp))
            }
            StatusPill(order.status, Modifier.padding(top = 30.dp))
            Text(s(R.string.shop_order_received_detail, order.storeName), Modifier.padding(top = 24.dp),
                fontSize = 18.sp, lineHeight = 24.sp, color = Grad.muted, fontWeight = FontWeight.Medium)
            Column(Modifier.padding(top = 40.dp).fillMaxWidth().heightIn(min = 78.dp).gradCard().padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
                Text(order.items.joinToString(", ") { "${it.quantity} × " + it.name }, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(listOf(order.addressArea, orderMoney(order.total), orderTime(order.createdAt)).joinToString("   ·   "),
                    fontSize = 13.sp, color = Grad.muted, fontWeight = FontWeight.Medium)
            }
        }
        GradPrimaryButton(s(R.string.shop_track_order), Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp), action = track)
    }
}

/** Sipariş adresinden kısa bölge adı ("Karakol"). */
private val CustomerOrder.addressArea get() = addressText.split(",").getOrNull(1)?.trim()?.ifBlank { null } ?: addressName

@Composable
private fun StatusPill(status: String, modifier: Modifier = Modifier) {
    val failed = status in setOf("cancelled", "rejected", "deliveryFailed")
    val done = status == "delivered"
    Text(orderStatus(status), modifier.height(28.dp)
        .background(if (failed) Grad.closedSurface else if (done) Grad.verifiedSurface else Grad.pendingSurface, CircleShape)
        .wrapContentHeight(Alignment.CenterVertically).padding(horizontal = 11.dp),
        color = if (failed) Grad.closedText else if (done) Grad.verifiedText else Grad.pendingText,
        fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
}

// C7 · Siparişlerim

@Composable
internal fun CustomerOrders(
    service: OrderService, token: String, address: String, expired: () -> Unit,
    reorder: (CustomerOrder) -> Unit
) {
    BindShopText()
    var list by remember { mutableStateOf<List<CustomerOrder>>(emptyList()) }
    var next by remember { mutableStateOf<Long?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<CustomerOrder?>(null) }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    suspend fun load(before: Long? = null) {
        if (loading) return
        loading = true
        error = null
        try {
            val page = service.history(token, before)
            list = if (before == null) page.items else (list + page.items).distinctBy { it.id }
            next = page.nextBefore
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { if ((e as? ApiFailure)?.status == 401) expired() else error = orderError(e) }
        finally { loading = false }
    }

    LaunchedEffect(token) { load() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 20.dp)) {
        Text(address, Modifier.padding(top = 14.dp), fontSize = 15.sp, color = Grad.blue, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(s(R.string.shop_tab_orders), Modifier.padding(top = 18.dp).semantics { heading() }, fontSize = 29.sp, fontWeight = FontWeight.Bold)
        val newestFirst = list.sortedByDescending { it.number }
        val today = newestFirst.filterNot { it.isFinished }
        val past = newestFirst.filter { it.isFinished }
        listOf(Triple(s(R.string.shop_active_orders_title), today, s(R.string.shop_no_active_orders)), Triple(s(R.string.shop_past_orders), past, s(R.string.shop_no_orders)))
            .forEachIndexed { index, (title, orders, empty) ->
                Column(Modifier.padding(top = if (index == 0) 32.dp else 34.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(title, Modifier.padding(bottom = 8.dp).semantics { heading() }, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    if (orders.isEmpty() && !loading && error == null) Text(empty, fontSize = 14.sp, color = Grad.muted,
                        fontWeight = FontWeight.Medium)
                    orders.forEach { order -> OrderHistoryRow(order) { selected = order } }
                }
            }
        error?.let { message ->
            Text(message, Modifier.padding(top = 16.dp), color = Grad.closedText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            TextButton({ scope.launch { load(next) } }) { Text(s(R.string.shop_try_again), color = Grad.blue, fontWeight = FontWeight.SemiBold) }
        }
        if (error == null && next != null) TextButton({ scope.launch { load(next) } }, Modifier.padding(top = 8.dp), enabled = !loading) {
            Text(s(R.string.shop_show_more), color = Grad.blue, fontWeight = FontWeight.SemiBold)
        }
        if (loading) Box(Modifier.fillMaxWidth().padding(top = 16.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Grad.blue)
        }
        newestFirst.firstOrNull()?.let { first ->
            GradPrimaryButton(s(R.string.shop_order_again), Modifier.padding(top = 42.dp)) { reorder(first) }
        }
    }
    selected?.let { order ->
        val close = { selected = null; scope.launch { load() }; Unit }
        ShopDialog(close) {
            OrderDetail(service, token, order, expired, reorder = {
                selected = null
                reorder(it)
            }, backTitle = s(R.string.shop_back), back = close)
        }
    }
}

@Composable
private fun OrderHistoryRow(order: CustomerOrder, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 78.dp).gradCard().clickable(onClick = open)
        .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).background(Grad.repeatSurface, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
            Text(order.storeName.take(1), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Grad.blue)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(order.storeName + "   ·   #${order.number}", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            val today = orderIsToday(order.createdAt)
            val middle = if (today || !order.isFinished) orderStatus(order.status)
                else if (order.items.size == 1) orderLineShort(order.items[0])
                else s(R.string.shop_item_count, order.items.sumOf { it.quantity })
            Text(listOf(if (today) orderTime(order.createdAt) else orderDay(order.createdAt), middle, orderMoney(order.total))
                .joinToString("   ·   "), fontSize = 13.sp, color = Grad.muted, fontWeight = FontWeight.Medium, maxLines = 1)
            if (order.needsPayment) Text(s(R.string.payment_status_pending), fontSize = 13.sp, color = Grad.pendingText, fontWeight = FontWeight.Bold)
        }
        Text("›", fontSize = 24.sp, color = Grad.muted, fontWeight = FontWeight.Medium)
    }
}

// C0 · Sipariş takibi

@Composable
private fun OrderDetail(service: OrderService, token: String, initial: CustomerOrder, expired: () -> Unit,
                        reorder: ((CustomerOrder) -> Unit)?, backTitle: String = s(R.string.shop_back), back: (() -> Unit)? = null) {
    BindShopText()
    var order by remember(initial.id) { mutableStateOf(initial) }
    var busy by remember { mutableStateOf(false) }
    var confirmCancel by remember { mutableStateOf(false) }
    var paying by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    suspend fun refresh(cancel: Boolean = false) {
        if (busy || token.isEmpty()) return
        busy = true
        error = null
        try { order = if (cancel) service.cancel(token, order.id) else service.order(token, order.id) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            if ((e as? ApiFailure)?.status == 401) expired()
            else {
                error = orderError(e)
                if (cancel) try { order = service.order(token, order.id) }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { /* Keep the last confirmed state. */ }
            }
        }
        finally { busy = false }
    }

    LaunchedEffect(initial.id) {
        refresh()
        while (!order.isFinished && token.isNotEmpty()) {
            delay(20_000)
            if (!order.isFinished) refresh()
        }
    }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            if (back != null) Box(Modifier.padding(top = 2.dp)) { GradTextBack(backTitle, action = back) }
            Text(s(R.string.shop_order_tracking), Modifier.padding(top = 4.dp).semantics { heading() }, fontSize = 29.sp, fontWeight = FontWeight.Bold)
            Text(order.storeName + "   /   #${order.number}", Modifier.padding(top = 11.dp), color = Grad.blue,
                fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Row(Modifier.padding(horizontal = 16.dp).heightIn(min = 160.dp)) {
                Column(Modifier.weight(1f).padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
                    Text(orderStatus(order.status), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(s(R.string.shop_received_at, TurkishSuffix.locative(orderTime(order.createdAt))), fontSize = 15.sp, color = Grad.muted,
                        fontWeight = FontWeight.Medium)
                }
                Image(painterResource(R.drawable.order_truck), null, Modifier.padding(top = 38.dp).size(158.dp, 105.dp),
                    contentScale = ContentScale.Fit)
            }
            if (order.needsPayment) Column(Modifier.padding(top = 8.dp).fillMaxWidth()
                .background(Grad.pendingSurface, RoundedCornerShape(14.dp)).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(s(R.string.payment_status_pending), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Grad.pendingText)
                Text(s(R.string.shop_payment_needed_detail), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                GradPrimaryButton(s(R.string.shop_complete_payment), height = 46.dp) { paying = true }
            }
            Timeline(order, Modifier.padding(horizontal = 20.dp).padding(top = 25.dp))
            Column(Modifier.padding(horizontal = 18.dp).padding(top = 36.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text(order.addressName + "  ·  " + order.addressArea, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(order.items.joinToString(", ") { "${it.quantity} × " + it.name } + "   ·   " + orderMoney(order.total),
                    fontSize = 13.sp, color = Grad.muted, fontWeight = FontWeight.Medium)
            }
            error?.let { Text(it, Modifier.padding(top = 16.dp), color = Grad.closedText, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
            if (order.status == "pending") Text(s(R.string.shop_cancel_order), Modifier.padding(top = 12.dp).heightIn(min = 44.dp)
                .clickable(enabled = !busy, role = Role.Button) { confirmCancel = true }.wrapContentHeight(Alignment.CenterVertically),
                color = Grad.closedText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            if (reorder != null) Text(s(R.string.shop_reorder), Modifier.heightIn(min = 44.dp)
                .clickable(enabled = !busy, role = Role.Button) { reorder(order) }.wrapContentHeight(Alignment.CenterVertically),
                color = Grad.blue, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
        GradPrimaryButton(s(R.string.shop_refresh_status), Modifier.padding(horizontal = 20.dp, vertical = 8.dp), enabled = !busy) {
            scope.launch { refresh() }
        }
    }
    if (confirmCancel) AlertDialog(
        onDismissRequest = { confirmCancel = false }, title = { Text(s(R.string.shop_cancel_order_question)) },
        confirmButton = { TextButton({ confirmCancel = false; scope.launch { refresh(cancel = true) } }) {
            Text(s(R.string.shop_cancel_order), color = Grad.closedText)
        } },
        dismissButton = { TextButton({ confirmCancel = false }) { Text(s(R.string.shop_cancel)) } }
    )
    if (paying) ShopDialog({ paying = false }) {
        Column(Modifier.fillMaxSize()) {
            GradNavBar(s(R.string.shop_online_payment)) { paying = false }
            SandboxPayment(service, token, order, expired) { order = it; paying = false }
        }
    }
}

private data class TrackStep(val title: String, val time: String?, val done: Boolean, val failed: Boolean = false, val note: String? = null)

private fun steps(order: CustomerOrder): List<TrackStep> {
    val groups = listOf(s(R.string.shop_step_received) to setOf("pending"), s(R.string.order_status_preparing) to setOf("confirmed", "preparing"),
        s(R.string.shop_step_on_the_way) to setOf("outForDelivery"), s(R.string.order_status_delivered) to setOf("delivered"))
    fun time(statuses: Set<String>) = order.events.lastOrNull { it.status in statuses }?.let { orderTime(it.at) }
    val rank = mapOf("pending" to 0, "confirmed" to 1, "preparing" to 1, "outForDelivery" to 2, "delivered" to 3)
    val reached = order.events.mapNotNull { rank[it.status] }.maxOrNull() ?: rank[order.status] ?: 0
    var result = groups.mapIndexed { index, (title, statuses) ->
        TrackStep(title, if (index == 0) time(statuses) ?: orderTime(order.createdAt) else time(statuses), index <= reached)
    }
    if (order.status in setOf("cancelled", "rejected", "deliveryFailed")) {
        val event = order.events.lastOrNull { it.status == order.status }
        result = result.take(reached + 1) + TrackStep(orderStatus(order.status), event?.let { orderTime(it.at) }, true, true,
            listOfNotNull(orderReason(event?.reason), event?.note).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { null })
    }
    return result
}

@Composable
private fun Timeline(order: CustomerOrder, modifier: Modifier) {
    val steps = steps(order)
    Column(modifier) {
        steps.forEachIndexed { index, step ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).semantics(mergeDescendants = true) {},
                horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(18.dp).background(
                        if (step.failed) Grad.closedText else if (step.done) Grad.timelineDone else Grad.line, CircleShape))
                    if (index < steps.lastIndex) Box(Modifier.width(2.dp).weight(1f).heightIn(min = 38.dp).background(Grad.line))
                }
                Column(Modifier.weight(1f).offset(y = (-2).dp).padding(bottom = if (index < steps.lastIndex) 0.dp else 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row {
                        Text(step.title, Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                            color = if (step.failed) Grad.closedText else if (step.done) Grad.ink else Grad.muted)
                        Text(step.time ?: "—", Modifier.width(56.dp), fontSize = 14.sp, color = Grad.muted, fontWeight = FontWeight.Medium)
                    }
                    step.note?.let { Text(it, fontSize = 13.sp, color = Grad.muted, fontWeight = FontWeight.Medium) }
                }
            }
        }
    }
}

/** Sandbox payment step. It never asks for or sends card data. */
@Composable
private fun SandboxPayment(service: OrderService, token: String, initial: CustomerOrder, expired: () -> Unit,
                           finished: (CustomerOrder) -> Unit) {
    var order by remember(initial.id) { mutableStateOf(initial) }
    var busy by remember { mutableStateOf(false) }
    var declined by remember { mutableStateOf(false) }
    var confirmCancel by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    suspend fun run(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        try { block() }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            val failure = e as? ApiFailure
            when {
                failure?.status == 401 -> expired()
                failure?.code == "payment_not_pending" -> runCatching { service.order(token, order.id) }
                    .onSuccess { order = it; finished(it) }.onFailure { error = orderError(failure) }
                else -> error = orderError(e)
            }
        } finally { busy = false }
    }

    fun pay(approve: Boolean) = scope.launch {
        run {
            when (val result = service.sandboxPayment(token, order.id, approve)) {
                is SandboxResult.Paid -> { order = result.order; finished(result.order) }
                is SandboxResult.Declined -> { declined = true; result.order?.let { order = it } }
            }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(order.storeName + "   /   #${order.number}", color = Grad.blue, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text(s(R.string.shop_online_payment), fontSize = 29.sp, fontWeight = FontWeight.Bold)
        Text(s(R.string.shop_test_payment_short), Modifier.fillMaxWidth().background(Grad.softBlue, RoundedCornerShape(12.dp))
            .padding(12.dp), color = Grad.blue, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Column(Modifier.fillMaxWidth().gradCard().padding(15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TotalRow(s(R.string.shop_amount), orderMoney(order.total))
            paymentStatus(order.paymentStatus)?.let { TotalRow(s(R.string.shop_payment_status), it) }
        }
        if (declined) Text(s(R.string.shop_payment_declined_detail), color = Grad.closedText,
            fontSize = 14.sp, fontWeight = FontWeight.Medium)
        error?.let { Text(it, color = Grad.closedText, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
        if (busy) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Grad.blue) }
        GradPrimaryButton(s(R.string.shop_approve_payment), enabled = !busy) { pay(true) }
        Box(Modifier.fillMaxWidth().heightIn(min = 54.dp).clip(RoundedCornerShape(14.dp)).background(Grad.softBlue)
            .clickable(enabled = !busy, role = Role.Button) { pay(false) }, contentAlignment = Alignment.Center) {
            Text(s(R.string.shop_try_declined_payment), color = Grad.blue, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
        if (declined || order.paymentStatus == "failed") Text(s(R.string.shop_cancel_order), Modifier.fillMaxWidth().heightIn(min = 44.dp)
            .clickable(enabled = !busy, role = Role.Button) { confirmCancel = true }.wrapContentSize(Alignment.Center),
            color = Grad.closedText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
    if (confirmCancel) AlertDialog(
        onDismissRequest = { confirmCancel = false }, title = { Text(s(R.string.shop_cancel_order_question)) },
        confirmButton = { TextButton({
            confirmCancel = false
            scope.launch { run { service.cancel(token, order.id).also { order = it; finished(it) } } }
        }) { Text(s(R.string.shop_cancel_order), color = Grad.closedText) } },
        dismissButton = { TextButton({ confirmCancel = false }) { Text(s(R.string.shop_cancel)) } }
    )
}

/** Tam ekran beyaz panel (iOS fullScreenCover karşılığı). */
@Composable
internal fun ShopDialog(dismiss: (() -> Unit)?, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = { dismiss?.invoke() },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = dismiss != null,
            dismissOnClickOutside = false)) {
        Surface(Modifier.fillMaxSize().systemBarsPadding(), color = Color.White, contentColor = Grad.ink) {
            CompositionLocalProvider(LocalContentColor provides Grad.ink) { content() }
        }
    }
}

// Önizlemeler (yerel, sentetik veri)

private fun previewOrder(number: Long, status: String, daysAgo: Long) = CustomerOrder(
    UUID(0, number), number, "Mey Su", status,
    java.time.OffsetDateTime.now().minusDays(daysAgo).toString(), "Ev", "Karakol sokak, Karakol, Gazimağusa",
    listOf(OrderLine(UUID(0, 9), "19 L damacana", "Mey Su", 1, BigDecimal(100), BigDecimal(100))),
    listOf(CustomerOrder.Event("pending", java.time.OffsetDateTime.now().minusDays(daysAgo).toString())),
    BigDecimal(100), BigDecimal.ZERO, BigDecimal(100), "cash", "unpaid")

private object PreviewOrders : OrderService {
    val items = listOf(previewOrder(105, "delivered", 0), previewOrder(92, "delivered", 8), previewOrder(84, "delivered", 12))
    override suspend fun preview(token: String, draft: OrderDraft) = error("preview")
    override suspend fun create(token: String, draft: OrderDraft, quoteId: String, key: UUID) = error("preview")
    override suspend fun history(token: String, before: Long?) = OrderPage(items, null)
    override suspend fun latest(token: String) = items.first()
    override suspend fun order(token: String, id: UUID) = items.first { it.id == id }
    override suspend fun reorder(token: String, id: UUID, addressId: UUID) = error("preview")
    override suspend fun cancel(token: String, id: UUID) = error("preview")
}

@Preview(name = "C7 · Siparişlerim", widthDp = 393, heightDp = 852, showBackground = true)
@Composable
private fun OrdersPreview() = CustomerOrders(PreviewOrders, "", "Ev   ·   Karakol", {}) {}

@Preview(name = "C0 · Sipariş takibi", widthDp = 393, heightDp = 852, showBackground = true)
@Composable
private fun TrackingPreview() = OrderDetail(PreviewOrders, "", previewOrder(105, "pending", 0), {}, null, "Ana sayfa") {}

@Preview(name = "C5 · Siparişin alındı", widthDp = 393, heightDp = 852, showBackground = true)
@Composable
private fun PlacedPreview() = OrderPlaced(previewOrder(105, "pending", 0)) {}

@Preview(name = "C07 · Bilgi teyidi", widthDp = 393, heightDp = 852)
@Composable
private fun InfoPreview() = InfoPrompt({}) {}

@Preview(name = "C08 · Müşteri bilgileri", widthDp = 393, heightDp = 852, showBackground = true)
@Composable
private fun ProfilePreview() = ProfileForm(null, "+90 5XX ••• •• XX", {}) {}

private val pictureCache = android.util.LruCache<UUID, androidx.compose.ui.graphics.ImageBitmap>(40)

/** Sipariş satırı görseli: `GET /products/{id}/image`, yoksa yerel çizim. */
@Composable
internal fun ProductPicture(service: OrderService?, token: String, id: UUID?, fallback: Int, modifier: Modifier) {
    var image by remember(id) { mutableStateOf(id?.let { pictureCache.get(it) }) }
    LaunchedEffect(id, token) {
        if (image != null || id == null || service == null || token.isEmpty()) return@LaunchedEffect
        val bytes = try { service.productImage(token, id) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
        val bitmap = bytes?.let { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size) } ?: return@LaunchedEffect
        val loaded = bitmap.asImageBitmap()
        pictureCache.put(id, loaded)
        image = loaded
    }
    val shown = image
    if (shown != null) Image(shown, null, modifier, contentScale = ContentScale.Fit)
    else Image(painterResource(fallback), null, modifier, contentScale = ContentScale.Fit)
}

/** Teslimat adresinin gerçek Google haritası (lite mode). Koordinat veya anahtar yoksa çizim gösterilir. */
@Composable
private fun AddressMapThumb(address: Place) {
    val modifier = Modifier.size(77.dp).clip(RoundedCornerShape(11.dp)).background(Grad.softBlue)
    val lat = address.lat
    val lon = address.lon
    if (lat == null || lon == null || !BuildConfig.HAS_MAPS_KEY || LocalInspectionMode.current) {
        Image(painterResource(R.drawable.address_map), null, modifier, contentScale = ContentScale.Crop)
        return
    }
    val target = com.google.android.gms.maps.model.LatLng(lat, lon)
    val camera = com.google.maps.android.compose.rememberCameraPositionState {
        position = com.google.android.gms.maps.model.CameraPosition.fromLatLngZoom(target, 15f)
    }
    com.google.maps.android.compose.GoogleMap(modifier.semantics { contentDescription = s(R.string.shop_address_map) },
        cameraPositionState = camera,
        googleMapOptionsFactory = { com.google.android.gms.maps.GoogleMapOptions().liteMode(true) },
        uiSettings = com.google.maps.android.compose.MapUiSettings(mapToolbarEnabled = false, zoomControlsEnabled = false,
            scrollGesturesEnabled = false, zoomGesturesEnabled = false)) {
        com.google.maps.android.compose.Marker(state = com.google.maps.android.compose.rememberUpdatedMarkerState(position = target))
    }
}
