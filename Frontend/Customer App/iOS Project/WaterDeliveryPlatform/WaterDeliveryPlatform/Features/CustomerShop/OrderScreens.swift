import SwiftUI

// MARK: Sepeti onayla → C07 / C08 → C09 → C5 → C0

struct CheckoutFlow: View {
    let api: StoreAPI
    let token: String
    let draft: OrderDraft
    let address: DeliveryPlace
    var storeWindow: String? = nil
    var details: [UUID: String] = [:]
    let accountKey: String?
    let maskedPhone: String?
    let needsProfile: Bool
    let expired: () -> Void
    let placed: (CustomerOrder) -> Void

    private enum Step { case intro, profile, payment }
    @Environment(\.dismiss) private var dismiss
    @State private var step: Step?

    var body: some View {
        Group {
            switch step ?? (needsProfile ? .intro : .payment) {
            case .intro:
                InfoPrompt(close: { dismiss() }) { withAnimation { step = .profile } }
                    .presentationBackground(.clear)
            case .profile:
                ProfileForm(api: api, token: token, accountKey: accountKey, maskedPhone: maskedPhone, back: { dismiss() }) {
                    step = .payment
                }
            case .payment:
                OrderCheckout(api: api, token: token, draft: draft, address: address, storeWindow: storeWindow,
                              details: details, accountKey: accountKey, maskedPhone: maskedPhone,
                              expired: expired, placed: placed)
            }
        }
    }
}

/// C07 · Bilgi teyidi alt paneli.
private struct InfoPrompt: View {
    let close: () -> Void
    let next: () -> Void
    var body: some View {
        ZStack(alignment: .bottom) {
            Grad.ink.opacity(0.48).ignoresSafeArea()
                .onTapGesture(perform: close)
                .accessibilityLabel(L("home.close"))
                .accessibilityAddTraits(.isButton)
            VStack(alignment: .leading, spacing: 0) {
                Capsule().fill(Grad.line).frame(width: 39, height: 4).frame(maxWidth: .infinity).padding(.top, 10)
                HStack(alignment: .top) {
                    Text(L("shop.delivery_info")).font(.system(size: 12, weight: .semibold)).foregroundStyle(Grad.blue)
                        .padding(.horizontal, 10).frame(height: 29).background(Grad.softBlue, in: .rect(cornerRadius: 9))
                        .padding(.top, 10)
                    Spacer()
                    Button(action: close) {
                        Text(verbatim: "×").font(.system(size: 23, weight: .semibold)).foregroundStyle(Grad.blue)
                            .frame(width: 44, height: 44).background(Grad.softBlue, in: .rect(cornerRadius: 12))
                    }.buttonStyle(.plain).accessibilityLabel(L("home.close"))
                }.padding(.top, 11)
                Text(L("shop.one_step_left")).font(.system(size: 28, weight: .bold)).tracking(-0.6).padding(.top, 11)
                Text(L("shop.one_step_detail")).font(.system(size: 16, weight: .medium)).foregroundStyle(Grad.muted)
                    .lineSpacing(5).padding(.top, 12).fixedSize(horizontal: false, vertical: true)
                GradPrimaryButton(title: L("shop.check_my_info"), action: next).padding(.top, 24)
            }
            .padding(.horizontal, 20).padding(.bottom, 12)
            .background(.white, in: UnevenRoundedRectangle(topLeadingRadius: 26, topTrailingRadius: 26))
            .background(alignment: .bottom) { Color.white.frame(height: 40).offset(y: 40).ignoresSafeArea() }
        }
        .foregroundStyle(Grad.ink)
    }
}

/// C08 · Müşteri bilgileri.
private struct ProfileForm: View {
    let api: StoreAPI
    let token: String
    let accountKey: String?
    let maskedPhone: String?
    let back: () -> Void
    let next: () -> Void

    @State private var first = ""
    @State private var last = ""
    @State private var saving = false
    @State private var error: String?
    @FocusState private var focus: Int?

    private var valid: Bool {
        !first.trimmingCharacters(in: .whitespaces).isEmpty && !last.trimmingCharacters(in: .whitespaces).isEmpty
    }

