import SwiftUI
import UIKit

private enum ShopTab: String, CaseIterable {
    case home, cart, orders, account
    var title: String {
        switch self {
        case .home: L("home.discover")
        case .cart: L("home.cart")
        case .orders: L("home.orders")
        case .account: L("home.account")
        }
    }
    var icon: String {
        switch self {
        case .home: "shop_home"
        case .cart: "shop_cart"
        case .orders: "shop_orders"
        case .account: "shop_account"
        }
    }
}

extension Branch {
    var isMey: Bool { name.localizedCaseInsensitiveContains("mey su") }
    /// Keşfet satırı: "Ort. 33 dk  ·  09:00–23:00"
    var info: String {
        let parts = [averageDeliveryMinutes.map { L("shop.average_minutes", $0) }, workingHours].compactMap { $0 }
        return parts.isEmpty ? openLabel : parts.joined(separator: "  ·  ")
    }
    /// Katalog ve sepet: "25–40 dk"
    var window: String { ShopMock.window(averageDeliveryMinutes) ?? openLabel }
    /// Backend `statusLabel` Türkçe gelir; uygulama dilinde `isOpen`'dan üretilir.
    var openLabel: String { isOpen ? L("home.open") : L("home.closed") }
}

extension WaterItem {
    var jug: Bool {
        switch category {
        case "jug": true
        case "bottle": false
        default: (unitVolumeMl ?? 0) >= 10000 || name.localizedCaseInsensitiveContains("damacana")
        }
    }
    var detail: String {
        if let description, !description.isEmpty { return description }
        let locale = Locale.current
        if let grams = unitWeightGrams {
            return (Double(grams) / 1000).formatted(.number.locale(locale)) + " kg · " + brand
        }
        guard let volume = unitVolumeMl else { return brand }
        let count = packCount ?? 1
        let liters = (Double(count) * Double(volume) / 1000).formatted(.number.locale(locale))
        return L("shop.liters_detail", liters) + (count > 1 ? L("shop.single_pack") : brand)
    }
    var price: String { orderMoney(priceTry) }
}

private struct Line: Codable, Identifiable {
    let store: Branch
    let product: WaterItem
    var count: Int
    var id: String { store.id.uuidString + product.id.uuidString }
}

private struct ProductChoice: Identifiable {
    let store: Branch
    let product: WaterItem
    var id: UUID { product.id }
}

struct StoreBrowser: View {
    let api: StoreAPI
    let token: String
    let places: [DeliveryPlace]
    @Binding var selected: StoreAPI.Destination
    let addAddress: () -> Void
    let signOut: () -> Void
    var accountKey: String? = nil
    var maskedPhone: String? = nil
    var sample: [StoreCatalog]? = nil
    var initialStore: Branch? = nil
    var previewBasket = false
    var previewAccount = false

    @State private var tab = ShopTab.home
    @State private var branch: Branch?
    @State private var stores: [Branch] = []
    @State private var catalogs: [UUID: StoreCatalog] = [:]
    @State private var cart: [Line] = []
    private struct Checkout: Identifiable {
        let id = UUID()
        let draft: OrderDraft
        let address: DeliveryPlace
        let needsProfile: Bool
        let window: String
        let details: [UUID: String]
    }

    @State private var checkout: Checkout?
    /// Backend'de ad/soyad var mı (`GET /auth/session`). nil: henüz bilinmiyor.
    @State private var hasProfile: Bool?
    /// Siparişlerim rozetindeki aktif (bitmemiş) sipariş sayısı.
    @State private var activeOrders = 0
    @State private var latest: CustomerOrder?
    @State private var orderError: String?
    @State private var repeating = false
    @State private var repeatLines: [Line] = []
    @State private var confirmRepeat = false

    @State private var replacement: Line?
    @State private var showReplacement = false
    @State private var choice: ProductChoice?
    @State private var settings = false

    private var cartKey: String? { accountKey.map { "customer.cart.v2.\($0)" } }
    private var cartCount: Int { cart.reduce(0) { $0 + $1.count } }
    private var cartTotal: Decimal { cart.reduce(0) { $0 + $1.product.priceTry * Decimal($1.count) } }

    private func updateCart(_ lines: [Line]) {
        cart = lines
        let storedLines = lines.map { line in
            var product = line.product
            product.imagePng = nil
            return Line(store: line.store, product: product, count: line.count)
        }
        if let cartKey, let data = try? JSONEncoder().encode(storedLines) {
            UserDefaults.standard.set(data, forKey: cartKey)
        }
    }

    private func restoreCart() {
        guard let cartKey, let data = UserDefaults.standard.data(forKey: cartKey),
              let lines = try? JSONDecoder().decode([Line].self, from: data) else { return }
        cart = lines
    }
    @State private var search = ""
    @State private var loading = true
    @State private var error: String?
    @State private var searchFailed = false

