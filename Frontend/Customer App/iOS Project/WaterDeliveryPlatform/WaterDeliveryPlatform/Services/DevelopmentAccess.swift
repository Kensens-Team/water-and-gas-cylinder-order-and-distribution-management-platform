import Foundation
import Security

/// Debug-only development settings.
///
/// Values come from the scheme's environment variables (or `devicectl --environment-variables`)
/// and are kept in the Keychain, so a later launch from the home screen still works.
/// Release builds never read, store or send them.
enum DevelopmentAccess {
    static let host = "grad.chatvit.app"
    static let headerName = "X-Grad-Dev-Key"

    /// `GRAD_API_BASE_URL`, or the development server in Debug builds.
    static var apiBaseURL: String? {
        if let value = environment("GRAD_API_BASE_URL") { return value }
        #if DEBUG
        return "https://" + host
        #else
        return nil
        #endif
    }

    /// `GOOGLE_MAPS_API_KEY`, remembered after the first launch in Debug builds.
    static var mapsKey: String? {
        #if DEBUG
        return remembered("GOOGLE_MAPS_API_KEY")
        #else
        return environment("GOOGLE_MAPS_API_KEY")
        #endif
    }

    static func apply(to request: inout URLRequest) {
        #if DEBUG
        guard let url = request.url, url.scheme == "https", url.host == host, let key = accessKey else { return }
        request.setValue(key, forHTTPHeaderField: headerName)
        #endif
    }

    private static func environment(_ name: String) -> String? {
        guard let value = ProcessInfo.processInfo.environment[name]?
            .trimmingCharacters(in: .whitespacesAndNewlines), !value.isEmpty else { return nil }
        return value
    }

    #if DEBUG
    private static let accessKey: String? = remembered("GRAD_DEV_ACCESS_KEY")

    private static func selector(_ name: String) -> [String: Any] {
        [kSecClass as String: kSecClassGenericPassword,
         kSecAttrService as String: "GRAD.debug.gateway",
         kSecAttrAccount as String: name == "GRAD_DEV_ACCESS_KEY" ? host : name]
    }

    private static func remembered(_ name: String) -> String? {
        let selector = selector(name)
        if let supplied = environment(name) {
            let data = Data(supplied.utf8)
            let changed = SecItemUpdate(selector as CFDictionary, [kSecValueData as String: data] as CFDictionary)
            if changed == errSecItemNotFound {
                var item = selector
                item[kSecValueData as String] = data
                item[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
                SecItemAdd(item as CFDictionary, nil)
            }
            return supplied
        }
        var query = selector
        query[kSecReturnData as String] = true
        query[kSecMatchLimit as String] = kSecMatchLimitOne
        var item: CFTypeRef?
        guard SecItemCopyMatching(query as CFDictionary, &item) == errSecSuccess,
              let data = item as? Data else { return nil }
        return String(data: data, encoding: .utf8)
    }
    #endif
}
