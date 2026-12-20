import Foundation

struct OrderFailure: LocalizedError {
    let status: Int
    let code: String?
    var body: Data? = nil

    var errorDescription: String? {
        switch code {
        case "store_closed": L("order.error.store_closed")
        case "product_unavailable": L("order.error.product_unavailable")
        case "address_not_found": L("order.error.address_not_found")
        case "store_not_found": L("order.error.store_not_found")
        case "order_not_found": L("order.error.order_not_found")
        case "quote_changed": L("order.error.quote_changed")
        case "cannot_cancel", "status_changed": L("order.error.status_changed")
        case "invalid_order": L("order.error.invalid_order")
        case "idempotency_conflict", "invalid_idempotency_key": L("order.error.idempotency_conflict")
        case "payment_declined": L("order.error.payment_declined")
        case "payment_not_pending": L("order.error.payment_not_pending")
        case "payment_required": L("order.error.payment_required")
        default: L("order.error.generic")
        }
    }
}

enum PaymentMethod: String, CaseIterable, Identifiable {
    case cash, cardOnDelivery, online
    var id: String { rawValue }

    var title: String {
        switch self {
        case .cash: L("payment.cash")
        case .cardOnDelivery: L("payment.card")
        case .online: L("payment.online")
        }
    }

    var icon: String {
        switch self {
        case .cash: "banknote"
        case .cardOnDelivery: "creditcard"
        case .online: "iphone.gen3"
        }
    }

    static func title(_ raw: String?) -> String {
        raw.flatMap(PaymentMethod.init(rawValue:))?.title ?? L("payment.cash")
    }
}

struct OrderDraft {
    struct Line {
        let productID: UUID
        let quantity: Int
    }
    let storeID: UUID
    let addressID: UUID
    let items: [Line]
    /// Teslimat notu (`customerNote`, en çok 500 karakter).
    var note: String? = nil

    func body(payment: PaymentMethod, quoteID: String? = nil) -> [String: Any] {
        var result: [String: Any] = [
            "storeId": storeID.uuidString,
            "addressId": addressID.uuidString,
            "paymentMethod": payment.rawValue,
            "items": items.map { ["productId": $0.productID.uuidString, "quantity": $0.quantity] }
        ]
        if let quoteID { result["quoteId"] = quoteID }
        if let note = note?.trimmingCharacters(in: .whitespacesAndNewlines), !note.isEmpty {
            result["customerNote"] = String(note.prefix(500))
        }
        return result
    }
}

struct OrderLine: Decodable, Identifiable {
    let productId: UUID
    let productName: String
    let brand: String
    let quantity: Int
    let unitPrice: Decimal
    let lineTotal: Decimal
    var id: UUID { productId }
}

struct OrderQuote: Decodable {
    let storeId, addressId: UUID
    let storeName, quoteId: String
    let items: [OrderLine]
    let subtotal, depositTotal, total: Decimal
    let paymentMethod: String?
}

struct CustomerOrder: Decodable, Identifiable {
    struct Address: Decodable {
        let name, streetAddress: String
        let addressDetails, districtName, subdistrictName, neighborhoodName: String?
        let buildingNumber, floor, apartment: String?
        var text: String {
            [streetAddress, neighborhoodName, subdistrictName, districtName,
             buildingNumber.map { "Bina \($0)" }, floor.map { "Kat \($0)" },
             apartment.map { "Daire \($0)" }, addressDetails].compactMap { $0 }.joined(separator: ", ")
        }
    }
    struct Event: Decodable {
        let status: String
        let atUtc: String
        let reason: String?
        let note: String?
    }

    let id, storeId: UUID
    let orderNumber: Int64
    let storeName, status, createdAtUtc: String
    let items: [OrderLine]
    let subtotal, depositTotal, total: Decimal
    let address: Address
    let history: [Event]
    let paymentMethod: String?
    let paymentStatus: String?

    var isFinished: Bool {
        ["delivered", "cancelled", "rejected", "deliveryFailed"].contains(status)
    }

    /// Online order still waiting for the sandbox payment step.
    var needsPayment: Bool {
        paymentMethod == PaymentMethod.online.rawValue && status == "pending"
            && ["pending", "failed"].contains(paymentStatus ?? "")
    }
}

struct OrderPage: Decodable {
    let items: [CustomerOrder]
    let nextBefore: Int64?
}