    var body: some View {
        VStack(spacing: 0) {
            Group {
                switch tab {
                case .home:
                    if let branch {
                        catalogPage(branch)
                    } else { discover }
                case .cart: basket
                case .orders:
                    CustomerOrders(api: api, token: token, address: selected.label, expired: signOut,
                                   sample: sample == nil ? nil : [], reorder: { order in Task { await reorder(order) } })
                case .account:
                    if settings { settingsPage } else { accountPage }
                }
            }.frame(maxWidth: .infinity, maxHeight: .infinity)
            tabBar
        }
        .background(tab == .account ? Grad.page : .white)
        .foregroundStyle(Grad.ink).tint(Grad.blue)
        .onAppear {
            restoreCart()
            if previewBasket { tab = .cart }
            if previewAccount { tab = .account }
            if let initialStore { branch = initialStore }
        }
        .confirmationDialog(L("shop.replace_cart_title"), isPresented: $showReplacement, titleVisibility: .visible) {
            Button(L("shop.replace_cart"), role: .destructive) {
                if let replacement { updateCart([replacement]) }
                replacement = nil
            }
            Button(L("shop.cancel"), role: .cancel) { replacement = nil }
        } message: {
            Text(L("shop.single_store_cart"))
        }
        .fullScreenCover(item: $checkout, onDismiss: { Task { await loadProfile(); await loadActiveOrders() } }) { checkout in
            CheckoutFlow(api: api, token: token, draft: checkout.draft, address: checkout.address,
                         storeWindow: checkout.window, details: checkout.details, accountKey: accountKey, maskedPhone: maskedPhone, needsProfile: checkout.needsProfile,
                         expired: signOut) { order in
                latest = order
                updateCart([])
            }
        }
        .sheet(item: $choice) { choice in
            ProductDetail(store: choice.store, product: choice.product,
                          siblings: catalogs[choice.store.id]?.items ?? [], accountKey: accountKey) { product in
                add(choice.store, product)
                self.choice = nil
                tab = .cart
            }
            .presentationDragIndicator(.visible)
        }
        .confirmationDialog(L("shop.replace_cart_title"), isPresented: $confirmRepeat, titleVisibility: .visible) {
            Button(L("shop.replace_cart"), role: .destructive) {
                updateCart(repeatLines)
                repeatLines = []
                tab = .cart
            }
            Button(L("shop.cancel"), role: .cancel) { repeatLines = [] }
        } message: { Text(L("shop.replace_with_reorder")) }
        .alert(L("shop.order"), isPresented: Binding(get: { orderError != nil }, set: { if !$0 { orderError = nil } })) {
            Button(L("shop.ok")) { orderError = nil }
        } message: { Text(orderError ?? "") }
        .task { await loadProfile() }
        .task(id: tab) { await loadActiveOrders() }
        .task {
            guard sample == nil else { return }
            do { latest = try await api.latestOrder(token) }
            catch StoreAPI.Failure.expired { signOut() }
            catch {}
        }
        .task(id: selected.query) {
            catalogs = [:]
            stores = []
            await reload()
        }
        .task(id: branch?.id) {
            guard let branch else { return }
            await loadCatalog(branch)
        }
    }

    // MARK: Tab bar · Figma "Müşteri sekmeleri"

