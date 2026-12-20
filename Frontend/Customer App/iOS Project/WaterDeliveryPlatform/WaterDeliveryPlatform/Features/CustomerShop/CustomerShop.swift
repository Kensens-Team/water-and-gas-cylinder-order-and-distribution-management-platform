import CoreLocation
import SwiftUI

/// Signed-in customer area: stores, catalog, cart and orders from the API.
struct CustomerShop: View {
    let api: StoreAPI
    let token: String
    let accountKey: String?
    var maskedPhone: String? = nil
    let preferredAddressID: UUID?
    let addAddress: () -> Void
    let signOut: () -> Void

    @State private var places: [DeliveryPlace] = []
    @State private var selected: StoreAPI.Destination?
    @State private var error: String?

    var body: some View {
        Group {
            if let binding = Binding($selected) {
                StoreBrowser(api: api, token: token, places: places, selected: binding,
                             addAddress: addAddress, signOut: signOut, accountKey: accountKey,
                             maskedPhone: maskedPhone)
            } else if let error {
                VStack(spacing: 16) {
                    Text(error).multilineTextAlignment(.center)
                    Button(L("shop.retry")) { Task { await load() } }
                    Button(L("shop.add_delivery_address"), action: addAddress)
                }.padding(24)
            } else {
                ProgressView()
            }
        }
        .task { await load() }
    }

    private func load() async {
        error = nil
        do {
            places = try await api.addresses(token)
            if let place = places.first(where: { $0.id == preferredAddressID }) ?? places.first {
                selected = .saved(place)
            } else {
                let point = LiveDeliveryMaps.initialCoordinate
                selected = .nearby(latitude: point.latitude, longitude: point.longitude)
            }
        } catch StoreAPI.Failure.expired {
            signOut()
        } catch is CancellationError {
        } catch {
            self.error = error.localizedDescription
        }
    }
}
