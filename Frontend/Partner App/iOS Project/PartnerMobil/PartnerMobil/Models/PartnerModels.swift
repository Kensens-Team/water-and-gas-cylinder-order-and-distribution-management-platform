import Foundation

enum PartnerRole: String, Decodable {
    case manager
    case operatorRole = "operator"
    case courier
    case unknown

    init(from decoder: Decoder) throws {
        let raw = (try? decoder.singleValueContainer().decode(String.self)) ?? ""
        self = PartnerRole(rawValue: raw.lowercased()) ?? .unknown
    }

    var title: String {
        switch self {
        case .manager: return String(localized: "Store manager")
        case .operatorRole: return String(localized: "Order operator")
        case .courier: return String(localized: "Courier")
        case .unknown: return String(localized: "Staff")
        }
    }

    /// Manager and operator run order operations; the courier only handles own tasks.
    var managesOrders: Bool { self == .manager || self == .operatorRole }
}

struct LoginRequest: Encodable { let email: String; let password: String }

struct LoginResponse: Decodable {
    let sessionToken: String
    let expiresAtUtc: Date
    let email: String?
}

struct SessionInfo: Decodable {
    let expiresAtUtc: Date?
    let email: String?
}

struct StoreAccess: Decodable, Identifiable, Hashable {
    let storeId: String
    let name: String
    let role: PartnerRole
    var id: String { storeId }

    private enum CodingKeys: String, CodingKey { case storeId, name, role }
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        storeId = try c.decode(String.self, forKey: .storeId)
        name = c.string(.name) ?? ""
        role = c.object(PartnerRole.self, .role) ?? .unknown
    }
}

struct StoresResponse: Decodable {
    let items: [StoreAccess]
    private enum CodingKeys: String, CodingKey { case items }
    init(from decoder: Decoder) throws {
        items = try decoder.container(keyedBy: CodingKeys.self).list(StoreAccess.self, .items)
    }
}

enum OrderStatus: String {
    case pending, confirmed, preparing, outForDelivery, deliveryFailed, delivered, cancelled, unknown

    init(api: String) { self = OrderStatus(rawValue: api) ?? .unknown }

    var title: String {
        switch self {
        case .pending: return String(localized: "New")
        case .confirmed, .preparing: return String(localized: "Preparing")
        case .outForDelivery: return String(localized: "Out for delivery")
        case .deliveryFailed: return String(localized: "Delivery failed")
        case .delivered: return String(localized: "Delivered")
        case .cancelled: return String(localized: "Cancelled")
        case .unknown: return String(localized: "Unknown")
        }
    }

    var isOpenTask: Bool {
        self == .confirmed || self == .preparing || self == .outForDelivery || self == .deliveryFailed
    }

    /// Statuses the store may cancel from. Delivered orders must be reverted first.
    var canCancel: Bool {
        [.pending, .confirmed, .preparing, .outForDelivery, .deliveryFailed].contains(self)
    }

    /// Every status except the first and the final ones can go one step back.
    var canRevert: Bool {
        [.confirmed, .preparing, .outForDelivery, .deliveryFailed, .delivered].contains(self)
    }
}

/// Why a delivery failed or an order was cancelled.
enum FailureReason: String, CaseIterable, Identifiable {
    case customerAbsent, customerUnreachable, wrongAddress, other
    var id: String { rawValue }

    var title: String {
        switch self {
        case .customerAbsent: return String(localized: "Customer not at address")
        case .customerUnreachable: return String(localized: "Customer unreachable")
        case .wrongAddress: return String(localized: "Wrong address")
        case .other: return String(localized: "Other")
        }
    }

    static func title(for raw: String?) -> String? {
        guard let raw, !raw.isEmpty else { return nil }
        if raw == "storeCancelled" { return String(localized: "Cancelled by store") }
        return FailureReason(rawValue: raw)?.title ?? raw
    }
}

