import SwiftUI

/// Picks the tabs for the role in this store.
/// Manager: Home, Orders, Deliveries, Account. Operator: Home, Orders, Account. Courier: Home, Orders, Account.
struct StoreShellView: View {
    @Environment(AppModel.self) private var app
    let store: StoreAccess

    var body: some View {
        switch store.role {
        case .manager, .operatorRole:
            StaffTabs(model: StoreModel(store: store, api: app.api))
        case .courier:
            CourierTabs(model: CourierModel(store: store, api: app.api))
        case .unknown:
            VStack(spacing: 16) {
                EmptyStateView(title: String(localized: "Unsupported role"),
                               message: String(localized: "This app supports managers, operators and couriers."))
                Button("Sign out") { Task { await app.signOut() } }.buttonStyle(SecondaryButtonStyle())
            }
            .padding(20)
        }
    }
}

private struct StaffTabs: View {
    @State var model: StoreModel
    @State private var selection = 0

    var body: some View {
        TabView(selection: $selection) {
            NavigationStack {
                if model.role == .manager {
                    ManagerHomeView(model: model, selectTab: { selection = $0 })
                } else {
                    OperatorHomeView(model: model, selectTab: { selection = $0 })
                }
            }
            .tabItem { Label("Home", systemImage: "house") }
            .tag(0)

            NavigationStack { OrdersView(model: model) }
                .tabItem { Label("Orders", systemImage: "doc.text") }
                .tag(1)

            if model.role == .manager {
                NavigationStack { DeliveriesView(model: model) }
                    .tabItem { Label("Deliveries", systemImage: "truck.box") }
                    .tag(2)
            }

            NavigationStack { AccountView(store: model.store, storeModel: model) }
                .tabItem { Label("Account", systemImage: "person") }
                .tag(3)
        }
        .task { await model.refresh() }
        .task { await model.autoRefresh() }
        .alert("Action failed", isPresented: Binding(
            get: { model.actionError != nil }, set: { if !$0 { model.actionError = nil } })) {
            Button("OK", role: .cancel) {}
        } message: {
            Text(model.actionError ?? "")
        }
    }
}

private struct CourierTabs: View {
    @State var model: CourierModel

    var body: some View {
        TabView {
            NavigationStack { CourierHomeView(model: model) }
                .tabItem { Label("Home", systemImage: "house") }
            NavigationStack { CourierOrdersView(model: model) }
                .tabItem { Label("Orders", systemImage: "doc.text") }
            NavigationStack { AccountView(store: model.store, storeModel: nil) }
                .tabItem { Label("Account", systemImage: "person") }
        }
        .task { await model.refresh() }
        .task { await model.autoRefresh() }
        .alert("Action failed", isPresented: Binding(
            get: { model.actionError != nil }, set: { if !$0 { model.actionError = nil } })) {
            Button("OK", role: .cancel) {}
        } message: {
            Text(model.actionError ?? "")
        }
    }
}