    var body: some View {
        VStack(spacing: 0) {
            GradNavBar(title: L("shop.customer_info"), back: back)
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    Text(L("shop.check_info_title")).font(.system(size: 30, weight: .bold)).tracking(-0.6).padding(.top, 39)
                    Text(L("shop.check_info_detail")).font(.system(size: 16, weight: .medium)).foregroundStyle(Grad.muted)
                        .lineSpacing(4).padding(.top, 15)
                    field(L("shop.first_name"), L("shop.first_name_hint"), $first, 0).padding(.top, 27)
                    field(L("shop.last_name"), L("shop.last_name_hint"), $last, 1).padding(.top, 17)
                    VStack(alignment: .leading, spacing: 9) {
                        Text(L("shop.verified_phone")).font(.system(size: 13, weight: .semibold)).foregroundStyle(Grad.verifiedText)
                        Text(maskedPhone ?? "+90 5XX XXX XX XX").font(.system(size: 16, weight: .semibold))
                    }
                    .padding(.horizontal, 14).frame(maxWidth: .infinity, minHeight: 80, alignment: .leading)
                    .background(Grad.verifiedSurface, in: .rect(cornerRadius: 15)).padding(.top, 21)
                    if let error {
                        Text(error).font(.system(size: 14, weight: .medium)).foregroundStyle(Grad.closedText).padding(.top, 14)
                    }
                }.padding(.horizontal, 20)
            }
            .scrollDismissesKeyboard(.interactively)
            GradPrimaryButton(title: L("shop.continue_to_payment"), enabled: !saving) {
                guard valid else {
                    focus = first.trimmingCharacters(in: .whitespaces).isEmpty ? 0 : 1
                    return
                }
                Task { await save() }
            }.padding(.horizontal, 20).padding(.bottom, 8)
        }
        .foregroundStyle(Grad.ink).background(.white)
        .onAppear {
            if let saved = CustomerProfileStore(accountKey: accountKey).name { first = saved.first; last = saved.last }
        }
        .task {
            guard !token.isEmpty, let name = try? await api.profileName(token), first.isEmpty, last.isEmpty else { return }
            first = name.first
            last = name.last
        }
    }

    /// `PATCH /auth/profile`; the local copy only pre-fills the form next time.
    private func save() async {
        let first = first.trimmingCharacters(in: .whitespaces), last = last.trimmingCharacters(in: .whitespaces)
        saving = true
        error = nil
        defer { saving = false }
        do {
            if !token.isEmpty { try await api.updateProfile(token, first: first, last: last) }
            CustomerProfileStore(accountKey: accountKey).save(first: first, last: last)
            next()
        } catch {
            self.error = L("shop.profile_save_failed")
        }
    }

    private func field(_ label: String, _ hint: String, _ text: Binding<String>, _ index: Int) -> some View {
        VStack(alignment: .leading, spacing: 7) {
            Text(label).font(.system(size: 14, weight: .semibold))
            TextField("", text: text, prompt: Text(hint).foregroundStyle(Grad.muted))
                .font(.system(size: 16, weight: .medium))
                .textContentType(index == 0 ? .givenName : .familyName)
                .focused($focus, equals: index)
                .submitLabel(index == 0 ? .next : .done)
                .onSubmit { focus = index == 0 ? 1 : nil }
                .padding(.horizontal, 14).frame(height: 55)
                .gradCard(radius: 14, border: focus == index ? Grad.blue : Grad.line)
                .accessibilityLabel(label)
        }
    }
}

// MARK: C09 · Ödeme

struct OrderCheckout: View {
    let api: StoreAPI
    let token: String
    let draft: OrderDraft
    let address: DeliveryPlace
    var storeWindow: String? = nil
    var details: [UUID: String] = [:]
    var accountKey: String? = nil
    var maskedPhone: String? = nil
    let expired: () -> Void
    let placed: (CustomerOrder) -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var payment: PaymentMethod? = .cash
    @State private var quote: OrderQuote?
    @State private var order: CustomerOrder?
    @State private var requestKey: UUID?
    @State private var busy = false
    @State private var error: String?
    @State private var tracking = false
    @State private var agreed = false
    @State private var prefs = DeliveryPreferences()
    @State private var document: String?

    private var locked: Bool { busy || requestKey != nil }
    /// Teslimat notu C3'te yazılır ve siparişe `customerNote` olarak gider.
    private var noted: OrderDraft {
        var result = draft
        result.note = prefs.note
        return result
    }

    var body: some View {
        Group {
            if let order, order.needsPayment, !tracking {
                VStack(spacing: 0) {
                    GradNavBar(title: L("shop.online_payment"))
                    SandboxPayment(api: api, token: token, order: order, expired: expired) { updated in
                        self.order = updated
                        tracking = true
                    }
                }
            } else if let order, tracking {
                OrderDetail(api: api, token: token, initial: order, expired: expired, reorder: nil,
                            backTitle: L("shop.home_page")) { dismiss() }
            } else if let order {
                OrderPlaced(order: order, api: api, token: token) { tracking = true }
            } else {
                summary
            }
        }
        .foregroundStyle(Grad.ink).background(.white)
        .interactiveDismissDisabled(locked)
        .task { prefs = DeliveryPreferences.load(accountKey); if quote == nil { await loadQuote() } }
        .onChange(of: prefs) { _, value in value.save(accountKey) }
        .sheet(item: Binding(get: { document.map(DocumentID.init) }, set: { document = $0?.id })) { item in
            DocumentSheet(title: item.id)
        }
    }

    private var summary: some View {
        VStack(spacing: 0) {
            GradNavBar(title: L("shop.payment"), back: locked ? nil : { dismiss() })
            ScrollView {
                VStack(spacing: 16) {
                    addressCard
                    orderCard
                    paymentCard
                    preferencesCard
                    documentsCard
                    if let error {
                        Text(error).font(.system(size: 14, weight: .medium)).foregroundStyle(Grad.closedText)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .accessibilityAddTraits(.updatesFrequently)
                    }
                }.padding(.horizontal, 20).padding(.top, 18).padding(.bottom, 20)
            }
            footer
        }
    }

    /// Teslimat adresinin gerçek Google haritası; koordinat veya anahtar yoksa çizim.
    @ViewBuilder private var addressMap: some View {
        if let latitude = address.latitude, let longitude = address.longitude, LiveDeliveryMaps.isConfigured,
           ProcessInfo.processInfo.environment["XCODE_RUNNING_FOR_PREVIEWS"] != "1" {
            LiveDeliveryMap(coordinate: .init(latitude: latitude, longitude: longitude), interactive: false)
        } else {
            Image("AddressMap").resizable().scaledToFill()
        }
    }

