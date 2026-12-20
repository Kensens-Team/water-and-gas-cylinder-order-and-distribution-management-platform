import SwiftUI

enum CustomerTab: String, CaseIterable {
    case discover, cart, orders, account

    var title: LocalizedStringKey {
        switch self {
        case .discover: "home.discover"
        case .cart: "home.cart"
        case .orders: "home.orders"
        case .account: "home.account"
        }
    }

    var icon: String {
        switch self {
        case .discover: "CustomerTabDiscover"
        case .cart: "CustomerTabCart"
        case .orders: "CustomerTabOrders"
        case .account: "CustomerTabAccount"
        }
    }
}

struct CustomerTabBar: View {
    @Binding var selection: CustomerTab
    let onSignOut: () -> Void

    var body: some View {
        VStack(spacing: 0) {
            Rectangle().fill(Color("AccessBorder")).frame(height: 1)

            HStack(spacing: 0) {
                ForEach(CustomerTab.allCases, id: \.self) { tab in
                    if tab == .account {
                        item(tab)
                            .contextMenu {
                                Button(role: .destructive, action: onSignOut) {
                                    Label("home.sign_out", systemImage: "rectangle.portrait.and.arrow.right")
                                }
                            }
                    } else {
                        item(tab)
                    }
                }
            }
            .padding(.horizontal, 8)
            .padding(.top, 5)
        }
        .background {
            Color.white.ignoresSafeArea(edges: .bottom)
        }
    }

    private func item(_ tab: CustomerTab) -> some View {
        let selected = tab == selection
        return Button {
            selection = tab
        } label: {
            VStack(spacing: 5) {
                Image(tab.icon)
                    .renderingMode(.template)
                    .frame(width: 44, height: 31)
                    .background {
                        if selected {
                            Capsule().fill(Color("AccessSoftBlue"))
                        }
                    }
                    .accessibilityHidden(true)

                Text(tab.title)
                    .font(.caption2.weight(selected ? .bold : .medium))
                    .multilineTextAlignment(.center)
            }
            .foregroundStyle(Color(selected ? "OnboardingButton" : "OnboardingSecondary"))
            .padding(.top, 4)
            .padding(.bottom, 8)
            .frame(maxWidth: .infinity, minHeight: 61, alignment: .top)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(selected ? [.isSelected] : [])
        .accessibilityIdentifier("customer.tab.\(tab.rawValue)")
    }
}
