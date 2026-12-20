import CoreLocation
import GoogleMaps
import SwiftUI

/// Customer access uses the configured backend. Xcode previews use local examples.
struct CustomerAccessFlow: View {
    enum Step {
        case onboarding, phone, code, setup, location, addressSearch, address, home
    }

    @State private var step: Step
    @State private var countryCode = "+90"
    @State private var phone = ""
    @State private var code = ""
    @State private var address = DeliveryAddressDraft()
    @State private var selectedPin = DeliveryMapArtwork.defaultPin
    @State private var liveCoordinate = LiveDeliveryMaps.initialCoordinate
    @State private var hasSelectedLivePin = false
    @State private var confirmedCoordinate: CLLocationCoordinate2D?
    @State private var locationLookupInProgress = false
    @State private var deviceLocation: DeliveryDeviceLocation?
    @State private var feedback: LocalizedStringKey?
    @State private var locationExample = false
    @State private var isWorking = false
    @State private var isRestoring: Bool
    @State private var challenge: CustomerAPI.Challenge?
    @State private var credentials: CustomerAPI.Credentials?
    @State private var verifiedPhone: String?
    @State private var resolvedLocation: CustomerAPI.ResolvedLocation?
    @State private var savedAddress: String?
    @State private var browsingArea: String?
    @State private var editingFromHome = false
    @State private var accountKey: String?
    @State private var lastSavedAddressID: UUID?

    private let api: CustomerAPI?
    private let usesPreviewData: Bool

    private let brand = Color("OnboardingButton")
    private let titleColor = Color("OnboardingTitle")
    private let secondary = Color("OnboardingSecondary")
    private let softBlue = Color("AccessSoftBlue")
    private let border = Color("AccessBorder")
    private let hint = Color("AccessHint")
    private let testCode = "123456"
    private let returningPhone = "+905550000001"

    init(initialStep: Step = .onboarding, api: CustomerAPI? = nil, usesPreviewData: Bool = false) {
        self.api = api
        self.usesPreviewData = usesPreviewData
        _step = State(initialValue: initialStep)
        _isRestoring = State(initialValue: api != nil)
    }

    var body: some View {
        Group {
            if isRestoring {
                VStack(spacing: 16) {
                    if let feedback {
                        Text(feedback).multilineTextAlignment(.center)
                        Button("access.retry") { Task { await restoreSession() } }
                            .disabled(isWorking)
                    } else {
                        ProgressView()
                    }
                }
                .padding(20)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .task { await restoreSession() }
            } else {
                currentScreen
            }
        }
        .preferredColorScheme(.light)
    }

