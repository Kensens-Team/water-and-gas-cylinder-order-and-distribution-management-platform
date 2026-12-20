import SwiftUI

/// Colors from the Figma "Mobil Partner" page, kept in Assets.xcassets.
enum Palette {
    static let primary = Color("PartnerPrimary")
    static let ink = Color("PartnerInk")
    static let secondaryText = Color("PartnerSecondaryText")
    static let border = Color("PartnerBorder")
    static let fieldBorder = Color("PartnerFieldBorder")
    static let softBlue = Color("PartnerSoftBlue")
    static let success = Color("PartnerSuccess")
    static let warning = Color("PartnerWarning")
    static let danger = Color("PartnerDanger")
    static let muted = Color("PartnerMuted")
    static let background = Color("PartnerBackground")
}

extension OrderStatus {
    var tint: Color {
        switch self {
        case .pending: return Palette.warning
        case .confirmed, .preparing: return Palette.primary
        case .outForDelivery, .delivered: return Palette.success
        case .deliveryFailed: return Palette.danger
        case .cancelled, .unknown: return Palette.secondaryText
        }
    }
}

struct CardBackground: ViewModifier {
    func body(content: Content) -> some View {
        content
            .padding(16)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(Palette.background, in: RoundedRectangle(cornerRadius: 16))
            .overlay(RoundedRectangle(cornerRadius: 16).stroke(Palette.border, lineWidth: 1))
    }
}

extension View {
    func card() -> some View { modifier(CardBackground()) }
}

struct PrimaryButtonStyle: ButtonStyle {
    var tint: Color = Palette.primary
    @Environment(\.isEnabled) private var isEnabled

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.headline)
            .foregroundStyle(.white)
            .frame(maxWidth: .infinity, minHeight: 52)
            .background(tint.opacity(isEnabled ? (configuration.isPressed ? 0.85 : 1) : 0.4),
                        in: RoundedRectangle(cornerRadius: 14))
    }
}

struct SecondaryButtonStyle: ButtonStyle {
    var tint: Color = Palette.primary

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.headline)
            .foregroundStyle(tint)
            .frame(maxWidth: .infinity, minHeight: 52)
            .background(Palette.softBlue.opacity(configuration.isPressed ? 0.7 : 1),
                        in: RoundedRectangle(cornerRadius: 14))
    }
}

struct FieldStyle: ViewModifier {
    var isInvalid = false
    func body(content: Content) -> some View {
        content
            .padding(.horizontal, 16)
            .frame(minHeight: 52)
            .background(Palette.background, in: RoundedRectangle(cornerRadius: 14))
            .overlay(RoundedRectangle(cornerRadius: 14)
                .stroke(isInvalid ? Palette.danger : Palette.fieldBorder, lineWidth: 1))
    }
}

extension View {
    func fieldStyle(invalid: Bool = false) -> some View { modifier(FieldStyle(isInvalid: invalid)) }
}
