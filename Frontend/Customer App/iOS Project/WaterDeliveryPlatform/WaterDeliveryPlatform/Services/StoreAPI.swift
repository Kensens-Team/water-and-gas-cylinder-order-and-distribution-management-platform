import CoreLocation
import Foundation

struct DeliveryPlace: Codable, Identifiable, Hashable {
    let id: UUID
    let name, streetAddress: String
    let addressDetails: String?
    var neighborhoodName: String? = nil
    var districtName: String? = nil
    var latitude: Double? = nil
    var longitude: Double? = nil

    var summary: String {
        let area = [neighborhoodName, districtName].compactMap { $0 }.joined(separator: ", ")
        return name + " · " + (area.isEmpty ? streetAddress : area)
    }
}

struct Branch: Codable, Identifiable {
    let id: UUID
    let name, statusLabel: String
    let isOpen: Bool
    let logoUrl: URL?
    var rating: Double? = nil
    var averageDeliveryMinutes: Int? = nil
    var workingHours: String? = nil
    /// Weekly hours from `GET /stores`. Local Europe/Nicosia minutes; isoWeekday 1 = Monday.
    var hours: [OpeningHours]? = nil

    struct OpeningHours: Codable, Hashable {
        let isoWeekday: Int
        let startMinute: Int
        let endMinute: Int
    }

    /// Today's hours as "09:00–23:00", "Bugün kapalı" when there are none, nil when the API sent no hours.
    var todayHours: String? {
        guard let hours else { return nil }
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "Europe/Nicosia") ?? .current
        let weekday = calendar.component(.weekday, from: .now)          // 1 = Sunday
        let iso = weekday == 1 ? 7 : weekday - 1
        let today = hours.filter { $0.isoWeekday == iso }.sorted { $0.startMinute < $1.startMinute }
        guard !today.isEmpty else { return L("shop.closed_today") }
        func clock(_ minute: Int) -> String { String(format: "%02d:%02d", (minute / 60) % 24, minute % 60) }
        return today.map { clock($0.startMinute) + "–" + clock($0.endMinute) }.joined(separator: ", ")
    }
}

struct WaterItem: Codable, Identifiable {
    let id: UUID
    let name, brand, currency: String
    var unitVolumeMl: Int? = nil
    var unitWeightGrams: Int? = nil
    var packCount: Int? = nil
    var priceTry: Decimal
    var imageUrl: URL? = nil
    var imagePng: String? = nil
    var description: String? = nil
    var category: String? = nil
    var isAvailable: Bool? = nil

    var isGas: Bool { category == "gas_cylinder" }
}

struct StoreCatalog: Decodable {
    let store: Branch
    let items: [WaterItem]
}

/// Store, catalog and order calls. Uses the same base URL and session token as `CustomerAPI`.
struct StoreAPI {
    struct Page<Item: Decodable>: Decodable { let items: [Item] }
    struct ValidationError: Decodable { let error, code: String? }

    enum Failure: LocalizedError {
        case configuration, expired, missing, invalid, cooldown, unavailable
        var errorDescription: String? {
            switch self {
            case .configuration: L("store.error.configuration")
            case .expired: L("store.error.expired")
            case .missing: L("store.error.missing")
            case .invalid: L("store.error.invalid")
            case .cooldown: L("store.error.cooldown")
            case .unavailable: L("store.error.unavailable")
            }
        }
    }

    enum Destination: Equatable {
        case saved(DeliveryPlace)
        case nearby(latitude: Double, longitude: Double)

        var label: String {
            switch self {
            case .saved(let place): place.summary
            case .nearby: L("store.current_location")
            }
        }

        var query: [URLQueryItem] {
            switch self {
            case .saved(let place): [.init(name: "addressId", value: place.id.uuidString)]
            case .nearby(let latitude, let longitude): [
                .init(name: "latitude", value: String(latitude)),
                .init(name: "longitude", value: String(longitude))
            ]
            }
        }
    }

    private let base: URL?

    init(base: URL?) { self.base = base }