    private var tabBar: some View {
        VStack(spacing: 0) {
            Rectangle().fill(Grad.cardBorder).frame(height: 1)
            HStack(spacing: 0) {
                ForEach(ShopTab.allCases, id: \.self) { item in
                    let active = tab == item
                    Button {
                        if active && item == .home { branch = nil; error = nil }
                        if item == .account { settings = false }
                        tab = item
                    } label: {
                        VStack(spacing: 5) {
                            Image(item.icon).renderingMode(.template)
                                .frame(width: 44, height: 31)
                                .background(active ? Grad.softBlue : .clear, in: .rect(cornerRadius: 15))
                                .overlay(alignment: .topTrailing) { tabBadge(item) }
                            if item == .cart && cartCount > 0 {
                                Text(orderMoney(cartTotal)).font(.system(size: 12, weight: .bold)).foregroundStyle(.white)
                                    .lineLimit(1).minimumScaleFactor(0.7)
                                    .padding(.horizontal, 8).frame(minWidth: 65, minHeight: 22)
                                    .background(Grad.cartGreen, in: Capsule())
                            } else {
                                Text(item.title).font(.system(size: 11, weight: active ? .bold : .medium))
                                    .lineLimit(1).minimumScaleFactor(0.8).frame(height: 15)
                            }
                        }
                        .padding(.top, 4)
                        .frame(maxWidth: .infinity, minHeight: 66, alignment: .top).contentShape(Rectangle())
                        .foregroundStyle(active ? Grad.blue : Grad.muted)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(tabLabel(item))
                    .accessibilityAddTraits(active ? .isSelected : [])
                    .accessibilityIdentifier("customer.tab.\(item.rawValue)")
                }
            }
            .padding(.horizontal, 8).padding(.top, 6)
        }
        .background(.white)
    }

    /// Sepet: yeşil adet rozeti. Siparişlerim: kırmızı aktif sipariş rozeti.
    @ViewBuilder private func tabBadge(_ item: ShopTab) -> some View {
        let count = item == .cart ? cartCount : item == .orders ? activeOrders : 0
        if count > 0 {
            Text(verbatim: count > 9 && item == .orders ? "9+" : "\(count)")
                .font(.system(size: 11, weight: .bold)).foregroundStyle(.white)
                .padding(.horizontal, item == .orders ? 5 : 0)
                .frame(minWidth: 19, minHeight: 19)
                .background(item == .orders ? Grad.badgeRed : Grad.cartGreen, in: Capsule())
                .overlay { if item == .orders { Capsule().strokeBorder(.white, lineWidth: 1.5) } }
                .offset(x: 10, y: -3)
        }
    }

    private func tabLabel(_ item: ShopTab) -> String {
        if item == .cart && cartCount > 0 { return item.title + ", " + orderMoney(cartTotal) }
        if item == .orders && activeOrders > 0 { return item.title + ", " + L("shop.active_orders", activeOrders) }
        return item.title
    }

    // MARK: C1 · Keşfet

    private var addressMenu: some View {
        Menu {
            ForEach(places) { place in
                Button(place.summary) {
                    selected = .saved(place)
                    branch = nil
                    search = ""
                    tab = .home
                }
            }
            Button(L("access.add_address"), action: addAddress)
        } label: {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text(L("home.delivery_address")).font(.system(size: 10, weight: .medium)).foregroundStyle(Grad.muted)
                    Text(selected.label).font(.system(size: 14, weight: .semibold)).foregroundStyle(Grad.ink).lineLimit(1)
                }
                Spacer()
                Text(verbatim: "›").font(.system(size: 24, weight: .medium)).foregroundStyle(Grad.blue)
            }
            .padding(.horizontal, 14).frame(height: 46)
            .background(Grad.addressSurface, in: .rect(cornerRadius: 16))
        }.accessibilityIdentifier("deliveryAddress")
    }

    private var discover: some View {
        VStack(spacing: 7) {
            addressMenu
            HStack(spacing: 10) {
                Image("shop_search")
                TextField("", text: $search, prompt: Text(L("home.search")).foregroundStyle(Grad.muted))
                    .font(.system(size: 15, weight: .medium))
                if !search.isEmpty {
                    Button { search = "" } label: { Image(systemName: "xmark.circle.fill").foregroundStyle(Grad.muted) }
                        .accessibilityLabel(L("shop.clear_search"))
                }
            }.padding(.horizontal, 14).frame(height: 42).background(Grad.searchSurface, in: .rect(cornerRadius: 21))
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 10) {
                    let matches = stores.filter { store in
                        search.isEmpty || store.name.localizedCaseInsensitiveContains(search) ||
                        catalogs[store.id]?.items.contains { ($0.name + " " + $0.brand).localizedCaseInsensitiveContains(search) } == true
                    }
                    Text(L("shop.dealer_count", matches.count)).font(.system(size: 19, weight: .medium))
                        .padding(.bottom, 3).accessibilityAddTraits(.isHeader)
                    if loading { ProgressView().frame(maxWidth: .infinity) }
                    else if let error {
                        if case .nearby = selected {
                            Text(L("shop.add_address_for_stores")).font(.system(size: 14, weight: .medium)).foregroundStyle(Grad.muted)
                            Button(L("shop.add_delivery_address"), action: addAddress).font(.system(size: 15, weight: .semibold))
                        } else {
                            retryView(error)
                        }
                    }
                    else if matches.isEmpty { Text(L("home.no_search_results")).foregroundStyle(Grad.muted) }
                    ForEach(matches) { store in
                        Button { branch = store } label: { DealerRow(store: store) }.buttonStyle(.plain)
                    }
                    if searchFailed { Text(L("shop.search_partial")).font(.footnote).foregroundStyle(Grad.muted) }
                    if search.isEmpty, let latest {
                        RepeatOrder(title: latest.storeName,
                                    detail: latest.items.map { "\($0.quantity) × " + $0.productName }.joined(separator: ", "),
                                    art: orderArt(latest), busy: repeating, api: api, token: token,
                                    productID: latest.items.first?.productId) { Task { await reorder(latest) } }
                    } else if search.isEmpty, let first = sample?.first, let item = first.items.first {
                        RepeatOrder(title: first.store.name, detail: "1 × " + item.name,
                                    art: item.jug ? "shop_jug" : "shop_liter", busy: false) { add(first.store, item); tab = .cart }
                    }
                }.padding(.top, 14).padding(.bottom, 16).padding(.horizontal, 1)
            }.scrollIndicators(.hidden).refreshable { await reload() }
            .task(id: search) {
                searchFailed = false
                guard !search.isEmpty else { return }
                do {
                    try await Task.sleep(for: .milliseconds(350))
                    for store in stores where catalogs[store.id] == nil {
                        try Task.checkCancellation()
                        do { catalogs[store.id] = try await api.catalog(token, address: selected, store: store.id) }
                        catch StoreAPI.Failure.expired { signOut(); return }
                        catch { if !Task.isCancelled { searchFailed = true } }
                    }
                } catch {}
            }
        }.padding(.horizontal, 20).padding(.top, 9)
    }

    // MARK: C2 · Mağaza kataloğu

    private func catalogPage(_ store: Branch) -> some View {
        let data = catalogs[store.id]
        let current = data?.store ?? store
        return VStack(spacing: 0) {
            HStack(alignment: .top, spacing: 14) {
                Button { branch = nil; error = nil } label: { Image("shop_back") }.accessibilityLabel(L("shop.back_to_dealers"))
                VStack(alignment: .leading, spacing: 5) {
                    Text(current.name).font(.system(size: 24, weight: .bold)).lineLimit(1)
                    Text(current.window + "  ·  " + selected.label).font(.system(size: 13, weight: .medium))
                        .foregroundStyle(Grad.muted).lineLimit(1)
                }
                Spacer(minLength: 0)
            }.padding(.horizontal, 16).padding(.top, 8).padding(.bottom, 8)
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    if let data {
                        if data.items.isEmpty { Text(L("shop.no_products")).foregroundStyle(Grad.muted).padding(.top, 18) }
                        if !current.isOpen {
                            Text(L("shop.store_closed_notice")).font(.footnote.weight(.medium)).foregroundStyle(Grad.closedText)
                                .padding(12).frame(maxWidth: .infinity, alignment: .leading)
                                .background(Grad.closedSurface, in: .rect(cornerRadius: 12)).padding(.top, 14)
                        }
                        let water = data.items.filter { !$0.isGas }
                        let gas = data.items.filter(\.isGas)
                        if !water.isEmpty {
                            Text(L("shop.drinking_water")).font(.system(size: 26, weight: .bold)).padding(.top, 18)
                                .accessibilityAddTraits(.isHeader)
                            ForEach([true, false], id: \.self) { jug in
                                let products = water.filter { $0.jug == jug }
                                if !products.isEmpty {
                                    Text(L(jug ? "shop.jugs" : "shop.bottles")).font(.system(size: 16, weight: .bold))
                                        .padding(.top, jug ? 14 : 20).padding(.bottom, 9)
                                    productGrid(products, store: current)
                                }
                            }
                        }
                        if !gas.isEmpty {
                            Text(L("shop.gas")).font(.system(size: 26, weight: .bold)).padding(.top, 24).padding(.bottom, 9)
                                .accessibilityAddTraits(.isHeader)
                            productGrid(gas, store: current)
                        }
                    } else if let error { retryView(error).padding(.top, 20) } else { ProgressView().frame(maxWidth: .infinity).padding(.top, 40) }
                }.frame(maxWidth: .infinity, alignment: .leading).padding(.horizontal, 20).padding(.bottom, 20)
            }.scrollIndicators(.hidden).refreshable { await loadCatalog(store) }
        }
    }

    private func productGrid(_ products: [WaterItem], store: Branch) -> some View {
        LazyVGrid(columns: [.init(.flexible(), spacing: 13), .init(.flexible())], spacing: 13) {
            ForEach(products) { product in
                ProductCard(item: product, store: store,
                            open: { choice = ProductChoice(store: store, product: product) },
                            add: { add(store, product) })
            }
        }
    }

    private func add(_ store: Branch, _ product: WaterItem, count: Int = 1) {
        guard store.isOpen, product.isAvailable != false else { return }
        let line = Line(store: store, product: product, count: count)
        if let existingStore = cart.first?.store.id, existingStore != store.id {
            replacement = line
            showReplacement = true
            return
        }
        var lines = cart
        if let index = lines.firstIndex(where: { $0.id == line.id }) {
            lines[index] = Line(store: store, product: product, count: lines[index].count + count)
        } else {
            lines.append(line)
        }
        updateCart(lines)
    }

    private func decrease(_ line: Line) {
        var lines = cart
        guard let index = lines.firstIndex(where: { $0.id == line.id }) else { return }
        lines[index].count -= 1
        updateCart(lines.filter { $0.count > 0 })
    }

    private func startCheckout() {
        guard case let .saved(place) = selected else { addAddress(); return }
        guard let storeID = cart.first?.store.id, cart.count <= 50,
              cart.allSatisfy({ (1...999).contains($0.count) }) else {
            orderError = L("shop.check_cart")
            return
        }
        let items = cart.map { OrderDraft.Line(productID: $0.product.id, quantity: $0.count) }
        checkout = Checkout(draft: OrderDraft(storeID: storeID, addressID: place.id, items: items), address: place,
                            needsProfile: !(hasProfile ?? (CustomerProfileStore(accountKey: accountKey).name != nil)),
                            window: cart.first?.store.window ?? "",
                            details: Dictionary(cart.map { ($0.product.id, $0.product.detail) }, uniquingKeysWith: { a, _ in a }))
    }

    private func reorder(_ order: CustomerOrder) async {
        guard !repeating else { return }
        guard case let .saved(place) = selected else {
            addAddress()
            return
        }
        repeating = true
        defer { repeating = false }
        do {
            let quote = try await api.reorder(token, id: order.id, addressID: place.id)
            guard case let .saved(current) = selected, current.id == place.id else { return }
            let store = Branch(id: quote.storeId, name: quote.storeName, statusLabel: "", isOpen: true, logoUrl: nil)
            let lines = quote.items.map { item in
                var product = catalogs[store.id]?.items.first { $0.id == item.productId }
                    ?? WaterItem(id: item.productId, name: item.productName, brand: item.brand,
                                 currency: "TRY", priceTry: item.unitPrice)
                product.priceTry = item.unitPrice
                return Line(store: store, product: product, count: item.quantity)
            }
            if cart.isEmpty {
                updateCart(lines)
                tab = .cart
            } else {
                repeatLines = lines
                confirmRepeat = true
            }
        } catch StoreAPI.Failure.expired { signOut() }
        catch { orderError = error.localizedDescription }
    }

    // MARK: C06 / C11 · Sepet

    @ViewBuilder private var basket: some View {
        if let store = cart.first?.store {
            filledBasket(store)
        } else {
            emptyBasket
        }
    }

    private func filledBasket(_ store: Branch) -> some View {
        let more = (catalogs[store.id]?.items ?? []).filter { item in
            !item.isGas && item.isAvailable != false
                && !cart.contains { $0.product.id == item.id || $0.product.name == item.name }
        }
        return VStack(spacing: 0) {
            GradNavBar(title: L("home.cart")) { tab = .home }
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    Text(L("shop.your_cart")).font(.system(size: 32, weight: .bold)).tracking(-0.6)
                        .padding(.top, 23).padding(.bottom, 19)
                    HStack(spacing: 16) {
                        StoreLogo(store: store, width: 51, height: 24)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(store.name).font(.system(size: 16, weight: .semibold)).lineLimit(1)
                            Text(L("shop.delivery_to", store.window, TurkishSuffix.dative(selected.area))).font(.system(size: 13, weight: .medium))
                                .foregroundStyle(Grad.muted).lineLimit(1)
                        }
                        Spacer(minLength: 0)
                    }
                    .padding(.horizontal, 14).frame(height: 68)
                    .background(Grad.softBlue, in: .rect(cornerRadius: 16))
                    VStack(spacing: 12) {
                        ForEach(cart) { line in cartRow(line) }
                    }.padding(.top, 17)
                    Text(L("shop.cart_summary")).font(.system(size: 20, weight: .bold)).tracking(-0.6)
                        .padding(.top, 30).padding(.bottom, 12)
                    summaryRow(L("shop.products"), orderMoney(cartTotal))
                    summaryRow(L("shop.delivery"), ShopMock.deliveryIsFree ? L("shop.free") : "—").padding(.top, 15)
                    Rectangle().fill(Grad.line).frame(height: 1).padding(.top, 16)
                    if !more.isEmpty {
                        Text(L("shop.more_from_dealer")).font(.system(size: 20, weight: .bold)).tracking(-0.6)
                            .padding(.top, 0).padding(.bottom, 4)
                        LazyVGrid(columns: [.init(.flexible(), spacing: 7), .init(.flexible())], spacing: 7) {
                            ForEach(more.prefix(2)) { item in
                                Button { add(store, item) } label: { MiniProduct(item: item, store: store) }
                                    .buttonStyle(.plain)
                                    .accessibilityLabel(L("shop.add_to_cart_named", item.name))
                            }
                        }
                    }
                }.padding(.horizontal, 20).padding(.bottom, 16)
            }
            VStack(spacing: 0) {
                Rectangle().fill(Grad.line).frame(height: 1)
                HStack(spacing: 10) {
                    VStack(alignment: .leading, spacing: 3) {
                        Text(L("shop.total")).font(.system(size: 13, weight: .medium)).foregroundStyle(Grad.muted)
                        Text(orderMoney(cartTotal)).font(.system(size: 23, weight: .bold)).lineLimit(1).minimumScaleFactor(0.7)
                    }.frame(width: 100, alignment: .leading)
                    GradPrimaryButton(title: checkoutButtonTitle, action: startCheckout)
                }.padding(.horizontal, 20).padding(.top, 10).padding(.bottom, 6)
            }
        }
        .task(id: store.id) {
            guard sample == nil, catalogs[store.id] == nil else { return }
            catalogs[store.id] = try? await api.catalog(token, address: selected, store: store.id)
        }
    }

    private func cartRow(_ line: Line) -> some View {
        HStack(alignment: .top, spacing: 13) {
            ProductArt(item: line.product, store: line.store)
                .padding(12).frame(width: 64, height: 101)
                .background(Grad.surface, in: .rect(cornerRadius: 12))
            VStack(alignment: .leading, spacing: 0) {
                Text(line.product.name).font(.system(size: 16, weight: .bold)).lineLimit(2).padding(.top, 3)
                Text(line.product.detail).font(.system(size: 13, weight: .medium)).foregroundStyle(Grad.muted)
                    .lineLimit(2).padding(.top, 6)
                Spacer(minLength: 8)
                HStack(spacing: 6) {
                    stepButton("minus", L("shop.decrease_named", line.product.name)) { decrease(line) }
                    Text(L("shop.pieces", line.count)).font(.system(size: 14, weight: .semibold)).foregroundStyle(Grad.muted)
                        .monospacedDigit()
                    stepButton("plus", L("shop.increase_named", line.product.name)) { add(line.store, line.product) }
                    Spacer(minLength: 4)
                    Text(orderMoney(line.product.priceTry * Decimal(line.count))).font(.system(size: 20, weight: .bold))
                        .lineLimit(1).minimumScaleFactor(0.7)
                }
            }
        }
        .padding(11).frame(minHeight: 125)
        .gradCard(border: Grad.line)
        .contextMenu {
            Button(L("shop.remove"), role: .destructive) { updateCart(cart.filter { $0.id != line.id }) }
        }
    }

    private func stepButton(_ icon: String, _ label: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: icon).font(.system(size: 11, weight: .bold)).foregroundStyle(Grad.blue)
                .frame(width: 26, height: 26).background(Grad.softBlue, in: Circle())
                .frame(width: 32, height: 44).contentShape(Rectangle())
        }.buttonStyle(.plain).accessibilityLabel(label)
    }

    private func summaryRow(_ title: String, _ value: String) -> some View {
        HStack {
            Text(title).font(.system(size: 14, weight: .medium)).foregroundStyle(Grad.muted)
            Spacer()
            Text(value).font(.system(size: 14, weight: .semibold))
        }
    }

    private var emptyBasket: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                Text(L("home.cart")).font(.system(size: 31, weight: .bold)).padding(.top, 18)
                Text(L("shop.delivery_address_line", selected.label)).font(.system(size: 15, weight: .medium))
                    .foregroundStyle(Grad.muted).padding(.top, 12)
                VStack(spacing: 0) {
                    Image("shop_cart").renderingMode(.template).foregroundStyle(Grad.blue)
                        .frame(width: 65, height: 65).background(Grad.softBlue, in: .rect(cornerRadius: 20))
                        .accessibilityHidden(true)
                    Text(L("home.cart_empty")).font(.system(size: 22, weight: .bold)).padding(.top, 22)
                    Text(L("shop.empty_cart_detail")).font(.system(size: 14, weight: .medium)).foregroundStyle(Grad.muted)
                        .multilineTextAlignment(.center).padding(.top, 15).padding(.horizontal, 28)
                    Button {
                        branch = nil
                        tab = .home
                    } label: {
                        Text(L("shop.discover_dealers")).font(.system(size: 14, weight: .semibold)).foregroundStyle(.white)
                            .frame(maxWidth: .infinity, minHeight: 46).background(Grad.blue, in: .rect(cornerRadius: 13))
                    }.buttonStyle(.plain).padding(.horizontal, 37).padding(.top, 31)
                }
                .padding(.top, 30).padding(.bottom, 19)
                .frame(maxWidth: .infinity).background(Grad.emptySurface, in: .rect(cornerRadius: 20))
                .padding(.top, 68)
            }.frame(maxWidth: .infinity, alignment: .leading).padding(.horizontal, 20)
        }
    }

    private var checkoutButtonTitle: String {
        switch selected {
        case .nearby: L("shop.add_delivery_address")
        case .saved: L("shop.confirm_cart")
        }
    }

    // MARK: C15 / C16 · Hesabım ve Ayarlar

    private var accountPage: some View {
        VStack(alignment: .leading, spacing: 0) {
            GradTextBack(title: L("access.back"), size: 16) { tab = .home }
            Text(L("home.account")).font(.system(size: 28, weight: .bold)).padding(.top, 2)
                .accessibilityAddTraits(.isHeader)
            Button { settings = true } label: { accountRow(L("shop.settings")) }
                .buttonStyle(.plain).padding(.top, 20)
            Spacer()
        }.padding(.horizontal, 22).padding(.top, 6).frame(maxWidth: .infinity, alignment: .leading)
    }

    private var settingsPage: some View {
        VStack(alignment: .leading, spacing: 0) {
            GradTextBack(title: L("access.back"), size: 16) { settings = false }
            Text(L("shop.settings")).font(.system(size: 28, weight: .bold)).padding(.top, 2)
                .accessibilityAddTraits(.isHeader)
            // Varsayım: Figma C16 boş. Uygulama işlevleri (adres, çıkış) burada aynı satır stiliyle durur.
            VStack(spacing: 10) {
                Menu {
                    ForEach(places) { place in
                        Button(place.summary) { selected = .saved(place); branch = nil; search = ""; tab = .home }
                    }
                } label: { accountRow(L("home.delivery_address"), value: selected.label) }
                Button(action: addAddress) { accountRow(L("access.add_address")) }.buttonStyle(.plain)
                Button(action: signOut) { accountRow(L("home.sign_out"), destructive: true) }.buttonStyle(.plain)
            }.padding(.top, 20)
            Spacer()
        }.padding(.horizontal, 22).padding(.top, 6).frame(maxWidth: .infinity, alignment: .leading)
    }

    private func accountRow(_ title: String, value: String? = nil, destructive: Bool = false) -> some View {
        HStack(spacing: 10) {
            Text(title).font(.system(size: 16, weight: .medium)).foregroundStyle(destructive ? Grad.closedText : Grad.ink)
            Spacer(minLength: 8)
            if let value {
                Text(value).font(.system(size: 14, weight: .medium)).foregroundStyle(Grad.muted).lineLimit(1)
            }
            if !destructive { Text(verbatim: "›").font(.system(size: 20, weight: .medium)).foregroundStyle(Grad.blue) }
        }
        .padding(.horizontal, 16).frame(minHeight: 58)
        .background(.white, in: .rect(cornerRadius: 15))
        .overlay(RoundedRectangle(cornerRadius: 15).strokeBorder(Grad.rowBorder))
        .contentShape(Rectangle())
    }

    private func retryView(_ message: String) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(message).font(.system(size: 14, weight: .medium)).foregroundStyle(Grad.muted)
            Button(L("shop.retry")) { Task { if let branch { await loadCatalog(branch) } else { await reload() } } }
                .font(.system(size: 15, weight: .semibold))
        }
    }

    /// Bitmemiş siparişler (ilk sayfa, en yeni 20 sipariş).
    private func loadActiveOrders() async {
        guard sample == nil, !token.isEmpty else { return }
        do { activeOrders = try await api.orders(token).items.filter { !$0.isFinished }.count }
        catch StoreAPI.Failure.expired { signOut() }
        catch {}
    }

    private func loadProfile() async {
        guard sample == nil, !token.isEmpty else { return }
        do { hasProfile = try await api.profileName(token) != nil }
        catch StoreAPI.Failure.expired { signOut() }
        catch {}   // Bilinmiyorsa yerel kopyaya bakılır.
    }

    private func reload() async {
        loading = true
        error = nil
        defer { loading = false }
        do {
            if let sample {
                stores = sample.map(\.store)
                for data in sample { catalogs[data.store.id] = data }
            } else {
                stores = try await api.stores(token, address: selected)
                catalogs = [:]
            }
        } catch StoreAPI.Failure.expired { signOut() }
        catch { if !Task.isCancelled { self.error = error.localizedDescription } }
    }

    private func loadCatalog(_ store: Branch) async {
        error = nil
        guard sample == nil else { return }
        do { catalogs[store.id] = try await api.catalog(token, address: selected, store: store.id) }
        catch StoreAPI.Failure.expired { signOut() }
        catch { if !Task.isCancelled { self.error = error.localizedDescription } }
    }
}