    @ViewBuilder private var currentScreen: some View {
            switch step {
            case .onboarding:
                OnboardingView { go(to: .phone) }
            case .phone:
                screen("access.nav_phone", back: .onboarding, action: "access.send", onAction: sendCode) {
                    phoneFields.disabled(isWorking)
                }
            case .code:
                screen("access.nav_code", back: .phone, action: "access.verify", onAction: verifyCode) {
                    codeFields.disabled(isWorking)
                }
            case .setup:
                screen("access.nav_address", back: .code) {
                    setupOptions.disabled(isWorking)
                }
            case .location:
                screen("address.location_title", back: editingFromHome ? .home : .setup, action: "address.use_location",
                       onAction: confirmLocation, topPadding: 14,
                       actionEnabled: !locationLookupInProgress && (usesPreviewData || LiveDeliveryMaps.isConfigured)) {
                    if usesPreviewData || LiveDeliveryMaps.isConfigured {
                        DeliveryLocationPicker(
                            selectedPin: $selectedPin,
                            showsCurrentLocation: $locationExample,
                            liveCoordinate: LiveDeliveryMaps.isConfigured ? liveCoordinate : nil,
                            onLiveSelect: {
                                liveCoordinate = $0
                                hasSelectedLivePin = true
                                clearFeedback()
                            },
                            onLocate: locateDevice,
                            onSearch: { go(to: .addressSearch) }
                        )
                    } else {
                        ContentUnavailableView("address.maps_required", systemImage: "map")
                    }
                    feedbackText
                }
            case .addressSearch:
                screen("address.search_title", back: .location, topPadding: 16) {
                    if let api {
                        BackendAddressSearch(api: api) { coordinate in
                            liveCoordinate = coordinate
                            hasSelectedLivePin = false
                            go(to: .location)
                            feedback = "address.select_exact_point"
                        }
                    } else if LiveDeliveryMaps.isConfigured {
                        LiveDeliveryAddressSearch(coordinate: liveCoordinate) { coordinate in
                            guard step == .addressSearch else { return }
                            liveCoordinate = coordinate
                            go(to: .location)
                        }
                    } else {
                        DeliveryAddressSearch {
                            locationExample = false
                            selectedPin = DeliveryMapArtwork.defaultPin
                            go(to: .location)
                        }
                    }
                }
            case .address:
                screen("address.form_title", back: .location, action: "access.save", onAction: saveAddress, topPadding: 12) {
                    DeliveryAddressForm(
                        draft: $address,
                        selectedPin: selectedPin,
                        liveCoordinate: confirmedCoordinate,
                        usesBackend: api != nil,
                        maskedPhone: maskedPhone,
                        onEditLocation: { go(to: .location) }
                    )
                    feedbackText
                }
            case .home:
                if let api, let credentials {
                    CustomerShop(
                        api: StoreAPI(base: api.baseURL),
                        token: credentials.sessionToken,
                        accountKey: accountKey,
                        maskedPhone: maskedPhone,
                        preferredAddressID: lastSavedAddressID,
                        addAddress: {
                            editingFromHome = true
                            go(to: .location)
                        },
                        signOut: signOut
                    )
                } else {
                    previewHome
                }
            }
    }

    // Xcode previews only. The signed-in app uses `CustomerShop` with API data.
    private var previewHome: some View {
                CustomerHomeView(
                    savedAddress: savedAddress,
                    browsingArea: browsingArea,
                    feedback: feedback,
                    onAddAddress: {
                        editingFromHome = true
                        go(to: .location)
                    },
                    onSignOut: signOut
                )
    }

    private var phoneFields: some View {
        VStack(alignment: .leading, spacing: 0) {
            introduction("access.phone_title", "access.phone_subtitle", centered: true)
            fieldLabel("access.phone_label").padding(.top, 32)
            HStack(spacing: 14) {
                Menu {
                    ForEach(["+90", "+44"], id: \.self) { prefix in
                        Button(prefix) {
                            countryCode = prefix
                            clearFeedback()
                        }
                    }
                } label: {
                    HStack(spacing: 6) {
                        Text(verbatim: countryCode)
                        Image(systemName: "chevron.down").font(.system(size: 9, weight: .semibold))
                    }
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(titleColor)
                    .frame(width: 79, height: 48)
                    .background(softBlue, in: RoundedRectangle(cornerRadius: 10))
                }
                .accessibilityLabel(Text("access.country_code"))
                .accessibilityValue(Text(verbatim: countryCode))

                TextField("", text: digits($phone, limit: 10), prompt: Text("access.phone_hint").foregroundStyle(hint))
                    .keyboardType(.phonePad)
                    .textContentType(.telephoneNumber)
                    .accessibilityLabel(Text("access.phone_label"))
                    .padding(.trailing, 12)
            }
            .padding(.leading, 5)
            .frame(minHeight: 58)
            .background(fieldBorder(brand, width: 1.5))
            .padding(.top, 8)
            feedbackText
        }
    }

