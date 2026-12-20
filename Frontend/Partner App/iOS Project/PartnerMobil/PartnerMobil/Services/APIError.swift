import Foundation

enum APIError: Error, Equatable {
    case configuration
    case network
    case decoding
    /// 401. `code` is set when the server sent an error body (for example `invalid_credentials`).
    case unauthorized(code: String?)
    case server(status: Int, code: String?)

    var code: String? {
        switch self {
        case .unauthorized(let code): return code
        case .server(_, let code): return code
        default: return nil
        }
    }

    /// Codes that mean someone else changed the order; the screen should reload.
    var isConflict: Bool {
        guard case .server(409, let code) = self else { return false }
        return ["assignment_changed", "status_changed", "invalid_transition", "quote_changed"].contains(code ?? "")
    }
}

enum ErrorText {
    static func message(for error: Error) -> String {
        guard let error = error as? APIError else {
            return String(localized: "Something went wrong. Try again.")
        }
        switch error {
        case .configuration:
            return String(localized: "The app is not configured to reach the server.")
        case .network:
            return String(localized: "Connection problem. Check your internet and try again.")
        case .decoding:
            return String(localized: "The server sent an unexpected response.")
        case .unauthorized(let code):
            if code == "invalid_credentials" { return String(localized: "Email or password is incorrect.") }
            if code == nil { return String(localized: "Could not reach the service. Check the app configuration.") }
            return String(localized: "Your session has expired. Sign in again.")
        case .server(let status, let code):
            switch code {
            case "partner_forbidden": return String(localized: "You don't have access to this.")
            case "order_not_found": return String(localized: "Order not found.")
            case "assignment_changed", "status_changed", "invalid_transition":
                return String(localized: "The order has changed.")
            case "already_assigned": return String(localized: "This courier is already assigned.")
            case "courier_required": return String(localized: "Choose a courier first.")
            case "invalid_courier": return String(localized: "Choose an active courier.")
            case "store_closed": return String(localized: "The store is closed.")
            case "quote_changed": return String(localized: "The price has changed.")
            case "invalid_request", "invalid_area", "invalid_hours", "invalid_balance", "invalid_login":
                return String(localized: "Check the highlighted fields.")
            case "payment_required": return String(localized: "Online payment is not completed yet.")
            case "invalid_reason": return String(localized: "Choose a reason and add a note.")
            case "invalid_reset": return String(localized: "This reset link is invalid or expired.")
            case "account_exists": return String(localized: "This email already has an account.")
            case "invalid_invite": return String(localized: "The invitation is invalid or expired.")
            default: break
            }
            if status == 429 { return String(localized: "Too many attempts. Try again in a minute.") }
            if status == 403 && code == nil {
                return String(localized: "Could not reach the service. Check the app configuration.")
            }
            return String(localized: "Something went wrong. Try again.")
        }
    }
}
