package com.keremboylu.waterdeliveryplatform.features.customeraccess

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.keremboylu.waterdeliveryplatform.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.util.Locale
import java.util.UUID

@Composable
internal fun StoreBrowser(api: CustomerApi, token: String, modifier: Modifier, maskedPhone: String? = null,
                          signOut: () -> Unit) {
    BindShopText()
    var places by remember { mutableStateOf<List<Place>?>(null) }
    var accountId by remember { mutableStateOf<UUID?>(null) }
    var selected by remember { mutableStateOf<Destination?>(null) }
    var adding by remember { mutableStateOf(false) }
    var unconfirmed by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }

    LaunchedEffect(retry) {
        if (places != null) return@LaunchedEffect
        failed = false
        try {
            val session = api.session(token)
            accountId = session.accountId
            val result = session.places
            places = result
            selected = result.firstOrNull()?.let { Destination.Saved(it) }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            if ((e as? ApiFailure)?.status == 401) signOut() else failed = true
        }
    }

    val context = LocalContext.current
    val cart = remember(accountId) { CustomerCart(context, accountId) }
    val destination = selected
    if (places != null && (destination == null || adding)) {
        DeliveryFlow(api, token, modifier, adding, (destination as? Destination.Nearby)?.point,
            cancel = { adding = false }, signOut = signOut, finish = { choice, missingDetails ->
                if (choice is Destination.Saved) places = places.orEmpty() + choice.place
                selected = choice
                unconfirmed = missingDetails
                adding = false
            })
        return
    }
    if (unconfirmed) {
        AlertDialog(onDismissRequest = { unconfirmed = false },
            title = { Text(stringResource(R.string.saved_title)) },
            text = { Text(stringResource(R.string.details_unconfirmed)) },
            confirmButton = { TextButton({ unconfirmed = false }) { Text(stringResource(android.R.string.ok)) } })
    }
    when {
        failed -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Retry { retry++ } }
        destination == null -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        else -> key(destination) {
            Shop(api, token, modifier, destination, places.orEmpty(), { selected = Destination.Saved(it) },
                { adding = true }, signOut, cart, accountId?.toString(), maskedPhone)
        }
    }
}

private enum class Tab(private val titleRes: Int, val icon: Int) {
    Home(R.string.shop_tab_home, R.drawable.shop_home), Cart(R.string.shop_tab_cart, R.drawable.shop_cart),
    Orders(R.string.shop_tab_orders, R.drawable.shop_orders), Account(R.string.shop_tab_account, R.drawable.shop_account);
    val title get() = s(titleRes)
}

private val tr = Locale.forLanguageTag("tr-TR")
private fun BigDecimal.tl() = orderMoney(this)

/** "Karakol" gibi kısa bölge adı; yoksa adres etiketi. */
private fun Destination.area(fallback: String) =
    (this as? Destination.Saved)?.place?.area?.substringBefore(",")?.trim()?.ifBlank { null } ?: fallback

