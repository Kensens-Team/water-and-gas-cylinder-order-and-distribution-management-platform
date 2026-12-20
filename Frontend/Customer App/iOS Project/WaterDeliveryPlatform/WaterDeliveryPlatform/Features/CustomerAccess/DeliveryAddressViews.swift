import CoreLocation
import SwiftUI

struct DeliveryAddressDraft {
    static let sampleStreet = "Örnek Sokak"
    static let sampleBuilding = "8"
    static let sampleNeighborhood = "Karakol"
    static let sampleRegion = "Gazimağusa"
    static var sampleAddress: String { "\(sampleStreet) \(sampleBuilding)" }

    var street = sampleStreet
    var region = sampleRegion
    var district = "Mağusa"
    var neighborhood = sampleNeighborhood
    var building = sampleBuilding
    var floor = "2"
    var unit = "3"
    var notes = ""
    var title = String(localized: "address.default_label")
    var firstName = ""
    var lastName = ""

    var isValid: Bool {
        [street, region, district, neighborhood, building, title]
            .allSatisfy { !$0.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
    }

    var summary: String {
        "\(street.trimmingCharacters(in: .whitespacesAndNewlines)) \(building) · \(neighborhood)"
    }
}

struct DeliveryLocationPicker: View {
    @Binding var selectedPin: UnitPoint
    @Binding var showsCurrentLocation: Bool
    let liveCoordinate: CLLocationCoordinate2D?
    let onLiveSelect: (CLLocationCoordinate2D) -> Void
    let onLocate: () -> Void
    let onSearch: () -> Void

    var body: some View {
        VStack(spacing: 16) {
            Button(action: onSearch) {
                HStack(spacing: 12) {
                    Image("AddressSearchIcon")
                    Text("address.search_hint")
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
                .foregroundStyle(Color("OnboardingSecondary"))
                .padding(.horizontal, 15)
                .frame(minHeight: 52)
                .background(Color("AccessSoftBlue"), in: RoundedRectangle(cornerRadius: 13))
            }
            .buttonStyle(.plain)

            if let liveCoordinate {
                VStack(alignment: .trailing, spacing: 8) {
                    LiveDeliveryMap(coordinate: liveCoordinate, onSelect: onLiveSelect)
                        .frame(height: 379)
                        .clipShape(RoundedRectangle(cornerRadius: 17))
                    locateButton(action: onLocate)
                }
            } else {
                demoMap
            }

            DeliveryAddressNotice(title: "address.entrance_title", detail: "address.entrance_detail")
        }
    }

    private var demoMap: some View {
        GeometryReader { geometry in
            let size = geometry.size
            ZStack(alignment: .topLeading) {
                DeliveryMapArtwork(pin: selectedPin, zoom: 1.05, showsCurrentLocation: showsCurrentLocation)
                    .contentShape(Rectangle())
                    .gesture(SpatialTapGesture().onEnded { value in
                        selectedPin = UnitPoint(
                            x: min(max(value.location.x / size.width, 0.08), 0.92),
                            y: min(max(value.location.y / size.height, 0.35), 0.83)
                        )
                    })

                Text(verbatim: DeliveryAddressDraft.sampleNeighborhood)
                    .font(.footnote.bold())
                    .foregroundStyle(Color("OnboardingSecondary"))
                    .padding(20)
                    .accessibilityHidden(true)

                VStack(spacing: 4) {
                    Text(verbatim: DeliveryAddressDraft.sampleAddress).font(.subheadline.bold())
                    Text(verbatim: "\(DeliveryAddressDraft.sampleNeighborhood) · \(DeliveryAddressDraft.sampleRegion)")
                        .font(.caption)
                        .foregroundStyle(Color("OnboardingSecondary"))
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 10)
                .frame(width: size.width * 0.70)
                .background(.white, in: RoundedRectangle(cornerRadius: 13))
                .overlay { RoundedRectangle(cornerRadius: 13).strokeBorder(Color("AccessBorder")) }
                .position(x: size.width / 2, y: size.height * selectedPin.y - 81)
                .allowsHitTesting(false)

                locateButton {
                    selectedPin = DeliveryMapArtwork.defaultPin
                    showsCurrentLocation = true
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing)
                .padding(16)
            }
        }
        .frame(height: 435)
    }

    private func locateButton(action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 8) {
                Image("AddressLocateIcon")
                Text("address.recenter").font(.footnote.weight(.semibold))
            }
            .foregroundStyle(Color("OnboardingButton"))
            .padding(.horizontal, 12)
            .frame(minHeight: 48)
            .background(.white, in: RoundedRectangle(cornerRadius: 13))
            .overlay { RoundedRectangle(cornerRadius: 13).strokeBorder(Color("AccessBorder")) }
        }
        .buttonStyle(.plain)
    }
}

