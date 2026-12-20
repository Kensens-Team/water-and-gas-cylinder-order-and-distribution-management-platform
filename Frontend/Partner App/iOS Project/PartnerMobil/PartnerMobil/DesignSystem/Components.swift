import SwiftUI

/// Store name and role line at the top of each tab, then the big page title.
struct ScreenHeader: View {
    let storeName: String
    let role: PartnerRole
    let title: String
    var subtitle: String?

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(storeName)
                .font(.headline)
                .foregroundStyle(Palette.ink)
            Text(role.title)
                .font(.footnote)
                .foregroundStyle(Palette.secondaryText)
            Divider().padding(.vertical, 8)
            Text(title)
                .font(.largeTitle.bold())
                .foregroundStyle(Palette.ink)
                .accessibilityAddTraits(.isHeader)
            if let subtitle {
                Text(subtitle)
                    .font(.subheadline)
                    .foregroundStyle(Palette.secondaryText)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

struct PageTitle: View {
    let title: String
    var subtitle: String?

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(title)
                .font(.largeTitle.bold())
                .foregroundStyle(Palette.ink)
                .accessibilityAddTraits(.isHeader)
            if let subtitle {
                Text(subtitle).font(.subheadline).foregroundStyle(Palette.secondaryText)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

struct SectionTitle: View {
    let title: String
    var trailing: String?
    var action: (() -> Void)?

    var body: some View {
        HStack {
            Text(title)
                .font(.title3.bold())
                .foregroundStyle(Palette.ink)
                .accessibilityAddTraits(.isHeader)
            Spacer()
            if let trailing {
                if let action {
                    Button(trailing, action: action)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(Palette.primary)
                } else {
                    Text(trailing).font(.subheadline).foregroundStyle(Palette.secondaryText)
                }
            }
        }
    }
}

struct StatusBadge: View {
    let text: String
    let tint: Color

    init(_ status: OrderStatus) {
        text = status.title
        tint = status.tint
    }

    init(text: String, tint: Color) {
        self.text = text
        self.tint = tint
    }

    var body: some View {
        Text(text)
            .font(.caption.weight(.semibold))
            .foregroundStyle(.white)
            .padding(.horizontal, 12)
            .padding(.vertical, 5)
            .background(tint, in: Capsule())
    }
}

struct MetricCard: View {
    let label: String
    let value: String
    var note: String?
    var noteTint: Color = Palette.success

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(label).font(.subheadline).foregroundStyle(Palette.secondaryText)
            Text(value).font(.largeTitle.bold()).foregroundStyle(Palette.ink)
                .minimumScaleFactor(0.6).lineLimit(1)
            if let note {
                Text(note).font(.caption).foregroundStyle(noteTint)
            }
        }
        .card()
        .accessibilityElement(children: .combine)
    }
}

struct CountRow: View {
    let count: Int
    let title: String
    let subtitle: String
    var tint: Color = Palette.warning

    var body: some View {
        HStack(spacing: 12) {
            Text("\(count)")
                .font(.headline)
                .foregroundStyle(.white)
                .frame(width: 32, height: 32)
                .background(tint, in: RoundedRectangle(cornerRadius: 8))
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(.headline).foregroundStyle(Palette.ink)
                Text(subtitle).font(.footnote).foregroundStyle(Palette.secondaryText)
            }
            Spacer()
            Image(systemName: "chevron.right").font(.footnote.weight(.semibold))
                .foregroundStyle(Palette.secondaryText)
        }
        .padding(.vertical, 6)
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }
}

struct InitialsAvatar: View {
    let initials: String
    var body: some View {
        Text(initials)
            .font(.headline)
            .foregroundStyle(Palette.primary)
            .frame(width: 48, height: 48)
            .background(Palette.softBlue, in: RoundedRectangle(cornerRadius: 12))
            .accessibilityHidden(true)
    }
}

struct LabeledField<Content: View>: View {
    let label: String
    @ViewBuilder let content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(label).font(.subheadline.weight(.semibold)).foregroundStyle(Palette.ink)
            content
        }
    }
}

struct InfoRow: View {
    let label: String
    let value: String

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(label).font(.footnote).foregroundStyle(Palette.secondaryText)
            Text(value).font(.body.weight(.semibold)).foregroundStyle(Palette.ink)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityElement(children: .combine)
    }
}

struct ErrorBanner: View {
    let message: String
    var retry: (() -> Void)?

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            Image(systemName: "exclamationmark.triangle.fill").foregroundStyle(Palette.danger)
            Text(message).font(.subheadline).foregroundStyle(Palette.ink)
            Spacer(minLength: 0)
            if let retry {
                Button("Try again", action: retry).font(.subheadline.weight(.semibold))
            }
        }
        .padding(12)
        .background(Palette.danger.opacity(0.08), in: RoundedRectangle(cornerRadius: 12))
    }
}

struct EmptyStateView: View {
    let title: String
    let message: String

    var body: some View {
        VStack(spacing: 6) {
            Text(title).font(.headline).foregroundStyle(Palette.ink)
            Text(message).font(.subheadline).foregroundStyle(Palette.secondaryText)
                .multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 32)
    }
}

/// Map area. The handoff says no maps SDK for now, so this is a placeholder.
struct MapPlaceholder: View {
    let label: String

    var body: some View {
        ZStack(alignment: .bottomLeading) {
            RoundedRectangle(cornerRadius: 16).fill(Palette.muted)
            Image(systemName: "mappin.circle.fill")
                .font(.system(size: 40))
                .foregroundStyle(Palette.danger)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            Text(label)
                .font(.caption)
                .foregroundStyle(Palette.secondaryText)
                .padding(10)
        }
        .frame(height: 140)
        .overlay(RoundedRectangle(cornerRadius: 16).stroke(Palette.border))
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text("Map placeholder"))
    }
}
