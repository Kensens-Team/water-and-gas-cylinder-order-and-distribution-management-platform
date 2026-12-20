import CoreLocation
import SwiftUI

struct BackendAddressSearch: View {
    let api: CustomerAPI
    let onSelect: (CLLocationCoordinate2D) -> Void

    @State private var query = ""
    @State private var results: [CustomerAPI.LocationRecord] = []
    @State private var feedback: LocalizedStringKey?

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            HStack(spacing: 12) {
                Image("AddressSearchIcon").accessibilityHidden(true)
                TextField("address.region_search_hint", text: $query).submitLabel(.search)
            }
            .padding(.horizontal, 15)
            .frame(minHeight: 54)
            .background(Color("AccessSoftBlue"), in: RoundedRectangle(cornerRadius: 13))

            ForEach(results) { result in
                if let latitude = result.latitude, let longitude = result.longitude {
                    Button {
                        onSelect(CLLocationCoordinate2D(latitude: latitude, longitude: longitude))
                    } label: {
                        HStack(spacing: 12) {
                            Text(verbatim: result.name).font(.subheadline.weight(.semibold))
                            Spacer()
                            Image(systemName: "chevron.right")
                                .foregroundStyle(Color("OnboardingButton"))
                        }
                        .padding(14)
                        .frame(minHeight: 52)
                        .background(RoundedRectangle(cornerRadius: 14).strokeBorder(Color("AccessBorder")))
                    }
                    .buttonStyle(.plain)
                }
            }
            if let feedback {
                Text(feedback).font(.footnote).foregroundStyle(Color("OnboardingSecondary"))
            }
        }
        .task(id: query) {
            let text = query.trimmingCharacters(in: .whitespacesAndNewlines)
            results = []
            feedback = nil
            guard text.count >= 2 else { return }
            do {
                try await Task.sleep(for: .milliseconds(300))
                let locations = try await api.search(text)
                guard !Task.isCancelled else { return }
                results = locations.filter { $0.latitude != nil && $0.longitude != nil }
                if results.isEmpty { feedback = "address.live_no_results" }
            } catch {
                guard !Task.isCancelled else { return }
                feedback = "address.live_search_error"
            }
        }
    }
}