extension StoreAPI.Destination {
    /// "Karakol" gibi kısa bölge adı; yoksa adres etiketi.
    var area: String {
        switch self {
        case .saved(let place): place.neighborhoodName ?? place.districtName ?? place.name
        case .nearby: label
        }
    }
}

/// Sipariş satırlarından görsel seçimi (ürün görseli sipariş API'sinde yok).
func orderArt(_ order: CustomerOrder) -> String {
    let name = order.items.first?.productName ?? ""
    if name.localizedCaseInsensitiveContains("damacana") || name.contains("19") { return "shop_jug" }
    if name.contains("0,5") || name.contains("0.5") { return "shop_half" }
    return "shop_liter"
}

struct StoreLogo: View {
    let store: Branch
    var width: CGFloat = 38
    var height: CGFloat = 18
    var body: some View {
        AsyncImage(url: store.logoUrl) { image in
            image.resizable().scaledToFit()
        } placeholder: {
            if store.isMey { Image("shop_logo").resizable().scaledToFit() }
            else {
                Text(String(store.name.split(separator: " ").last?.prefix(1) ?? ""))
                    .font(.system(size: 22, weight: .bold))
                    .foregroundStyle(store.name.hasSuffix("B") ? Color("HomeDealerPurple") : Color("HomeDealerTeal"))
            }
        }
        .frame(width: width, height: height)
    }
}

