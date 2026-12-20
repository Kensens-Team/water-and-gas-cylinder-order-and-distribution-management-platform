import SwiftUI

/// MP06 / MP20 / MP28 · Order detail with one main action and the secondary ones below.
/// MP28's free status picker is replaced by "Undo last step" and "Cancel order", which the backend supports.
struct OrderDetailView: View {
    @Bindable var model: StoreModel
    let orderId: String

    @State private var showsAssign = false
    @State private var showsCancel = false
    @State private var confirmsRevert = false
    @State private var confirmsDeliver = false

    var body: some View {
        ScrollView {
            if let order = model.order(orderId) {
                content(order)
            } else {
                EmptyStateView(title: String(localized: "Order not found."),
                               message: String(localized: "It may have been removed. Go back and refresh."))
            }
        }
        .navigationBarTitleDisplayMode(.inline)
        .task { if let order = model.order(orderId) { await model.loadDetail(order) } }
        .refreshable {
            await model.refresh()
            if let order = model.order(orderId) { await model.loadDetail(order) }
        }
    }

    @ViewBuilder
    private func content(_ order: PartnerOrder) -> some View {
        let detail = model.details[order.id]
        let busy = model.busyOrders.contains(order.id)

        VStack(alignment: .leading, spacing: 20) {
            PageTitle(title: String(localized: "Order details"), subtitle: "#\(order.orderNumber)")

            VStack(alignment: .leading, spacing: 8) {
                HStack {
                    Text("#\(order.orderNumber)").font(.title2.bold()).foregroundStyle(Palette.ink)
                    Spacer()
                    StatusBadge(order.orderStatus)
                }
                Text(order.isPhoneOrder ? String(localized: "Phone order") : String(localized: "App order"))
                    .font(.subheadline).foregroundStyle(Palette.secondaryText)
                if order.awaitingOnlinePayment {
                    Text("Online payment is not completed yet.")
                        .font(.footnote.weight(.semibold)).foregroundStyle(Palette.warning)
                }
                if let reason = order.reasonText {
                    Text(reason).font(.footnote.weight(.semibold)).foregroundStyle(Palette.danger)
                }
            }
            .card()

            SectionTitle(title: String(localized: "Customer"))
            VStack(alignment: .leading, spacing: 12) {
                InfoRow(label: String(localized: "Customer"), value: detail?.guestName ?? order.customerLabel)
                if let phone = detail?.guestPhone, !phone.isEmpty,
                   let url = URL(string: "tel:\(phone.filter { $0.isNumber || $0 == "+" })") {
                    Link(destination: url) {
                        Label("Call customer", systemImage: "phone").font(.subheadline.weight(.semibold))
                    }
                    .frame(minHeight: 44)
                }
                Divider()
                InfoRow(label: String(localized: "Delivery address"),
                        value: detail?.addressText ?? order.area ?? String(localized: "Loading…"))
                if let note = detail?.note {
                    Divider()
                    InfoRow(label: String(localized: "Note"), value: note)
                }
                Divider()
                InfoRow(label: String(localized: "Payment"), value: "\(order.paymentTitle) · \(Format.money(order.total))")
                if let courier = model.courierName(order) {
                    Divider()
                    InfoRow(label: String(localized: "Courier"), value: courier)
                }
            }
            .card()

            SectionTitle(title: String(localized: "Items"))
            VStack(alignment: .leading, spacing: 12) {
                if let lines = detail?.lines, !lines.isEmpty {
                    ForEach(lines, id: \.self) { line in
                        HStack {
                            VStack(alignment: .leading) {
                                Text(line.name).font(.headline).foregroundStyle(Palette.ink)
                                Text("\(line.quantity) pcs").font(.footnote).foregroundStyle(Palette.secondaryText)
                            }
                            Spacer()
                            if let price = line.price { Text(Format.money(price)).font(.headline) }
                        }
                    }
                } else {
                    ForEach(order.items, id: \.self) { item in
                        HStack {
                            Text(item.productName).font(.headline).foregroundStyle(Palette.ink)
                            Spacer()
                            Text("× \(item.quantity)").font(.subheadline).foregroundStyle(Palette.secondaryText)
                        }
                    }
                }
                Divider()
                HStack {
                    Text("Total").font(.headline)
                    Spacer()
                    Text(Format.money(order.total)).font(.title3.bold())
                }
                .foregroundStyle(Palette.ink)
            }
            .card()

            if let history = detail?.history, !history.isEmpty {
                SectionTitle(title: String(localized: "History"))
                VStack(alignment: .leading, spacing: 10) {
                    ForEach(history, id: \.self) { entry in
                        HStack(alignment: .top) {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(OrderStatus(api: entry.status).title).font(.subheadline.weight(.semibold))
                                if let reason = FailureReason.title(for: entry.reason) {
                                    Text([reason, entry.note].compactMap { $0 }.joined(separator: " · "))
                                        .font(.footnote).foregroundStyle(Palette.secondaryText)
                                }
                            }
                            Spacer()
                            Text(Format.dateTime(entry.date)).font(.footnote).foregroundStyle(Palette.secondaryText)
                        }
                    }
                }
                .card()
            }

            actions(order, busy: busy)
        }
        .padding(20)
        .sheet(isPresented: $showsAssign) {
            AssignCourierView(model: model, order: order)
        }
        .sheet(isPresented: $showsCancel) {
            CancelOrderView(model: model, order: order)
        }
        .confirmationDialog("Undo the last step?", isPresented: $confirmsRevert, titleVisibility: .visible) {
            Button("Undo", role: .destructive) {
                Task { await model.perform(.revert(expectedStatus: order.status), on: order) }
            }
        } message: {
            Text(RevertText.message(for: order.orderStatus))
        }
        .confirmationDialog("Mark as delivered?", isPresented: $confirmsDeliver, titleVisibility: .visible) {
            Button("Mark delivered") {
                if let id = order.assignmentId { Task { await model.perform(.deliver(assignmentId: id), on: order) } }
            }
        } message: {
            Text(order.isCashOnDelivery
                 ? String(localized: "Collect \(Format.money(order.total)) from the customer.")
                 : String(localized: "The order is paid online."))
        }
    }

    @ViewBuilder
    private func actions(_ order: PartnerOrder, busy: Bool) -> some View {
        VStack(spacing: 12) {
            switch order.orderStatus {
            case .pending:
                Button("Accept order") { Task { await model.perform(.accept, on: order) } }
                    .buttonStyle(PrimaryButtonStyle())
                    .disabled(busy || order.awaitingOnlinePayment)
            case .confirmed, .preparing:
                if let assignment = order.assignmentId {
                    Button("Start delivery") { Task { await model.perform(.dispatch(assignmentId: assignment), on: order) } }
                        .buttonStyle(PrimaryButtonStyle())
                        .disabled(busy)
                    Button("Change courier") { showsAssign = true }
                        .buttonStyle(SecondaryButtonStyle())
                } else {
                    Button("Assign courier") { showsAssign = true }
                        .buttonStyle(PrimaryButtonStyle())
                        .disabled(busy)
                }
            case .outForDelivery:
                Button("Mark delivered") { confirmsDeliver = true }
                    .buttonStyle(PrimaryButtonStyle(tint: Palette.success))
                    .disabled(busy || order.assignmentId == nil)
            case .deliveryFailed:
                if let assignment = order.assignmentId {
                    Button("Try delivery again") { Task { await model.perform(.dispatch(assignmentId: assignment), on: order) } }
                        .buttonStyle(PrimaryButtonStyle())
                        .disabled(busy)
                }
            default:
                EmptyView()
            }

            if order.orderStatus.canRevert {
                Button("Undo last step") { confirmsRevert = true }
                    .buttonStyle(SecondaryButtonStyle())
                    .disabled(busy)
            }
            if order.orderStatus.canCancel {
                Button("Cancel order") { showsCancel = true }
                    .buttonStyle(SecondaryButtonStyle(tint: Palette.danger))
                    .disabled(busy)
            }
            if busy { ProgressView() }
        }
    }
}