    private var addressCard: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(alignment: .firstTextBaseline) {
                cardTitle(L("home.delivery_address"))
                Spacer()
                if let maskedPhone { Text(maskedPhone).font(.system(size: 12, weight: .medium)).foregroundStyle(Grad.muted) }
            }
            HStack(alignment: .top, spacing: 12) {
                addressMap.frame(width: 77, height: 77)
                    .background(Grad.softBlue).clipShape(.rect(cornerRadius: 11)).accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 4) {
                    Text(address.name + " · " + (address.neighborhoodName ?? address.districtName ?? address.streetAddress))
                        .font(.system(size: 16, weight: .semibold)).lineLimit(2)
                    Text([address.streetAddress, address.addressDetails].compactMap { $0?.isEmpty == false ? $0 : nil }
                        .joined(separator: ", "))
                        .font(.system(size: 13, weight: .medium)).foregroundStyle(Grad.muted).lineSpacing(2)
                    if let district = address.districtName {
                        Text(district).font(.system(size: 13, weight: .medium)).foregroundStyle(Grad.muted)
                    }
                }
                Spacer(minLength: 0)
            }.padding(.top, 14)
        }.cardPadding()
    }

    private var orderCard: some View {
        VStack(alignment: .leading, spacing: 0) {
            cardTitle(L("shop.order_summary"))
            if let quote {
                Text([quote.storeName, storeWindow].compactMap { $0 }.joined(separator: " · "))
                    .font(.system(size: 13, weight: .medium)).foregroundStyle(Grad.muted).padding(.top, 4)
                VStack(alignment: .leading, spacing: 10) {
                    ForEach(quote.items) { item in
                        HStack(spacing: 12) {
                            ProductPicture(api: api, token: token, id: item.productId, fallback: lineArt(item.productName))
                                .frame(width: 27, height: 49)
                                .frame(width: 38, height: 57).background(Grad.softBlue, in: .rect(cornerRadius: 8))
                            VStack(alignment: .leading, spacing: 3) {
                                Text("\(item.quantity) × " + item.productName).font(.system(size: 15, weight: .semibold))
                                Text(details[item.productId] ?? item.brand).font(.system(size: 12, weight: .medium))
                                    .foregroundStyle(Grad.muted)
                            }
                            Spacer(minLength: 0)
                        }
                    }
                }.padding(.top, 14)
                Rectangle().fill(Grad.line).frame(height: 1).padding(.top, 14)
                VStack(spacing: 5) {
                    totalRow(L("shop.subtotal"), orderMoney(quote.subtotal))
                    if quote.depositTotal > 0 { totalRow(L("shop.deposit"), orderMoney(quote.depositTotal)) }
                    totalRow(L("shop.delivery"), ShopMock.deliveryIsFree ? L("shop.free") : "—")
                }.padding(.top, 12)
            } else if busy {
                ProgressView().frame(maxWidth: .infinity).padding(.vertical, 20)
            } else {
                Text(L("shop.summary_unavailable")).font(.system(size: 13, weight: .medium)).foregroundStyle(Grad.muted)
                    .padding(.top, 6)
            }
        }.cardPadding()
    }

    private var paymentCard: some View {
        VStack(alignment: .leading, spacing: 0) {
            cardTitle(L("shop.payment_method"))
            VStack(spacing: 8) {
                ForEach(PaymentMethod.allCases) { method in
                    let chosen = payment == method
                    Button {
                        guard payment != method, requestKey == nil else { return }
                        payment = method
                        quote = nil
                        Task { await loadQuote() }
                    } label: {
                        HStack {
                            Text(method.title).font(.system(size: 14, weight: .semibold))
                            Spacer()
                            if chosen { Image(systemName: "checkmark").font(.system(size: 13, weight: .bold)).foregroundStyle(Grad.blue) }
                        }
                        .padding(.horizontal, 11).frame(minHeight: 45)
                        .background(chosen ? Grad.selectedSurface : Grad.surface, in: .rect(cornerRadius: 10))
                        .overlay(RoundedRectangle(cornerRadius: 10).strokeBorder(chosen ? Grad.blue : Grad.line))
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain).disabled(locked)
                    .accessibilityAddTraits(chosen ? .isSelected : [])
                }
            }.padding(.top, 10)
            if payment == .online {
                Text(L("shop.test_payment_note")).font(.system(size: 12, weight: .medium)).foregroundStyle(Grad.muted).padding(.top, 8)
            }
        }.cardPadding()
    }

    private var preferencesCard: some View {
        VStack(alignment: .leading, spacing: 0) {
            cardTitle(L("shop.delivery_preferences"))
            preference(L("shop.leave_at_door"), L("shop.leave_at_door_detail"), $prefs.leaveAtDoor).padding(.top, 14)
            Rectangle().fill(Grad.line).frame(height: 1).padding(.vertical, 9)
            preference(L("shop.no_bell"), L("shop.no_bell_detail"), $prefs.noBell)
        }.cardPadding()
    }

    private var documentsCard: some View {
        VStack(alignment: .leading, spacing: 0) {
            cardTitle(L("shop.order_documents"))
            Button(L("shop.preliminary_form")) { document = L("shop.preliminary_form") }
                .font(.system(size: 14, weight: .semibold)).foregroundStyle(Grad.blue).frame(minHeight: 30).padding(.top, 8)
            Button(L("shop.distance_contract")) { document = L("shop.distance_contract") }
                .font(.system(size: 14, weight: .semibold)).foregroundStyle(Grad.blue).frame(minHeight: 30)
            Text(L("shop.documents_draft")).font(.system(size: 12, weight: .medium)).foregroundStyle(Grad.muted).padding(.top, 2)
        }.cardPadding()
    }

    private var footer: some View {
        VStack(spacing: 0) {
            Rectangle().fill(Grad.line).frame(height: 1)
            Button { agreed.toggle() } label: {
                HStack(spacing: 11) {
                    GradCheckbox(checked: agreed, size: 23, radius: 6, border: Grad.blue)
                    Text(L("shop.documents_consent")).font(.system(size: 13, weight: .medium)).foregroundStyle(Grad.ink)
                    Spacer(minLength: 0)
                }.frame(minHeight: 44).contentShape(Rectangle())
            }
            .buttonStyle(.plain).padding(.top, 6)
            .accessibilityAddTraits(agreed ? .isSelected : [])
            HStack(spacing: 10) {
                VStack(alignment: .leading, spacing: 1) {
                    Text(L("shop.total")).font(.system(size: 12, weight: .medium)).foregroundStyle(Grad.muted)
                    Text(quote.map { orderMoney($0.total) } ?? "—").font(.system(size: 22, weight: .bold))
                        .lineLimit(1).minimumScaleFactor(0.7)
                }.frame(width: 100, alignment: .leading)
                if busy {
                    ProgressView().frame(maxWidth: .infinity, minHeight: 54).background(Grad.softBlue, in: .rect(cornerRadius: 14))
                } else if quote == nil {
                    GradPrimaryButton(title: L("shop.refresh_preview"), enabled: payment != nil) { Task { await loadQuote() } }
                } else {
                    GradPrimaryButton(title: L(requestKey == nil ? "shop.complete_order" : "shop.retry_confirmation"),
                                      enabled: agreed) { Task { await submit() } }
                }
            }.padding(.top, 4)
        }.padding(.horizontal, 20).padding(.bottom, 6).background(.white)
    }

    private func cardTitle(_ text: String) -> some View {
        Text(text).font(.system(size: 19, weight: .bold)).tracking(-0.6).accessibilityAddTraits(.isHeader)
    }

    private func totalRow(_ title: String, _ value: String) -> some View {
        HStack {
            Text(title).font(.system(size: 14, weight: .medium)).foregroundStyle(Grad.muted)
            Spacer()
            Text(value).font(.system(size: 14, weight: .semibold))
        }
    }

    private func preference(_ title: String, _ detail: String, _ value: Binding<Bool>) -> some View {
        HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 1) {
                Text(title).font(.system(size: 14, weight: .semibold))
                Text(detail).font(.system(size: 12, weight: .medium)).foregroundStyle(Grad.muted)
            }
            Spacer(minLength: 0)
            GradSwitch(isOn: value).accessibilityLabel(title)
        }
    }

    private func loadQuote(keepError: Bool = false) async {
        guard !busy, !token.isEmpty, let payment else { return }
        if !keepError { error = nil }
        busy = true
        defer { busy = false }
        do { quote = try await api.orderPreview(token, noted, payment: payment) }
        catch is CancellationError {}
        catch StoreAPI.Failure.expired { expired() }
        catch { self.error = error.localizedDescription }
    }

    private func submit() async {
        guard !busy, let quote, let payment else { return }
        busy = true
        error = nil
        let key = requestKey ?? UUID()
        requestKey = key
        do {
            let created = try await api.createOrder(token, draft: noted, payment: payment, quoteID: quote.quoteId, key: key)
            requestKey = nil
            order = created
            placed(created)
        } catch StoreAPI.Failure.expired {
            expired()
        } catch let failure as OrderFailure where [400, 403, 404, 409, 422].contains(failure.status) {
            requestKey = nil
            error = failure.localizedDescription
            if failure.code == "quote_changed" {
                self.quote = nil
                busy = false
                await loadQuote(keepError: true)
            } else if failure.code == "idempotency_conflict" {
                self.quote = nil
            }
        } catch {
            self.error = L("shop.order_result_unknown")
        }
        busy = false
    }
}