private struct DealerRow: View {
    let store: Branch
    var body: some View {
        let purple = store.name.hasSuffix("B")
        HStack(spacing: 14) {
            StoreLogo(store: store, width: store.isMey ? 38 : 44, height: store.isMey ? 18 : 44)
                .frame(width: 44, height: 44)
                .background(store.isMey ? Grad.logoSurface : Color(purple ? "HomeDealerLilac" : "HomeDealerMint"),
                            in: .rect(cornerRadius: 11))
                .clipShape(.rect(cornerRadius: 11))
            VStack(alignment: .leading, spacing: 7) {
                HStack(spacing: 6) {
                    if let rating = store.rating {
                        Text(verbatim: "★ " + rating.formatted(.number.precision(.fractionLength(1)).locale(.current)))
                            .font(.system(size: 12, weight: .bold)).foregroundStyle(.white)
                            .frame(minWidth: 43, minHeight: 21).background(Grad.rating, in: .rect(cornerRadius: 6))
                    }
                    Text(store.name).font(.system(size: 17, weight: .bold)).lineLimit(1)
                }
                Text(store.info).font(.system(size: 12, weight: .medium)).foregroundStyle(Grad.muted).lineLimit(1)
            }
            Spacer(minLength: 0)
            if !store.isOpen {
                Text(L("home.closed")).font(.system(size: 12, weight: .bold)).foregroundStyle(Grad.closedText)
                    .frame(minWidth: 53, minHeight: 21).background(Grad.closedSurface, in: .rect(cornerRadius: 6))
            }
            Text(verbatim: "›").font(.system(size: 24, weight: .medium)).foregroundStyle(Grad.muted).accessibilityHidden(true)
        }
        .padding(.leading, 13).padding(.trailing, 18).frame(minHeight: 76)
        .gradCard(radius: 14)
        .contentShape(Rectangle())
    }
}

