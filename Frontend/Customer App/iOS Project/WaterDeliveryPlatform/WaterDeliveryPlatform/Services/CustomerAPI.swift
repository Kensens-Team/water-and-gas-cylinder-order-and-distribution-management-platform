import Foundation
import Security

struct CustomerAPI {
    enum Failure: Error {
        case configuration, invalidResponse, keychain(OSStatus), status(Int), rejected(String)
    }

    struct Challenge: Decodable {
        let challengeId: UUID
        let expiresAtUtc: Date
    }

    struct Credentials: Codable {
        let sessionToken: String
        let expiresAtUtc: Date
    }

    enum NextStep: String, Decodable {
        case deliveryAddress, home
    }

    struct UserProfile: Decodable {
        let id: UUID?
        let phoneNumber: String
    }

    struct Verification: Decodable {
        let sessionToken: String
        let expiresAtUtc: Date
        let nextStep: NextStep?
        let user: UserProfile

        var credentials: Credentials {
            Credentials(sessionToken: sessionToken, expiresAtUtc: expiresAtUtc)
        }
    }

    struct AddressSummary: Decodable {
        let id: UUID
        let userId: UUID
        let name: String
        let streetAddress: String
        let addressDetails: String?
    }

    struct Session: Decodable {
        let expiresAtUtc: Date
        let nextStep: NextStep?
        let addresses: [AddressSummary]?
        let user: UserProfile
    }

    struct LocationRecord: Decodable, Identifiable {
        let id: UUID
        let name: String
        let latitude: Double?
        let longitude: Double?
    }

    struct ResolvedLocation: Decodable {
        let district: LocationRecord
        let subdistrict: LocationRecord?
        let neighborhood: LocationRecord?

        var label: String {
            [neighborhood?.name, subdistrict?.name, district.name].compactMap { $0 }.joined(separator: " · ")
        }
    }

    struct AddressRequest: Encodable {
        let name: String
        let streetAddress: String
        let latitude: Double
        let longitude: Double
        let districtId: UUID
        let subdistrictId: UUID?
        let neighborhoodId: UUID?
        let buildingNumber: String?
        let floor: String?
        let apartment: String?
        let addressDetails: String?
    }

    private struct ErrorBody: Decodable { let error: String?; let code: String? }
    private struct StartRequest: Encodable { let phoneNumber: String }
    private struct VerifyRequest: Encodable { let challengeId: UUID; let code: String }
    private struct SearchResponse: Decodable { let items: [LocationRecord] }
    private struct AddressesResponse: Decodable { let items: [AddressSummary] }

    let baseURL: URL?
    private let transport: URLSession
    let keychain: CustomerSessionKeychain

    static func configured() -> CustomerAPI? {
        guard let address = DevelopmentAccess.apiBaseURL, !address.isEmpty else {
            return nil
        }
        return CustomerAPI(address: address)
    }

    init(address: String, transport: URLSession = .shared) {
        let endpoint = URLComponents(string: address.trimmingCharacters(in: .whitespacesAndNewlines))
        if let endpoint, endpoint.scheme?.lowercased() == "https", endpoint.host != nil,
           endpoint.user == nil, endpoint.password == nil, endpoint.query == nil, endpoint.fragment == nil {
            self.baseURL = endpoint.url
        } else {
            self.baseURL = nil
        }
        self.transport = transport
        self.keychain = CustomerSessionKeychain(account: baseURL?.absoluteString ?? "invalid-endpoint")
    }

    func start(phone: String) async throws -> Challenge {
        try await decode(Challenge.self, path: "auth/phone/start", method: "POST",
                         body: JSONEncoder().encode(StartRequest(phoneNumber: phone)))
    }

    func verify(challenge: UUID, code: String) async throws -> Verification {
        try await decode(Verification.self, path: "auth/phone/verify", method: "POST",
                         body: JSONEncoder().encode(VerifyRequest(challengeId: challenge, code: code)))
    }

    func session(_ credentials: Credentials) async throws -> Session {
        try await decode(Session.self, path: "auth/session", token: credentials.sessionToken)
    }

    func addresses(_ credentials: Credentials) async throws -> [AddressSummary] {
        try await decode(AddressesResponse.self, path: "auth/addresses", token: credentials.sessionToken).items
    }

    func endSession(_ credentials: Credentials) async throws {
        _ = try await request(path: "auth/session", method: "DELETE", token: credentials.sessionToken)
    }