private struct DocumentID: Identifiable { let id: String }

/// MOCK: Sözleşme metinleri backend'den gelmiyor.
private struct DocumentSheet: View {
    let title: String
    @Environment(\.dismiss) private var dismiss
    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            GradTextBack(title: L("access.back")) { dismiss() }
            Text(title).font(.system(size: 26, weight: .bold))
            Text(L("shop.document_placeholder")).font(.system(size: 15, weight: .medium)).foregroundStyle(Grad.muted)
            Spacer()
        }
        .padding(20).foregroundStyle(Grad.ink)
        .presentationDetents([.medium, .large])
    }
}

private extension View {
    func cardPadding() -> some View {
        padding(.horizontal, 15).padding(.top, 13).padding(.bottom, 17)
            .frame(maxWidth: .infinity, alignment: .leading)
            .gradCard()
    }
}

private func lineArt(_ name: String) -> String {
    if name.localizedCaseInsensitiveContains("damacana") || name.contains("19") { return "shop_jug" }
    if name.contains("0,5") || name.contains("0.5") { return "shop_half" }
    return "shop_liter"
}

// MARK: C5 · Siparişin alındı

private struct OrderPlaced: View {
    let order: CustomerOrder
    var api: StoreAPI? = nil
    var token = ""
    let track: () -> Void
    var body: some View {
        VStack(spacing: 0) {
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    Text(verbatim: order.storeName + "   /   #\(order.orderNumber)").font(.system(size: 15, weight: .semibold))
                        .foregroundStyle(Grad.blue).padding(.top, 14)
                    Text(L("shop.order_received")).font(.system(size: 29, weight: .bold)).tracking(-0.9).padding(.top, 18)
                        .accessibilityAddTraits(.isHeader)
                    ProductPicture(api: api, token: token, id: order.items.first?.productId, fallback: orderArt(order))
                        .frame(height: 188).frame(maxWidth: .infinity)
                        .frame(height: 232).accessibilityHidden(true).padding(.top, 2)
                    StatusPill(status: order.status).padding(.top, 30)
                    Text(L("shop.order_received_detail", order.storeName)).font(.system(size: 18, weight: .medium))
                        .foregroundStyle(Grad.muted).padding(.top, 24).fixedSize(horizontal: false, vertical: true)
                    VStack(alignment: .leading, spacing: 8) {
                        Text(order.items.map { "\($0.quantity) × " + $0.productName }.joined(separator: ", "))
                            .font(.system(size: 16, weight: .semibold))
                        Text([order.address.neighborhoodName ?? order.address.name, orderMoney(order.total),
                              orderTime(order.createdAtUtc)].joined(separator: "   ·   "))
                            .font(.system(size: 13, weight: .medium)).foregroundStyle(Grad.muted)
                    }
                    .padding(.horizontal, 18).frame(maxWidth: .infinity, minHeight: 78, alignment: .leading)
                    .gradCard().padding(.top, 40)
                }.padding(.horizontal, 20)
            }
            GradPrimaryButton(title: L("shop.track_order"), action: track).padding(.horizontal, 20).padding(.bottom, 8)
        }
    }
}

