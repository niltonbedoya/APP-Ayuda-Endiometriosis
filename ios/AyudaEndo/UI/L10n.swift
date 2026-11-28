import Foundation

/// The one way Swift code reads user-facing copy (P8-S6): es-ES strings from `Localizable.xcstrings`, mirrored key by
/// key from Android's `strings.xml`. Like Android's default resource set, the copy is always Spanish, whatever the
/// device language, so dates and numbers are formatted with the same locale ([locale]).
enum L10n {
    /// Language of the copy (Android `content_locale`).
    static let locale = Locale(identifier: "es_ES")

    // The `es.lproj` bundle when the app has one (the catalog's source language), so the copy never falls back to
    // another language; the main bundle otherwise.
    nonisolated(unsafe) private static let bundle: Bundle = Bundle.main.path(forResource: "es", ofType: "lproj").flatMap(Bundle.init(path:)) ?? .main

    private static let missing = "\u{1}missing\u{1}"

    static func string(_ key: L10nKey) -> String {
        bundle.localizedString(forKey: key.rawValue, value: nil, table: nil)
    }

    /// A string with `%lld` / `%@` arguments, in order. Plural keys select their form from their numeric argument.
    static func format(_ key: L10nKey, _ arguments: CVarArg...) -> String {
        String(format: string(key), locale: locale, arguments: arguments)
    }

    /// A plural key whose only argument is the count (`days_count`, `movement_sets`, …).
    static func plural(_ key: L10nKey, _ count: Int) -> String {
        format(key, count)
    }

    /// True when the compiled catalog has [rawKey] (tests: every Swift and Android key exists).
    static func resolves(rawKey: String) -> Bool {
        bundle.localizedString(forKey: rawKey, value: missing, table: nil) != missing
    }

    // MARK: Dates and numbers, in the copy's locale

    /// The Gregorian calendar of the copy (Monday first), in the device time zone.
    static var calendar: Calendar {
        var calendar = Calendar(identifier: .gregorian)
        calendar.locale = locale
        calendar.timeZone = .current
        return calendar
    }

    static func date(_ day: LocalDate) -> Date {
        calendar.date(from: DateComponents(year: day.year, month: day.month, day: day.day, hour: 12)) ?? Date(timeIntervalSince1970: 0)
    }

    /// "28 de noviembre de 2026".
    static func longDate(_ day: LocalDate) -> String {
        let formatter = DateFormatter()
        formatter.locale = locale
        formatter.calendar = calendar
        formatter.timeZone = calendar.timeZone
        formatter.dateStyle = .long
        formatter.timeStyle = .none
        return formatter.string(from: date(day))
    }

    static func longDate(_ instant: Date) -> String {
        let formatter = DateFormatter()
        formatter.locale = locale
        formatter.dateStyle = .long
        formatter.timeStyle = .none
        return formatter.string(from: instant)
    }

    /// "Noviembre 2026".
    static func monthTitle(year: Int, month: Int) -> String {
        let formatter = DateFormatter()
        formatter.locale = locale
        formatter.calendar = calendar
        formatter.timeZone = calendar.timeZone
        formatter.dateFormat = "LLLL yyyy"
        let day = LocalDate(year: year, month: month, day: 1) ?? LocalDate(epochDay: 0)
        let text = formatter.string(from: date(day))
        return text.prefix(1).uppercased(with: locale) + text.dropFirst()
    }

    /// Narrow weekday names from Monday ("L", "M", "X", …).
    static var narrowWeekdaysFromMonday: [String] {
        let formatter = DateFormatter()
        formatter.locale = locale
        let symbols = formatter.veryShortStandaloneWeekdaySymbols ?? ["D", "L", "M", "X", "J", "V", "S"]
        return Array(symbols[1...]) + [symbols[0]]
    }

    /// "20:00".
    static func shortTime(hour: Int, minute: Int) -> String {
        let formatter = DateFormatter()
        formatter.locale = locale
        formatter.dateStyle = .none
        formatter.timeStyle = .short
        let instant = calendar.date(from: DateComponents(year: 2026, month: 1, day: 1, hour: hour, minute: minute)) ?? Date()
        return formatter.string(from: instant)
    }

    /// "300", "1,5": up to two decimals.
    static func number(_ value: Double) -> String {
        let formatter = NumberFormatter()
        formatter.locale = locale
        formatter.numberStyle = .decimal
        formatter.maximumFractionDigits = 2
        return formatter.string(from: NSNumber(value: value)) ?? String(value)
    }
}
