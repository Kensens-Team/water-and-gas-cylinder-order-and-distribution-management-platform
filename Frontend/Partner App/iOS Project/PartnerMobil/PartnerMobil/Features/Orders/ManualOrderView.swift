import SwiftUI

/// MP27 · Phone order. Area is required by the backend, though the Figma form does not show it.
struct ManualOrderView: View {
    @Bindable var model: StoreModel
    @Environment(\.dismiss) private var dismiss

    @State private var name = ""
    @State private var phone = ""
    @State private var address = ""
    @State private var areaId: String?
    @State private var productId: String?
    @State private var quantity = 1
    @State private var method = "cash"
    @State private var note = ""
    /// One id per form, so a double tap cannot create two orders.
    @State private var requestId = UUID().uuidString
    @State private var isSubmitting = false
    @State private var errorMessage: String?

    private var products: [Product] { (model.workspace?.products ?? []).filter(\.isForSale) }
    private var areas: [ServiceArea] { model.workspace?.areas ?? [] }
    private var product: Product? { products.first { $0.id == productId } }

    /// Turns "05xx…" or "5xx…" into +90 E.164; keeps an existing + prefix.
    private var e164: String? {
        let digits = phone.filter(\.isNumber)
        if phone.trimmingCharacters(in: .whitespaces).hasPrefix("+") { return digits.count >= 8 ? "+" + digits : nil }
        var local = digits
        if local.hasPrefix("0") { local.removeFirst() }
        return local.count == 10 ? "+90" + local : nil
    }

    private var canSubmit: Bool {
        !name.trimmingCharacters(in: .whitespaces).isEmpty && e164 != nil
            && !address.trimmingCharacters(in: .whitespaces).isEmpty
            && areaId != nil && product?.priceTry != nil && quantity > 0 && !isSubmitting
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                PageTitle(title: String(localized: "Phone order"),
                          subtitle: String(localized: "Create an order that came in by phone"))

                if model.workspace?.isOpen == false || model.workspace?.isPaused == true {
                    ErrorBanner(message: String(localized: "The store is closed."))
                }

                LabeledField(label: String(localized: "Customer name")) {
                    TextField("Name Surname", text: $name).textContentType(.name).fieldStyle()
                }
                LabeledField(label: String(localized: "Phone")) {
                    TextField("05xx xxx xx xx", text: $phone)
                        .keyboardType(.phonePad).textContentType(.telephoneNumber)
                        .fieldStyle(invalid: !phone.isEmpty && e164 == nil)
                }
                LabeledField(label: String(localized: "Delivery address")) {
                    TextField("Street, building, floor, flat", text: $address, axis: .vertical)
                        .lineLimit(2...4).padding(.vertical, 12).fieldStyle()
                }
                LabeledField(label: String(localized: "Area")) {
                    Picker("Area", selection: $areaId) {
                        Text("Choose an area").tag(String?.none)
                        ForEach(areas) { Text($0.name).tag(Optional($0.id)) }
                    }
                    .pickerStyle(.menu)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .fieldStyle()
                }
                LabeledField(label: String(localized: "Product")) {
                    Picker("Product", selection: $productId) {
                        Text("Choose a product").tag(String?.none)
                        ForEach(products) { item in
                            Text([item.title, item.sizeText, Format.money(item.priceTry)]
                                .compactMap { $0 }.joined(separator: " · "))
                                .tag(Optional(item.id))
                        }
                    }
                    .pickerStyle(.menu)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .fieldStyle()
                }
                LabeledField(label: String(localized: "Quantity")) {
                    Stepper(value: $quantity, in: 1...50) {
                        Text("\(quantity)").font(.headline)
                    }
                    .fieldStyle()
                }
                LabeledField(label: String(localized: "Payment method")) {
                    Picker("Payment method", selection: $method) {
                        Text("Cash on delivery").tag("cash")
                        Text("Card on delivery").tag("cardOnDelivery")
                    }
                    .pickerStyle(.segmented)
                }
                LabeledField(label: String(localized: "Note (optional)")) {
                    TextField("Note for the courier", text: $note, axis: .vertical)
                        .lineLimit(1...4).padding(.vertical, 12).fieldStyle()
                }

                if let price = product?.priceTry {
                    HStack {
                        Text("Total").font(.headline)
                        Spacer()
                        Text(Format.money(price * Double(quantity))).font(.title3.bold())
                    }
                    .foregroundStyle(Palette.ink)
                    .card()
                }

                if let errorMessage { ErrorBanner(message: errorMessage) }

                Button {
                    submit()
                } label: {
                    if isSubmitting { ProgressView().tint(.white) } else { Text("Create order") }
                }
                .buttonStyle(PrimaryButtonStyle())
                .disabled(!canSubmit)
            }
            .padding(20)
        }
        .navigationBarTitleDisplayMode(.inline)
        .scrollDismissesKeyboard(.interactively)
    }

    private func submit() {
        guard let phone = e164, let areaId, let product, let price = product.priceTry else { return }
        isSubmitting = true
        errorMessage = nil
        let trimmedNote = note.trimmingCharacters(in: .whitespacesAndNewlines)
        let body = ManualOrderBody(
            name: name.trimmingCharacters(in: .whitespaces), phone: phone,
            address: address.trimmingCharacters(in: .whitespacesAndNewlines), area: areaId,
            productId: product.id, price: price, quantity: quantity,
            note: trimmedNote.isEmpty ? nil : trimmedNote, requestId: requestId, method: method)
        Task {
            defer { isSubmitting = false }
            do {
                try await model.api.post("partner/stores/\(model.store.storeId)/workspace/manual", body: body)
                await model.refresh()
                dismiss()
            } catch {
                errorMessage = ErrorText.message(for: error)
                if let apiError = error as? APIError, apiError.code == "quote_changed" {
                    await model.refresh()
                }
            }
        }
    }

    private struct ManualOrderBody: Encodable {
        let name: String
        let phone: String
        let address: String
        let area: String
        let productId: String
        /// The unit price shown on screen; the server checks it against the current price.
        let price: Double
        let quantity: Int
        let note: String?
        let requestId: String
        let method: String
    }
}
