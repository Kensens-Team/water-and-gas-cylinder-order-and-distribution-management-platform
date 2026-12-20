import SwiftUI

struct CustomerHomeView: View {
    let savedAddress: String?
    let browsingArea: String?
    let feedback: LocalizedStringKey?
    let onAddAddress: () -> Void
    let onSignOut: () -> Void

    @State private var selection: CustomerTab = .discover
    @State private var query = ""
    @State private var selectedDealer: Dealer?

    private let ink = Color("OnboardingTitle")
    private let secondary = Color("OnboardingSecondary")
    private let blue = Color("OnboardingButton")

    private enum Dealer: String, CaseIterable, Identifiable {
        case mey, companyA, companyB

        var id: Self { self }

        var name: String {
            switch self {
            case .mey: "Mey Su"
            case .companyA: "Firma A"
            case .companyB: "Firma B"
            }
        }

        var rating: Double {
            switch self {
            case .mey: 4.8
            case .companyA: 4.6
            case .companyB: 4.7
            }
        }

        var details: LocalizedStringKey {
            switch self {
            case .mey: "home.mey_hours"
            case .companyA: "home.a_hours"
            case .companyB: "home.b_hours"
            }
        }

        var monogram: String { self == .companyA ? "A" : "B" }
        var isClosed: Bool { self == .companyB }

        var tileColor: Color {
            switch self {
            case .mey: Color("HomeDealerBlue")
            case .companyA: Color("HomeDealerMint")
            case .companyB: Color("HomeDealerLilac")
            }
        }

        var monogramColor: Color {
            Color(self == .companyA ? "HomeDealerTeal" : "HomeDealerPurple")
        }
    }

    var body: some View {
        ZStack {
            Color.white.ignoresSafeArea()
            discover
                .opacity(selection == .discover ? 1 : 0)
                .allowsHitTesting(selection == .discover)
                .accessibilityHidden(selection != .discover)
        }
        .safeAreaInset(edge: .bottom, spacing: 0) {
            CustomerTabBar(selection: $selection, onSignOut: onSignOut)
        }
        .foregroundStyle(ink)
        .sheet(item: $selectedDealer) { dealer in
            dealerPreview(dealer)
        }
        .overlay(alignment: .top) {
            if let feedback {
                Text(feedback)
                    .font(.footnote)
                    .padding(10)
                    .background(Color("AccessSoftBlue"), in: RoundedRectangle(cornerRadius: 10))
                    .padding(.top, 8)
            }
        }
    }

    private var discover: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                VStack(spacing: 7) {
                    addressPicker
                    searchField
                }
                .padding(.horizontal, 4)

                VStack(alignment: .leading, spacing: 10) {
                    Text("home.dealer_count \(visibleDealers.count)")
                        .font(.system(size: 19, weight: .medium))
                        .accessibilityAddTraits(.isHeader)
                        .padding(.horizontal, 4)

                    if visibleDealers.isEmpty {
                        Text("home.no_search_results")
                            .font(.subheadline)
                            .foregroundStyle(secondary)
                            .padding(.horizontal, 4)
                    }

                    ForEach(visibleDealers) { dealer in
                        dealerRow(dealer)
                    }
                }

