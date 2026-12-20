import SwiftUI

/// MP29 · Courier home: next task, counts and the active list.
struct CourierHomeView: View {
    @Environment(AppModel.self) private var app
    @Bindable var model: CourierModel

    private var name: String { app.email?.split(separator: "@").first.map(String.init) ?? "" }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                PageTitle(title: name.isEmpty ? String(localized: "Welcome") : String(localized: "Welcome, \(name)"),
                          subtitle: "\(model.store.name) · \(model.store.role.title)")
                    .padding(.top, 24)
                if let error = model.loadError {
                    ErrorBanner(message: error) { Task { await model.refresh() } }
                }

                if let next = model.tasks.first {
                    NavigationLink { CourierTaskDetailView(model: model, orderId: next.id) } label: {
                        VStack(alignment: .leading, spacing: 8) {
                            HStack {
                                Text("Next order").font(.title2.bold())
                                Image(systemName: "chevron.right")
                            }
                            Text("#\(next.orderNumber) · \(next.orderStatus.title)").font(.subheadline)
                        }
                        .foregroundStyle(.white)
                        .padding(20)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(Palette.primary, in: RoundedRectangle(cornerRadius: 16))
                    }
                    .buttonStyle(.plain)
                }

                HStack(spacing: 12) {
                    MetricCard(label: String(localized: "Active orders"), value: "\(model.tasks.count)")
                    MetricCard(label: String(localized: "Delivered today"), value: "\(model.deliveredToday)")
                }

                SectionTitle(title: String(localized: "Active orders"))
                CourierTaskList(model: model, orders: model.tasks)
            }
            .padding(20)
        }
        .refreshable { await model.refresh() }
        .toolbar(.hidden, for: .navigationBar)
    }
}

/// MP30 / MP34 · Active tasks and delivered history.
struct CourierOrdersView: View {
    @Bindable var model: CourierModel
    @State private var showsHistory = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                PageTitle(title: String(localized: "My orders"),
                          subtitle: String(localized: "Orders assigned to you"))
                    .padding(.top, 24)
                Picker("List", selection: $showsHistory) {
                    Text("Active").tag(false)
                    Text("Delivered").tag(true)
                }
                .pickerStyle(.segmented)
                if let error = model.loadError {
                    ErrorBanner(message: error) { Task { await model.refresh() } }
                }
                CourierTaskList(model: model, orders: showsHistory ? model.history : model.tasks)
            }
            .padding(20)
        }
        .refreshable { await model.refresh() }
        .toolbar(.hidden, for: .navigationBar)
    }
}

private struct CourierTaskList: View {
    @Bindable var model: CourierModel
    let orders: [PartnerOrder]

    var body: some View {
        if orders.isEmpty && !model.isLoading {
            EmptyStateView(title: String(localized: "Nothing here"),
                           message: String(localized: "New tasks appear when a courier is assigned to you."))
        }
        LazyVStack(spacing: 12) {
            ForEach(orders) { order in
                NavigationLink { CourierTaskDetailView(model: model, orderId: order.id) } label: {
                    VStack(alignment: .leading, spacing: 6) {
                        HStack {
                            Text("#\(order.orderNumber)").font(.title3.bold()).foregroundStyle(Palette.ink)
                            if let position = order.routePosition {
                                Text("Stop \(position)").font(.caption.weight(.semibold))
                                    .foregroundStyle(Palette.primary)
                            }
                            Spacer()
                            StatusBadge(order.orderStatus)
                        }
                        Text([order.customerLabel, order.area].compactMap { $0 }.joined(separator: " · "))
                            .font(.subheadline).foregroundStyle(Palette.ink)
                        Text(order.itemsSummary).font(.footnote).foregroundStyle(Palette.secondaryText)
                        if let address = model.details[order.id]?.addressText {
                            Text(address).font(.footnote).foregroundStyle(Palette.secondaryText).lineLimit(2)
                        }
                        if order.isCashOnDelivery && order.paymentStatus != "paid" {
                            Text("Collect \(Format.money(order.total)) · \(PaymentText.method(order.method))")
                                .font(.footnote.weight(.semibold)).foregroundStyle(Palette.warning)
                        }
                        if order.orderStatus == .deliveryFailed, let reason = order.reasonText {
                            Text(reason).font(.footnote.weight(.semibold)).foregroundStyle(Palette.danger)
                        }
                    }
                    .card()
                    .accessibilityElement(children: .combine)
                }
                .buttonStyle(.plain)
            }
        }
    }
}