private struct StatusPill: View {
    let status: String
    var body: some View {
        Text(orderStatusTitle(status)).font(.system(size: 13, weight: .semibold))
            .foregroundStyle(failed ? Grad.closedText : done ? Grad.verifiedText : Grad.pendingText)
            .padding(.horizontal, 11).frame(height: 28)
            .background(failed ? Grad.closedSurface : done ? Grad.verifiedSurface : Grad.pendingSurface, in: Capsule())
    }
    private var failed: Bool { ["cancelled", "rejected", "deliveryFailed"].contains(status) }
    private var done: Bool { status == "delivered" }
}

/// Sandbox payment step. It never asks for or sends card data.
struct SandboxPayment: View {
    let api: StoreAPI
    let token: String
    let order: CustomerOrder
    let expired: () -> Void
    let finished: (CustomerOrder) -> Void

    @State private var current: CustomerOrder?
    @State private var busy = false
    @State private var declined = false
    @State private var error: String?
    @State private var confirmCancel = false

    private var shown: CustomerOrder { current ?? order }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                Text(verbatim: shown.storeName + "   /   #\(shown.orderNumber)").font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(Grad.blue)
                Text(L("shop.online_payment")).font(.system(size: 29, weight: .bold)).tracking(-0.9)
                Label(L("shop.test_payment_badge"), systemImage: "testtube.2")
                    .font(.system(size: 14, weight: .semibold)).foregroundStyle(Grad.blue)
                    .padding(12).frame(maxWidth: .infinity, alignment: .leading)
                    .background(Grad.softBlue, in: .rect(cornerRadius: 12))
                VStack(spacing: 10) {
                    row(L("shop.amount"), orderMoney(shown.total))
                    if let title = paymentStatusTitle(shown.paymentStatus) { row(L("shop.payment_status"), title) }
                }.cardPaddingCompact()
                if declined {
                    Text(L("shop.payment_declined")).font(.system(size: 14, weight: .medium)).foregroundStyle(Grad.closedText)
                }
                if let error { Text(error).font(.system(size: 14, weight: .medium)).foregroundStyle(Grad.closedText) }
                if busy { ProgressView().frame(maxWidth: .infinity) }
                GradPrimaryButton(title: L("shop.approve_payment"), enabled: !busy) { Task { await pay(approve: true) } }
                Button { Task { await pay(approve: false) } } label: {
                    Text(L("shop.try_declined_payment")).font(.system(size: 16, weight: .semibold)).foregroundStyle(Grad.blue)
                        .frame(maxWidth: .infinity, minHeight: 54).background(Grad.softBlue, in: .rect(cornerRadius: 14))
                }.buttonStyle(.plain).disabled(busy)
                if declined || shown.paymentStatus == "failed" {
                    Button(L("shop.cancel_order"), role: .destructive) { confirmCancel = true }.disabled(busy)
                        .font(.system(size: 15, weight: .semibold)).frame(maxWidth: .infinity, minHeight: 44)
                }
            }.frame(maxWidth: .infinity, alignment: .leading).padding(20)
        }
        .foregroundStyle(Grad.ink)
        .confirmationDialog(L("shop.cancel_order_question"), isPresented: $confirmCancel, titleVisibility: .visible) {
            Button(L("shop.cancel_order"), role: .destructive) { Task { await cancel() } }
        }
    }

    private func row(_ title: String, _ value: String) -> some View {
        HStack {
            Text(title).font(.system(size: 14, weight: .medium)).foregroundStyle(Grad.muted)
            Spacer()
            Text(value).font(.system(size: 14, weight: .semibold))
        }
    }

    private func pay(approve: Bool) async {
        guard !busy else { return }
        busy = true
        error = nil
        defer { busy = false }
        do {
            switch try await api.sandboxPayment(token, id: shown.id, approve: approve) {
            case .paid(let paid):
                current = paid
                finished(paid)
            case .declined(let updated):
                declined = true
                if let updated { current = updated }
            }
        } catch StoreAPI.Failure.expired {
            expired()
        } catch let failure as OrderFailure where failure.code == "payment_not_pending" {
            if let fresh = try? await api.order(token, id: shown.id) {
                current = fresh
                finished(fresh)
            } else {
                error = failure.localizedDescription
            }
        } catch {
            self.error = error.localizedDescription
        }
    }

    private func cancel() async {
        guard !busy else { return }
        busy = true
        defer { busy = false }
        do {
            let cancelled = try await api.cancelOrder(token, id: shown.id)
            current = cancelled
            finished(cancelled)
        } catch StoreAPI.Failure.expired {
            expired()
        } catch {
            self.error = error.localizedDescription
        }
    }
}

private extension View {
    func cardPaddingCompact() -> some View {
        padding(15).frame(maxWidth: .infinity, alignment: .leading).gradCard()
    }
}

// MARK: C7 · Siparişlerim

struct CustomerOrders: View {
    let api: StoreAPI
    let token: String
    let address: String
    let expired: () -> Void
    var sample: [CustomerOrder]? = nil
    let reorder: (CustomerOrder) -> Void

