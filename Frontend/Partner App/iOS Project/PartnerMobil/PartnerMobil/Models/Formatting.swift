import Foundation

enum Format {
    private static let nicosia = TimeZone(identifier: "Europe/Nicosia") ?? .current

    /// TRY like ₺95, or ₺95.50 when there are kuruş.
    static func money(_ value: Double?) -> String {
        guard let value else { return "–" }
        if value == value.rounded() { return "₺\(Int(value))" }
        return String(format: "₺%.2f", value)
    }

    static func time(_ date: Date?) -> String {
        guard let date else { return "" }
        let formatter = DateFormatter()
        formatter.timeZone = nicosia
        formatter.dateFormat = "HH:mm"
        return formatter.string(from: date)
    }

    static func dateTime(_ date: Date?) -> String {
        guard let date else { return "" }
        let formatter = DateFormatter()
        formatter.timeZone = nicosia
        formatter.dateStyle = .medium
        formatter.timeStyle = .short
        return formatter.string(from: date)
    }

    /// True when the date falls on today's calendar day in Nicosia.
    static func isToday(_ date: Date?) -> Bool {
        guard let date else { return false }
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = nicosia
        return calendar.isDateInToday(date)
    }
}
