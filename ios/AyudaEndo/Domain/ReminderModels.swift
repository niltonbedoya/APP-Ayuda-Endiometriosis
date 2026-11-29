import Foundation

// Personal reminders (S2-S6, `openspec/changes/personal-reminders`), as Swift values that can cross actors (Kotlin
// objects are not `Sendable`). Every rule lives in the shared `com.ayudaendo.shared.reminder` module and is reached
// through `SharedRules`; these types only carry values. All moments are local wall-clock time: a day is an epoch day
// (1970-01-01 = 0), a time is a minute of the day (0..1439) and a weekday is ISO (1 = Monday .. 7 = Sunday).
// Reminders and their log live only on the device (PRIV-1): they never reach the edge or "Exportar mis registros".

/// When a reminder's alert fires. Raw value = the Kotlin `AlertOffset` entry name, as stored.
enum AlertOffsetValue: String, Sendable, CaseIterable, Identifiable {
    case atTime = "AT_TIME"
    case min5 = "MIN_5"
    case min10 = "MIN_10"
    case min15 = "MIN_15"
    case min30 = "MIN_30"
    case min60 = "MIN_60"

    var id: String { rawValue }
}

/// Why a reminder cannot be saved, in the shared order. Raw value = the Kotlin `ReminderError` entry name.
enum ReminderErrorValue: String, Sendable, CaseIterable {
    case nameRequired = "NAME_REQUIRED"
    case nameTooLong = "NAME_TOO_LONG"
    case noTimes = "NO_TIMES"
    case timeOutOfRange = "TIME_OUT_OF_RANGE"
    case noDays = "NO_DAYS"
    case dayOutOfRange = "DAY_OUT_OF_RANGE"
}

/// A personal reminder (S2): the name the user typed, its times, its weekdays and its alert. A saved one comes from
/// the shared validation, so its name is trimmed and its times and days are deduplicated and ascending.
struct ReminderValue: Sendable, Equatable, Identifiable {
    let id: String
    let name: String
    let times: [Int]
    let days: [Int]
    let alertOffset: AlertOffsetValue
}

/// What "Hecho" recorded (S3): the name at that moment, the scheduled day and minute, and when it was marked.
struct ReminderLogValue: Sendable, Equatable {
    let reminderId: String
    let name: String
    let scheduledDay: Int
    let scheduledMinute: Int
    let markedDay: Int
    let markedMinute: Int
    /// `<reminderId>:<epochDay>:<minuteOfDay>` (shared `ReminderLog.occurrenceKey`); unique in the stored log.
    let key: String
}

/// One scheduled occurrence of a reminder and the moment its alert fires (the day before when the offset crosses
/// midnight).
struct ReminderOccurrenceValue: Sendable, Hashable, Identifiable {
    let reminderId: String
    let name: String
    let day: Int
    let minute: Int
    let alertDay: Int
    let alertMinute: Int
    /// The shared occurrence key, the same as its log entry's.
    let key: String

    var id: String { key }
}

/// One row of the "Hoy" list: an occurrence and its log entry, `nil` until the user taps "Hecho".
struct ReminderDayItem: Sendable, Equatable, Identifiable {
    let occurrence: ReminderOccurrenceValue
    let entry: ReminderLogValue?

    var id: String { occurrence.key }
    var done: Bool { entry != nil }
}

/// A local wall-clock moment: an epoch day and a minute of the day, in the device calendar and time zone.
struct LocalMoment: Sendable, Equatable {
    let day: Int
    let minute: Int

    static func of(_ instant: Date, calendar: Calendar = .current) -> LocalMoment {
        let parts = calendar.dateComponents([.year, .month, .day, .hour, .minute], from: instant)
        let date = LocalDate(year: parts.year ?? 1970, month: parts.month ?? 1, day: parts.day ?? 1) ?? LocalDate(epochDay: 0)
        return LocalMoment(day: date.epochDay, minute: (parts.hour ?? 0) * 60 + (parts.minute ?? 0))
    }

    /// Year, month, day, hour and minute, without a time zone: a calendar trigger built on them fires at this wall-clock
    /// time in whatever zone the device is in.
    var components: DateComponents {
        let date = LocalDate(epochDay: day)
        return DateComponents(year: date.year, month: date.month, day: date.day, hour: minute / 60, minute: minute % 60)
    }
}
