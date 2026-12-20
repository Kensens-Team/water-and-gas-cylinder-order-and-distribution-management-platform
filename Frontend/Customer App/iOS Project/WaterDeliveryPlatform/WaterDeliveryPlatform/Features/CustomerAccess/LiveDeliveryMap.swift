import CoreLocation
import GoogleMaps
import GooglePlaces
import SwiftUI

enum LiveDeliveryMaps {
    static let initialCoordinate = CLLocationCoordinate2D(latitude: 35.125, longitude: 33.938)

    static let isConfigured: Bool = {
        guard let key = DevelopmentAccess.mapsKey else {
            return false
        }
        GMSServices.provideAPIKey(key)
        GMSPlacesClient.provideAPIKey(key)
        return true
    }()
}

struct LiveDeliveryMap: UIViewRepresentable {
    let coordinate: CLLocationCoordinate2D
    var interactive = true
    var onSelect: (CLLocationCoordinate2D) -> Void = { _ in }

    func makeCoordinator() -> Coordinator { Coordinator() }

    func makeUIView(context: Context) -> GMSMapView {
        let options = GMSMapViewOptions()
        options.camera = GMSCameraPosition(target: coordinate, zoom: 16)
        let map = GMSMapView(options: options)
        map.delegate = context.coordinator
        map.settings.setAllGesturesEnabled(interactive)
        map.isUserInteractionEnabled = interactive
        context.coordinator.marker.position = coordinate
        context.coordinator.marker.map = map
        return map
    }

    func updateUIView(_ map: GMSMapView, context: Context) {
        let coordinator = context.coordinator
        coordinator.onSelect = onSelect
        let previous = coordinator.marker.position
        guard previous.latitude != coordinate.latitude || previous.longitude != coordinate.longitude else { return }
        coordinator.marker.position = coordinate
        map.animate(toLocation: coordinate)
    }

    final class Coordinator: NSObject, GMSMapViewDelegate {
        let marker = GMSMarker()
        var onSelect: (CLLocationCoordinate2D) -> Void = { _ in }

        func mapView(_ mapView: GMSMapView, didTapAt coordinate: CLLocationCoordinate2D) {
            onSelect(coordinate)
        }
    }
}

final class DeliveryDeviceLocation: NSObject, CLLocationManagerDelegate {
    private let manager = CLLocationManager()
    private var completion: ((CLLocationCoordinate2D?) -> Void)?
    private var requesting = false

    override init() {
        super.init()
        manager.delegate = self
        manager.desiredAccuracy = kCLLocationAccuracyNearestTenMeters
    }

    func request(_ completion: @escaping (CLLocationCoordinate2D?) -> Void) {
        self.completion = completion
        advance()
    }

    private func advance() {
        guard completion != nil, !requesting else { return }
        switch manager.authorizationStatus {
        case .notDetermined:
            manager.requestWhenInUseAuthorization()
        case .authorizedAlways, .authorizedWhenInUse:
            requesting = true
            manager.requestLocation()
        default:
            finish(nil)
        }
    }

    private func finish(_ coordinate: CLLocationCoordinate2D?) {
        requesting = false
        let callback = completion
        completion = nil
        callback?(coordinate)
    }

    func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) { advance() }

    func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        finish(locations.last?.coordinate)
    }

    func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {
        finish(nil)
    }
}

struct LiveDeliveryAddressSearch: View {
    @State private var query = ""
    @State private var results: [GMSAutocompletePlaceSuggestion] = []
    @State private var session = GMSAutocompleteSessionToken()
    @State private var loadingPlace = false
    @State private var feedback: LocalizedStringKey?

    let coordinate: CLLocationCoordinate2D
    let onSelect: (CLLocationCoordinate2D) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            HStack(spacing: 12) {
                Image("AddressSearchIcon").accessibilityHidden(true)
                TextField("address.search_hint", text: $query)
                    .submitLabel(.search)
            }
            .padding(.horizontal, 15)
            .frame(minHeight: 54)
            .background(Color("AccessSoftBlue"), in: RoundedRectangle(cornerRadius: 13))

            ForEach(results, id: \.placeID) { result in
                Button { choose(result) } label: {
                    HStack(spacing: 12) {
                        Image(systemName: "mappin.circle.fill")
                            .foregroundStyle(Color("OnboardingButton"))
                        Text(verbatim: result.attributedFullText.string)
                            .frame(maxWidth: .infinity, alignment: .leading)
                        Image(systemName: "chevron.right")
                    }
                    .padding(14)
                    .frame(minHeight: 56)
                    .background(RoundedRectangle(cornerRadius: 14).strokeBorder(Color("AccessBorder")))
                }
                .buttonStyle(.plain)
                .disabled(loadingPlace)
            }
            if let feedback {
                Text(feedback).font(.footnote).foregroundStyle(Color("OnboardingSecondary"))
            }
            if loadingPlace { ProgressView() }

            if !results.isEmpty {
                Image("GoogleMapsAttribution")
                    .resizable()
                    .scaledToFit()
                    .frame(height: 16)
                    .padding(.horizontal, 10)
                    .padding(.top, 10)
                    .padding(.bottom, 5)
                    .accessibilityLabel("Google Maps")
            }
        }
        .task(id: query) {
            let input = query.trimmingCharacters(in: .whitespacesAndNewlines)
            results = []
            feedback = nil
            guard input.count >= 3 else { return }
            do {
                try await Task.sleep(for: .milliseconds(300))
                let request = GMSAutocompleteRequest(query: input)
                let filter = GMSAutocompleteFilter()
                filter.origin = CLLocation(latitude: coordinate.latitude, longitude: coordinate.longitude)
                filter.locationBias = GMSPlaceCircularLocationOption(coordinate, 20_000)
                request.filter = filter
                request.sessionToken = session
                let suggestions: [GMSAutocompleteSuggestion] = try await withCheckedThrowingContinuation { continuation in
                    GMSPlacesClient.shared().fetchAutocompleteSuggestions(from: request) { suggestions, error in
                        if let error {
                            continuation.resume(throwing: error)
                        } else {
                            continuation.resume(returning: suggestions ?? [])
                        }
                    }
                }
                guard !Task.isCancelled else { return }
                results = suggestions.compactMap(\.placeSuggestion)
                if results.isEmpty { feedback = "address.live_no_results" }
            } catch {
                guard !Task.isCancelled else { return }
                feedback = "address.live_search_error"
            }
        }
    }

    private func choose(_ suggestion: GMSAutocompletePlaceSuggestion) {
        loadingPlace = true
        let request = GMSFetchPlaceRequest(
            placeID: suggestion.placeID,
            placeProperties: [GMSPlaceProperty.coordinate.rawValue],
            sessionToken: session
        )
        GMSPlacesClient.shared().fetchPlace(with: request) { place, _ in
            Task { @MainActor in
                loadingPlace = false
                session = GMSAutocompleteSessionToken()
                if let place {
                    onSelect(place.coordinate)
                } else {
                    feedback = "address.live_search_error"
                }
            }
        }
    }
}