    @State private var orders: [CustomerOrder] = []
    @State private var selected: CustomerOrder?
    @State private var next: Int64?
    @State private var loading = false
    @State private var error: String?

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                Text(address).font(.system(size: 15, weight: .semibold)).foregroundStyle(Grad.blue).lineLimit(1)
                    .padding(.top, 14)
                Text(L("home.orders")).font(.system(size: 29, weight: .bold)).tracking(-0.9).padding(.top, 18)
                    .accessibilityAddTraits(.isHeader)
                let newestFirst = orders.sorted { $0.orderNumber > $1.orderNumber }
                let today = newestFirst.filter { !$0.isFinished }
                let past = newestFirst.filter { $0.isFinished }
                section(L("shop.active_orders_title"), today, empty: L("shop.no_active_orders")).padding(.top, 32)
                section(L("shop.past_orders"), past, empty: L("home.orders_empty")).padding(.top, 34)
                if let error {
                    Text(error).font(.system(size: 14, weight: .medium)).foregroundStyle(Grad.closedText).padding(.top, 16)
                    Button(L("shop.retry")) { Task { await load(before: next) } }.font(.system(size: 15, weight: .semibold))
                } else if let next {
                    Button(L("shop.show_more")) { Task { await load(before: next) } }.disabled(loading)
                        .font(.system(size: 15, weight: .semibold)).frame(minHeight: 44).padding(.top, 8)
                }
                if loading { ProgressView().frame(maxWidth: .infinity).padding(.top, 16) }
                if let first = newestFirst.first {
                    GradPrimaryButton(title: L("shop.order_again")) { reorder(first) }.padding(.top, 42)
                }
            }.frame(maxWidth: .infinity, alignment: .leading).padding(.horizontal, 20).padding(.bottom, 20)
        }
        .foregroundStyle(Grad.ink)
        .task { await load(before: nil) }
        .refreshable { await load(before: nil) }
        .fullScreenCover(item: $selected, onDismiss: { Task { await load(before: nil) } }) { order in
            OrderDetail(api: api, token: token, initial: order, expired: expired, reorder: { order in
                selected = nil
                reorder(order)
            }, backTitle: L("access.back")) { selected = nil }
        }
    }

    private func section(_ title: String, _ orders: [CustomerOrder], empty: String) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            Text(title).font(.system(size: 19, weight: .bold)).accessibilityAddTraits(.isHeader).padding(.bottom, 8)
            if orders.isEmpty && !loading && error == nil {
                Text(empty).font(.system(size: 14, weight: .medium)).foregroundStyle(Grad.muted)
            }
            ForEach(orders) { order in
                Button { selected = order } label: { OrderRow(order: order) }.buttonStyle(.plain)
            }
        }
    }

    private func load(before: Int64?) async {
        if let sample { orders = sample; return }
        guard !loading else { return }
        loading = true
        error = nil
        defer { loading = false }
        do {
            let page = try await api.orders(token, before: before)
            if before == nil { orders = page.items }
            else { orders.append(contentsOf: page.items.filter { item in !orders.contains { $0.id == item.id } }) }
            next = page.nextBefore
        } catch is CancellationError {}
        catch StoreAPI.Failure.expired { expired() }
        catch { self.error = error.localizedDescription }
    }
}

private struct OrderRow: View {
    let order: CustomerOrder
    var body: some View {
        HStack(spacing: 14) {
            Text(String(order.storeName.prefix(1))).font(.system(size: 16, weight: .bold)).foregroundStyle(Grad.blue)
                .frame(width: 44, height: 44).background(Grad.repeatSurface, in: .rect(cornerRadius: 14))
            VStack(alignment: .leading, spacing: 6) {
                Text(verbatim: order.storeName + "   ·   #\(order.orderNumber)").font(.system(size: 16, weight: .semibold))
                    .lineLimit(1)
                Text(subtitle).font(.system(size: 13, weight: .medium)).foregroundStyle(Grad.muted).lineLimit(1)
                if order.needsPayment {
                    Text(L("shop.payment_pending")).font(.system(size: 13, weight: .bold)).foregroundStyle(Grad.pendingText)
                }
            }
            Spacer(minLength: 0)
            Text(verbatim: "›").font(.system(size: 24, weight: .medium)).foregroundStyle(Grad.muted).accessibilityHidden(true)
        }
        .padding(.horizontal, 14).padding(.vertical, 12).frame(minHeight: 78)
        .gradCard().contentShape(Rectangle())
    }

    private var subtitle: String {
        let items = order.items.reduce(0) { $0 + $1.quantity }
        let first = orderIsToday(order.createdAtUtc) ? orderTime(order.createdAtUtc) : orderDay(order.createdAtUtc)
        let middle = orderIsToday(order.createdAtUtc) || !order.isFinished
            ? orderStatusTitle(order.status)
            : (order.items.count == 1 ? orderLineShort(order.items[0]) : L("shop.item_count", items))
        return [first, middle, orderMoney(order.total)].joined(separator: "   ·   ")
    }
}

/// "1 damacana" gibi kısa satır; damacana değilse "2 × ürün".
func orderLineShort(_ line: OrderLine) -> String {
    line.productName.localizedCaseInsensitiveContains("damacana")
        ? L("shop.jug_count", line.quantity) : "\(line.quantity) × " + line.productName
}

// MARK: C0 · Sipariş takibi

struct OrderDetail: View {
    let api: StoreAPI
    let token: String
    let initial: CustomerOrder
    let expired: () -> Void
    let reorder: ((CustomerOrder) -> Void)?
    var backTitle: String? = nil
    var back: (() -> Void)? = nil

    @State private var current: CustomerOrder?
    @State private var busy = false
    @State private var confirmCancel = false
    @State private var paying = false
    @State private var error: String?

    private var order: CustomerOrder { current ?? initial }

