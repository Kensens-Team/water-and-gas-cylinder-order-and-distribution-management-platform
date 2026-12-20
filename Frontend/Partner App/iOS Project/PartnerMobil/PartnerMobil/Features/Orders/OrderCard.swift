import SwiftUI

struct OrderCard: View {
    let order: PartnerOrder
    var courierName: String?

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text("#\(order.orderNumber)").font(.title3.bold()).foregroundStyle(Palette.ink)
                Spacer()
                if order.awaitingOnlinePayment {
                    StatusBadge(text: String(localized: "Awaiting payment"), tint: Palette.secondaryText)
                } else {
                    StatusBadge(order.orderStatus)
                }
            }
            HStack {
                Text("\(order.customerLabel) · \(order.itemsSummary)")
                    .font(.subheadline).foregroundStyle(Palette.ink).lineLimit(2)
                Spacer()
                Image(systemName: "chevron.right").font(.footnote.weight(.semibold))
                    .foregroundStyle(Palette.secondaryText)
            }
            Text(metaLine).font(.footnote).foregroundStyle(Palette.secondaryText)
            if order.orderStatus == .deliveryFailed || order.orderStatus == .cancelled, let reason = order.reasonText {
                Text(reason).font(.footnote.weight(.semibold)).foregroundStyle(Palette.danger)
            }
        }
        .card()
        .accessibilityElement(children: .combine)
    }

    private var metaLine: String {
        var parts = [order.sourceTitle, Format.money(order.total)]
        if let area = order.area, !area.isEmpty { parts.append(area) }
        if let time = Optional(Format.time(order.createdAtUtc)), !time.isEmpty { parts.append(time) }
        if let courierName { parts.append(courierName) }
        return parts.joined(separator: " · ")
    }
}