/// MP08 · Choose a courier.
struct AssignCourierView: View {
    @Bindable var model: StoreModel
    let order: PartnerOrder
    @Environment(\.dismiss) private var dismiss
    @State private var selected: String?

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    PageTitle(title: String(localized: "Assign courier"),
                              subtitle: String(localized: "Choose a courier for this delivery"))
                    VStack(alignment: .leading, spacing: 6) {
                        Text("Order #\(order.orderNumber)").font(.headline)
                        Text([order.customerLabel, order.area].compactMap { $0 }.joined(separator: " · "))
                            .font(.subheadline).foregroundStyle(Palette.secondaryText)
                    }
                    .card()

                    SectionTitle(title: String(localized: "Available couriers"))
                    let couriers = model.workspace?.activeCouriers ?? []
                    if couriers.isEmpty {
                        EmptyStateView(title: String(localized: "No active couriers"),
                                       message: String(localized: "Invite a courier from the web panel."))
                    }
                    ForEach(couriers) { courier in
                        Button {
                            selected = courier.userId
                        } label: {
                            HStack(spacing: 12) {
                                InitialsAvatar(initials: courier.initials)
                                VStack(alignment: .leading) {
                                    Text(courier.displayName).font(.headline).foregroundStyle(Palette.ink)
                                    Text(courier.userId == order.courierUserId ? String(localized: "Currently assigned")
                                         : String(localized: "Courier"))
                                        .font(.subheadline).foregroundStyle(Palette.secondaryText)
                                }
                                Spacer()
                                Image(systemName: selected == courier.userId ? "largecircle.fill.circle" : "circle")
                                    .font(.title2).foregroundStyle(Palette.primary)
                            }
                            .card()
                        }
                        .buttonStyle(.plain)
                        .accessibilityAddTraits(selected == courier.userId ? .isSelected : [])
                    }