struct OrderItem: Decodable, Hashable {
    let productName: String
    let quantity: Int

    private enum CodingKeys: String, CodingKey { case productName, name, quantity }
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        productName = c.string(.productName) ?? c.string(.name) ?? ""
        quantity = c.int(.quantity) ?? 1
    }
}

struct PartnerOrder: Decodable, Identifiable, Hashable {
    let id: String
    let orderNumber: String
    let source: String?
    let status: String
    let createdAtUtc: Date?
    let total: Double?
    let courierUserId: String?
    let assignmentId: String?
    let routePosition: Int?
    let method: String?
    let paymentStatus: String?
    let customer: String?
    let customerKey: String?
    let phoneLast4: String?
    let area: String?
    let items: [OrderItem]
    let reason: String?
    let reasonNote: String?

    private enum CodingKeys: String, CodingKey {
        case id, orderNumber, source, status, createdAtUtc, total, courierUserId, assignmentId,
             routePosition, method, paymentStatus, customer, customerKey, phoneLast4, area, items,
             reason, reasonNote
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        orderNumber = c.string(.orderNumber) ?? ""
        source = c.string(.source)
        status = c.string(.status) ?? ""
        createdAtUtc = c.date(.createdAtUtc)
        total = c.double(.total)
        courierUserId = c.string(.courierUserId)
        assignmentId = c.string(.assignmentId)
        routePosition = c.int(.routePosition)
        method = c.string(.method)
        paymentStatus = c.string(.paymentStatus)
        customer = c.string(.customer)
        customerKey = c.string(.customerKey)
        phoneLast4 = c.string(.phoneLast4)
        area = c.string(.area)
        items = c.list(OrderItem.self, .items)
        reason = c.string(.reason)
        reasonNote = c.string(.reasonNote)
    }

    var orderStatus: OrderStatus { OrderStatus(api: status) }
    var isPhoneOrder: Bool { source == "phone" }
    var hasCourier: Bool { courierUserId != nil }

    /// Customer label rule from the handoff: name, else last 4 digits, else a short key.
    var customerLabel: String {
        if let customer, !customer.trimmingCharacters(in: .whitespaces).isEmpty { return customer }
        if let phoneLast4, !phoneLast4.isEmpty { return String(localized: "Customer ··· \(phoneLast4)") }
        if let customerKey, !customerKey.isEmpty { return String(localized: "Customer #\(String(customerKey.prefix(6)))") }
        return String(localized: "Customer")
    }

    var itemsSummary: String {
        items.map { "\($0.quantity) × \($0.productName)" }.joined(separator: ", ")
    }

    var sourceTitle: String {
        isPhoneOrder ? String(localized: "Phone") : String(localized: "App")
    }

    var paymentTitle: String {
        let methodText = PaymentText.method(method)
        guard let statusText = PaymentText.status(paymentStatus) else { return methodText }
        return "\(methodText) · \(statusText)"
    }

    var isCashOnDelivery: Bool { method == "cash" || method == "cardOnDelivery" }

    /// Online orders cannot be accepted before the customer pays.
    var awaitingOnlinePayment: Bool {
        method == "online" && paymentStatus != "paid" && orderStatus == .pending
    }

    var reasonText: String? {
        guard let title = FailureReason.title(for: reason) else { return nil }
        guard let reasonNote, !reasonNote.isEmpty else { return title }
        return "\(title) · \(reasonNote)"
    }
}

enum PaymentText {
    static func method(_ raw: String?) -> String {
        switch raw {
        case "cash": return String(localized: "Cash on delivery")
        case "cardOnDelivery": return String(localized: "Card on delivery")
        case "online": return String(localized: "Online (sandbox)")
        default: return String(localized: "Payment")
        }
    }

    static func status(_ raw: String?) -> String? {
        switch raw {
        case "unpaid": return String(localized: "Unpaid")
        case "pending": return String(localized: "Awaiting payment")
        case "paid": return String(localized: "Paid")
        case "failed": return String(localized: "Payment failed")
        case "refunded": return String(localized: "Refunded")
        default: return nil
        }
    }
}

