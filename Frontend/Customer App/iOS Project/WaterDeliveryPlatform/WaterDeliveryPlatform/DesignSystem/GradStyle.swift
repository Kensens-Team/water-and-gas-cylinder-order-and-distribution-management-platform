import SwiftUI

/// Figma "GRAD · Müşteri Uygulaması" renkleri. Değerler asset catalog'da durur.
enum Grad {
    static let ink = Color("OnboardingTitle")            // #112C42
    static let blue = Color("OnboardingButton")          // #175BD8
    static let muted = Color("OnboardingSecondary")      // #536B80
    static let softBlue = Color("AccessSoftBlue")        // #EDF4FF
    static let line = Color("AccessBorder")              // #DFE7ED
    static let border = Color("HomeDealerBorder")        // #D1D9E0
    static let cardBorder = Color("ShopCardBorder")      // #DCE6EF
    static let addressSurface = Color("HomeAddressSurface")
    static let searchSurface = Color("HomeSearchSurface")
    static let logoSurface = Color("HomeDealerBlue")
    static let rating = Color("HomeRating")
    static let closedSurface = Color("HomeClosedSurface")
    static let closedText = Color("HomeClosedText")
    static let cartGreen = Color("ShopCartGreen")
    static let badgeRed = Color("ShopBadgeRed")           // #E5383B, aktif sipariş rozeti
    static let surface = Color("ShopSurface")
    static let emptySurface = Color("ShopEmptySurface")
    static let warningSurface = Color("ShopWarningSurface")
    static let warningText = Color("ShopWarningText")
    static let pendingSurface = Color("ShopPendingSurface")
    static let pendingText = Color("ShopPendingText")
    static let timelineDone = Color("ShopTimelineDone")
    static let page = Color("ShopPage")
    static let rowBorder = Color("ShopRowBorder")
    static let repeatSurface = Color("ShopRepeatSurface")
    static let selectedSurface = Color("ShopSelectedSurface")
    static let optionBorder = Color("ShopOptionBorder")
    static let optionMuted = Color("ShopOptionMuted")
    static let verifiedSurface = Color("AccessVerifiedBackground")
    static let verifiedText = Color("AccessVerifiedText")
}

func L(_ key: String) -> String { String(localized: String.LocalizationValue(key)) }
func L(_ key: String, _ args: CVarArg...) -> String {
    String(format: String(localized: String.LocalizationValue(key)), locale: .current, arguments: args)
}

/// Figma: 76 × 44, #EDF4FF, köşe 12, "‹  Geri".
struct GradBackPill: View {
    let action: () -> Void
    var body: some View {
        Button(action: action) {
            Text(verbatim: "‹  " + L("access.back"))
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(Grad.blue)
                .frame(width: 76, height: 44)
                .background(Grad.softBlue, in: .rect(cornerRadius: 12))
        }
        .buttonStyle(.plain)
    }
}

/// Figma C06/C08/C09 üst çubuğu: geri, ortada başlık, altta ayraç.
struct GradNavBar: View {
    let title: String
    var back: (() -> Void)?
    var body: some View {
        VStack(spacing: 0) {
            ZStack {
                Text(title).font(.system(size: 16, weight: .semibold)).foregroundStyle(Grad.ink)
                    .accessibilityAddTraits(.isHeader)
                HStack {
                    if let back { GradBackPill(action: back) }
                    Spacer()
                }
            }
            .frame(height: 44)
            .padding(.top, 8)
            .padding(.bottom, 15)
            Rectangle().fill(Grad.line).frame(height: 1)
        }
        .padding(.horizontal, 20)
    }
}

/// Figma metin bağlantısı: "‹  Ana sayfa" / "‹  Geri".
struct GradTextBack: View {
    let title: String
    var size: CGFloat = 16
    let action: () -> Void
    var body: some View {
        Button(action: action) {
            Text(verbatim: "‹  " + title).font(.system(size: size, weight: .semibold)).foregroundStyle(Grad.blue)
                .frame(minHeight: 44, alignment: .leading).contentShape(Rectangle())
        }.buttonStyle(.plain)
    }
}