struct DeliveryAddressSearch: View {
    @State private var query = ""
    let onSelect: () -> Void

    private var matchesSample: Bool {
        let term = query.trimmingCharacters(in: .whitespacesAndNewlines)
        return term.isEmpty || [
            DeliveryAddressDraft.sampleAddress,
            DeliveryAddressDraft.sampleNeighborhood,
            DeliveryAddressDraft.sampleRegion
        ].contains { $0.localizedStandardContains(term) }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 22) {
            HStack(spacing: 12) {
                Image("AddressSearchIcon").accessibilityHidden(true)
                TextField("address.search_hint", text: $query)
                    .textContentType(.streetAddressLine1)
                    .submitLabel(.search)
            }
            .padding(.horizontal, 15)
            .frame(minHeight: 54)
            .background(Color("AccessSoftBlue"), in: RoundedRectangle(cornerRadius: 13))

            Text("address.search_results")
                .font(.subheadline.bold())
                .foregroundStyle(Color("OnboardingSecondary"))
                .accessibilityAddTraits(.isHeader)
                .padding(.top, 8)

            if matchesSample {
                Button(action: onSelect) {
                    HStack(spacing: 12) {
                        AddressMapPin(width: 24)
                        VStack(alignment: .leading, spacing: 5) {
                            Text(verbatim: DeliveryAddressDraft.sampleAddress).font(.body.bold())
                            Text(verbatim: "\(DeliveryAddressDraft.sampleNeighborhood) · \(DeliveryAddressDraft.sampleRegion)")
                                .font(.footnote)
                                .foregroundStyle(Color("OnboardingSecondary"))
                        }
                        Spacer(minLength: 8)
                        Image(systemName: "chevron.right")
                            .font(.footnote.weight(.semibold))
                            .foregroundStyle(Color("OnboardingButton"))
                    }
                    .padding(14)
                    .frame(minHeight: 74)
                    .background(RoundedRectangle(cornerRadius: 14).strokeBorder(Color("AccessBorder")))
                }
                .buttonStyle(.plain)
            } else {
                Text("address.no_results")
                    .font(.subheadline)
                    .foregroundStyle(Color("OnboardingSecondary"))
            }
        }
    }
}

struct DeliveryAddressForm: View {
    @Binding var draft: DeliveryAddressDraft
    let selectedPin: UnitPoint
    let liveCoordinate: CLLocationCoordinate2D?
    let usesBackend: Bool
    let maskedPhone: String
    let onEditLocation: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            DeliveryAddressNotice(title: "address.delivery_title", detail: "address.delivery_detail")
            Button(action: onEditLocation) {
                VStack(spacing: 8) {
                    Group {
                        if let liveCoordinate {
                            LiveDeliveryMap(coordinate: liveCoordinate, interactive: false)
                        } else {
                            DeliveryMapArtwork(pin: selectedPin, zoom: 1.32)
                        }
                    }
                    .frame(height: 136)
                    .clipShape(RoundedRectangle(cornerRadius: 17))
                    Text("address.change_location")
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(Color("OnboardingButton"))
                        .frame(maxWidth: .infinity, minHeight: 44)
                        .background(Color("AccessSoftBlue"), in: RoundedRectangle(cornerRadius: 10))
                }
            }
            .buttonStyle(.plain)
            .accessibilityLabel(Text("address.change_location"))

            sectionTitle("address.details")
            field("address.street", text: $draft.street, contentType: .streetAddressLine1)
            if usesBackend {
                HStack(alignment: .top, spacing: 12) {
                    resolvedField("address.district", value: draft.region)
                    resolvedField("address.subdistrict", value: draft.district)
                }
                resolvedField("address.neighborhood", value: draft.neighborhood)
            } else {
                HStack(alignment: .top, spacing: 12) {
                    field("access.region", text: $draft.region, contentType: .addressCity)
                    field("address.district", text: $draft.district)
                }
                field("address.neighborhood", text: $draft.neighborhood)
            }
            HStack(alignment: .top, spacing: 12) {
                field("address.building", text: $draft.building)
                field("address.floor", text: $draft.floor)
                field("address.unit", text: $draft.unit)
            }
            field("address.notes", text: $draft.notes)
                .onChange(of: draft.notes) { _, value in
                    if value.count > 500 { draft.notes = String(value.prefix(500)) }
                }
            field("address.label", text: $draft.title)