                if savedAddress != nil, query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                    lastOrder
                        .padding(.horizontal, 9)
                }
            }
            .frame(maxWidth: 460)
            .padding(.horizontal, 12)
            .padding(.top, 2)
            .padding(.bottom, 20)
            .frame(maxWidth: .infinity)
        }
        .scrollDismissesKeyboard(.interactively)
        .accessibilityIdentifier("customer.discover")
    }

    private var addressPicker: some View {
        Button(action: onAddAddress) {
            HStack(spacing: 12) {
                VStack(alignment: .leading, spacing: 2) {
                    if let savedAddress {
                        Text("home.delivery_address").font(.system(size: 10)).foregroundStyle(secondary)
                        Text(verbatim: savedAddress).font(.subheadline.weight(.semibold))
                    } else {
                        if let browsingArea {
                            Text(verbatim: browsingArea).font(.system(size: 10)).foregroundStyle(secondary)
                        }
                        Text("home.add_address").font(.subheadline.weight(.semibold))
                    }
                }
                .multilineTextAlignment(.leading)

                Spacer(minLength: 0)
                Image(systemName: "chevron.right")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(blue)
                    .accessibilityHidden(true)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 5)
            .frame(minHeight: 46)
            .background(Color("HomeAddressSurface"), in: RoundedRectangle(cornerRadius: 16))
        }
        .buttonStyle(.plain)
    }

    private var searchField: some View {
        HStack(spacing: 9) {
            Image("AddressSearchIcon").accessibilityHidden(true)
            TextField(
                "home.search", text: $query,
                prompt: Text("home.search").foregroundStyle(secondary)
            )
            .font(.subheadline)
            .submitLabel(.search)
            .autocorrectionDisabled()
        }
        .padding(.horizontal, 13)
        .frame(minHeight: 42)
        .background(Color("HomeSearchSurface"), in: Capsule())
    }

    private var visibleDealers: [Dealer] {
        let term = query.trimmingCharacters(in: .whitespacesAndNewlines)
        if term.isEmpty { return Dealer.allCases }

        let products = String(localized: "home.search_product_terms")
        return Dealer.allCases.filter {
            $0.name.localizedStandardContains(term) || products.localizedStandardContains(term)
        }
    }

    private func dealerRow(_ dealer: Dealer) -> some View {
        Button {
            selectedDealer = dealer
        } label: {
            HStack(spacing: 14) {
                RoundedRectangle(cornerRadius: 11)
                    .fill(dealer.tileColor)
                    .frame(width: 44, height: 44)
                    .overlay {
                        if dealer == .mey {
                            dealerArtwork(
                                width: 38, height: 17.622,
                                scaleX: 7.1776, scaleY: 10.24, offsetX: -3.3458, offsetY: -3.5
                            )
                            .clipShape(Capsule())
                        } else {
                            Text(verbatim: dealer.monogram)
                                .font(.system(size: 22, weight: .bold))
                                .foregroundStyle(dealer.monogramColor)
                        }
                    }
                    .accessibilityHidden(true)

                VStack(alignment: .leading, spacing: 6) {
                    HStack(spacing: 6) {
                        HStack(spacing: 3) {
                            Text(verbatim: "★")
                            Text(dealer.rating, format: .number.precision(.fractionLength(1)))
                        }
                        .font(.system(size: 12, weight: .bold))
                        .foregroundStyle(.white)
                        .padding(.horizontal, 5)
                        .frame(minHeight: 21)
                        .background(Color("HomeRating"), in: RoundedRectangle(cornerRadius: 6))
                        Text(verbatim: dealer.name)
                            .font(.system(size: 17, weight: .bold))
                    }

                    Text(dealer.details)
                        .font(.system(size: 12, weight: .medium))
                        .foregroundStyle(secondary)
                }
                .multilineTextAlignment(.leading)

                Spacer(minLength: 0)
                if dealer.isClosed {
                    Text("home.closed")
                        .font(.system(size: 12, weight: .bold))
                        .foregroundStyle(Color("HomeClosedText"))
                        .padding(.horizontal, 7)
                        .frame(minHeight: 21)
                        .background(Color("HomeClosedSurface"), in: RoundedRectangle(cornerRadius: 6))
                }
                Image(systemName: "chevron.right")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(secondary)
                    .accessibilityHidden(true)
            }
            .padding(.horizontal, 13)
            .padding(.vertical, 10)
            .frame(minHeight: 76)
            .background(RoundedRectangle(cornerRadius: 14).strokeBorder(Color("HomeDealerBorder")))
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .combine)
    }

    private var lastOrder: some View {
        VStack(alignment: .leading, spacing: 9) {
            Text("home.last_order")
                .font(.system(size: 20, weight: .bold))
                .accessibilityAddTraits(.isHeader)

            HStack(alignment: .top, spacing: 22) {
                dealerArtwork(
                    width: 48, height: 86,
                    scaleX: 2.8235, scaleY: 1.0449, offsetX: -0.0515, offsetY: -0.0204
                )
                .padding(.leading, 5)
                .accessibilityHidden(true)

                VStack(alignment: .leading, spacing: 2) {
                    Text(verbatim: Dealer.mey.name).font(.system(size: 17, weight: .semibold))
                    Text("home.last_order_product").font(.subheadline).foregroundStyle(secondary)
                }
                .padding(.top, 14)

                Spacer(minLength: 0)
                Button("home.reorder") { selectedDealer = .mey }
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(blue)
                    .padding(.horizontal, 18)
                    .frame(minHeight: 44)
                    .background(Color("HomeDealerBlue"), in: RoundedRectangle(cornerRadius: 15))
                    .buttonStyle(.plain)
                    .padding(.top, 12)
            }
        }
    }

    private func dealerPreview(_ dealer: Dealer) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(verbatim: dealer.name).font(.title2.bold())
            Text(dealer.details).foregroundStyle(secondary)
            Text("home.last_order_product").font(.subheadline)
            Text("home.sample_dealers").font(.footnote).foregroundStyle(secondary)
            Button("home.close") { selectedDealer = nil }
                .buttonStyle(.bordered)
        }
        .padding(24)
        .frame(maxWidth: .infinity, alignment: .leading)
        .presentationDetents([.medium])
    }

    // Figma clips the same artwork to the water jug and the small dealer logo.
    private func dealerArtwork(
        width: CGFloat, height: CGFloat,
        scaleX: CGFloat, scaleY: CGFloat, offsetX: CGFloat, offsetY: CGFloat
    ) -> some View {
        Image("HomeDealerArtwork")
            .resizable()
            .frame(width: width * scaleX, height: height * scaleY)
            .offset(x: width * offsetX, y: height * offsetY)
            .frame(width: width, height: height, alignment: .topLeading)
            .clipped()
    }
}

#Preview("C1 · Keşfet") {
    CustomerHomeView(
        savedAddress: "Ev · Karakol, Gazimağusa",
        browsingArea: nil,
        feedback: nil,
        onAddAddress: {},
        onSignOut: {}
    )
    .environment(\.locale, Locale(identifier: "tr"))
}