private struct DeclinedPayment: Decodable {
    let error: String?
    let order: CustomerOrder?
}

enum SandboxPaymentResult {
    case paid(CustomerOrder)
    case declined(CustomerOrder?)
}

extension StoreAPI {
    func orderPreview(_ token: String, _ draft: OrderDraft, payment: PaymentMethod) async throws -> OrderQuote {
        try await request("orders/preview", body: draft.body(payment: payment), token: token)
    }

    func createOrder(_ token: String, draft: OrderDraft, payment: PaymentMethod,
                     quoteID: String, key: UUID) async throws -> CustomerOrder {
        try await request("orders", body: draft.body(payment: payment, quoteID: quoteID), token: token, idempotencyKey: key)
    }

    func orders(_ token: String, before: Int64? = nil) async throws -> OrderPage {
        var query = [URLQueryItem(name: "limit", value: "20")]
        if let before { query.append(URLQueryItem(name: "before", value: String(before))) }
        return try await request("orders", query: query, token: token)
    }

    func latestOrder(_ token: String) async throws -> CustomerOrder? {
        do { return try await request("orders/latest", token: token) }
        catch let failure as OrderFailure where failure.status == 404 { return nil }
    }

    func order(_ token: String, id: UUID) async throws -> CustomerOrder {
        try await request("orders/\(id.uuidString)", token: token)
    }

    func reorder(_ token: String, id: UUID, addressID: UUID) async throws -> OrderQuote {
        try await request("orders/\(id.uuidString)/reorder", body: ["addressId": addressID.uuidString], token: token)
    }

    func cancelOrder(_ token: String, id: UUID) async throws -> CustomerOrder {
        try await request("orders/\(id.uuidString)/cancel", token: token, method: "POST")
    }

    /// Sandbox only: no card data, no real money. Body carries `outcome` and nothing else.
    func sandboxPayment(_ token: String, id: UUID, approve: Bool) async throws -> SandboxPaymentResult {
        do {
            let order: CustomerOrder = try await request(
                "orders/\(id.uuidString)/payment/sandbox",
                body: ["outcome": approve ? "approve" : "decline"], token: token
            )
            return .paid(order)
        } catch let failure as OrderFailure where failure.status == 402 {
            let declined = failure.body.flatMap { try? JSONDecoder().decode(DeclinedPayment.self, from: $0) }
            return .declined(declined?.order)
        }
    }
}

func orderStatusTitle(_ status: String) -> String {
    switch status {
    case "pending": L("order.status.pending")
    case "confirmed": L("order.status.confirmed")
    case "preparing": L("order.status.preparing")
    case "outForDelivery": L("order.status.outForDelivery")
    case "delivered": L("order.status.delivered")
    case "cancelled": L("order.status.cancelled")
    case "rejected": L("order.status.rejected")
    case "deliveryFailed": L("order.status.deliveryFailed")
    default: L("order.status.unknown")
    }
}

func paymentStatusTitle(_ status: String?) -> String? {
    switch status {
    case "unpaid": L("payment.status.unpaid")
    case "pending": L("payment.status.pending")
    case "paid": L("payment.status.paid")
    case "failed": L("payment.status.failed")
    case "refunded": L("payment.status.refunded")
    default: nil
    }
}

func orderReasonTitle(_ reason: String?) -> String? {
    switch reason {
    case "customerAbsent": L("order.reason.customerAbsent")
    case "customerUnreachable": L("order.reason.customerUnreachable")
    case "wrongAddress": L("order.reason.wrongAddress")
    case "storeCancelled": L("order.reason.storeCancelled")
    case "other": L("order.reason.other")
    default: nil
    }
}

func orderDate(_ value: String) -> String {
    let iso = ISO8601DateFormatter()
    iso.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
    var date = iso.date(from: value)
    if date == nil {
        iso.formatOptions = [.withInternetDateTime]
        date = iso.date(from: value)
    }
    guard let date else { return L("order.no_date") }
    let display = DateFormatter()
    display.locale = .current
    display.timeZone = TimeZone(identifier: "Europe/Nicosia")
    display.dateStyle = .medium
    display.timeStyle = .short
    return display.string(from: date)
}

func orderMoney(_ amount: Decimal) -> String {
    amount.formatted(.number.precision(.fractionLength(0...2)).locale(Locale(identifier: "tr_TR"))) + " TL"
}
