import SwiftUI

struct StorePickerView: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                PageTitle(title: String(localized: "Choose a store"),
                          subtitle: String(localized: "Your role can differ by store."))
                    .padding(.top, 40)
                ForEach(model.stores) { store in
                    Button {
                        model.select(store)
                    } label: {
                        HStack(spacing: 12) {
                            InitialsAvatar(initials: Initials.from(store.name))
                            VStack(alignment: .leading, spacing: 2) {
                                Text(store.name).font(.headline).foregroundStyle(Palette.ink)
                                Text(store.role.title).font(.subheadline).foregroundStyle(Palette.secondaryText)
                            }
                            Spacer()
                            Image(systemName: "chevron.right").foregroundStyle(Palette.secondaryText)
                        }
                        .card()
                    }
                    .buttonStyle(.plain)
                }
                Button("Sign out") { Task { await model.signOut() } }
                    .buttonStyle(SecondaryButtonStyle())
                    .padding(.top, 12)
            }
            .padding(20)
        }
    }
}

struct NoStoreView: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        VStack(spacing: 16) {
            Spacer()
            if let error = model.storeError {
                ErrorBanner(message: error)
            } else {
                EmptyStateView(title: String(localized: "No active store access."),
                               message: String(localized: "Ask your store manager to add you."))
            }
            Button("Refresh") { Task { await model.loadStores() } }
                .buttonStyle(PrimaryButtonStyle())
            Button("Sign out") { Task { await model.signOut() } }
                .buttonStyle(SecondaryButtonStyle())
            Spacer()
        }
        .padding(20)
    }
}
