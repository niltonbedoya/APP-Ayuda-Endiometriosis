import Foundation

// Swift value types for what the app stores. They mirror `android/.../domain/model/Models.kt`, but stay pure Swift
// (and `Sendable`) so they can cross actor boundaries under Swift 6 strict concurrency; Kotlin classes exported
// by the `Shared` framework are not `Sendable`. `SharedModelBridge.swift` converts them to and from the Kotlin
// types right where the shared rules are called.

/// A calendar date without a time zone, stored as ISO-8601 text (`2026-11-28`), like Android's `LocalDate`.
struct LocalDate: Sendable, Hashable, Comparable, CustomStringConvertible {
    let year: Int
    let month: Int
    let day: Int

    /// Returns `nil` for a date that does not exist (for example 2026-02-30).
    init?(year: Int, month: Int, day: Int) {
        guard (1...12).contains(month), day >= 1, day <= LocalDate.daysIn(month: month, year: year) else { return nil }
        self.year = year
        self.month = month
        self.day = day
    }

    /// Parses strict `yyyy-MM-dd` (four-digit year), the format `LocalDate.toString()` writes on Android.
    init?(iso: String) {
        let parts = iso.split(separator: "-", omittingEmptySubsequences: false)
        guard parts.count == 3, parts[0].count == 4, parts[1].count == 2, parts[2].count == 2,
              parts.allSatisfy({ $0.allSatisfy { $0.isASCII && $0.isNumber } }),
              let y = Int(parts[0]), let m = Int(parts[1]), let d = Int(parts[2]) else { return nil }
        self.init(year: y, month: m, day: d)
    }

    /// Days since 1970-01-01, the unit of the shared cycle engine (`DatedCheckIn.day`, `CycleInput.today`).
    init(epochDay: Int) {
        // civil_from_days (H. Hinnant), exact for the proleptic Gregorian calendar.
        let z = epochDay + 719_468
        let era = (z >= 0 ? z : z - 146_096) / 146_097
        let doe = z - era * 146_097
        let yoe = (doe - doe / 1460 + doe / 36524 - doe / 146_096) / 365
        let doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        let mp = (5 * doy + 2) / 153
        let d = doy - (153 * mp + 2) / 5 + 1
        let m = mp < 10 ? mp + 3 : mp - 9
        self.year = yoe + era * 400 + (m <= 2 ? 1 : 0)
        self.month = m
        self.day = d
    }

    var epochDay: Int {
        // days_from_civil (H. Hinnant).
        let y = month <= 2 ? year - 1 : year
        let era = (y >= 0 ? y : y - 399) / 400
        let yoe = y - era * 400
        let doy = (153 * (month + (month > 2 ? -3 : 9)) + 2) / 5 + day - 1
        let doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146_097 + doe - 719_468
    }

    var iso: String {
        String(format: "%04d-%02d-%02d", year, month, day)
    }

    var description: String { iso }

    func adding(days: Int) -> LocalDate { LocalDate(epochDay: epochDay + days) }

    /// The local date of [now] in [calendar] (the user's current calendar and time zone by default).
    static func today(calendar: Calendar = .current, now: Date = Date()) -> LocalDate {
        let parts = calendar.dateComponents([.year, .month, .day], from: now)
        // A Gregorian calendar always yields valid components; fall back to the epoch only to stay total.
        return LocalDate(year: parts.year ?? 1970, month: parts.month ?? 1, day: parts.day ?? 1) ?? LocalDate(epochDay: 0)
    }

    static func < (lhs: LocalDate, rhs: LocalDate) -> Bool { lhs.epochDay < rhs.epochDay }

    private static func daysIn(month: Int, year: Int) -> Int {
        switch month {
        case 2: return (year % 4 == 0 && year % 100 != 0) || year % 400 == 0 ? 29 : 28
        case 4, 6, 9, 11: return 30
        default: return 31
        }
    }
}

// Stable wire names: the raw values equal the Kotlin enum entry names stored by Android (ADR-0004).

enum PainOnsetValue: String, Sendable, CaseIterable {
    case sudden = "SUDDEN"
    case gradual = "GRADUAL"
}

enum BleedingLevelValue: String, Sendable, CaseIterable {
    case none = "NONE"
    case spotting = "SPOTTING"
    case light = "LIGHT"
    case moderate = "MODERATE"
    case heavy = "HEAVY"
    case veryHeavy = "VERY_HEAVY"
}

