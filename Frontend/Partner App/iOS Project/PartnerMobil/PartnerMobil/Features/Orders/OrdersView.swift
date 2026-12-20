import SwiftUI

/// MP04 / MP18 · Orders with status filters. Long press a card for quick actions.
struct OrdersView: View {
    @Bindable var model: StoreModel
    @State private var filter: Filter = .all
    @State private var revertTarget: PartnerOrder?

    enum Filter: CaseIterable, Identifiable {
        case all, new, preparing, onTheWay, delivered, cancelled
        var id: Self { self }

        var title: String {
            switch self {
            case .all: return String(localized: "All")
            case .new: return String(localized: "New")
            case .preparing: return String(localized: "Preparing")
            case .onTheWay: return String(localized: "Out for delivery")
            case .delivered: return String(localized: "Delivered")
            case .cancelled: return String(localized: "Cancelled")
            }
        }

        func matches(_ order: PartnerOrder) -> Bool {
            switch (self, order.orderStatus) {
            case (.all, .cancelled): return false
            case (.all, _): return true
            case (.new, .pending): return true
            case (.preparing, .confirmed), (.preparing, .preparing): return true
            case (.onTheWay, .outForDelivery), (.onTheWay, .deliveryFailed): return true
            case (.delivered, .delivered): return true
            case (.cancelled, .cancelled): return true
            default: return false
            }
        }
    }

    private var filtered: [PartnerOrder] { model.orders.filter(filter.matches) }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                ScreenHeader(storeName: model.workspace?.name ?? model.store.name, role: model.role,
                             title: String(localized: "Orders"),
                             subtitle: String(localized: "App and phone orders"))

                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(Filter.allCases) { item in
                            let count = model.orders.filter(item.matches).count
                            Button {
                                filter = item
                            } label: {
                                Text(item == .all ? item.title : "\(item.title) \(count)")
                                    .font(.subheadline.weight(.semibold))
                                    .padding(.horizontal, 14)
                                    .frame(minHeight: 36)
                                    .foregroundStyle(filter == item ? .white : Palette.primary)
                                    .background(filter == item ? Palette.primary : Palette.softBlue,
                                                in: RoundedRectangle(cornerRadius: 10))
                            }
                            .accessibilityAddTraits(filter == item ? .isSelected : [])
                        }
                    }
                }

                if model.role.managesOrders {
                    NavigationLink { ManualOrderView(model: model) } label: {
                        Label("New phone order", systemImage: "phone.badge.plus")
                    }
                    .buttonStyle(SecondaryButtonStyle())
                }

                if let error = model.loadError {
                    ErrorBanner(message: error) { Task { await model.refresh() } }
                }

                SectionTitle(title: String(localized: "Orders"),
                             trailing: String(localized: "\(model.orders.filter { Format.isToday($0.createdAtUtc) }.count) today"))

                if filtered.isEmpty && !model.isLoading {
                    EmptyStateView(title: String(localized: "No orders here"),
                                   message: String(localized: "Pull down to refresh."))
                }
                LazyVStack(spacing: 12) {
                    ForEach(filtered) { order in
                        NavigationLink { OrderDetailView(model: model, orderId: order.id) } label: {
                            OrderCard(order: order, courierName: model.courierName(order))
                        }
                        .buttonStyle(.plain)
                        .contextMenu {
                            QuickActions(model: model, order: order, revertTarget: $revertTarget)
                        }
                    }
                }
            }
            .padding(20)
        }
        .refreshable { await model.refresh() }
        .toolbar(.hidden, for: .navigationBar)
        .overlay { if model.isLoading && model.workspace == nil { ProgressView() } }
        .confirmationDialog("Undo the last step?", isPresented: Binding(
            get: { revertTarget != nil }, set: { if !$0 { revertTarget = nil } }), titleVisibility: .visible,
            presenting: revertTarget) { order in
            Button("Undo", role: .destructive) {
                Task { await model.perform(.revert(expectedStatus: order.status), on: order) }
            }
        } message: { order in
            Text(RevertText.message(for: order.orderStatus))
        }
    }
}

/// Context menu actions on an order card. Accessible alternative to dragging between columns.
private struct QuickActions: View {
    @Bindable var model: StoreModel
    let order: PartnerOrder
    @Binding var revertTarget: PartnerOrder?

    var body: some View {
        switch order.orderStatus {
        case .pending where !order.awaitingOnlinePayment:
            Button("Accept order") { Task { await model.perform(.accept, on: order) } }
        case .confirmed, .preparing:
            if let assignment = order.assignmentId {
                Button("Start delivery") { Task { await model.perform(.dispatch(assignmentId: assignment), on: order) } }
            }
        case .outForDelivery:
            if let assignment = order.assignmentId {
                Button("Mark delivered") { Task { await model.perform(.deliver(assignmentId: assignment), on: order) } }
            }
        case .deliveryFailed:
            if let assignment = order.assignmentId {
                Button("Try again") { Task { await model.perform(.dispatch(assignmentId: assignment), on: order) } }
            }
        default:
            EmptyView()
        }
        if order.orderStatus.canRevert {
            Button("Undo last step", systemImage: "arrow.uturn.backward") { revertTarget = order }
        }
    }
}

enum RevertText {
    static func message(for status: OrderStatus) -> String {
        switch status {
        case .confirmed, .preparing: return String(localized: "The order goes back to New and the courier assignment is removed.")
        case .outForDelivery: return String(localized: "The order goes back to Preparing. The courier stays assigned.")
        case .deliveryFailed: return String(localized: "The order goes back to Preparing.")
        case .delivered: return String(localized: "The delivery is undone. Payment and stock changes are reversed.")
        default: return ""
        }
    }
}
