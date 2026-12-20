import Foundation
import Observation

/// Top-level state: signed out, picking a store, or working inside one store.
@MainActor
@Observable
final class AppModel {
    enum Phase: Equatable {
        case launching
        case launchFailed(String)
        case signedOut
        case loadingStores
        case storeList
        case noStores
        case inStore(StoreAccess)
    }

    var phase: Phase = .launching
    /// One-time message for the sign-in screen, such as "session expired".
    var notice: String?
    var stores: [StoreAccess] = []
    var email: String?
    var storeError: String?

    let api: APIClient
    private let keychain = SessionKeychain()

    init(api: APIClient? = nil) {
        let api = api ?? APIClient()
        self.api = api
        api.onUnauthorized = { [weak self] in self?.expireSession() }
    }

    func start() async {
        guard let stored = keychain.load(), stored.expiresAtUtc > Date() else {
            keychain.clear()
            phase = .signedOut
            return
        }
        api.token = stored.sessionToken
        email = stored.email
        do {
            let session = try await api.get(SessionInfo.self, "partner/auth/session")
            if let address = session.email { email = address }
            await loadStores()
        } catch APIError.unauthorized(_) {
            expireSession()
        } catch is CancellationError {
        } catch {
            phase = .launchFailed(ErrorText.message(for: error))
        }
    }

    func signIn(email: String, password: String) async throws {
        let response = try await api.post(LoginResponse.self, "partner/auth/login",
                                          body: LoginRequest(email: email, password: password),
                                          authorized: false)
        api.token = response.sessionToken
        self.email = response.email ?? email
        keychain.store(StoredSession(sessionToken: response.sessionToken,
                                     expiresAtUtc: response.expiresAtUtc, email: self.email))
        notice = nil
        await loadStores()
    }

    func loadStores() async {
        phase = .loadingStores
        storeError = nil
        do {
            let response = try await api.get(StoresResponse.self, "partner/stores")
            stores = response.items
            switch stores.count {
            case 0: phase = .noStores
            case 1: phase = .inStore(stores[0])
            default: phase = .storeList
            }
        } catch APIError.unauthorized(_) {
            // Session handler already moved to sign-in.
        } catch is CancellationError {
        } catch {
            storeError = ErrorText.message(for: error)
            phase = .noStores
        }
    }

    func select(_ store: StoreAccess) {
        phase = .inStore(store)
    }

    func switchStore() {
        phase = stores.count > 1 ? .storeList : phase
    }

    func signOut() async {
        if api.token != nil { try? await api.delete("partner/auth/session") }
        clearSession()
        notice = nil
        phase = .signedOut
    }

    func expireSession() {
        clearSession()
        notice = String(localized: "Your session has expired. Sign in again.")
        phase = .signedOut
    }

    private func clearSession() {
        keychain.clear()
        api.token = nil
        stores = []
        email = nil
    }
}
