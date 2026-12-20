import Foundation
import Observation

/// A courier's own tasks. Couriers cannot read the workspace (403), so this uses the orders list.
@MainActor
@Observable
final class CourierModel {
    let store: StoreAccess
    let api: APIClient

    var tasks: [PartnerOrder] = []
    var history: [PartnerOrder] = []
    var details: [String: OrderDetailResponse] = [:]
    var isLoading = false
    var loadError: String?
    var actionError: String?
    var busyOrders: Set<String> = []

    init(store: StoreAccess, api: APIClient) {
        self.store = store
        self.api = api
    }

    var deliveredToday: Int { history.filter { Format.isToday($0.createdAtUtc) }.count }

    func refresh() async {
        isLoading = true
        defer { isLoading = false }
        do {
            let page = try await api.get(OrdersPage.self, "partner/stores/\(store.storeId)/orders",
                                         query: [URLQueryItem(name: "limit", value: "50")])
            tasks = page.items
                .filter { $0.orderStatus.isOpenTask }
                .sorted { lhs, rhs in
                    switch (lhs.routePosition, rhs.routePosition) {
                    case let (l?, r?): return l < r
                    case (_?, nil): return true
                    case (nil, _?): return false
                    default: return (lhs.createdAtUtc ?? .distantPast) < (rhs.createdAtUtc ?? .distantPast)
                    }
                }
            let delivered = try? await api.get(OrdersPage.self, "partner/stores/\(store.storeId)/orders",
                                               query: [URLQueryItem(name: "limit", value: "20"),
                                                       URLQueryItem(name: "status", value: "delivered")])
            history = delivered?.items ?? page.items.filter { $0.orderStatus == .delivered }
            loadError = nil
            for task in tasks where details[task.id] == nil {
                await loadDetail(task)
            }
        } catch is CancellationError {
        } catch APIError.unauthorized(_) {
        } catch {
            loadError = ErrorText.message(for: error)
        }
    }

    func autoRefresh() async {
        while !Task.isCancelled {
            try? await Task.sleep(for: .seconds(20))
            if Task.isCancelled { return }
            await refresh()
        }
    }

    func loadDetail(_ order: PartnerOrder) async {
        if let detail = try? await api.orderDetail(order.id, storeId: store.storeId) {
            details[order.id] = detail
        }
    }

    func task(_ id: String) -> PartnerOrder? {
        tasks.first { $0.id == id } ?? history.first { $0.id == id }
    }

    @discardableResult
    func perform(_ action: OrderAction, on order: PartnerOrder) async -> Bool {
        busyOrders.insert(order.id)
        defer { busyOrders.remove(order.id) }
        do {
            try await api.perform(action, orderId: order.id, storeId: store.storeId)
            await refresh()
            return true
        } catch is CancellationError {
            return false
        } catch {
            actionError = ErrorText.message(for: error)
            if let apiError = error as? APIError, apiError.isConflict { await refresh() }
            return false
        }
    }
}