            sectionTitle("address.contact")
            if !usesBackend {
                HStack(alignment: .top, spacing: 12) {
                    field("address.first_name", text: $draft.firstName, contentType: .givenName)
                    field("address.last_name", text: $draft.lastName, contentType: .familyName)
                }
            }
            VStack(alignment: .leading, spacing: 6) {
                Text("address.verified_phone").font(.caption.weight(.semibold))
                Text(verbatim: maskedPhone)
                    .font(.subheadline.monospacedDigit())
                    .padding(.horizontal, 12)
                    .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                    .background(Color("AccessSoftBlue"), in: RoundedRectangle(cornerRadius: 10))
            }
            .accessibilityElement(children: .combine)
        }
    }

    private func sectionTitle(_ key: LocalizedStringKey) -> some View {
        Text(key)
            .font(.title3.bold())
            .accessibilityAddTraits(.isHeader)
            .padding(.top, 4)
    }

    private func resolvedField(_ label: LocalizedStringKey, value: String) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(label).font(.caption.weight(.semibold)).foregroundStyle(Color("OnboardingSecondary"))
            Group {
                if value.isEmpty { Text("address.area_unmatched") } else { Text(verbatim: value) }
            }
            .font(.subheadline)
            .padding(.horizontal, 12)
            .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
            .background(Color("AccessSoftBlue"), in: RoundedRectangle(cornerRadius: 10))
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityElement(children: .combine)
    }

    private func field(
        _ label: LocalizedStringKey, text: Binding<String>, contentType: UITextContentType? = nil
    ) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(label)
                .font(.caption.weight(.semibold))
                .foregroundStyle(Color("OnboardingSecondary"))
            TextField(label, text: text)
                .font(.subheadline)
                .textContentType(contentType)
                .padding(.horizontal, 12)
                .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                .background(RoundedRectangle(cornerRadius: 10).strokeBorder(Color("AccessBorder")))
                .accessibilityLabel(Text(label))
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

struct DeliveryMapArtwork: View {
    static let defaultPin = UnitPoint(x: 0.5, y: 0.538)

    let pin: UnitPoint
    let zoom: CGFloat
    var showsCurrentLocation = false

    var body: some View {
        GeometryReader { geometry in
            let size = geometry.size
            let scale = max(size.width / 680, size.height / 420) * zoom
            ZStack(alignment: .topLeading) {
                Image("AddressMap")
                    .resizable()
                    .frame(width: 708 * scale, height: 466 * scale)
                    .position(x: size.width / 2 - 3 * scale, y: size.height / 2)
                if showsCurrentLocation {
                    Circle()
                        .fill(Color("AccessSoftBlue"))
                        .overlay { Circle().fill(Color("OnboardingButton")).padding(5) }
                        .frame(width: 20, height: 20)
                        .position(x: size.width / 2, y: size.height * 0.57)
                }
                let pinWidth: CGFloat = size.height > 200 ? 36 : 29
                AddressMapPin(width: pinWidth)
                    .position(
                        x: size.width * pin.x,
                        y: size.height * pin.y - (size.height > 200 ? 22 : 16)
                    )
            }
        }
        .background(Color("AddressMapBackground"))
        .clipShape(RoundedRectangle(cornerRadius: 17))
        .overlay { RoundedRectangle(cornerRadius: 17).strokeBorder(Color("AccessBorder")) }
        .accessibilityHidden(true)
    }
}

private struct AddressMapPin: View {
    let width: CGFloat

    var body: some View {
        Image("AddressPin")
            .resizable()
            .frame(width: width, height: width * 44 / 36)
            .overlay(alignment: .top) {
                Image("AddressPinCenter")
                    .resizable()
                    .frame(width: width / 3, height: width / 3)
                    .padding(.top, width / 4)
            }
            .accessibilityHidden(true)
    }
}

private struct DeliveryAddressNotice: View {
    let title: LocalizedStringKey
    let detail: LocalizedStringKey

    var body: some View {
        VStack(alignment: .leading, spacing: 5) {
            Text(title).font(.footnote.bold())
            Text(detail).font(.footnote)
        }
        .foregroundStyle(Color("AddressNoticeText"))
        .padding(13)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color("AddressNoticeBackground"), in: RoundedRectangle(cornerRadius: 14))
    }
}
