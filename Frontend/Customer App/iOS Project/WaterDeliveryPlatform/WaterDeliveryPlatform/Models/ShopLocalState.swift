import Foundation

/// MOCK: Backend'de müşteri adı/soyadı alanı yok. C07/C08 akışı için ad ve soyad
/// yalnızca bu cihazda, hesap anahtarıyla saklanır. API eklenince kaldır.
struct CustomerProfileStore {
    let accountKey: String?

    private var key: String? { accountKey.map { "customer.profile.v1.\($0)" } }

    var name: (first: String, last: String)? {
        guard let key, let raw = UserDefaults.standard.array(forKey: key) as? [String], raw.count == 2,
              !raw[0].isEmpty, !raw[1].isEmpty else { return nil }
        return (raw[0], raw[1])
    }

    func save(first: String, last: String) {
        guard let key else { return }
        UserDefaults.standard.set([first, last], forKey: key)
    }
}

/// MOCK: Sipariş API'si teslim tercihlerini ve teslimat notunu almıyor.
/// Seçimler yalnızca cihazda tutulur, siparişe gönderilmez.
struct DeliveryPreferences: Codable, Equatable {
    var leaveAtDoor = false
    var noBell = false
    var note = ""

    private static func key(_ account: String?) -> String? { account.map { "customer.delivery.prefs.v1.\($0)" } }

    static func load(_ account: String?) -> DeliveryPreferences {
        guard let key = key(account), let data = UserDefaults.standard.data(forKey: key),
              let value = try? JSONDecoder().decode(DeliveryPreferences.self, from: data) else { return .init() }
        return value
    }

    func save(_ account: String?) {
        guard let key = Self.key(account), let data = try? JSONEncoder().encode(self) else { return }
        UserDefaults.standard.set(data, forKey: key)
    }
}

/// MOCK: Backend teslimat ücreti ve teslimat süresi aralığı döndürmüyor.
enum ShopMock {
    /// Figma'daki "Ücretsiz" teslimat.
    static let deliveryIsFree = true

    /// Figma "25–40 dk": ortalama süreden türetilen aralık.
    static func window(_ average: Int?) -> String? {
        guard let average else { return nil }
        let low = max(5, (average - 8) / 5 * 5)
        return "\(low)–\(low + 15) " + L("shop.minutes_short")
    }
}