/// MP31 · Task detail with the courier's one big action.
struct CourierTaskDetailView: View {
    @Bindable var model: CourierModel
    let orderId: String
    @State private var showsConfirm = false
    @State private var showsFail = false

    var body: some View {
        ScrollView {
            if let order = model.task(orderId) {
                content(order)
            } else {
                EmptyStateView(title: String(localized: "Order not found."),
                               message: String(localized: "It is no longer assigned to you."))
            }
        }
        .navigationBarTitleDisplayMode(.inline)
        .task { if let order = model.task(orderId) { await model.loadDetail(order) } }
    }

    @ViewBuilder
    private func content(_ order: PartnerOrder) -> some View {
        let detail = model.details[order.id]
        let busy = model.busyOrders.contains(order.id)

        VStack(alignment: .leading, spacing: 16) {
            PageTitle(title: String(localized: "Order details"),
                      subtitle: "#\(order.orderNumber) · \(order.orderStatus.title)")

            VStack(alignment: .leading, spacing: 12) {
                InfoRow(label: String(localized: "Customer"), value: detail?.guestName ?? order.customerLabel)
                if let phone = detail?.guestPhone, !phone.isEmpty,
                   let url = URL(string: "tel:\(phone.filter { $0.isNumber || $0 == "+" })") {
                    Link(destination: url) { Label("Call customer", systemImage: "phone") }
                        .font(.subheadline.weight(.semibold)).frame(minHeight: 44)
                }
                InfoRow(label: String(localized: "Delivery address"),
                        value: detail?.addressText ?? order.area ?? String(localized: "Loading…"))
                if let note = detail?.note { InfoRow(label: String(localized: "Note"), value: note) }
                InfoRow(label: String(localized: "Items"), value: order.itemsSummary)
                InfoRow(label: String(localized: "Payment"), value: "\(order.paymentTitle) · \(Format.money(order.total))")
                if let reason = order.reasonText {
                    InfoRow(label: String(localized: "Last attempt"), value: reason)
                }
            }
            .card()

            MapPlaceholder(label: order.area ?? String(localized: "Map coming soon"))

            switch order.orderStatus {
            case .confirmed, .preparing:
                Button("Start delivery") { start(order) }
                    .buttonStyle(PrimaryButtonStyle())
                    .disabled(busy || order.assignmentId == nil)
            case .outForDelivery:
                Button("Mark delivered") { showsConfirm = true }
                    .buttonStyle(PrimaryButtonStyle(tint: Palette.success))
                    .disabled(busy)
                Button("Could not deliver") { showsFail = true }
                    .buttonStyle(PrimaryButtonStyle(tint: Palette.warning))
                    .disabled(busy)
            case .deliveryFailed:
                Button("Try again") { start(order) }
                    .buttonStyle(PrimaryButtonStyle())
                    .disabled(busy || order.assignmentId == nil)
            default:
                EmptyView()
            }
            if busy { ProgressView().frame(maxWidth: .infinity) }
        }
        .padding(20)
        .sheet(isPresented: $showsConfirm) { DeliveryConfirmView(model: model, order: order) }
        .sheet(isPresented: $showsFail) { DeliveryFailedView(model: model, order: order) }
    }