                    Button("Assign courier") {
                        guard let selected else { return }
                        Task {
                            let done = await model.perform(.assign(courierUserId: selected,
                                                                   expectedAssignmentId: order.assignmentId), on: order)
                            if done { dismiss() }
                        }
                    }
                    .buttonStyle(PrimaryButtonStyle())
                    .disabled(selected == nil || selected == order.courierUserId || model.busyOrders.contains(order.id))
                }
                .padding(20)
            }
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } }
            }
        }
        .onAppear { selected = order.courierUserId }
    }
}

/// Store cancellation. A reason note is required.
struct CancelOrderView: View {
    @Bindable var model: StoreModel
    let order: PartnerOrder
    @Environment(\.dismiss) private var dismiss
    @State private var note = ""

    private var trimmed: String { note.trimmingCharacters(in: .whitespacesAndNewlines) }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    PageTitle(title: String(localized: "Cancel order #\(order.orderNumber)"),
                              subtitle: String(localized: "Online payments are refunded automatically."))
                    LabeledField(label: String(localized: "Reason")) {
                        TextField("Why is the order cancelled?", text: $note, axis: .vertical)
                            .lineLimit(3...6)
                            .padding(.vertical, 12)
                            .fieldStyle()
                    }
                    Text("\(trimmed.count)/500").font(.caption).foregroundStyle(Palette.secondaryText)
                    Button("Cancel order") {
                        Task {
                            let done = await model.perform(.cancel(expectedStatus: order.status, note: trimmed), on: order)
                            if done { dismiss() }
                        }
                    }
                    .buttonStyle(PrimaryButtonStyle(tint: Palette.danger))
                    .disabled(trimmed.isEmpty || trimmed.count > 500 || model.busyOrders.contains(order.id))
                }
                .padding(20)
            }
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } }
            }
        }
    }
}