/// Figma birincil buton: 54 yükseklik, köşe 14, #175BD8, 16 semibold beyaz.
struct GradPrimaryButton: View {
    let title: String
    var enabled = true
    var height: CGFloat = 54
    let action: () -> Void
    var body: some View {
        Button(action: action) {
            Text(title)
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(enabled ? .white : Grad.muted)
                .frame(maxWidth: .infinity, minHeight: height)
                .background(enabled ? Grad.blue : Grad.softBlue, in: .rect(cornerRadius: 14))
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(!enabled)
    }
}

extension View {
    /// Beyaz zemin, 1 pt kenarlık, 16 köşe: Figma kart yüzeyi.
    func gradCard(radius: CGFloat = 16, border: Color = Grad.border) -> some View {
        background(.white, in: .rect(cornerRadius: radius))
            .overlay(RoundedRectangle(cornerRadius: radius).strokeBorder(border))
    }
}

/// Figma 46 × 27 anahtar.
struct GradSwitch: View {
    @Binding var isOn: Bool
    var body: some View {
        Button { isOn.toggle() } label: {
            Capsule().fill(isOn ? Grad.blue : Grad.line).frame(width: 46, height: 27)
                .overlay(alignment: isOn ? .trailing : .leading) {
                    Circle().fill(.white).frame(width: 21, height: 21).padding(3)
                }
                .animation(.easeOut(duration: 0.15), value: isOn)
        }
        .buttonStyle(.plain)
        .accessibilityRepresentation { Toggle("", isOn: $isOn) }
    }
}

/// Figma 18 / 23 pt onay kutusu.
struct GradCheckbox: View {
    let checked: Bool
    var size: CGFloat = 18
    var radius: CGFloat = 4
    var border = Grad.border
    var body: some View {
        RoundedRectangle(cornerRadius: radius)
            .fill(checked ? Grad.blue : .white)
            .overlay(RoundedRectangle(cornerRadius: radius).strokeBorder(checked ? Grad.blue : border))
            .overlay {
                if checked {
                    Image(systemName: "checkmark").font(.system(size: size * 0.55, weight: .bold)).foregroundStyle(.white)
                }
            }
            .frame(width: size, height: size)
    }
}

/// Figma metinlerindeki Türkçe ekler: "Karakol’a teslimat", "10.12’de alındı".
enum TurkishSuffix {
    private static let turkish = Locale(identifier: "tr_TR")
    static var enabled: Bool { Locale.current.language.languageCode?.identifier == "tr" }

    static func dative(_ word: String) -> String {
        guard enabled, let vowel = word.lowercased(with: turkish).last(where: { "aıoueiöü".contains($0) }) else { return word }
        let endsWithVowel = word.lowercased(with: turkish).last.map { "aıoueiöü".contains($0) } ?? false
        return word + "’" + (endsWithVowel ? "y" : "") + ("aıou".contains(vowel) ? "a" : "e")
    }

    static func locative(time: String) -> String {
        guard enabled else { return time }
        let parts = time.split(separator: ".").compactMap { Int($0) }
        guard parts.count == 2 else { return time }
        let number = parts[1] == 0 ? parts[0] : parts[1]
        let ones = ["sıfır", "bir", "iki", "üç", "dört", "beş", "altı", "yedi", "sekiz", "dokuz"]
        let tens = ["sıfır", "on", "yirmi", "otuz", "kırk", "elli"]
        let word = number % 10 != 0 ? ones[number % 10] : tens[min(number / 10, 5)]
        let vowel = word.last { "aıoueiöü".contains($0) } ?? "e"
        let hard = word.last.map { "fstkçşhp".contains($0) } ?? false
        return time + "’" + (hard ? "t" : "d") + ("aıou".contains(vowel) ? "a" : "e")
    }
}