struct ProductArt: View {
    let item: WaterItem
    let store: Branch
    var body: some View {
        if let png = item.imagePng, png.utf8.count <= 174_764,
           let data = Data(base64Encoded: png), let image = UIImage(data: data) {
            Image(uiImage: image).resizable().scaledToFit()
        } else {
            remoteArt
        }
    }

    private var remoteArt: some View {
        AsyncImage(url: item.imageUrl?.scheme == "https" ? item.imageUrl : nil) { image in
            image.resizable().scaledToFit()
        } placeholder: {
            if !item.isGas && (store.isMey || item.brand.localizedCaseInsensitiveContains("mey su")) {
                Image(item.jug ? "shop_jug" : (item.unitVolumeMl ?? 0) < 1000 ? "shop_half" : "shop_liter")
                    .resizable().scaledToFit()
            } else if item.isGas {
                Image(systemName: "flame.fill").resizable().scaledToFit().foregroundStyle(.orange).padding(18)
            } else {
                Image(systemName: "waterbottle.fill").resizable().scaledToFit().foregroundStyle(Grad.blue).padding(14)
            }
        }
    }
}

/// Figma C2 ürün kartı: 170 × 254, köşe 17, kenarlık #DCE6EF.
private struct ProductCard: View {
    let item: WaterItem
    let store: Branch
    let open: () -> Void
    let add: () -> Void
    var body: some View {
        let canAdd = store.isOpen && item.isAvailable != false
        VStack(alignment: .leading, spacing: 0) {
            Button(action: open) {
                VStack(alignment: .leading, spacing: 0) {
                    ProductArt(item: item, store: store)
                        .frame(height: item.jug ? 111 : 105).padding(.top, 8)
                        .frame(maxWidth: .infinity, minHeight: 126, alignment: .top)
                        .background(Grad.softBlue, in: .rect(cornerRadius: 12))
                    Text(item.name).font(.system(size: 15, weight: .bold)).lineLimit(2)
                        .fixedSize(horizontal: false, vertical: true).padding(.top, 10)
                    Text(item.detail).font(.system(size: 12, weight: .medium)).foregroundStyle(Grad.muted)
                        .lineLimit(2).padding(.top, 6)
                }
                .frame(maxWidth: .infinity, alignment: .leading).contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityHint(L("shop.open_product"))
            Spacer(minLength: 6)
            HStack(alignment: .top, spacing: 2) {
                Text(item.price).font(.system(size: 18, weight: .bold)).minimumScaleFactor(0.7).lineLimit(1)
                Spacer(minLength: 0)
                Button(action: add) {
                    Image("shop_add").saturation(canAdd ? 1 : 0).opacity(canAdd ? 1 : 0.55)
                }
                .buttonStyle(.plain)
                .disabled(!canAdd)
                .accessibilityLabel(L("shop.add_to_cart_named", item.name))
                .padding(.top, 14)
            }
        }
        .padding(7).padding(.bottom, 1)
        .frame(maxWidth: .infinity, minHeight: 254, alignment: .top)
        .gradCard(radius: 17, border: Grad.cardBorder)
    }
}

/// Figma C06 "Bayiden diğer ürünler" kutusu.
private struct MiniProduct: View {
    let item: WaterItem
    let store: Branch
    var body: some View {
        HStack(spacing: 5) {
            ProductArt(item: item, store: store).frame(width: 25, height: 60).frame(width: 51, height: 75)
            VStack(alignment: .leading, spacing: 7) {
                Text(item.name).font(.system(size: 13, weight: .semibold)).lineLimit(2)
                Text(item.price).font(.system(size: 15, weight: .bold))
            }
            Spacer(minLength: 0)
        }
        .padding(8).frame(maxWidth: .infinity, minHeight: 91)
        .background(Grad.surface, in: .rect(cornerRadius: 14))
        .contentShape(Rectangle())
    }
}

private struct RepeatOrder: View {
    let title: String
    let detail: String
    let art: String
    let busy: Bool
    var api: StoreAPI? = nil
    var token = ""
    var productID: UUID? = nil
    let repeatOrder: () -> Void
    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(L("home.last_order")).font(.system(size: 20, weight: .bold)).accessibilityAddTraits(.isHeader)
            HStack(spacing: 0) {
                ProductPicture(api: api, token: token, id: productID, fallback: art)
                    .frame(width: 48, height: 86).padding(.leading, 5)
                VStack(alignment: .leading, spacing: 4) {
                    Text(title).font(.system(size: 17, weight: .semibold)).lineLimit(1)
                    Text(detail).font(.system(size: 15, weight: .medium)).foregroundStyle(Grad.muted).lineLimit(2)
                }.padding(.leading, 24)
                Spacer(minLength: 8)
                Button(action: repeatOrder) {
                    Text(L("home.reorder")).font(.system(size: 16, weight: .semibold)).foregroundStyle(Grad.blue)
                        .frame(width: 107, height: 44).background(Grad.repeatSurface, in: .rect(cornerRadius: 15))
                }.buttonStyle(.plain).disabled(busy)
            }
        }.padding(.top, 12).padding(.horizontal, 5)
    }
}