    var body: some View {
        VStack(spacing: 0) {
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    if let back { GradTextBack(title: backTitle ?? L("access.back"), action: back).padding(.top, 2) }
                    Text(L("shop.order_tracking")).font(.system(size: 29, weight: .bold)).tracking(-0.9).padding(.top, 4)
                        .accessibilityAddTraits(.isHeader)
                    Text(verbatim: order.storeName + "   /   #\(order.orderNumber)").font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(Grad.blue).padding(.top, 11)
                    HStack(alignment: .top) {
                        VStack(alignment: .leading, spacing: 15) {
                            Text(orderStatusTitle(order.status)).font(.system(size: 22, weight: .bold))
                            Text(L("shop.received_at", TurkishSuffix.locative(time: orderTime(order.createdAtUtc)))).font(.system(size: 15, weight: .medium))
                                .foregroundStyle(Grad.muted)
                        }.padding(.top, 24)
                        Spacer(minLength: 0)
                        Image("OrderTruck").padding(.top, 38).accessibilityHidden(true)
                    }.padding(.horizontal, 16).frame(minHeight: 160, alignment: .top)
                    if order.needsPayment {
                        VStack(alignment: .leading, spacing: 10) {
                            Text(L("shop.payment_pending")).font(.system(size: 16, weight: .bold)).foregroundStyle(Grad.pendingText)
                            Text(L("shop.payment_pending_detail")).font(.system(size: 13, weight: .medium))
                            GradPrimaryButton(title: L("shop.complete_payment"), height: 46) { paying = true }
                        }
                        .padding(14).frame(maxWidth: .infinity, alignment: .leading)
                        .background(Grad.pendingSurface, in: .rect(cornerRadius: 14)).padding(.top, 8)
                    }
                    timeline.padding(.horizontal, 20).padding(.top, 25)
                    VStack(alignment: .leading, spacing: 9) {
                        Text(verbatim: order.address.name + "  ·  " + (order.address.neighborhoodName ?? order.address.districtName ?? ""))
                            .font(.system(size: 16, weight: .semibold))
                        Text(order.items.map { "\($0.quantity) × " + $0.productName }.joined(separator: ", ") + "   ·   " + orderMoney(order.total))
                            .font(.system(size: 13, weight: .medium)).foregroundStyle(Grad.muted)
                    }.padding(.horizontal, 18).padding(.top, 36)
                    if let error {
                        Text(error).font(.system(size: 14, weight: .medium)).foregroundStyle(Grad.closedText).padding(.top, 16)
                    }
                    if order.status == "pending" {
                        Button(L("shop.cancel_order"), role: .destructive) { confirmCancel = true }.disabled(busy)
                            .font(.system(size: 15, weight: .semibold)).foregroundStyle(Grad.closedText)
                            .frame(minHeight: 44).padding(.top, 12)
                    }
                    if let reorder {
                        Button(L("home.reorder")) { reorder(order) }.disabled(busy)
                            .font(.system(size: 15, weight: .semibold)).frame(minHeight: 44)
                    }
                }.frame(maxWidth: .infinity, alignment: .leading).padding(.horizontal, 20)
            }
            GradPrimaryButton(title: L("shop.refresh_status"), enabled: !busy) { Task { await refresh() } }
                .padding(.horizontal, 20).padding(.top, 8).padding(.bottom, 8)
        }
        .foregroundStyle(Grad.ink).background(.white)
        .confirmationDialog(L("shop.cancel_order_question"), isPresented: $confirmCancel, titleVisibility: .visible) {
            Button(L("shop.cancel_order"), role: .destructive) { Task { await refresh(cancel: true) } }
        }
        .sheet(isPresented: $paying) {
            VStack(spacing: 0) {
                GradNavBar(title: L("shop.online_payment")) { paying = false }
                SandboxPayment(api: api, token: token, order: order, expired: expired) { updated in
                    current = updated
                    paying = false
                }
            }
        }
        .task {
            await refresh()
            while !order.isFinished {
                do { try await Task.sleep(for: .seconds(20)) } catch { break }
                if !order.isFinished { await refresh() }
            }
        }
    }

    private struct Step: Identifiable {
        let id: Int
        let title: String
        let time: String?
        let done: Bool
        var failed = false
        var note: String? = nil
    }

    private var steps: [Step] {
        let groups: [(String, [String])] = [
            (L("shop.step_received"), ["pending"]),
            (L("shop.step_preparing"), ["confirmed", "preparing"]),
            (L("shop.step_on_the_way"), ["outForDelivery"]),
            (L("shop.step_delivered"), ["delivered"])
        ]
        let order = self.order
        func time(_ statuses: [String]) -> String? {
            order.history.last { statuses.contains($0.status) }.map { orderTime($0.atUtc) }
        }
        let rank = ["pending": 0, "confirmed": 1, "preparing": 1, "outForDelivery": 2, "delivered": 3]
        let reached = order.history.compactMap { rank[$0.status] }.max() ?? (rank[order.status] ?? 0)
        var result = groups.enumerated().map { index, group in
            Step(id: index, title: group.0,
                 time: index == 0 ? (time(group.1) ?? orderTime(order.createdAtUtc)) : time(group.1),
                 done: index <= reached)
        }
        if ["cancelled", "rejected", "deliveryFailed"].contains(order.status) {
            let event = order.history.last { $0.status == order.status }
            result = Array(result.prefix(reached + 1))
            result.append(Step(id: 9, title: orderStatusTitle(order.status), time: event.map { orderTime($0.atUtc) },
                               done: true, failed: true,
                               note: [orderReasonTitle(event?.reason), event?.note].compactMap { $0 }.filter { !$0.isEmpty }
                                    .joined(separator: " · ").nilIfEmpty))
        }
        return result
    }

    private var timeline: some View {
        let steps = self.steps
        return VStack(alignment: .leading, spacing: 0) {
            ForEach(Array(steps.enumerated()), id: \.element.id) { index, step in
                HStack(alignment: .top, spacing: 18) {
                    VStack(spacing: 0) {
                        Circle().fill(step.failed ? Grad.closedText : step.done ? Grad.timelineDone : Grad.line)
                            .frame(width: 18, height: 18)
                        if index < steps.count - 1 {
                            Rectangle().fill(Grad.line).frame(width: 2).frame(minHeight: 38)
                        }
                    }
                    VStack(alignment: .leading, spacing: 4) {
                        HStack {
                            Text(step.title).font(.system(size: 16, weight: .semibold))
                                .foregroundStyle(step.failed ? Grad.closedText : step.done ? Grad.ink : Grad.muted)
                            Spacer()
                            Text(step.time ?? "—").font(.system(size: 14, weight: .medium)).foregroundStyle(Grad.muted)
                                .frame(width: 56, alignment: .leading)
                        }
                        if let note = step.note {
                            Text(note).font(.system(size: 13, weight: .medium)).foregroundStyle(Grad.muted)
                        }
                    }.offset(y: -2)
                }
                .accessibilityElement(children: .combine)
            }
        }
    }

    private func refresh(cancel: Bool = false) async {
        guard !busy, !token.isEmpty else { return }
        busy = true
        error = nil
        defer { busy = false }
        do {
            if cancel { current = try await api.cancelOrder(token, id: order.id) }
            else { current = try await api.order(token, id: order.id) }
        } catch is CancellationError {}
        catch StoreAPI.Failure.expired { expired() }
        catch {
            self.error = error.localizedDescription
            if cancel { current = try? await api.order(token, id: order.id) }
        }
    }
}