    func request<T: Decodable>(_ path: String, query: [URLQueryItem] = [],
                               body: [String: Any]? = nil, token: String? = nil,
                               method: String? = nil, idempotencyKey: UUID? = nil) async throws -> T {
        guard let base, base.host != nil else { throw Failure.configuration }
        let endpoint = base.appending(path: path)
        let url = query.isEmpty ? endpoint : endpoint.appending(queryItems: query)
        var request = URLRequest(url: url, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 15)
        request.httpMethod = method ?? (body == nil ? "GET" : "POST")
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        if let idempotencyKey { request.setValue(idempotencyKey.uuidString, forHTTPHeaderField: "Idempotency-Key") }
        if let token { request.setValue("Bearer " + token, forHTTPHeaderField: "Authorization") }
        if let body {
            request.setValue("application/json", forHTTPHeaderField: "Content-Type")
            request.httpBody = try JSONSerialization.data(withJSONObject: body)
        }
        DevelopmentAccess.apply(to: &request)
        let (data, response) = try await URLSession.shared.data(for: request)
        try Task.checkCancellation()
        let status = (response as? HTTPURLResponse)?.statusCode ?? 0
        if status != 401 && !(200...299).contains(status) && path.hasPrefix("orders") {
            let error = try? JSONDecoder().decode(ValidationError.self, from: data)
            throw OrderFailure(status: status, code: error?.error ?? error?.code, body: data)
        }
        switch status {
        case 204: return try JSONDecoder().decode(T.self, from: Data("{}".utf8))
        case 200...299: return try JSONDecoder().decode(T.self, from: data)
        case 401: throw Failure.expired
        case 404: throw Failure.missing
        case 400, 422: throw Failure.invalid
        case 429: throw Failure.cooldown
        default: throw Failure.unavailable
        }
    }

    func addresses(_ token: String) async throws -> [DeliveryPlace] {
        let page: Page<DeliveryPlace> = try await request("auth/addresses", token: token)
        return page.items
    }

    func stores(_ token: String, address: Destination) async throws -> [Branch] {
        let page: Page<Branch> = try await request("stores", query: address.query, token: token)
        return page.items.map(StoreMockDetails.fill)
    }

    /// Customer name from `GET /auth/session`; nil when not set yet.
    func profileName(_ token: String) async throws -> (first: String, last: String)? {
        let session: SessionProfile = try await request("auth/session", token: token)
        guard let first = session.user.firstName?.trimmingCharacters(in: .whitespaces), !first.isEmpty,
              let last = session.user.lastName?.trimmingCharacters(in: .whitespaces), !last.isEmpty else { return nil }
        return (first, last)
    }

    /// `PATCH /auth/profile`: the name the store sees on orders.
    func updateProfile(_ token: String, first: String, last: String) async throws {
        let _: SessionProfile.User = try await request("auth/profile", body: ["firstName": first, "lastName": last],
                                                       token: token, method: "PATCH")
    }

    /// `GET /products/{id}/image`: order line picture, also for products no longer on sale.
    func productImage(_ token: String, id: UUID) async throws -> Data? {
        guard let base, base.host != nil else { throw Failure.configuration }
        var request = URLRequest(url: base.appending(path: "products/\(id.uuidString)/image"), timeoutInterval: 15)
        request.setValue("Bearer " + token, forHTTPHeaderField: "Authorization")
        DevelopmentAccess.apply(to: &request)
        let (data, response) = try await URLSession.shared.data(for: request)
        switch (response as? HTTPURLResponse)?.statusCode ?? 0 {
        case 200...299: return data
        case 401: throw Failure.expired
        default: return nil
        }
    }

    func catalog(_ token: String, address: Destination, store: UUID) async throws -> StoreCatalog {
        let catalog: StoreCatalog = try await request(
            "stores/\(store.uuidString)/products",
            query: address.query + [.init(name: "includeGas", value: "true")],
            token: token
        )
        return StoreCatalog(store: StoreMockDetails.fill(catalog.store), items: catalog.items)
    }
}

private struct SessionProfile: Decodable {
    struct User: Decodable { let firstName: String?; let lastName: String? }
    let user: User
}

/// MOCK: Store API does not return rating or average delivery time yet.
/// Working hours come from `GET /stores`; the mock hours are used only when the API sends none.
/// These values only fill the Figma layout until the backend adds the fields.
/// Remove this type once `GET /stores` returns them.
enum StoreMockDetails {
    static let isEnabled = true

    static func fill(_ store: Branch) -> Branch {
        guard isEnabled else { return store }
        var result = store
        let known: [String: (Double, Int, String)] = [
            "Firma A": (4.6, 28, "08.30–23.00"),
            "Firma B": (4.7, 38, "10.00–18.00"),
            "Firma C": (4.5, 32, "08.30–23.00"),
            "Firma D": (4.4, 35, "08.30–23.00"),
            "Firma E": (4.6, 30, "08.30–23.00"),
            "Firma F": (4.3, 40, "08.30–23.00")
        ]
        let fallback = (4.5, 30, "08.30–23.00")
        let values = known.first { store.name.localizedCaseInsensitiveContains($0.key) }?.value ?? fallback
        if result.rating == nil { result.rating = values.0 }
        if result.averageDeliveryMinutes == nil { result.averageDeliveryMinutes = values.1 }
        if let today = store.todayHours { result.workingHours = today }
        else if result.workingHours == nil { result.workingHours = values.2.replacingOccurrences(of: ".", with: ":") }
        return result
    }
}