    func resolve(latitude: Double, longitude: Double) async throws -> ResolvedLocation {
        try await decode(ResolvedLocation.self, path: "locations/resolve", query: [
            URLQueryItem(name: "latitude", value: String(latitude)),
            URLQueryItem(name: "longitude", value: String(longitude))
        ])
    }

    func search(_ query: String) async throws -> [LocationRecord] {
        try await decode(SearchResponse.self, path: "locations/search", query: [
            URLQueryItem(name: "q", value: query), URLQueryItem(name: "limit", value: "20")
        ]).items
    }

    func save(_ address: AddressRequest, credentials: Credentials) async throws -> AddressSummary {
        try await decode(AddressSummary.self, path: "auth/addresses", method: "POST",
                         token: credentials.sessionToken, body: JSONEncoder().encode(address))
    }

    private func decode<T: Decodable>(
        _ type: T.Type, path: String, method: String = "GET", query: [URLQueryItem] = [],
        token: String? = nil, body: Data? = nil
    ) async throws -> T {
        let data = try await request(path: path, method: method, query: query, token: token, body: body)
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .custom { decoder in
            let value = try decoder.singleValueContainer().decode(String.self)
            let formatter = ISO8601DateFormatter()
            formatter.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
            if let date = formatter.date(from: value) { return date }
            formatter.formatOptions = [.withInternetDateTime]
            guard let date = formatter.date(from: value) else { throw Failure.invalidResponse }
            return date
        }
        return try decoder.decode(type, from: data)
    }

    private func request(
        path: String, method: String = "GET", query: [URLQueryItem] = [],
        token: String? = nil, body: Data? = nil
    ) async throws -> Data {
        guard let baseURL,
              var components = URLComponents(url: baseURL.appending(path: path), resolvingAgainstBaseURL: false) else {
            throw Failure.configuration
        }
        if !query.isEmpty { components.queryItems = query }
        guard let url = components.url else { throw Failure.configuration }
        var request = URLRequest(url: url, timeoutInterval: 15)
        request.httpMethod = method
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        if let token { request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization") }
        DevelopmentAccess.apply(to: &request)
        if let body {
            request.setValue("application/json", forHTTPHeaderField: "Content-Type")
            request.httpBody = body
        }
        let (data, response) = try await transport.data(for: request)
        guard let response = response as? HTTPURLResponse else { throw Failure.invalidResponse }
        guard (200...299).contains(response.statusCode) else {
            if [400, 409, 422].contains(response.statusCode),
               let body = try? JSONDecoder().decode(ErrorBody.self, from: data),
               let code = body.error ?? body.code {
                throw Failure.rejected(code)
            }
            throw Failure.status(response.statusCode)
        }
        return data
    }
}

struct CustomerSessionKeychain {
    let account: String

    private var query: [String: Any] {
        [kSecClass as String: kSecClassGenericPassword,
         kSecAttrService as String: "com.keremboylu.WaterDeliveryPlatform.customer-session",
         kSecAttrAccount as String: account]
    }

    func load() throws -> CustomerAPI.Credentials? {
        var lookup = query
        lookup[kSecReturnData as String] = true
        lookup[kSecMatchLimit as String] = kSecMatchLimitOne
        var value: CFTypeRef?
        let status = SecItemCopyMatching(lookup as CFDictionary, &value)
        if status == errSecItemNotFound { return nil }
        guard status == errSecSuccess, let data = value as? Data else { throw CustomerAPI.Failure.keychain(status) }
        return try JSONDecoder().decode(CustomerAPI.Credentials.self, from: data)
    }

    func store(_ credentials: CustomerAPI.Credentials) throws {
        let data = try JSONEncoder().encode(credentials)
        let value = [kSecValueData as String: data]
        var status = SecItemUpdate(query as CFDictionary, value as CFDictionary)
        if status == errSecItemNotFound {
            var entry = query
            entry[kSecValueData as String] = data
            entry[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
            status = SecItemAdd(entry as CFDictionary, nil)
        }
        guard status == errSecSuccess else { throw CustomerAPI.Failure.keychain(status) }
    }

    func clear() throws {
        let status = SecItemDelete(query as CFDictionary)
        guard status == errSecSuccess || status == errSecItemNotFound else { throw CustomerAPI.Failure.keychain(status) }
    }
}
