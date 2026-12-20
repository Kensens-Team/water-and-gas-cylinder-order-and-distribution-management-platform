import SwiftUI

struct RootView: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        Group {
            switch model.phase {
            case .launching, .loadingStores:
                ProgressView().controlSize(.large)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            case .launchFailed(let message):
                LaunchFailedView(message: message)
            case .signedOut:
                NavigationStack { LoginView() }
            case .storeList:
                StorePickerView()
            case .noStores:
                NoStoreView()
            case .inStore(let store):
                StoreShellView(store: store)
                    .id(store.storeId)
            }
        }
        .background(Palette.background)
        .task { await model.start() }
    }
}

private struct LaunchFailedView: View {
    @Environment(AppModel.self) private var model
    let message: String

    var body: some View {
        VStack(spacing: 16) {
            ErrorBanner(message: message)
            Button("Try again") { Task { await model.start() } }
                .buttonStyle(PrimaryButtonStyle())
            Button("Sign out") { Task { await model.signOut() } }
                .buttonStyle(SecondaryButtonStyle())
        }
        .padding(20)
        .frame(maxHeight: .infinity)
    }
}