enum SymptomValue: String, Sendable, CaseIterable {
    case fever = "FEVER"
    case syncope = "SYNCOPE"
    case peritonealSigns = "PERITONEAL_SIGNS"
}

enum TrafficLightValue: String, Sendable, CaseIterable {
    case red = "RED"
    case yellow = "YELLOW"
    case green = "GREEN"
}

enum SafetyStatusValue: String, Sendable, CaseIterable {
    case safe = "SAFE"
    case emergencyRedirect = "EMERGENCY_REDIRECT"
}

enum EmergencyReasonValue: String, Sendable, CaseIterable {
    case suddenSeverePain = "SUDDEN_SEVERE_PAIN"
    case abnormalHeavyBleeding = "ABNORMAL_HEAVY_BLEEDING"
    case peritonealSigns = "PERITONEAL_SIGNS"
    case syncope = "SYNCOPE"
    case fever = "FEVER"
}

/// The answers of one daily check-in, as the shared `CheckIn` (rules-v1 §1).
struct CheckInValues: Sendable, Equatable {
    var painScore: Int
    var painOnset: PainOnsetValue?
    var energy: Int
    var bloating: Int
    var bleedingLevel: BleedingLevelValue
    var symptoms: Set<SymptomValue>

    /// Mirrors `CheckIn.PAIN_RANGE`, `ENERGY_RANGE` and `BLOATING_RANGE`. A Kotlin `require` failure would
    /// terminate the app, so `SharedModelBridge` checks these before it builds a Kotlin `CheckIn`.
    static let painRange: ClosedRange<Int> = 0...10
    static let energyRange: ClosedRange<Int> = 1...5
    static let bloatingRange: ClosedRange<Int> = 0...3

    var isWithinRanges: Bool {
        Self.painRange.contains(painScore) && Self.energyRange.contains(energy) && Self.bloatingRange.contains(bloating)
    }
}

/// One stored check-in per local date, with the deterministic results computed when it was saved.
struct DailyCheckIn: Sendable, Equatable {
    var date: LocalDate
    var checkIn: CheckInValues
    var note: String?
    var trafficLight: TrafficLightValue
    var safetyStatus: SafetyStatusValue
    var emergencyReasons: [EmergencyReasonValue]
}

/// Conditions that require extra disclaimers (shared `RiskProfile`).
struct RiskFlags: Sendable, Equatable {
    var pregnant: Bool = false
    var breastfeeding: Bool = false
    var anticoagulants: Bool = false
}

/// Cycle data and risk flags entered during onboarding or in Settings.
struct UserProfile: Sendable, Equatable {
    var lastPeriodStart: LocalDate
    var cycleLength: Int
    var periodLength: Int
    var risk: RiskFlags

    static let cycleLengthRange: ClosedRange<Int> = 21...45
    static let periodLengthRange: ClosedRange<Int> = 2...10
    static let defaultCycleLength = 28
    static let defaultPeriodLength = 5
}

/// The consent text version the user accepted, and when.
struct ConsentRecord: Sendable, Equatable {
    var version: Int
    /// Stored with millisecond precision (`accepted_at_epoch_ms`), like Android.
    var acceptedAt: Date

    init(version: Int, acceptedAt: Date) {
        self.version = version
        // Round to whole milliseconds so a saved record equals the one read back.
        self.acceptedAt = Date(timeIntervalSince1970: (acceptedAt.timeIntervalSince1970 * 1000).rounded() / 1000)
    }

    var acceptedAtEpochMs: Int64 { Int64((acceptedAt.timeIntervalSince1970 * 1000).rounded()) }
}

/// A saved medical report (P9-S3, ADR-0008): the text recognized on the device, the title and date the user
/// confirmed, and when it was saved. The photo itself is never kept, and the text is never interpreted.
struct MedicalReport: Sendable, Equatable, Identifiable {
    /// A random UUID string (`medical_report.id`, like Android).
    let id: String
    var title: String
    var reportDate: LocalDate
    var recognizedText: String
    /// Milliseconds since 1970 (`created_at`, like Android).
    var createdAtEpochMs: Int64
}

/// One line from the on-device text recognizer (Vision), confidence 0...1. Mirrors the shared `RecognizedLine`.
struct RecognizedTextLine: Sendable, Equatable {
    var text: String
    var confidence: Double
}