struct ServiceArea: Decodable, Identifiable, Hashable {
    let id: String
    let name: String
}

struct StaffMember: Decodable, Identifiable, Hashable {
    let userId: String
    let role: PartnerRole
    let isActive: Bool
    let displayTitle: String?
    let firstName: String?
    let lastName: String?
    let email: String?
    var id: String { userId }

    private enum CodingKeys: String, CodingKey { case userId, role, isActive, displayTitle, firstName, lastName, email }
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        userId = try c.decode(String.self, forKey: .userId)
        role = c.object(PartnerRole.self, .role) ?? .unknown
        isActive = c.bool(.isActive) ?? true
        displayTitle = c.string(.displayTitle)
        firstName = c.string(.firstName)
        lastName = c.string(.lastName)
        email = c.string(.email)
    }

    /// Courier name rule: first + last name, else the part of the email before "@", else the title.
    var displayName: String {
        let full = [firstName, lastName].compactMap { $0 }.joined(separator: " ").trimmingCharacters(in: .whitespaces)
        if !full.isEmpty { return full }
        if let email, let local = email.split(separator: "@").first, !local.isEmpty { return String(local) }
        return displayTitle ?? String(localized: "Staff")
    }

    var initials: String { Initials.from(displayName) }
}

struct ProductStock: Decodable, Hashable {
    let full: Int
    let empty: Int
    let threshold: Int

    private enum CodingKeys: String, CodingKey { case full, empty, threshold }
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        full = c.int(.full) ?? 0
        empty = c.int(.empty) ?? 0
        threshold = c.int(.threshold) ?? 0
    }

    var isLow: Bool { threshold > 0 && full <= threshold }
}

struct Product: Decodable, Identifiable, Hashable {
    let id: String
    let name: String
    let brand: String?
    let category: String?
    let packCount: Int?
    let unitVolumeMl: Int?
    let unitWeightGrams: Int?
    let priceTry: Double?
    let isForSale: Bool
    let stock: ProductStock?

    private enum CodingKeys: String, CodingKey {
        case id, name, brand, category, packCount, unitVolumeMl, unitWeightGrams, priceTry, isForSale, stock
    }
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        name = c.string(.name) ?? ""
        brand = c.string(.brand)
        category = c.string(.category)
        packCount = c.int(.packCount)
        unitVolumeMl = c.int(.unitVolumeMl)
        unitWeightGrams = c.int(.unitWeightGrams)
        priceTry = c.double(.priceTry)
        isForSale = c.bool(.isForSale) ?? true
        stock = c.object(ProductStock.self, .stock)
    }

    var isGasCylinder: Bool { category == "gas_cylinder" }

    /// Size label: "10 kg" for cylinders, "19 L" or "24 × 0.5 L" for water.
    var sizeText: String? {
        if let grams = unitWeightGrams, grams > 0 { return Self.number(Double(grams) / 1000) + " kg" }
        guard let ml = unitVolumeMl, ml > 0 else { return nil }
        let litres = Self.number(Double(ml) / 1000) + " L"
        if let packCount, packCount > 1 { return "\(packCount) × \(litres)" }
        return litres
    }

    var title: String {
        [brand, name].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: " · ")
    }

    private static func number(_ value: Double) -> String {
        value == value.rounded() ? String(Int(value)) : String(value)
    }
}

struct Workspace: Decodable {
    let name: String?
    let phoneNumber: String?
    let isOpen: Bool
    let pausedUntilUtc: Date?
    let areas: [ServiceArea]
    let staff: [StaffMember]
    let products: [Product]
    let orders: [PartnerOrder]

