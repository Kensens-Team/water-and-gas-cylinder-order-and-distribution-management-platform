import SwiftUI

/// MP11 / MP24 / MP35 · Account, store switch and sign out. Managers also see Staff.
struct AccountView: View {
    @Environment(AppModel.self) private var app
    let store: StoreAccess
    let storeModel: StoreModel?
    @State private var confirmsSignOut = false

    private var displayName: String {
        app.email?.split(separator: "@").first.map(String.init) ?? store.role.title
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                ScreenHeader(storeName: store.name, role: store.role, title: String(localized: "Account"),
                             subtitle: String(localized: "Profile and store access"))
                VStack(alignment: .leading, spacing: 12) {
                    HStack(spacing: 12) {
                        InitialsAvatar(initials: Initials.from(displayName))
                        VStack(alignment: .leading, spacing: 2) {
                            Text(displayName).font(.title3.bold()).foregroundStyle(Palette.ink)
                            Text(store.role.title).font(.subheadline).foregroundStyle(Palette.secondaryText)
                        }
                    }
                    Divider()
                    if let email = app.email { InfoRow(label: String(localized: "Email"), value: email) }
                    InfoRow(label: String(localized: "Store"), value: store.name)
                }
                .card()

                SectionTitle(title: String(localized: "Account actions"))
                VStack(spacing: 12) {
                    if store.role == .manager, let storeModel {
                        NavigationLink { StaffView(model: storeModel) } label: {
                            AccountRow(title: String(localized: "Staff and roles"),
                                       subtitle: String(localized: "People with access and password resets"))
                        }
                    }
                    if app.stores.count > 1 {
                        Button { app.switchStore() } label: {
                            AccountRow(title: String(localized: "Switch store"),
                                       subtitle: String(localized: "\(app.stores.count) stores"))
                        }
                    }
                    Button { confirmsSignOut = true } label: {
                        AccountRow(title: String(localized: "Sign out"),
                                   subtitle: String(localized: "Back to the sign-in screen"), tint: Palette.primary)
                    }
                }
                .buttonStyle(.plain)
            }
            .padding(20)
        }
        .toolbar(.hidden, for: .navigationBar)
        .confirmationDialog("Sign out?", isPresented: $confirmsSignOut, titleVisibility: .visible) {
            Button("Sign out", role: .destructive) { Task { await app.signOut() } }
        }
    }
}

private struct AccountRow: View {
    let title: String
    let subtitle: String
    var tint: Color = Palette.ink

    var body: some View {
        HStack {
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(.headline).foregroundStyle(tint)
                Text(subtitle).font(.footnote).foregroundStyle(Palette.secondaryText)
            }
            Spacer()
            Image(systemName: "chevron.right").foregroundStyle(Palette.secondaryText)
        }
        .card()
        .accessibilityElement(children: .combine)
    }
}

/// MP12 · Staff list. Managers can make a password reset link for couriers and operators.
struct StaffView: View {
    @Bindable var model: StoreModel
    @State private var resetTarget: StaffMember?
    @State private var resetToken: String?

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                PageTitle(title: String(localized: "Staff and roles"),
                          subtitle: String(localized: "Invite new people from the web panel."))
                ForEach(model.workspace?.staff ?? []) { member in
                    HStack(spacing: 12) {
                        InitialsAvatar(initials: member.initials)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(member.displayName).font(.headline).foregroundStyle(Palette.ink)
                            Text(member.isActive ? member.role.title : String(localized: "\(member.role.title) · Inactive"))
                                .font(.subheadline).foregroundStyle(Palette.secondaryText)
                        }
                        Spacer()
                        if member.role == .courier || member.role == .operatorRole {
                            Button("Reset password") { resetTarget = member }
                                .font(.footnote.weight(.semibold))
                                .frame(minHeight: 44)
                        }
                    }
                    .card()
                }
            }
            .padding(20)
        }
        .navigationBarTitleDisplayMode(.inline)
        .confirmationDialog("Create a reset link?", isPresented: Binding(
            get: { resetTarget != nil }, set: { if !$0 { resetTarget = nil } }), titleVisibility: .visible,
            presenting: resetTarget) { member in
            Button("Create link") {
                Task { resetToken = await model.resetPassword(for: member) }
            }
        } message: { member in
            Text("\(member.displayName) will be signed out everywhere after setting a new password. The link works once for 24 hours.")
        }
        .sheet(isPresented: Binding(get: { resetToken != nil }, set: { if !$0 { resetToken = nil } })) {
            if let token = resetToken {
                ResetLinkSheet(token: token)
            }
        }
    }
}

private struct ResetLinkSheet: View {
    let token: String
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            VStack(alignment: .leading, spacing: 16) {
                PageTitle(title: String(localized: "Reset code ready"),
                          subtitle: String(localized: "Send it privately. They paste it under Forgot password."))
                Text(token)
                    .font(.body.monospaced())
                    .textSelection(.enabled)
                    .card()
                ShareLink(item: token) { Label("Share code", systemImage: "square.and.arrow.up") }
                    .buttonStyle(PrimaryButtonStyle())
                Spacer()
            }
            .padding(20)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
        }
    }
}
