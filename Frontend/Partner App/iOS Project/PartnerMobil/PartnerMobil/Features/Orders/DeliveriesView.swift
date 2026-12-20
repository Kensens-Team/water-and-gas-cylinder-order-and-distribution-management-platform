import SwiftUI

/// MP07 · Manager deliveries, grouped by what needs to happen next.
struct DeliveriesView: View {
    @Bindable var model: StoreModel

    var body: some View {
        let preparing = model.orders.filter { $0.orderStatus == .confirmed || $0.orderStatus == .preparing }
        let groups = [
            DeliveryGroup(title: String(localized: "Waiting for a courier"), orders: preparing.filter { !$0.hasCourier }),
            DeliveryGroup(title: String(localized: "Ready to dispatch"), orders: preparing.filter(\.hasCourier)),
            DeliveryGroup(title: String(localized: "Delivery failed"),
                          orders: model.orders.filter { $0.orderStatus == .deliveryFailed }),
            DeliveryGroup(title: String(localized: "Out for delivery"),
                          orders: model.orders.filter { $0.orderStatus == .outForDelivery })
        ]

        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                ScreenHeader(storeName: model.workspace?.name ?? model.store.name, role: model.role,
                             title: String(localized: "Deliveries"),
                             subtitle: String(localized: "Couriers and active deliveries"))
                if let error = model.loadError {
                    ErrorBanner(message: error) { Task { await model.refresh() } }
                }
                if groups.allSatisfy({ $0.orders.isEmpty }) {
                    EmptyStateView(title: String(localized: "No active deliveries"),
                                   message: String(localized: "Accepted orders appear here."))
                }
                ForEach(groups) { group in
                    if !group.orders.isEmpty {
                        SectionTitle(title: group.title, trailing: "\(group.orders.count)")
                        ForEach(group.orders) { order in
                            NavigationLink { OrderDetailView(model: model, orderId: order.id) } label: {
                                OrderCard(order: order, courierName: model.courierName(order))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
            }
            .padding(20)
        }
        .refreshable { await model.refresh() }
        .toolbar(.hidden, for: .navigationBar)
    }
}

private struct DeliveryGroup: Identifiable {
    let title: String
    let orders: [PartnerOrder]
    var id: String { title }
}
