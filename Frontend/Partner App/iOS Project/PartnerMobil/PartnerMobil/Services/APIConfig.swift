import Foundation

/// Backend address and the prototype gateway key.
/// Values come from the Xcode scheme's environment variables (Edit Scheme > Run > Arguments).
/// The dev key is read only in Debug builds and is never stored in the repository.
struct APIConfig {
    static let defaultBaseURL = "https://grad.chatvit.app"

    let baseURL: URL?
    let devKey: String?

    static var current: APIConfig {
        let environment = ProcessInfo.processInfo.environment
        let address = [environment["GRAD_API_URL"], environment["GRAD_API_BASE_URL"]]
            .compactMap { $0?.trimmingCharacters(in: .whitespacesAndNewlines) }
            .first { !$0.isEmpty } ?? defaultBaseURL
        #if DEBUG
        let key = environment["GRAD_DEV_ACCESS_KEY"]?.trimmingCharacters(in: .whitespacesAndNewlines)
        #else
        let key: String? = nil
        #endif
        return APIConfig(baseURL: Self.validated(address), devKey: (key?.isEmpty ?? true) ? nil : key)
    }

    private static func validated(_ address: String) -> URL? {
        guard let components = URLComponents(string: address),
              components.scheme?.lowercased() == "https", components.host != nil,
              components.user == nil, components.password == nil,
              components.query == nil, components.fragment == nil else { return nil }
        return components.url
    }
}
