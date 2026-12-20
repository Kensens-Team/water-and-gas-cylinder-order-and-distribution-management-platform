import Foundation
import Observation

/// Workspace data for a manager or operator in one store.
/// A new instance is made for each store, so a late answer for the old store never lands here.
@MainActor
@Observable
final class StoreModel {
    let store: StoreAccess
    let api: APIClient

    var workspace: Workspace?
    var isLoading = false
    var loadError: String?
    var actionError: String?
    var busyOrders: Set<String> = []
    var details: [String: OrderDetailResponse] = [:]

    init(store: StoreAccess, api: APIClient) {
        self.store = store
        self.api = api
    }

    var role: PartnerRole { store.role }
    var orders: [PartnerOrder] {
        (workspace?.orders ?? []).sorted { ($0.createdAtUtc ?? .distantPast) > ($1.createdAtUtc ?? .distantPast) }
    }

    func refresh() async {
        isLoading = true
        defer { isLoading = false }
        do {
            let path = "partner/stores/\(store.storeId)/workspace"
            workspace = try await api.get(Workspace.self, path)
            loadError = nil
        } catch is CancellationError {
        } catch APIError.unauthorized(_) {
        } catch {
            loadError = ErrorText.message(for: error)
        }
    }

    /// Reloads every 20 seconds while the caller's task lives. There are no push notifications.
    func autoRefresh() async {
        while !Task.isCancelled {
            try? await Task.sleep(for: .seconds(20))
            if Task.isCancelled { return }
            await refresh()
        }
    }

    func loadDetail(_ order: PartnerOrder) async {
        do {
            details[order.id] = try await api.orderDetail(order.id, storeId: store.storeId)
        } catch {
            // The detail screen still shows the workspace data.
        }
    }

    @discardableResult
    func perform(_ action: OrderAction, on order: PartnerOrder) async -> Bool {
        busyOrders.insert(order.id)
        defer { busyOrders.remove(order.id) }
        do {
            try await api.perform(action, orderId: order.id, storeId: store.storeId)
            await refresh()
            await loadDetail(order)
            return true
        } catch is CancellationError {
            return false
        } catch {
            actionError = ErrorText.message(for: error)
            if let apiError = error as? APIError, apiError.isConflict { await refresh() }
            return false
        }
    }

    func order(_ id: String) -> PartnerOrder? {
        workspace?.orders.first { $0.id == id }
    }

    func courierName(_ order: PartnerOrder) -> String? {
        workspace?.courier(order.courierUserId)?.displayName
    }

    /// Pause taking orders for some minutes; 0 resumes.
    func pause(minutes: Int) async {
        do {
            try await api.post("partner/stores/\(store.storeId)/workspace/pause", body: PauseBody(minutes: minutes))
            await refresh()
        } catch {
            actionError = ErrorText.message(for: error)
        }
    }

    /// Manager only: makes a one-time reset token for a courier or operator.
    func resetPassword(for member: StaffMember) async -> String? {
        do {
            let response = try await api.post(TokenResponse.self, "partner/stores/\(store.storeId)/workspace/reset",
                                              body: ResetBody(staff: member.userId))
            return response.token
        } catch {
            actionError = ErrorText.message(for: error)
            return nil
        }
    }

    private struct PauseBody: Encodable { let minutes: Int }
    private struct ResetBody: Encodable { let staff: String }
    struct TokenResponse: Decodable { let token: String }
}