    private var codeFields: some View {
        VStack(alignment: .leading, spacing: 0) {
            introduction("access.code_title", "access.code_subtitle", centered: true)
            HStack(spacing: 12) {
                Text(verbatim: phone.isEmpty ? "\(countryCode) 5XX XXX XX XX" : "\(countryCode) \(phone)")
                    .font(.subheadline.weight(.semibold))
                    .fixedSize(horizontal: false, vertical: true)
                Spacer(minLength: 0)
                Button("access.edit_phone") { go(to: .phone) }
                    .buttonStyle(.plain)
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(brand)
                    .frame(minHeight: 44)
            }
            .padding(.horizontal, 14)
            .frame(minHeight: 50)
            .background(softBlue, in: RoundedRectangle(cornerRadius: 12))
            .padding(.top, 32)

            fieldLabel("access.code_label").padding(.top, 32)
            TextField("", text: digits($code, limit: 6), prompt: Text("access.code_hint").foregroundStyle(hint))
                .keyboardType(.numberPad)
                .textContentType(.oneTimeCode)
                .font(.title3.monospacedDigit())
                .tracking(4)
                .accessibilityLabel(Text("access.code_label"))
                .padding(.horizontal, 16)
                .frame(minHeight: 58)
                .background(fieldBorder(brand, width: 1.5))
                .padding(.top, 8)

            HStack(spacing: 16) {
                Text("access.no_code").foregroundStyle(secondary)
                Button("access.resend") {
                    if api != nil {
                        sendCode()
                    } else {
                        code = ""
                        feedback = "access.demo_resent"
                    }
                }
                .disabled(isWorking)
                .buttonStyle(.plain)
                .foregroundStyle(brand)
                .fontWeight(.semibold)
                .frame(minHeight: 44)
            }
            .font(.footnote)
            .padding(.top, 16)
            if usesPreviewData && api == nil {
                Text("access.demo_code")
                    .font(.footnote)
                    .foregroundStyle(secondary)
            }
            feedbackText
        }
    }

    private var setupOptions: some View {
        VStack(alignment: .leading, spacing: 20) {
            Text("access.verified")
                .font(.footnote.weight(.semibold))
                .foregroundStyle(Color("AccessVerifiedText"))
                .padding(.horizontal, 14)
                .frame(minHeight: 34)
                .background(Color("AccessVerifiedBackground"), in: RoundedRectangle(cornerRadius: 10))
            introduction("access.address_title", "access.setup_subtitle")
            VStack(spacing: 16) {
                addressOption("access.add_address", detail: "address.manual_detail", primary: true) {
                    editingFromHome = false
                    go(to: .location)
                }
                addressOption("access.location", detail: "home.location_only_detail", primary: false, action: browseUsingLocation)
                if isWorking { ProgressView() }
                feedbackText
            }
            .padding(16)
            .background(softBlue, in: RoundedRectangle(cornerRadius: 20))
            .padding(.top, 12)
        }
    }