// MARK: C3 · Ürün detayı

private struct ProductDetail: View {
    let store: Branch
    let product: WaterItem
    let siblings: [WaterItem]
    let accountKey: String?
    let add: (WaterItem) -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var withDeposit = false
    @State private var prefs = DeliveryPreferences()

    /// Aynı hacimli depozitolu karşılık: katalogda daha pahalı ikinci damacana.
    private var depositVariant: WaterItem? {
        guard product.jug else { return nil }
        return siblings.filter { $0.id != product.id && $0.jug && $0.unitVolumeMl == product.unitVolumeMl }
            .first { $0.priceTry > product.priceTry }
    }
    private var baseIsDeposit: Bool {
        product.jug && siblings.contains { $0.id != product.id && $0.jug && $0.unitVolumeMl == product.unitVolumeMl && $0.priceTry < product.priceTry }
    }
    private var chosen: WaterItem { withDeposit ? (depositVariant ?? product) : product }
    private var canAdd: Bool { store.isOpen && chosen.isAvailable != false }

    var body: some View {
        VStack(spacing: 0) {
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    GradTextBack(title: store.name, size: 17) { dismiss() }
                    ProductArt(item: product, store: store).frame(height: 158).frame(maxWidth: .infinity)
                        .padding(.top, 0)
                    Rectangle().fill(Grad.line).frame(height: 1).padding(.top, 10)
                    Text(product.brand).font(.system(size: 15, weight: .semibold)).foregroundStyle(Grad.muted).padding(.top, 12)
                    HStack(alignment: .firstTextBaseline) {
                        Text(product.name).font(.system(size: 27, weight: .bold)).tracking(-0.8)
                        Spacer()
                        Text(chosen.price).font(.system(size: 22, weight: .bold)).foregroundStyle(Grad.blue)
                    }.padding(.top, 4)
                    if product.jug && !baseIsDeposit {
                        Text(L("shop.empty_jug_question")).font(.system(size: 16, weight: .semibold)).padding(.top, 8)
                        option(selected: !withDeposit, title: L("shop.have_empty_jug"), detail: L("shop.have_empty_jug_detail")) {
                            withDeposit = false
                        }.padding(.top, 12)
                        if let variant = depositVariant {
                            option(selected: withDeposit, title: L("shop.no_empty_jug"),
                                   detail: L("shop.deposit_added", orderMoney(variant.priceTry - product.priceTry))) {
                                withDeposit = true
                            }.padding(.top, 13)
                        }
                    } else {
                        Text(product.detail).font(.system(size: 15, weight: .medium)).foregroundStyle(Grad.muted).padding(.top, 8)
                    }
                    Text(L("shop.delivery_method")).font(.system(size: 16, weight: .semibold)).padding(.top, 21)
                    HStack(spacing: 8) {
                        checkChip(L("shop.leave_at_door_short"), $prefs.leaveAtDoor)
                        checkChip(L("shop.no_bell"), $prefs.noBell)
                    }.padding(.top, 9)
                    Text(L("shop.delivery_note")).font(.system(size: 14, weight: .semibold)).padding(.top, 14)
                    TextField("", text: $prefs.note, prompt: Text(L("shop.delivery_note_hint")).foregroundStyle(Color(red: 0.35, green: 0.42, blue: 0.48)),
                              axis: .vertical)
                        .font(.system(size: 13)).lineLimit(2...3)
                        .padding(11).frame(minHeight: 64, alignment: .topLeading)
                        .gradCard(radius: 10).padding(.top, 9)
                }.padding(.horizontal, 20).padding(.top, 10).padding(.bottom, 16)
            }
            VStack(spacing: 0) {
                Rectangle().fill(Grad.line).frame(height: 1)
                GradPrimaryButton(title: L("shop.add_to_cart_price", chosen.price), enabled: canAdd) {
                    prefs.save(accountKey)
                    add(chosen)
                }.padding(.horizontal, 20).padding(.top, 20).padding(.bottom, 8)
            }
        }
        .foregroundStyle(Grad.ink)
        .background(.white)
        .onAppear { prefs = DeliveryPreferences.load(accountKey) }
    }

    private func option(selected: Bool, title: String, detail: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 14) {
                Text(verbatim: selected ? "●" : "○").font(.system(size: 21, weight: .medium))
                    .foregroundStyle(selected ? Grad.blue : Grad.optionMuted).frame(width: 19)
                VStack(alignment: .leading, spacing: 9) {
                    Text(title).font(.system(size: 16, weight: .semibold)).foregroundStyle(Grad.ink)
                    Text(detail).font(.system(size: 14, weight: .medium)).foregroundStyle(Grad.muted)
                }
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 13).frame(minHeight: 68)
            .background(selected ? Grad.selectedSurface : .white, in: .rect(cornerRadius: 14))
            .overlay(RoundedRectangle(cornerRadius: 14).strokeBorder(selected ? Grad.blue : Grad.optionBorder))
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }

    private func checkChip(_ title: String, _ value: Binding<Bool>) -> some View {
        Button { value.wrappedValue.toggle() } label: {
            HStack(spacing: 8) {
                GradCheckbox(checked: value.wrappedValue)
                Text(title).font(.system(size: 13, weight: .semibold)).foregroundStyle(Grad.ink).lineLimit(1)
                    .minimumScaleFactor(0.8)
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 9).frame(maxWidth: .infinity, minHeight: 40)
            .gradCard(radius: 10).contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(value.wrappedValue ? .isSelected : [])
    }
}

