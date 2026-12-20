import Foundation

/// The order transitions from the handoff. Bodies carry exactly the documented fields:
/// the server rejects unknown ones.
enum OrderAction {
    case accept
    case assign(courierUserId: String, expectedAssignmentId: String?)
    case dispatch(assignmentId: String)
    case deliver(assignmentId: String)
    case fail(assignmentId: String, reason: FailureReason, note: String?)
    case revert(expectedStatus: String)
    case cancel(expectedStatus: String, note: String)

    var name: String {
        switch self {
        case .accept: return "accept"
        case .assign: return "assign"
        case .dispatch: return "dispatch"
        case .deliver: return "deliver"
        case .fail: return "fail"
        case .revert: return "revert"
        case .cancel: return "cancel"
        }
    }

    var body: (any Encodable)? {
        switch self {
        case .accept: return nil
        case .assign(let courier, let expected):
            return AssignBody(courierUserId: courier, expectedAssignmentId: expected)
        case .dispatch(let id), .deliver(let id):
            return AssignmentBody(assignmentId: id)
        case .fail(let id, let reason, let note):
            let trimmed = note?.trimmingCharacters(in: .whitespacesAndNewlines)
            return FailBody(assignmentId: id, reason: reason.rawValue,
                            note: (trimmed?.isEmpty ?? true) ? nil : trimmed)
        case .revert(let status):
            return RevertBody(expectedStatus: status)
        case .cancel(let status, let note):
            return CancelBody(expectedStatus: status, note: note.trimmingCharacters(in: .whitespacesAndNewlines))
        }
    }

    private struct AssignBody: Encodable { let courierUserId: String; let expectedAssignmentId: String? }
    private struct AssignmentBody: Encodable { let assignmentId: String }
    private struct FailBody: Encodable { let assignmentId: String; let reason: String; let note: String? }
    private struct RevertBody: Encodable { let expectedStatus: String }
    private struct CancelBody: Encodable { let expectedStatus: String; let note: String }
}

extension APIClient {
    func perform(_ action: OrderAction, orderId: String, storeId: String) async throws {
        try await post("partner/stores/\(storeId)/orders/\(orderId)/\(action.name)", body: action.body)
    }

    func orderDetail(_ orderId: String, storeId: String) async throws -> OrderDetailResponse {
        try await get(OrderDetailResponse.self, "partner/stores/\(storeId)/orders/\(orderId)")
    }
}