    private func screen<Content: View>(
        _ title: LocalizedStringKey,
        back: Step? = nil,
        action: LocalizedStringKey? = nil,
        onAction: (() -> Void)? = nil,
        topPadding: CGFloat = 30,
        actionEnabled: Bool = true,
        @ViewBuilder content: () -> Content
    ) -> some View {
        VStack(spacing: 0) {
            if let back {
                Text(title)
                    .font(.headline)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, 72)
                    .frame(maxWidth: .infinity)
                    .frame(height: 56)
                    .overlay(alignment: .leading) {
                        Button { go(to: back) } label: {
                            Label("access.back", systemImage: "chevron.left")
                                .font(.footnote.weight(.semibold))
                                .foregroundStyle(brand)
                                .padding(.horizontal, 12)
                                .frame(minHeight: 44)
                                .background(softBlue, in: RoundedRectangle(cornerRadius: 12))
                        }
                        .buttonStyle(.plain)
                        .disabled(isWorking || locationLookupInProgress)
                    }
                    .padding(.horizontal, 20)
                Rectangle().fill(border).frame(height: 1).padding(.horizontal, 20)
            }

            ScrollView {
                VStack(alignment: .leading, spacing: 0) { content() }
                    .frame(maxWidth: 420, alignment: .leading)
                    .padding(.horizontal, 20)
                    .padding(.top, topPadding)
                    .padding(.bottom, 24)
                    .frame(maxWidth: .infinity)
            }
            .scrollDismissesKeyboard(.interactively)

            if let action, let onAction {
                Button(action: onAction) {
                    Text(action)
                        .font(.body.weight(.semibold))
                        .foregroundStyle(.white)
                        .frame(maxWidth: 420)
                        .frame(minHeight: 54)
                        .background(brand, in: RoundedRectangle(cornerRadius: 14))
                }
                .buttonStyle(.plain)
                .disabled(!actionEnabled || isWorking)
                .opacity(actionEnabled && !isWorking ? 1 : 0.65)
                .padding(.horizontal, 20)
                .padding(.top, 8)
                .padding(.bottom, 12)
            }
        }
        .foregroundStyle(titleColor)
        .background(Color(.systemBackground).ignoresSafeArea())
    }

    private func introduction(
        _ title: LocalizedStringKey, _ detail: LocalizedStringKey, centered: Bool = false
    ) -> some View {
        VStack(alignment: centered ? .center : .leading, spacing: 12) {
            Text(title)
                .font((centered ? Font.title2 : .largeTitle).weight(.bold))
                .tracking(-0.8)
                .accessibilityAddTraits(.isHeader)
            Text(detail)
                .font(.body)
                .foregroundStyle(secondary)
        }
        .multilineTextAlignment(centered ? .center : .leading)
        .frame(maxWidth: .infinity, alignment: centered ? .center : .leading)
        .fixedSize(horizontal: false, vertical: true)
    }

    private func fieldLabel(_ label: LocalizedStringKey) -> some View {
        Text(label).font(.footnote.weight(.semibold))
    }

    private func fieldBorder(_ color: Color, width: CGFloat = 1) -> some View {
        RoundedRectangle(cornerRadius: 14).strokeBorder(color, lineWidth: width)
    }

    private func addressOption(
        _ label: LocalizedStringKey, detail: LocalizedStringKey, primary: Bool, action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            VStack(alignment: .leading, spacing: 3) {
                Text(label).font(.body.weight(.semibold)).foregroundStyle(primary ? .white : brand)
                Text(detail).font(.footnote).foregroundStyle(primary ? softBlue : secondary)
            }
            .padding(.horizontal, 18)
            .padding(.vertical, 10)
            .frame(maxWidth: .infinity, minHeight: 70, alignment: .leading)
            .background(primary ? brand : .white, in: RoundedRectangle(cornerRadius: 14))
            .overlay(fieldBorder(primary ? brand : Color("AccessOptionBorder")))
        }
        .buttonStyle(.plain)
    }

    @ViewBuilder private var feedbackText: some View {
        if let feedback {
            Text(feedback)
                .font(.footnote.weight(.medium))
                .foregroundStyle(secondary)
                .padding(.top, 12)
        }
    }

    private func digits(_ value: Binding<String>, limit: Int) -> Binding<String> {
        Binding(get: { value.wrappedValue }, set: {
            value.wrappedValue = String($0.filter { "0123456789".contains($0) }.prefix(limit))
            clearFeedback()
        })
    }

    private func clearFeedback() { feedback = nil }

    private func go(to destination: Step) {
        clearFeedback()
        step = destination
    }

    private func sendCode() {
        guard !isWorking else { return }
        guard phone.count == 10 else {
            feedback = "access.invalid_phone"
            return
        }
        if let api {
            let number = countryCode + phone
            isWorking = true
            clearFeedback()
            Task {
                defer { isWorking = false }
                do {
                    challenge = try await api.start(phone: number)
                    code = ""
                    go(to: .code)
                } catch {
                    display(error, invalid: "access.invalid_phone")
                }
            }
        } else if usesPreviewData {
            code = ""
            go(to: .code)
        } else {
            feedback = "access.backend_missing"
        }
    }

    private func verifyCode() {
        guard !isWorking, code.count == 6 else {
            feedback = "access.invalid_code"
            return
        }
        if let api {
            guard let challenge, challenge.expiresAtUtc > .now else {
                feedback = "access.expired_code"
                return
            }
            isWorking = true
            let enteredCode = code
            clearFeedback()
            Task {
                defer { isWorking = false }
                do {
                    let response = try await api.verify(challenge: challenge.challengeId, code: enteredCode)
                    try api.keychain.store(response.credentials)
                    credentials = response.credentials
                    verifiedPhone = response.user.phoneNumber
                    if response.nextStep == .deliveryAddress {
                        go(to: .setup)
                    } else {
                        do {
                            try await routeSession(api, credentials: response.credentials)
                        } catch CustomerAPI.Failure.status(401) {
                            expireSession(api)
                        } catch {
                            if response.nextStep == .home {
                                go(to: .home)
                            } else {
                                isRestoring = true
                                display(error)
                            }
                        }
                    }
                } catch {
                    display(error, invalid: "access.invalid_code")
                }
            }
        } else if !usesPreviewData {
            feedback = "access.backend_missing"
        } else if code != testCode {
            feedback = "access.invalid_code"
        } else if countryCode + phone == returningPhone {
            address = DeliveryAddressDraft()
            savedAddress = address.summary
            go(to: .home)
        } else {
            go(to: .setup)
        }
    }

    private var maskedPhone: String {
        if let verifiedPhone {
            return "\(verifiedPhone.dropLast(7)) ••• •• \(verifiedPhone.suffix(2))"
        }
        guard phone.count == 10 else { return "\(countryCode) 5XX XXX XX XX" }
        return "\(countryCode) \(phone.prefix(3)) ••• •• \(phone.suffix(2))"
    }

    private func browseUsingLocation() {
        guard !isWorking else { return }
        isWorking = true
        clearFeedback()
        if deviceLocation == nil { deviceLocation = DeliveryDeviceLocation() }
        deviceLocation?.request { coordinate in
            Task { @MainActor in
                defer { isWorking = false }
                guard let coordinate else {
                    if usesPreviewData {
                        browsingArea = DeliveryAddressDraft.sampleRegion
                        go(to: .home)
                    } else {
                        feedback = "home.location_unavailable"
                    }
                    return
                }
                liveCoordinate = coordinate
                if let api {
                    do {
                        let area = try await api.resolve(latitude: coordinate.latitude, longitude: coordinate.longitude)
                        browsingArea = area.label
                    } catch {
                        browsingArea = nil
                    }
                } else {
                    browsingArea = nil
                }
                go(to: .home)
            }
        }
    }

    private func locateDevice() {
        if deviceLocation == nil { deviceLocation = DeliveryDeviceLocation() }
        deviceLocation?.request { coordinate in
            guard step == .location else { return }
            if let coordinate {
                liveCoordinate = coordinate
                hasSelectedLivePin = false
                clearFeedback()
            } else {
                feedback = "address.live_location_error"
            }
        }
    }

    private func confirmLocation() {
        if let api {
            guard LiveDeliveryMaps.isConfigured else {
                feedback = "address.maps_required"
                return
            }
            guard hasSelectedLivePin else {
                feedback = "address.select_exact_point"
                return
            }
            let coordinate = liveCoordinate
            locationLookupInProgress = true
            clearFeedback()
            Task {
                defer { locationLookupInProgress = false }
                do {
                    let match = try await api.resolve(latitude: coordinate.latitude, longitude: coordinate.longitude)
                    guard step == .location,
                          liveCoordinate.latitude == coordinate.latitude,
                          liveCoordinate.longitude == coordinate.longitude else { return }
                    if confirmedCoordinate?.latitude != coordinate.latitude
                        || confirmedCoordinate?.longitude != coordinate.longitude {
                        address.street = ""
                        address.building = ""
                        address.floor = ""
                        address.unit = ""
                    }
                    address.region = match.district.name
                    address.district = match.subdistrict?.name ?? ""
                    address.neighborhood = match.neighborhood?.name ?? ""
                    resolvedLocation = match
                    confirmedCoordinate = coordinate
                    go(to: .address)
                } catch CustomerAPI.Failure.status(404) {
                    feedback = "address.outside_service_area"
                } catch {
                    display(error)
                }
            }
            return
        }

        guard usesPreviewData else {
            feedback = "access.backend_missing"
            return
        }
        guard LiveDeliveryMaps.isConfigured else {
            go(to: .address)
            return
        }
        let coordinate = liveCoordinate
        locationLookupInProgress = true
        Task {
            defer { locationLookupInProgress = false }
            let result = try? await GMSGeocoder().reverseGeocodeCoordinate(coordinate)
            guard step == .location,
                  liveCoordinate.latitude == coordinate.latitude,
                  liveCoordinate.longitude == coordinate.longitude else { return }
            let changed = confirmedCoordinate?.latitude != coordinate.latitude
                || confirmedCoordinate?.longitude != coordinate.longitude
            if changed {
                let match = result?.firstResult()
                address.street = match?.thoroughfare ?? ""
                address.region = match?.administrativeArea ?? match?.locality ?? ""
                address.district = match?.locality ?? ""
                address.neighborhood = match?.subLocality ?? ""
                address.building = ""
                address.floor = ""
                address.unit = ""
            }
            confirmedCoordinate = coordinate
            go(to: .address)
            if result?.firstResult() == nil { feedback = "address.live_lookup_error" }
        }
    }

    private func saveAddress() {
        let street = address.street.trimmingCharacters(in: .whitespacesAndNewlines)
        let title = address.title.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !street.isEmpty, !title.isEmpty else {
            feedback = "access.invalid_address"
            return
        }
        guard let api else {
            guard usesPreviewData else { feedback = "access.backend_missing"; return }
            guard address.isValid else { feedback = "access.invalid_address"; return }
            savedAddress = address.summary
            go(to: .home)
            return
        }

        guard !isWorking, let match = resolvedLocation, let coordinate = confirmedCoordinate,
              let credentials else { return }
        let payload = CustomerAPI.AddressRequest(
            name: title, streetAddress: street, latitude: coordinate.latitude, longitude: coordinate.longitude,
            districtId: match.district.id, subdistrictId: match.subdistrict?.id, neighborhoodId: match.neighborhood?.id,
            buildingNumber: nonempty(address.building), floor: nonempty(address.floor), apartment: nonempty(address.unit),
            addressDetails: nonempty(String(address.notes.prefix(500)))
        )
        isWorking = true
        clearFeedback()
        Task {
            defer { isWorking = false }
            do {
                let recordedAddress = try await api.save(payload, credentials: credentials)
                lastSavedAddressID = recordedAddress.id
                browsingArea = match.label
                savedAddress = "\(recordedAddress.name) · \(recordedAddress.streetAddress)"
                go(to: .home)
            } catch CustomerAPI.Failure.status(401) {
                expireSession(api)
            } catch {
                display(error, invalid: "access.invalid_address")
            }
        }
    }

    private func nonempty(_ string: String) -> String? {
        let clean = string.trimmingCharacters(in: .whitespacesAndNewlines)
        return clean.isEmpty ? nil : clean
    }

    private func restoreSession() async {
        guard let api, !isWorking else { return }
        isWorking = true
        clearFeedback()
        defer { isWorking = false }
        do {
            guard let saved = try api.keychain.load() else { isRestoring = false; return }
            guard saved.expiresAtUtc > .now else {
                expireSession(api)
                return
            }
            try await routeSession(api, credentials: saved)
            isRestoring = false
        } catch CustomerAPI.Failure.status(401) {
            expireSession(api)
        } catch {
            display(error)
        }
    }

    private func routeSession(_ api: CustomerAPI, credentials previous: CustomerAPI.Credentials) async throws {
        let session = try await api.session(previous)
        let current = CustomerAPI.Credentials(sessionToken: previous.sessionToken, expiresAtUtc: session.expiresAtUtc)
        if current.expiresAtUtc != previous.expiresAtUtc {
            try api.keychain.store(current)
        }
        let addresses: [CustomerAPI.AddressSummary]
        if let embedded = session.addresses {
            addresses = embedded
        } else {
            addresses = try await api.addresses(current)
        }
        credentials = current
        accountKey = session.user.id?.uuidString ?? session.user.phoneNumber
        savedAddress = addresses.first.map { "\($0.name) · \($0.streetAddress)" }
        verifiedPhone = session.user.phoneNumber
        let nextStep = session.nextStep ?? (addresses.isEmpty ? .deliveryAddress : .home)
        go(to: nextStep == .home ? .home : .setup)
    }

    private func signOut() {
        guard !isWorking else { return }
        guard let api, let credentials else { restart(); return }
        isWorking = true
        clearFeedback()
        Task {
            defer { isWorking = false }
            do {
                try await api.endSession(credentials)
                try api.keychain.clear()
                restart()
            } catch CustomerAPI.Failure.status(401) {
                expireSession(api)
            } catch {
                display(error)
            }
        }
    }

    private func expireSession(_ api: CustomerAPI) {
        do {
            try api.keychain.clear()
            restart()
            isRestoring = false
            go(to: .phone)
        } catch {
            display(error)
        }
    }

    private func display(_ error: Error, invalid: LocalizedStringKey = "access.network_error") {
        switch error {
        case CustomerAPI.Failure.configuration: feedback = "access.backend_config"
        case CustomerAPI.Failure.keychain: feedback = "access.keychain_error"
        case CustomerAPI.Failure.status(400), CustomerAPI.Failure.status(401): feedback = invalid
        case CustomerAPI.Failure.status(429): feedback = "access.rate_limit"
        case CustomerAPI.Failure.rejected("LOCATION_MISMATCH"):
            feedback = "access.location_mismatch"
        case CustomerAPI.Failure.rejected("OUTSIDE_SERVICE_AREA"):
            feedback = "access.outside_area"
        case CustomerAPI.Failure.rejected("INVALID_LOCATION_HIERARCHY"):
            feedback = "access.invalid_hierarchy"
        case CustomerAPI.Failure.rejected: feedback = invalid
        default: feedback = "access.network_error"
        }
    }

    private func restart() {
        countryCode = "+90"
        phone = ""
        code = ""
        address = DeliveryAddressDraft()
        selectedPin = DeliveryMapArtwork.defaultPin
        liveCoordinate = LiveDeliveryMaps.initialCoordinate
        confirmedCoordinate = nil
        hasSelectedLivePin = false
        locationExample = false
        challenge = nil
        credentials = nil
        verifiedPhone = nil
        resolvedLocation = nil
        savedAddress = nil
        browsingArea = nil
        editingFromHome = false
        accountKey = nil
        lastSavedAddressID = nil
        go(to: .onboarding)
    }
}

#Preview("C02 · Türkçe") {
    CustomerAccessFlow(initialStep: .phone, usesPreviewData: true).environment(\.locale, Locale(identifier: "tr"))
}

#Preview("C03 · Türkçe") {
    CustomerAccessFlow(initialStep: .code, usesPreviewData: true).environment(\.locale, Locale(identifier: "tr"))
}

#Preview("C04 · Türkçe") {
    CustomerAccessFlow(initialStep: .setup, usesPreviewData: true).environment(\.locale, Locale(identifier: "tr"))
}

#Preview("C05 · Türkçe") {
    CustomerAccessFlow(initialStep: .address, usesPreviewData: true).environment(\.locale, Locale(identifier: "tr"))
}

#Preview("C13 · Türkçe") {
    CustomerAccessFlow(initialStep: .location, usesPreviewData: true).environment(\.locale, Locale(identifier: "tr"))
}

#Preview("C14 · Türkçe") {
    CustomerAccessFlow(initialStep: .addressSearch, usesPreviewData: true).environment(\.locale, Locale(identifier: "tr"))
}