@Composable
private fun Shop(api: CustomerApi, token: String, modifier: Modifier, destination: Destination, places: List<Place>,
                 select: (Place) -> Unit, addAddress: () -> Unit, signOut: () -> Unit, cart: CustomerCart,
                 account: String?, maskedPhone: String?, sample: List<Catalog>? = null,
                 initialTab: Tab = Tab.Home, initialStore: Branch? = null) {
    BindShopText()
    var tab by remember { mutableStateOf(initialTab) }
    var branch by remember { mutableStateOf(initialStore) }
    var settings by remember { mutableStateOf(false) }
    var replacement by remember { mutableStateOf<CartLine?>(null) }
    var choice by remember { mutableStateOf<Pair<Branch, Product>?>(null) }

    fun add(store: Branch, item: Product) {
        if (!store.open || !item.available) return
        val current = cart.lines
        val line = CartLine(store, item)
        if (current.isNotEmpty() && current.first().store.id != store.id) {
            replacement = line
            return
        }
        cart.replace(
            if (current.any { it.item.id == item.id }) current.map {
                if (it.item.id == item.id) line.copy(count = it.count + 1) else it
            } else current + line
        )
    }

    replacement?.let { line ->
        AlertDialog(
            onDismissRequest = { replacement = null },
            title = { Text(s(R.string.shop_replace_cart_title)) },
            text = { Text(s(R.string.shop_replace_cart_message)) },
            confirmButton = {
                TextButton({ cart.replace(listOf(line)); replacement = null }) { Text(s(R.string.shop_replace_cart)) }
            },
            dismissButton = { TextButton({ replacement = null }) { Text(s(R.string.shop_cancel)) } }
        )
    }

    val address = (destination as? Destination.Saved)?.place?.label ?: stringResource(R.string.nearby)
    val catalogs = remember { mutableStateMapOf<UUID, Catalog>().apply { sample?.forEach { put(it.store.id, it) } } }
    var stores by remember { mutableStateOf(sample?.map { it.store }) }
    var retry by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var searchFailed by remember { mutableStateOf(false) }
    val orderService = api as? OrderService
    val scope = rememberCoroutineScope()
    val savedPlace = (destination as? Destination.Saved)?.place
    var checkout by remember { mutableStateOf<OrderDraft?>(null) }
    var latest by remember { mutableStateOf<CustomerOrder?>(null) }
    var orderMessage by remember { mutableStateOf<String?>(null) }
    var repeating by remember { mutableStateOf(false) }
    var repeatLines by remember { mutableStateOf<List<CartLine>?>(null) }
    val context = LocalContext.current

    fun startCheckout() {
        if (savedPlace == null) {
            addAddress()
            return
        }
        val lines = cart.lines
        val store = lines.firstOrNull()?.store ?: return
        val items = lines.mapNotNull { line ->
            val id = runCatching { UUID.fromString(line.item.id) }.getOrNull()
            if (id == null || line.count !in 1..999) null else OrderDraft.Line(id, line.count)
        }
        if (items.size != lines.size || items.size > 50) {
            orderMessage = s(R.string.order_error_invalid_order)
            return
        }
        checkout = OrderDraft(store.id, savedPlace.id, items)
    }

    fun reorder(order: CustomerOrder) {
        if (orderService == null || repeating) return
        if (savedPlace == null) {
            addAddress()
            return
        }
        repeating = true
        scope.launch {
            try {
                val quote = orderService.reorder(token, order.id, savedPlace.id)
                val catalog = catalogs[quote.storeId]
                val store = catalog?.store ?: Branch(quote.storeId, quote.storeName, true, "", null)
                val lines = quote.items.map { line ->
                    val product = catalog?.items?.firstOrNull { it.id.equals(line.productId.toString(), ignoreCase = true) }
                        ?.copy(price = line.unitPrice)
                        ?: Product(line.name, line.brand, 1, 0, line.unitPrice, line.productId.toString())
                    CartLine(store, product, line.quantity)
                }
                if (cart.lines.isEmpty()) {
                    cart.replace(lines)
                    tab = Tab.Cart
                } else repeatLines = lines
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if ((e as? ApiFailure)?.status == 401) signOut() else orderMessage = orderError(e)
            }
            finally { repeating = false }
        }
    }

    // Backend'de ad/soyad var mı (`GET /auth/session`). null: henüz bilinmiyor.
    var hasProfile by remember { mutableStateOf<Boolean?>(null) }
    suspend fun loadProfile() {
        if (sample != null || orderService == null || token.isEmpty()) return
        try { hasProfile = orderService.profileName(token) != null }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { if ((e as? ApiFailure)?.status == 401) signOut() }
    }
    LaunchedEffect(token) { loadProfile() }

    // Siparişlerim rozetindeki aktif (bitmemiş) sipariş sayısı; ilk sayfa, en yeni 20 sipariş.
    var activeOrders by remember { mutableIntStateOf(0) }
    suspend fun loadActiveOrders() {
        if (sample != null || orderService == null || token.isEmpty()) return
        try { activeOrders = orderService.history(token, null).items.count { !it.isFinished } }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { if ((e as? ApiFailure)?.status == 401) signOut() }
    }

    LaunchedEffect(token, orderService) {
        if (sample != null) return@LaunchedEffect
        try { latest = orderService?.latest(token) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { if ((e as? ApiFailure)?.status == 401) signOut() }
    }

    if (orderService != null && savedPlace != null) checkout?.let { draft ->
        val lines = cart.lines
        CheckoutFlow(orderService, token, draft, savedPlace,
            storeWindow = lines.firstOrNull()?.store?.window,
            details = lines.associate { it.item.id.lowercase() to it.item.detail },
            account = account, maskedPhone = maskedPhone,
            needsProfile = !(hasProfile ?: (CustomerProfileStore(context, account).name != null)),
            dismiss = { checkout = null; scope.launch { loadProfile(); loadActiveOrders() } }, expired = signOut) {
            latest = it
            cart.replace(emptyList())
        }
    }
    choice?.let { (store, product) ->
        ProductDetail(store, product, catalogs[store.id]?.items.orEmpty(), account, { choice = null }) {
            add(store, it)
            choice = null
            tab = Tab.Cart
        }
    }
    repeatLines?.let { lines ->
        AlertDialog(
            onDismissRequest = { repeatLines = null },
            title = { Text(s(R.string.shop_replace_cart_title)) },
            text = { Text(s(R.string.shop_reorder_replace_message)) },
            confirmButton = {
                TextButton({ cart.replace(lines); repeatLines = null; tab = Tab.Cart }) { Text(s(R.string.shop_replace_cart)) }
            },
            dismissButton = { TextButton({ repeatLines = null }) { Text(s(R.string.shop_cancel)) } }
        )
    }
    orderMessage?.let { message ->
        AlertDialog(onDismissRequest = { orderMessage = null }, title = { Text(s(R.string.shop_order)) },
            text = { Text(message) }, confirmButton = { TextButton({ orderMessage = null }) { Text(s(R.string.shop_ok)) } })
    }

    val current = branch
    LaunchedEffect(current, retry) {
        if (sample != null) return@LaunchedEffect
        error = false
        try {
            if (current == null && stores == null) stores = api.stores(token, destination)
            if (current != null) catalogs[current.id] = api.catalog(token, destination, current.id)
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            if ((e as? ApiFailure)?.status == 401) signOut() else error = true
        }
    }
    LaunchedEffect(search, stores, current, tab) {
        searchFailed = false
        if (sample != null || search.isBlank() || current != null || tab != Tab.Home) return@LaunchedEffect
        delay(350)
        for (store in stores.orEmpty()) if (catalogs[store.id] == null) {
            try { catalogs[store.id] = api.catalog(token, destination, store.id) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if ((e as? ApiFailure)?.status == 401) { signOut(); return@LaunchedEffect }
                searchFailed = true
            }
        }
    }
    BackHandler(tab != Tab.Home || current != null) {
        when {
            tab == Tab.Account && settings -> settings = false
            tab != Tab.Home -> tab = Tab.Home
            else -> branch = null
        }
    }
    val lines = cart.lines
    val cartTotal = lines.fold(BigDecimal.ZERO) { sum, line -> sum + line.item.price * BigDecimal(line.count) }
    CompositionLocalProvider(LocalContentColor provides Grad.ink) {
        Column(modifier.fillMaxSize().background(if (tab == Tab.Account) Grad.page else Color.White)) {
            Column(Modifier.weight(1f).fillMaxWidth()) {
                when (tab) {
                    Tab.Home -> if (current == null) {
                        val matches = stores.orEmpty().filter { store ->
                            store.name.contains(search, true) ||
                                catalogs[store.id]?.items?.any { (it.name + " " + it.brand).contains(search, true) } == true
                        }
                        val sampleFirst = sample?.firstOrNull()
                        Discover(address, places, select, addAddress, search, { search = it }, matches,
                            { branch = it }, searchFailed = searchFailed, last = when {
                                latest != null -> latest?.let { order ->
                                    {
                                        RepeatOrder(order.storeName,
                                            order.items.joinToString(", ") { "${it.quantity} × " + it.name },
                                            lineArt(order.items.firstOrNull()?.name.orEmpty()), !repeating,
                                            orderService, token, order.items.firstOrNull()?.productId) { reorder(order) }
                                    }
                                }
                                sampleFirst != null && sampleFirst.items.isNotEmpty() -> {
                                    {
                                        val item = sampleFirst.items.first()
                                        RepeatOrder(sampleFirst.store.name, "1 × " + item.name, lineArt(item.name), true) {
                                            add(sampleFirst.store, item); tab = Tab.Cart
                                        }
                                    }
                                }
                                else -> null
                            }) {
                            when {
                                error && destination is Destination.Nearby -> Column {
                                    Text(s(R.string.shop_add_address_for_stores), color = Grad.muted,
                                        fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                    TextButton(addAddress) { Text(s(R.string.shop_add_delivery_address)) }
                                }
                                error -> Retry { retry++ }
                                stores == null -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(color = Grad.blue)
                                }
                                matches.isEmpty() -> Text(s(R.string.shop_no_dealers), color = Grad.muted)
                            }
                        }
                    } else {
                        val catalog = catalogs[current.id]
                        val store = catalog?.store ?: current
                        CatalogPage(store, address, catalog?.items, { branch = null },
                            open = { item -> choice = store to item }, add = { item -> add(store, item) }) {
                            if (error) Retry { retry++ } else CircularProgressIndicator(color = Grad.blue)
                        }
                    }
                    Tab.Cart -> {
                        val store = lines.firstOrNull()?.store
                        if (store == null) EmptyBasket(address) { branch = null; tab = Tab.Home }
                        else {
                            LaunchedEffect(store.id) {
                                if (sample != null || catalogs[store.id] != null) return@LaunchedEffect
                                runCatching { catalogs[store.id] = api.catalog(token, destination, store.id) }
                                    .onFailure { if (it is CancellationException) throw it }
                            }
                            val more = catalogs[store.id]?.items.orEmpty().filter { item ->
                                !item.gas && item.available && lines.none { it.item.id == item.id || it.item.name == item.name }
                            }
                            FilledBasket(cart, store, destination.area(address), more, cartTotal,
                                if (savedPlace == null) s(R.string.shop_add_delivery_address) else s(R.string.shop_confirm_cart),
                                back = { tab = Tab.Home }, checkout = ::startCheckout, increase = ::add)
                        }
                    }
                    Tab.Orders -> if (orderService != null) {
                        CustomerOrders(orderService, token, address, signOut, ::reorder)
                    }
                    Tab.Account -> if (settings) {
                        Settings(address, places, select = { select(it); tab = Tab.Home }, addAddress, signOut) { settings = false }
                    } else {
                        AccountPage(back = { tab = Tab.Home }) { settings = true }
                    }
                }
            }
            LaunchedEffect(tab) { loadActiveOrders() }
            ShopTabs(tab, lines.sumOf { it.count }, cartTotal, activeOrders) {
                if (tab == Tab.Home && it == tab) branch = null
                if (it == Tab.Account) settings = false
                tab = it
            }
        }
    }
}

// Tab bar · Figma "Müşteri sekmeleri"

@Composable
private fun ShopTabs(active: Tab, count: Int, total: BigDecimal, activeOrders: Int = 0, select: (Tab) -> Unit) {
    Column(Modifier.fillMaxWidth().background(Color.White)) {
        HorizontalDivider(color = Grad.cardBorder)
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(top = 6.dp).navigationBarsPadding()) {
            Tab.entries.forEach { tab ->
                val selected = tab == active
                val color = if (selected) Grad.blue else Grad.muted
                val showTotal = tab == Tab.Cart && count > 0
                Column(Modifier.weight(1f).heightIn(min = 66.dp)
                    .testTag("customer.tab." + tab.name.lowercase())
                    .clearAndSetSemantics {
                        text = AnnotatedString(tab.title)
                        contentDescription = when {
                            showTotal -> tab.title + ", " + total.tl()
                            tab == Tab.Orders && activeOrders > 0 -> tab.title + ", " + s(R.string.shop_active_orders, activeOrders)
                            else -> tab.title
                        }
                        role = Role.Tab
                        this.selected = selected
                        onClick { select(tab); true }
                    }
                    .clickable { select(tab) }.padding(top = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.size(44.dp, 31.dp)) {
                        Box(Modifier.fillMaxSize().background(if (selected) Grad.softBlue else Color.Transparent,
                            RoundedCornerShape(15.dp)), contentAlignment = Alignment.Center) {
                            Icon(painterResource(tab.icon), null, tint = color)
                        }
                        if (showTotal) Text(count.toString(),
                            Modifier.align(Alignment.TopEnd).offset(x = 10.dp, y = (-3).dp)
                                .defaultMinSize(19.dp, 19.dp).background(Grad.cartGreen, CircleShape)
                                .wrapContentSize(Alignment.Center).padding(horizontal = 4.dp),
                            color = Color.White, fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold)
                        if (tab == Tab.Orders && activeOrders > 0) Text(if (activeOrders > 9) "9+" else activeOrders.toString(),
                            Modifier.align(Alignment.TopEnd).offset(x = 10.dp, y = (-3).dp)
                                .defaultMinSize(19.dp, 19.dp).background(Grad.badgeRed, CircleShape)
                                .border(1.5.dp, Color.White, CircleShape)
                                .wrapContentSize(Alignment.Center).padding(horizontal = 5.dp),
                            color = Color.White, fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    if (showTotal) {
                        Text(total.tl(), Modifier.defaultMinSize(65.dp, 22.dp).background(Grad.cartGreen, CircleShape)
                            .wrapContentSize(Alignment.Center).padding(horizontal = 8.dp),
                            color = Color.White, fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    } else {
                        Text(tab.title, color = color, fontSize = 11.sp, lineHeight = 15.sp, maxLines = 1,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
                    }
                }
            }
        }
    }
}

// C1 · Keşfet

@Composable
private fun AddressMenu(label: String, places: List<Place>, select: (Place) -> Unit, addAddress: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Row(Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(16.dp)).background(Grad.addressSurface)
            .clickable { expanded = true }.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(s(R.string.shop_delivery_address), color = Grad.muted, fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.Medium)
                Text(label, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 17.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
            }
            Text("›", color = Grad.blue, fontSize = 24.sp, fontWeight = FontWeight.Medium)
        }
        DropdownMenu(expanded, { expanded = false }) {
            places.forEach { option ->
                DropdownMenuItem(text = { Text(option.label) }, onClick = { expanded = false; select(option) })
            }
            DropdownMenuItem(text = { Text(stringResource(R.string.access_add_address)) },
                onClick = { expanded = false; addAddress() })
        }
    }
}

@Composable
private fun Discover(address: String, places: List<Place>, select: (Place) -> Unit, addAddress: () -> Unit,
                     search: String, change: (String) -> Unit, stores: List<Branch>, open: (Branch) -> Unit,
                     searchFailed: Boolean = false, last: (@Composable () -> Unit)? = null, status: @Composable () -> Unit) {
    Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 9.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        AddressMenu(address, places, select, addAddress)
        Row(Modifier.fillMaxWidth().height(42.dp).background(Grad.searchSurface, RoundedCornerShape(21.dp))
            .padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.shop_search), null)
            Spacer(Modifier.width(10.dp))
            BasicTextField(search, change, Modifier.weight(1f), singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = Grad.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium),
                decorationBox = { input ->
                    Box {
                        if (search.isEmpty()) Text(s(R.string.shop_search), color = Grad.muted, fontSize = 15.sp,
                            fontWeight = FontWeight.Medium)
                        input()
                    }
                })
            if (search.isNotEmpty()) Text("×", Modifier.clickable { change("") }.padding(8.dp), color = Grad.muted)
        }
    }
    LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text(s(R.string.shop_dealer_count, stores.size), Modifier.padding(bottom = 3.dp).semantics { heading() },
                fontSize = 19.sp, fontWeight = FontWeight.Medium)
        }
        item { status() }
        items(stores, key = { it.id.toString() }) { store -> Dealer(store) { open(store) } }
        if (searchFailed) item { Text(s(R.string.shop_search_partial), color = Grad.muted, fontSize = 13.sp) }
        if (last != null && search.isEmpty()) item { last() }
    }
}