private extension String {
    var nilIfEmpty: String? { isEmpty ? nil : self }
}

// MARK: Tarih yardımcıları (Europe/Nicosia)

private let orderZone = TimeZone(identifier: "Europe/Nicosia") ?? .current

func orderParsedDate(_ value: String) -> Date? {
    let iso = ISO8601DateFormatter()
    iso.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
    if let date = iso.date(from: value) { return date }
    iso.formatOptions = [.withInternetDateTime]
    return iso.date(from: value)
}

/// "10.44"
func orderTime(_ value: String) -> String {
    guard let date = orderParsedDate(value) else { return "—" }
    let format = DateFormatter()
    format.locale = .current
    format.timeZone = orderZone
    format.dateFormat = "HH.mm"
    return format.string(from: date)
}

/// "12 Aralık"
func orderDay(_ value: String) -> String {
    guard let date = orderParsedDate(value) else { return "—" }
    let format = DateFormatter()
    format.locale = .current
    format.timeZone = orderZone
    format.dateFormat = "d MMMM"
    return format.string(from: date)
}

func orderIsToday(_ value: String) -> Bool {
    guard let date = orderParsedDate(value) else { return false }
    var calendar = Calendar(identifier: .gregorian)
    calendar.timeZone = orderZone
    return calendar.isDateInToday(date)
}

#if DEBUG
extension CustomerOrder {
    static func preview(_ number: Int64, status: String, daysAgo: Int) -> CustomerOrder {
        let date = Calendar.current.date(byAdding: .day, value: -daysAgo, to: .now) ?? .now
        let stamp = ISO8601DateFormatter().string(from: date)
        return CustomerOrder(
            id: UUID(), storeId: UUID(), orderNumber: number, storeName: "Mey Su", status: status, createdAtUtc: stamp,
            items: [OrderLine(productId: UUID(), productName: "19 L damacana", brand: "Mey Su", quantity: 1,
                              unitPrice: 100, lineTotal: 100)],
            subtotal: 100, depositTotal: 0, total: 100,
            address: .init(name: "Ev", streetAddress: "Örnek Sokak 8", addressDetails: "Daire 3", districtName: "Gazimağusa",
                           subdistrictName: nil, neighborhoodName: "Karakol", buildingNumber: nil, floor: nil, apartment: nil),
            history: [.init(status: "pending", atUtc: stamp, reason: nil, note: nil)],
            paymentMethod: "cash", paymentStatus: "unpaid")
    }
    static let previews = [preview(105, status: "delivered", daysAgo: 0), preview(92, status: "delivered", daysAgo: 8),
                           preview(84, status: "delivered", daysAgo: 12)]
}

#Preview("C7 · Siparişlerim") {
    CustomerOrders(api: StoreAPI(base: nil), token: "", address: "Ev   ·   Karakol", expired: {},
                   sample: CustomerOrder.previews, reorder: { _ in })
}
#Preview("C5 · Siparişin alındı") { OrderPlaced(order: .preview(105, status: "pending", daysAgo: 0)) {} }
#Preview("C0 · Sipariş takibi") {
    OrderDetail(api: StoreAPI(base: nil), token: "", initial: .preview(105, status: "pending", daysAgo: 0),
                expired: {}, reorder: nil, backTitle: "Ana sayfa") {}
}
#Preview("C07 · Bilgi teyidi") { InfoPrompt(close: {}, next: {}) }
#Preview("C08 · Müşteri bilgileri") { ProfileForm(api: StoreAPI(base: nil), token: "", accountKey: nil, maskedPhone: "+90 5XX ••• •• XX", back: {}, next: {}) }
#endif

/// Sipariş satırı görseli: `GET /products/{id}/image`, yoksa yerel çizim.
struct ProductPicture: View {
    let api: StoreAPI?
    let token: String
    let id: UUID?
    let fallback: String

    private static let cache = NSCache<NSUUID, UIImage>()
    @State private var image: UIImage?

    var body: some View {
        Group {
            if let image { Image(uiImage: image).resizable().scaledToFit() }
            else { Image(fallback).resizable().scaledToFit() }
        }
        .accessibilityHidden(true)
        .task(id: id) {
            guard let id, let api, !token.isEmpty else { return }
            if let cached = Self.cache.object(forKey: id as NSUUID) { image = cached; return }
            guard let data = try? await api.productImage(token, id: id), let loaded = UIImage(data: data) else { return }
            Self.cache.setObject(loaded, forKey: id as NSUUID)
            image = loaded
        }
    }
}