    private enum CodingKeys: String, CodingKey {
        case name, phoneNumber, isOpen, pausedUntilUtc, areas, staff, products, orders
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        name = c.string(.name)
        phoneNumber = c.string(.phoneNumber)
        isOpen = c.bool(.isOpen) ?? true
        pausedUntilUtc = c.date(.pausedUntilUtc)
        areas = c.list(ServiceArea.self, .areas)
        staff = c.list(StaffMember.self, .staff)
        products = c.list(Product.self, .products)
        orders = c.list(PartnerOrder.self, .orders)
    }

    var activeCouriers: [StaffMember] { staff.filter { $0.role == .courier && $0.isActive } }

    func courier(_ id: String?) -> StaffMember? {
        guard let id else { return nil }
        return staff.first { $0.userId == id }
    }

    var isPaused: Bool {
        guard let pausedUntilUtc else { return false }
        return pausedUntilUtc > Date()
    }
}

struct OrdersPage: Decodable {
    let items: [PartnerOrder]
    let nextBefore: String?

    private enum CodingKeys: String, CodingKey { case items, nextBefore }
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        items = c.list(PartnerOrder.self, .items)
        nextBefore = c.string(.nextBefore)
    }
}

/// Order detail. The inner `order` object is read tolerantly because its full shape is not documented.
struct OrderDetailResponse: Decodable {
    let order: JSONValue
    let source: String?
    let courierUserId: String?
    let assignmentId: String?
    let guestName: String?
    let guestPhone: String?

    private enum CodingKeys: String, CodingKey { case order, source, courierUserId, assignmentId, guestName, guestPhone }
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        order = c.object(JSONValue.self, .order) ?? .null
        source = c.string(.source)
        courierUserId = c.string(.courierUserId)
        assignmentId = c.string(.assignmentId)
        guestName = c.string(.guestName)
        guestPhone = c.string(.guestPhone)
    }

    var status: String? { order["status"]?.text }
    var note: String? { order.first(["note", "notes", "customerNote"])?.text }

    var addressText: String? {
        guard let address = order.first(["address", "deliveryAddress", "shippingAddress"]) else { return nil }
        if let text = address.text { return text }
        let parts = ["name", "title", "streetAddress", "street", "line1", "buildingNumber", "floor", "apartment",
                     "neighborhood", "area", "subdistrict", "district", "city", "directions", "description"]
            .compactMap { key -> String? in
                if let value = address[key]?.text { return value }
                return address[key]?["name"]?.text
            }
        return parts.isEmpty ? nil : parts.joined(separator: ", ")
    }

    struct Line: Hashable { let name: String; let quantity: Int; let price: Double? }

    var lines: [Line] {
        guard case .array(let items)? = order.first(["items", "lines"]) else { return [] }
        return items.compactMap { item in
            guard let name = item.first(["productName", "name", "title"])?.text else { return nil }
            let quantity = Int(item["quantity"]?.number ?? 1)
            let price = item.first(["lineTotal", "total", "totalTry", "priceTry", "unitPrice", "price"])?.number
            return Line(name: name, quantity: quantity, price: price)
        }
    }

    struct HistoryEntry: Hashable { let status: String; let date: Date?; let reason: String?; let note: String? }

    var history: [HistoryEntry] {
        guard case .array(let entries)? = order.first(["history", "statusHistory", "events"]) else { return [] }
        return entries.compactMap { entry in
            guard let status = entry.first(["status", "toStatus", "name"])?.text else { return nil }
            let date = entry.first(["atUtc", "createdAtUtc", "changedAtUtc", "timestampUtc"])?.text.flatMap(APIDate.parse)
            return HistoryEntry(status: status, date: date, reason: entry["reason"]?.text, note: entry["note"]?.text)
        }
    }
}

enum Initials {
    static func from(_ text: String) -> String {
        let letters = text.split(separator: " ").prefix(2).compactMap { $0.first }.map { String($0) }
        let value = letters.joined().uppercased()
        return value.isEmpty ? "?" : value
    }
}