@Composable
private fun StoreLogo(store: Branch, width: Int = 38, height: Int = 18, letterSize: Int = 22) {
    when {
        store.logo != null -> AsyncImage(store.logo, null, Modifier.size(width.dp, height.dp))
        store.mey -> Image(painterResource(R.drawable.shop_logo), null, Modifier.size(width.dp, height.dp),
            contentScale = ContentScale.Fit)
        else -> Text(store.name.substringAfterLast(" ").take(1),
            color = if (store.name.endsWith("B")) Grad.purple else Grad.teal,
            fontSize = letterSize.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Dealer(store: Branch, open: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().gradCard(14.dp).clickable(onClick = open).heightIn(min = 76.dp)
            .padding(start = 13.dp, end = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val purple = store.name.endsWith("B")
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(11.dp))
            .background(if (store.mey) Grad.softBlue else if (purple) Grad.lilac else Grad.mint),
            contentAlignment = Alignment.Center) { StoreLogo(store) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                store.rating?.let {
                    Text(String.format(ShopText.locale, "★ %.1f", it),
                        Modifier.defaultMinSize(43.dp, 21.dp).background(Grad.rating, RoundedCornerShape(6.dp))
                            .wrapContentSize(Alignment.Center).padding(horizontal = 5.dp),
                        fontSize = 12.sp, lineHeight = 14.sp, color = Color.White, fontWeight = FontWeight.Bold)
                }
                Text(store.name, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (store.info.isNotBlank()) Text(store.info, color = Grad.muted, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                maxLines = 1)
        }
        if (!store.open) Text(s(R.string.shop_closed),
            Modifier.defaultMinSize(53.dp, 21.dp).background(Grad.closedSurface, RoundedCornerShape(6.dp))
                .wrapContentSize(Alignment.Center).padding(horizontal = 6.dp),
            color = Grad.closedText, fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold)
        Text("›", fontSize = 24.sp, color = Grad.muted, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun RepeatOrder(title: String, detail: String, art: Int, enabled: Boolean, service: OrderService? = null,
                        token: String = "", productId: UUID? = null, repeat: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp, start = 5.dp, end = 5.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(s(R.string.shop_last_order), Modifier.semantics { heading() }, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProductPicture(service, token, productId, art, Modifier.padding(start = 5.dp).size(48.dp, 86.dp))
            Column(Modifier.weight(1f).padding(start = 24.dp, end = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(detail, fontSize = 15.sp, color = Grad.muted, fontWeight = FontWeight.Medium, maxLines = 2)
            }
            Box(Modifier.size(107.dp, 44.dp).clip(RoundedCornerShape(15.dp)).background(Grad.repeatSurface)
                .clickable(enabled = enabled, role = Role.Button, onClick = repeat), contentAlignment = Alignment.Center) {
                Text(s(R.string.shop_reorder), color = Grad.blue, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

// C2 · Mağaza kataloğu

@Composable
private fun CatalogPage(
    store: Branch, address: String, products: List<Product>?, back: () -> Unit,
    open: (Product) -> Unit, add: (Product) -> Unit, status: @Composable () -> Unit
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
        Image(painterResource(R.drawable.shop_back), s(R.string.shop_back_to_dealers), Modifier.size(44.dp).clickable(onClick = back))
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(store.name, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(listOf(store.window, address).filter { it.isNotBlank() }.joinToString("  ·  "), fontSize = 13.sp,
                color = Grad.muted, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    LazyColumn(
        Modifier.fillMaxWidth(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp)
    ) {
        if (!store.open) item {
            Text(s(R.string.shop_store_closed_browse),
                Modifier.padding(top = 14.dp).fillMaxWidth().background(Grad.closedSurface, RoundedCornerShape(12.dp)).padding(12.dp),
                color = Grad.closedText, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
        when {
            products == null -> item { Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) { status() } }
            products.isEmpty() -> item { Text(s(R.string.shop_no_products), Modifier.padding(top = 18.dp), color = Grad.muted) }
            else -> {
                val water = products.filterNot { it.gas }
                val gas = products.filter { it.gas }
                val groups = listOf(
                    Triple(s(R.string.shop_drinking_water), s(R.string.shop_jug), water.filter { it.jug }),
                    Triple(null, s(R.string.shop_bottle), water.filterNot { it.jug }),
                    Triple(s(R.string.shop_gas), null, gas)
                )
                var first = true
                groups.forEach { (section, title, group) ->
                    if (group.isNotEmpty()) {
                        section?.let { name ->
                            val top = if (first) 18 else 11
                            item { Text(name, Modifier.padding(top = top.dp).semantics { heading() }, fontSize = 26.sp, fontWeight = FontWeight.Bold) }
                        }
                        title?.let { name -> item { Text(name, Modifier.padding(top = if (section == null) 7.dp else 1.dp), fontSize = 16.sp, fontWeight = FontWeight.Bold) } }
                        first = false
                        items(group.chunked(2)) { row ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                                row.forEach { product ->
                                    ProductCard(product, store, Modifier.weight(1f), { open(product) }) { add(product) }
                                }
                                if (row.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Figma C2 ürün kartı: 170 × 254, köşe 17, kenarlık #DCE6EF. */
@Composable
private fun ProductCard(item: Product, store: Branch, modifier: Modifier, open: () -> Unit, add: () -> Unit) {
    Column(modifier.heightIn(min = 254.dp).gradCard(17.dp, Grad.cardBorder).padding(start = 7.dp, end = 7.dp, top = 7.dp, bottom = 8.dp)) {
        Column(Modifier.fillMaxWidth().clickable(onClickLabel = s(R.string.shop_open_product), onClick = open)) {
            Box(Modifier.fillMaxWidth().height(126.dp).background(Grad.softBlue, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.TopCenter) {
                ProductArt(item, store, Modifier.padding(top = 8.dp).height(if (item.jug) 111.dp else 105.dp).fillMaxWidth())
            }
            Text(item.name, Modifier.padding(top = 10.dp), fontSize = 15.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, maxLines = 2)
            Text(item.detail, Modifier.padding(top = 6.dp), color = Grad.muted, fontSize = 12.sp, lineHeight = 15.sp,
                fontWeight = FontWeight.Medium, maxLines = 2)
        }
        Spacer(Modifier.weight(1f).heightIn(min = 6.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Text(item.price.tl(), Modifier.weight(1f).padding(top = 14.dp), fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            val canAdd = store.open && item.available
            Image(
                painter = painterResource(R.drawable.shop_add),
                contentDescription = s(R.string.shop_add_to_cart_item, item.name),
                modifier = Modifier.padding(top = 14.dp).size(44.dp).clickable(enabled = canAdd, role = Role.Button, onClick = add),
                alpha = if (canAdd) 1f else 0.55f,
                colorFilter = if (canAdd) null else ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
            )
        }
    }
}

@Composable
private fun ProductArt(item: Product, store: Branch, modifier: Modifier) {
    val png = remember(item.imagePng) {
        item.imagePng?.takeIf { it.length <= 174_764 }?.let {
            runCatching { android.util.Base64.decode(it, android.util.Base64.DEFAULT) }.getOrNull()
        }
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        when {
            png != null -> AsyncImage(png, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            item.image != null -> AsyncImage(item.image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            item.gas -> Text(item.size ?: s(R.string.shop_gas), fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = Grad.muted)
            store.mey || item.brand.contains("Mey Su", ignoreCase = true) -> {
                val art = when {
                    item.jug -> R.drawable.shop_jug
                    item.ml >= 1000 -> R.drawable.shop_liter
                    else -> R.drawable.shop_half
                }
                Image(painterResource(art), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            }
            else -> Text(
                if (item.ml >= 1000) (BigDecimal(item.ml).movePointLeft(3).stripTrailingZeros().toPlainString() + " L")
                else item.ml.toString() + " ml",
                fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = Grad.muted
            )
        }
    }
}

// C3 · Ürün detayı

@Composable
private fun ProductDetail(store: Branch, product: Product, siblings: List<Product>, account: String?,
                          dismiss: () -> Unit, add: (Product) -> Unit) {
    val context = LocalContext.current
    var withDeposit by remember { mutableStateOf(false) }
    var prefs by remember { mutableStateOf(DeliveryPreferences.load(context, account)) }
    // Aynı hacimli depozitolu karşılık: katalogda daha pahalı ikinci damacana.
    val depositVariant = if (!product.jug) null else siblings.filter {
        it.id != product.id && it.jug && it.ml == product.ml
    }.firstOrNull { it.price > product.price }
    val baseIsDeposit = product.jug && siblings.any { it.id != product.id && it.jug && it.ml == product.ml && it.price < product.price }
    val chosen = if (withDeposit) depositVariant ?: product else product
    val canAdd = store.open && chosen.available

    ShopDialog(dismiss) {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 10.dp, bottom = 16.dp)) {
                GradTextBack(store.name, 17, dismiss)
                ProductArt(product, store, Modifier.fillMaxWidth().height(158.dp))
                HorizontalDivider(Modifier.padding(top = 10.dp), color = Grad.line)
                Text(product.brand, Modifier.padding(top = 12.dp), fontSize = 15.sp, color = Grad.muted, fontWeight = FontWeight.SemiBold)
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.Bottom) {
                    Text(product.name, Modifier.weight(1f), fontSize = 27.sp, fontWeight = FontWeight.Bold)
                    Text(chosen.price.tl(), fontSize = 22.sp, color = Grad.blue, fontWeight = FontWeight.Bold)
                }
                if (product.jug && !baseIsDeposit) {
                    Text(s(R.string.shop_empty_jug_question), Modifier.padding(top = 8.dp), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    DepositOption(!withDeposit, s(R.string.shop_have_empty_jug), s(R.string.shop_no_deposit_detail),
                        Modifier.padding(top = 12.dp)) { withDeposit = false }
                    depositVariant?.let { variant ->
                        DepositOption(withDeposit, s(R.string.shop_no_empty_jug),
                            s(R.string.shop_deposit_added) + (variant.price - product.price).tl(),
                            Modifier.padding(top = 13.dp)) { withDeposit = true }
                    }
                } else {
                    Text(product.detail, Modifier.padding(top = 8.dp), fontSize = 15.sp, color = Grad.muted, fontWeight = FontWeight.Medium)
                }
                Text(s(R.string.shop_delivery_method), Modifier.padding(top = 21.dp), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Row(Modifier.fillMaxWidth().padding(top = 9.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CheckChip(s(R.string.shop_leave_at_door_short), prefs.leaveAtDoor, Modifier.weight(1f)) { prefs = prefs.copy(leaveAtDoor = it) }
                    CheckChip(s(R.string.shop_no_bell), prefs.noBell, Modifier.weight(1f)) { prefs = prefs.copy(noBell = it) }
                }
                Text(s(R.string.shop_delivery_note), Modifier.padding(top = 14.dp), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                BasicTextField(prefs.note, { prefs = prefs.copy(note = it.take(300)) },
                    Modifier.padding(top = 9.dp).fillMaxWidth().heightIn(min = 64.dp).gradCard(10.dp).padding(11.dp),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = Grad.ink, fontSize = 13.sp), maxLines = 3,
                    decorationBox = { input ->
                        Box {
                            if (prefs.note.isEmpty()) Text(s(R.string.shop_delivery_note_hint), color = Color(0xFF596B7A), fontSize = 13.sp)
                            input()
                        }
                    })
            }
            HorizontalDivider(color = Grad.line)
            GradPrimaryButton(s(R.string.shop_add_to_cart_price, chosen.price.tl()), Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp),
                enabled = canAdd) {
                prefs.save(context, account)
                add(chosen)
            }
        }
    }
}

@Composable
private fun DepositOption(selected: Boolean, title: String, detail: String, modifier: Modifier, action: () -> Unit) {
    Row(modifier.fillMaxWidth().heightIn(min = 68.dp)
        .gradCard(14.dp, if (selected) Grad.blue else Grad.optionBorder, if (selected) Grad.selectedSurface else Color.White)
        .semantics { this.selected = selected }
        .clickable(role = Role.RadioButton, onClick = action).padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(if (selected) "●" else "○", Modifier.width(19.dp), fontSize = 21.sp,
            color = if (selected) Grad.blue else Grad.optionMuted)
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(detail, fontSize = 14.sp, color = Grad.muted, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun CheckChip(title: String, checked: Boolean, modifier: Modifier, change: (Boolean) -> Unit) {
    Row(modifier.heightIn(min = 40.dp).gradCard(10.dp).semantics { selected = checked }
        .clickable(role = Role.Checkbox) { change(!checked) }.padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GradCheckbox(checked)
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

// C06 / C11 · Sepet

@Composable
private fun FilledBasket(
    cart: CustomerCart, store: Branch, area: String, more: List<Product>, total: BigDecimal, checkoutTitle: String,
    back: () -> Unit, checkout: () -> Unit, increase: (Branch, Product) -> Unit
) {
    val lines = cart.lines
    Column(Modifier.fillMaxSize()) {
        GradNavBar(s(R.string.shop_tab_cart), back)
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 16.dp)) {
            item {
                Text(s(R.string.shop_your_cart), Modifier.padding(top = 23.dp, bottom = 19.dp), fontSize = 32.sp, fontWeight = FontWeight.Bold)
                Row(Modifier.fillMaxWidth().height(68.dp).background(Grad.softBlue, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    StoreLogo(store, 51, 24)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(store.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text(listOf(store.window, s(R.string.shop_delivery_to_area, TurkishSuffix.dative(area))).filter { it.isNotBlank() }.joinToString(" · "),
                            fontSize = 13.sp, color = Grad.muted, fontWeight = FontWeight.Medium, maxLines = 1)
                    }
                }
                Spacer(Modifier.height(17.dp))
            }
            items(lines, key = { it.item.id }) { line ->
                CartRow(line, Modifier.padding(bottom = 12.dp),
                    remove = { cart.replace(lines.filter { it.item.id != line.item.id }) },
                    decrease = {
                        cart.replace(lines.map { if (it.item.id == line.item.id) it.copy(count = it.count - 1) else it }
                            .filter { it.count > 0 })
                    }, increase = { increase(line.store, line.item) })
            }
            item {
                Text(s(R.string.shop_cart_summary), Modifier.padding(top = 18.dp, bottom = 12.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                SummaryRow(s(R.string.shop_products), total.tl())
                SummaryRow(s(R.string.shop_delivery), if (ShopMock.deliveryIsFree) s(R.string.shop_free) else "—", Modifier.padding(top = 15.dp))
                HorizontalDivider(Modifier.padding(top = 16.dp), color = Grad.line)
            }
            if (more.isNotEmpty()) item {
                Text(s(R.string.shop_more_from_dealer), Modifier.padding(top = 4.dp, bottom = 4.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    more.take(2).forEach { item ->
                        MiniProduct(item, store, Modifier.weight(1f)) { increase(store, item) }
                    }
                    if (more.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        HorizontalDivider(color = Grad.line)
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.width(100.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(s(R.string.shop_total), fontSize = 13.sp, color = Grad.muted, fontWeight = FontWeight.Medium)
                Text(total.tl(), fontSize = 23.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
            GradPrimaryButton(checkoutTitle, Modifier.weight(1f), action = checkout)
        }
    }
}

@Composable
private fun CartRow(line: CartLine, modifier: Modifier, remove: () -> Unit, decrease: () -> Unit, increase: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(Modifier.fillMaxWidth().heightIn(min = 125.dp).gradCard(16.dp, Grad.line).padding(11.dp),
            horizontalArrangement = Arrangement.spacedBy(13.dp)) {
            Box(Modifier.size(64.dp, 101.dp).background(Grad.surface, RoundedCornerShape(12.dp)).padding(12.dp)) {
                ProductArt(line.item, line.store, Modifier.fillMaxSize())
            }
            Column(Modifier.weight(1f).heightIn(min = 101.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    Text(line.item.name, Modifier.weight(1f).padding(top = 3.dp), fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                    Text("⋯", Modifier.clickable(onClickLabel = s(R.string.shop_options)) { menu = true }.padding(horizontal = 4.dp),
                        color = Grad.muted, fontSize = 16.sp)
                }
                Text(line.item.detail, Modifier.padding(top = 6.dp), fontSize = 13.sp, color = Grad.muted, fontWeight = FontWeight.Medium, maxLines = 2)
                Spacer(Modifier.weight(1f).heightIn(min = 8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StepButton("−", s(R.string.shop_decrease, line.item.name), decrease)
                    Text(s(R.string.shop_count_pieces, line.count), fontSize = 14.sp, color = Grad.muted, fontWeight = FontWeight.SemiBold)
                    StepButton("+", s(R.string.shop_increase, line.item.name), increase)
                    Spacer(Modifier.weight(1f))
                    Text((line.item.price * BigDecimal(line.count)).tl(), fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
        DropdownMenu(menu, { menu = false }, Modifier.align(Alignment.TopEnd)) {
            DropdownMenuItem(text = { Text(s(R.string.shop_remove), color = Grad.closedText) }, onClick = { menu = false; remove() })
        }
    }
}

@Composable
private fun StepButton(symbol: String, label: String, action: () -> Unit) {
    Box(Modifier.size(32.dp, 44.dp).clickable(onClickLabel = label, role = Role.Button, onClick = action)
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(26.dp).background(Grad.softBlue, CircleShape), contentAlignment = Alignment.Center) {
            Text(symbol, color = Grad.blue, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun SummaryRow(title: String, value: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth()) {
        Text(title, Modifier.weight(1f), fontSize = 14.sp, color = Grad.muted, fontWeight = FontWeight.Medium)
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Figma C06 s(R.string.shop_more_from_dealer) kutusu. */
@Composable
private fun MiniProduct(item: Product, store: Branch, modifier: Modifier, add: () -> Unit) {
    Row(modifier.heightIn(min = 91.dp).clip(RoundedCornerShape(14.dp)).background(Grad.surface)
        .clickable(onClickLabel = s(R.string.shop_add_to_cart_item, item.name), onClick = add).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.size(51.dp, 75.dp), contentAlignment = Alignment.Center) {
            ProductArt(item, store, Modifier.size(25.dp, 60.dp))
        }
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(item.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
            Text(item.price.tl(), fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun EmptyBasket(address: String, discover: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Text(s(R.string.shop_tab_cart), Modifier.padding(top = 18.dp), fontSize = 31.sp, fontWeight = FontWeight.Bold)
        Text(s(R.string.shop_your_address, address), Modifier.padding(top = 12.dp), fontSize = 15.sp, color = Grad.muted,
            fontWeight = FontWeight.Medium)
        Column(Modifier.padding(top = 68.dp).fillMaxWidth().background(Grad.emptySurface, RoundedCornerShape(20.dp))
            .padding(top = 30.dp, bottom = 19.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(65.dp).background(Grad.softBlue, RoundedCornerShape(20.dp)), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.shop_cart), null, tint = Grad.blue)
            }
            Text(s(R.string.shop_cart_empty), Modifier.padding(top = 22.dp), fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(s(R.string.shop_cart_empty_detail), Modifier.padding(top = 15.dp, start = 28.dp, end = 28.dp),
                fontSize = 14.sp, color = Grad.muted, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
            Box(Modifier.padding(top = 31.dp, start = 37.dp, end = 37.dp).fillMaxWidth().heightIn(min = 46.dp)
                .clip(RoundedCornerShape(13.dp)).background(Grad.blue).clickable(role = Role.Button, onClick = discover),
                contentAlignment = Alignment.Center) {
                Text(s(R.string.shop_discover_dealers), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

// C15 / C16 · Hesabım ve Ayarlar

@Composable
private fun AccountPage(back: () -> Unit, openSettings: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 22.dp).padding(top = 6.dp)) {
        GradTextBack(s(R.string.shop_back), 16, back)
        Text(s(R.string.shop_tab_account), Modifier.padding(top = 2.dp).semantics { heading() }, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        AccountRow(s(R.string.shop_settings), Modifier.padding(top = 20.dp), action = openSettings)
    }
}

@Composable
private fun Settings(address: String, places: List<Place>, select: (Place) -> Unit, addAddress: () -> Unit,
                     signOut: () -> Unit, back: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(horizontal = 22.dp).padding(top = 6.dp)) {
        GradTextBack(s(R.string.shop_back), 16, back)
        Text(s(R.string.shop_settings), Modifier.padding(top = 2.dp).semantics { heading() }, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        // Varsayım: Figma C16 boş. Uygulama işlevleri (adres, çıkış) burada aynı satır stiliyle durur.
        Column(Modifier.padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box {
                AccountRow(s(R.string.shop_delivery_address), value = address) { expanded = true }
                DropdownMenu(expanded, { expanded = false }) {
                    places.forEach { option ->
                        DropdownMenuItem(text = { Text(option.label) }, onClick = { expanded = false; select(option) })
                    }
                }
            }
            AccountRow(stringResource(R.string.access_add_address), action = addAddress)
            AccountRow(stringResource(R.string.exit_session), destructive = true, action = signOut)
        }
    }
}

@Composable
private fun AccountRow(title: String, modifier: Modifier = Modifier, value: String? = null, destructive: Boolean = false,
                       action: () -> Unit) {
    Row(modifier.fillMaxWidth().heightIn(min = 58.dp).gradCard(15.dp, Grad.rowBorder)
        .clickable(role = Role.Button, onClick = action).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, Modifier.weight(1f, fill = value == null), fontSize = 16.sp, fontWeight = FontWeight.Medium,
            color = if (destructive) Grad.closedText else Grad.ink)
        if (value != null) Text(value, Modifier.weight(1f), fontSize = 14.sp, color = Grad.muted, fontWeight = FontWeight.Medium,
            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End)
        if (!destructive) Text("›", fontSize = 20.sp, color = Grad.blue, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun Retry(action: () -> Unit) {
    TextButton(onClick = action) { Text(s(R.string.shop_retry), color = Grad.blue, fontWeight = FontWeight.SemiBold) }
}

// Önizlemeler (yerel, sentetik veri)

private object PreviewApi : CustomerApi {
    override suspend fun start(phone: String) = error("preview")
    override suspend fun verify(challenge: String, code: String) = error("preview")
    override suspend fun addresses(token: String) = emptyList<Place>()
    override suspend fun districts() = emptyList<Area>()
    override suspend fun regions(district: UUID) = emptyList<Area>()
    override suspend fun neighborhoods(region: UUID) = emptyList<Area>()
    override suspend fun search(text: String) = emptyList<SearchResult>()
    override suspend fun resolve(point: Point) = error("preview")
    override suspend fun save(token: String, draft: AddressDraft, point: Point, selection: Selection) = error("preview")
    override suspend fun stores(token: String, address: Destination) = emptyList<Branch>()
    override suspend fun catalog(token: String, address: Destination, store: UUID) = error("preview")
}

private val previewProducts = listOf(
    Product("19 L damacana", "Mey Su", 1, 19000, BigDecimal(100), "00000000-0000-0000-0000-000000000001", description = "Boş damacana teslimi"),
    Product("19 L damacana", "Mey Su", 1, 19000, BigDecimal(250), "00000000-0000-0000-0000-000000000002", description = "Depozitolu sipariş"),
    Product("6 × 1 L", "Mey Su", 6, 1000, BigDecimal(90), "00000000-0000-0000-0000-000000000003", description = "6 litre · tek paket"),
    Product("24 × 0,5 L", "Mey Su", 24, 500, BigDecimal(180), "00000000-0000-0000-0000-000000000004", description = "12 litre · tek paket")
)

@Composable
private fun ShopExample(tab: Tab = Tab.Home, catalog: Boolean = false, filled: Boolean = false) {
    val context = LocalContext.current
    val place = Place(UUID(0, 1), "Ev", "Karakol, Gazimağusa", "", "Karakol, Gazimağusa")
    val mey = Branch(UUID(0, 2), if (catalog || filled) "Mey Su Mağusa" else "Mey Su", true, "", null, 4.8, 33, "09:00–23:00")
    val sample = remember {
        if (catalog || filled) listOf(Catalog(mey, previewProducts)) else listOf(
            Catalog(mey, previewProducts),
            Catalog(Branch(UUID(0, 3), "Firma A", true, "", null, 4.6, 28, "08:30–23:00"), previewProducts),
            Catalog(Branch(UUID(0, 4), "Firma B", false, "", null, 4.7, 38, "10:00–18:00"), previewProducts))
    }
    val cart = remember { CustomerCart(context, null).apply { if (filled) replace(listOf(CartLine(mey, previewProducts[0]))) } }
    MaterialTheme {
        Shop(PreviewApi, "", Modifier, Destination.Saved(place), listOf(place), {}, {}, {}, cart, null,
            "+90 5XX ••• •• XX", sample, tab, if (catalog) mey else null)
    }
}

@Preview(name = "C1 · Keşfet", widthDp = 393, heightDp = 852, showBackground = true)
@Composable
private fun DiscoverPreview() = ShopExample()

@Preview(name = "C2 · Bayi kataloğu", widthDp = 393, heightDp = 852, showBackground = true)
@Composable
private fun CatalogPreview() = ShopExample(catalog = true)

@Preview(name = "C06 · Sepet", widthDp = 393, heightDp = 852, showBackground = true)
@Composable
private fun BasketPreview() = ShopExample(Tab.Cart, filled = true)

@Preview(name = "C11 · Boş sepet", widthDp = 393, heightDp = 852, showBackground = true)
@Composable
private fun EmptyBasketPreview() = ShopExample(Tab.Cart)

@Preview(name = "C15 · Hesabım", widthDp = 393, heightDp = 852, showBackground = true)
@Composable
private fun AccountPreview() = ShopExample(Tab.Account)