    private func start(_ order: PartnerOrder) {
        guard let assignment = order.assignmentId else { return }
        Task { await model.perform(.dispatch(assignmentId: assignment), on: order) }
    }
}

/// MP32 · Delivery confirmation: what to collect and which empties to take back.
struct DeliveryConfirmView: View {
    @Bindable var model: CourierModel
    let order: PartnerOrder
    @Environment(\.dismiss) private var dismiss

    /// 19 L jugs and gas cylinders are exchanged, so the courier takes one empty back per item.
    private var empties: Int {
        order.items.filter { item in
            let name = item.productName.lowercased()
            return name.contains("19") || name.contains("kg") || name.contains("tüp") || name.contains("cylinder")
        }.map(\.quantity).reduce(0, +)
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    PageTitle(title: String(localized: "Confirm delivery"), subtitle: "#\(order.orderNumber)")
                    VStack(alignment: .leading, spacing: 12) {
                        if order.isCashOnDelivery && order.paymentStatus != "paid" {
                            InfoRow(label: String(localized: "Collect"),
                                    value: "\(Format.money(order.total)) · \(PaymentText.method(order.method))")
                        } else {
                            InfoRow(label: String(localized: "Payment"), value: order.paymentTitle)
                        }
                        InfoRow(label: String(localized: "Items"), value: order.itemsSummary)
                        if empties > 0 {
                            InfoRow(label: String(localized: "Empties to take back"), value: "\(empties)")
                        }
                    }
                    .card()
                    Button("Delivered") {
                        guard let assignment = order.assignmentId else { return }
                        Task {
                            if await model.perform(.deliver(assignmentId: assignment), on: order) { dismiss() }
                        }
                    }
                    .buttonStyle(PrimaryButtonStyle(tint: Palette.success))
                    .disabled(model.busyOrders.contains(order.id) || order.assignmentId == nil)
                }
                .padding(20)
            }
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
        }
    }
}

/// MP33 · Could not deliver: a reason, and a note that is required for "Other".
struct DeliveryFailedView: View {
    @Bindable var model: CourierModel
    let order: PartnerOrder
    @Environment(\.dismiss) private var dismiss
    @State private var reason: FailureReason?
    @State private var note = ""

    private var trimmed: String { note.trimmingCharacters(in: .whitespacesAndNewlines) }
    private var canSubmit: Bool {
        guard let reason, order.assignmentId != nil, trimmed.count <= 500 else { return false }
        return reason != .other || !trimmed.isEmpty
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    PageTitle(title: String(localized: "Could not deliver"),
                              subtitle: String(localized: "Choose what happened. The order can be sent out again later."))
                    ForEach(FailureReason.allCases) { item in
                        Button {
                            reason = item
                        } label: {
                            HStack {
                                Text(item.title).font(.headline).foregroundStyle(Palette.ink)
                                Spacer()
                                Image(systemName: reason == item ? "largecircle.fill.circle" : "circle")
                                    .font(.title2).foregroundStyle(Palette.primary)
                            }
                            .card()
                        }
                        .buttonStyle(.plain)
                        .accessibilityAddTraits(reason == item ? .isSelected : [])
                    }
                    LabeledField(label: reason == .other ? String(localized: "Note (required)")
                                                         : String(localized: "Note (optional)")) {
                        TextField("What happened?", text: $note, axis: .vertical)
                            .lineLimit(2...5).padding(.vertical, 12)
                            .fieldStyle(invalid: reason == .other && trimmed.isEmpty)
                    }
                    Button("Report") {
                        guard let reason, let assignment = order.assignmentId else { return }
                        Task {
                            let done = await model.perform(.fail(assignmentId: assignment, reason: reason, note: trimmed),
                                                           on: order)
                            if done { dismiss() }
                        }
                    }
                    .buttonStyle(PrimaryButtonStyle(tint: Palette.warning))
                    .disabled(!canSubmit || model.busyOrders.contains(order.id))
                }
                .padding(20)
            }
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
        }
    }
}