#if DEBUG
struct ShopExample: View {
    let showCatalog: Bool
    var showBasket = false
    var filledBasket = false
    var showAccount = false
    init(showCatalog: Bool, showBasket: Bool = false, filledBasket: Bool = false, showAccount: Bool = false) {
        self.showCatalog = showCatalog; self.showBasket = showBasket
        self.filledBasket = filledBasket; self.showAccount = showAccount
        if filledBasket {
            let store = Branch(id: Self.catalogID, name: "Mey Su Mağusa", statusLabel: "25–40 dk",
                               isOpen: true, logoUrl: nil, averageDeliveryMinutes: 33)
            let line = Line(store: store, product: stores[0].items[0], count: 1)
            UserDefaults.standard.set(try? JSONEncoder().encode([line]), forKey: "customer.cart.v2.preview.basket")
        }
    }
    private static let catalogID = UUID()
    private let stores: [StoreCatalog] = {
        let products = [("19 L damacana", 19000, 1, 100, "Boş damacana teslimi"),
                        ("19 L damacana", 19000, 1, 250, "Depozitolu sipariş"),
                        ("6 × 1 L", 1000, 6, 90, "6 litre · tek paket"),
                        ("24 × 0,5 L", 500, 24, 180, "12 litre · tek paket")].map {
            WaterItem(id: UUID(), name: $0.0, brand: "Mey Su", currency: "TRY", unitVolumeMl: $0.1,
                      packCount: $0.2, priceTry: Decimal($0.3), description: $0.4, category: "water")
        }
        return [("Mey Su", 4.8, 33, "09:00–23:00"), ("Firma A", 4.6, 28, "08:30–23:00"),
                ("Firma B", 4.7, 38, "10:00–18:00")].map {
            StoreCatalog(store: Branch(id: UUID(), name: $0.0, statusLabel: "Açık", isOpen: $0.0 != "Firma B",
                logoUrl: nil, rating: $0.1, averageDeliveryMinutes: $0.2, workingHours: $0.3), items: products)
        }
    }()
    var body: some View {
        let place = DeliveryPlace(id: UUID(), name: "Ev", streetAddress: "Karakol, Gazimağusa", addressDetails: nil,
                                  neighborhoodName: "Karakol", districtName: "Gazimağusa")
        let catalogStore = Branch(id: Self.catalogID, name: "Mey Su Mağusa", statusLabel: "25–40 dk",
                                  isOpen: true, logoUrl: nil, averageDeliveryMinutes: 33)
        let catalog = StoreCatalog(store: catalogStore, items: stores[0].items)
        StoreBrowser(api: StoreAPI(base: nil), token: "", places: [place], selected: .constant(.saved(place)),
                     addAddress: {}, signOut: {}, accountKey: filledBasket ? "preview.basket" : nil,
                     maskedPhone: "+90 5XX ••• •• XX",
                     sample: showCatalog || filledBasket ? [catalog] : stores,
                     initialStore: showCatalog ? catalogStore : nil, previewBasket: showBasket || filledBasket,
                     previewAccount: showAccount)
    }
}
#Preview("C1 · Keşfet") { ShopExample(showCatalog: false) }
#Preview("C2 · Katalog") { ShopExample(showCatalog: true) }
#Preview("C06 · Sepet") { ShopExample(showCatalog: false, filledBasket: true) }
#Preview("C11 · Boş sepet") { ShopExample(showCatalog: false, showBasket: true) }
#Preview("C15 · Hesabım") { ShopExample(showCatalog: false, showAccount: true) }
#endif
