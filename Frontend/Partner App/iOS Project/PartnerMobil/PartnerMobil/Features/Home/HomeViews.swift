import SwiftUI

/// MP03 · Manager overview.
struct ManagerHomeView: View {
    @Bindable var model: StoreModel
    let selectTab: (Int) -> Void
    @State private var showsPause = false

    private var today: [PartnerOrder] { model.orders.filter { Format.isToday($0.createdAtUtc) } }
    private var pending: [PartnerOrder] { model.orders.filter { $0.orderStatus == .pending } }
    private var onTheWay: [PartnerOrder] { model.orders.filter { $0.orderStatus == .outForDelivery } }
    private var needsCourier: [PartnerOrder] {
        model.orders.filter { ($0.orderStatus == .confirmed || $0.orderStatus == .preparing) && !$0.hasCourier }
    }
    private var failed: [PartnerOrder] { model.orders.filter { $0.orderStatus == .deliveryFailed } }
    private var lowStock: [Product] { (model.workspace?.products ?? []).filter { $0.stock?.isLow == true } }
    private var salesToday: Double {
        today.filter { $0.orderStatus == .delivered }.compactMap(\.total).reduce(0, +)
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                ScreenHeader(storeName: model.workspace?.name ?? model.store.name, role: model.role,
                             title: String(localized: "Overview"),
                             subtitle: String(localized: "Today's operations"))
                if let error = model.loadError {
                    ErrorBanner(message: error) { Task { await model.refresh() } }
                }
                StoreStatusCard(model: model, showsPause: $showsPause)

                LazyVGrid(columns: [GridItem(.flexible(), spacing: 12), GridItem(.flexible(), spacing: 12)], spacing: 12) {
                    MetricCard(label: String(localized: "Today's orders"), value: "\(today.count)")
                    MetricCard(label: String(localized: "Awaiting approval"), value: "\(pending.count)",
                               note: pending.isEmpty ? nil : String(localized: "Action needed"), noteTint: Palette.warning)
                    MetricCard(label: String(localized: "Out for delivery"), value: "\(onTheWay.count)")
                    MetricCard(label: String(localized: "Today's sales"), value: Format.money(salesToday),
                               note: String(localized: "Delivered orders"))
                }

                SectionTitle(title: String(localized: "Needs action"))
                VStack(spacing: 0) {
                    Button { selectTab(1) } label: {
                        CountRow(count: pending.count, title: String(localized: "New orders"),
                                 subtitle: String(localized: "Awaiting approval"))
                    }
                    Divider()
                    Button { selectTab(2) } label: {
                        CountRow(count: needsCourier.count, title: String(localized: "Courier assignment"),
                                 subtitle: String(localized: "Orders without a courier"), tint: Palette.primary)
                    }
                    if !failed.isEmpty {
                        Divider()
                        Button { selectTab(2) } label: {
                            CountRow(count: failed.count, title: String(localized: "Delivery failed"),
                                     subtitle: String(localized: "Try again or cancel"), tint: Palette.danger)
                        }
                    }
                    if !lowStock.isEmpty {
                        Divider()
                        CountRow(count: lowStock.count, title: String(localized: "Low stock"),
                                 subtitle: String(localized: "Products at or below the threshold"))
                    }
                }
                .buttonStyle(.plain)
                .card()

                SectionTitle(title: String(localized: "Recent orders"), trailing: String(localized: "All")) { selectTab(1) }
                RecentOrders(model: model)
            }
            .padding(20)
        }
        .refreshable { await model.refresh() }
        .toolbar(.hidden, for: .navigationBar)
    }
}

/// MP17 · Operator home with the phone order shortcut.
struct OperatorHomeView: View {
    @Bindable var model: StoreModel
    let selectTab: (Int) -> Void
    @State private var showsManualOrder = false
    @Environment(AppModel.self) private var app

    private var today: [PartnerOrder] { model.orders.filter { Format.isToday($0.createdAtUtc) } }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                ScreenHeader(storeName: model.workspace?.name ?? model.store.name, role: model.role,
                             title: greeting)
                if let error = model.loadError {
                    ErrorBanner(message: error) { Task { await model.refresh() } }
                }
                NavigationLink {
                    ManualOrderView(model: model)
                } label: {
                    Label("New phone order", systemImage: "plus")
                }
                .buttonStyle(PrimaryButtonStyle())

                HStack(spacing: 12) {
                    MetricCard(label: String(localized: "Today's orders"), value: "\(today.count)")
                    MetricCard(label: String(localized: "Phone orders"), value: "\(today.filter(\.isPhoneOrder).count)")
                }

                SectionTitle(title: String(localized: "Recent orders"), trailing: String(localized: "See all")) { selectTab(1) }
                RecentOrders(model: model)
            }
            .padding(20)
        }
        .refreshable { await model.refresh() }
        .toolbar(.hidden, for: .navigationBar)
    }

    private var greeting: String {
        let name = app.email?.split(separator: "@").first.map(String.init) ?? ""
        return name.isEmpty ? String(localized: "Welcome") : String(localized: "Welcome, \(name)")
    }
}

private struct RecentOrders: View {
    @Bindable var model: StoreModel

    var body: some View {
        let recent = Array(model.orders.filter { $0.orderStatus != .cancelled }.prefix(5))
        if recent.isEmpty {
            EmptyStateView(title: String(localized: "No orders yet"),
                           message: String(localized: "New orders appear here."))
        } else {
            VStack(spacing: 12) {
                ForEach(recent) { order in
                    NavigationLink { OrderDetailView(model: model, orderId: order.id) } label: {
                        OrderCard(order: order, courierName: model.courierName(order))
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }
}

/// Open/paused state and the manager's pause control.
struct StoreStatusCard: View {
    @Bindable var model: StoreModel
    @Binding var showsPause: Bool

    var body: some View {
        let workspace = model.workspace
        HStack(spacing: 12) {
            Circle().fill(statusTint).frame(width: 10, height: 10)
            VStack(alignment: .leading, spacing: 2) {
                Text(statusText).font(.headline).foregroundStyle(Palette.ink)
                if let until = workspace?.pausedUntilUtc, workspace?.isPaused == true {
                    Text("Until \(Format.time(until))").font(.footnote).foregroundStyle(Palette.secondaryText)
                }
            }
            Spacer()
            if model.role == .manager {
                if workspace?.isPaused == true {
                    Button("Resume") { Task { await model.pause(minutes: 0) } }
                        .font(.subheadline.weight(.semibold))
                        .frame(minHeight: 44)
                } else {
                    Button("Pause orders") { showsPause = true }
                        .font(.subheadline.weight(.semibold))
                        .frame(minHeight: 44)
                }
            }
        }
        .card()
        .confirmationDialog("Pause taking orders", isPresented: $showsPause, titleVisibility: .visible) {
            ForEach([15, 30, 60, 120], id: \.self) { minutes in
                Button("\(minutes) minutes") { Task { await model.pause(minutes: minutes) } }
            }
            Button("Cancel", role: .cancel) {}
        }
    }

    private var statusText: String {
        guard let workspace = model.workspace else { return String(localized: "Loading…") }
        if workspace.isPaused { return String(localized: "Orders paused") }
        return workspace.isOpen ? String(localized: "Open for orders") : String(localized: "Closed")
    }

    private var statusTint: Color {
        guard let workspace = model.workspace else { return Palette.secondaryText }
        if workspace.isPaused { return Palette.warning }
        return workspace.isOpen ? Palette.success : Palette.danger
    }
}
