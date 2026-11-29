// `@preconcurrency`: Kotlin classes are not `Sendable`. Like `SharedRules.swift`, every function here is `@MainActor` and
// only touches Kotlin objects synchronously; the Swift values it returns are what crosses actors.
@preconcurrency import Shared
import Foundation

// The personal reminder rules (S2-S5) from the shared `com.ayudaendo.shared.reminder` module. This file only converts
// values: validation, the alert schedule, the log and the PDF rows are the Kotlin rules, the same on Android. The
// shared reminder types have no `require`, so building them from any value never traps.

@MainActor
extension SharedRules {
    // MARK: Settings (S2)

    static var reminderNameMaxLength: Int { Int(ReminderRules.shared.NAME_MAX_LENGTH) }

    /// The length the 60-character limit counts: Unicode code points (Swift `unicodeScalars.count`).
    static func reminderNameLength(_ name: String) -> Int { Int(ReminderRules.shared.nameLength(name: name)) }

    /// The reminder to save (trimmed name, sorted and deduplicated times and days), or every error found, in order.
    static func validateReminder(
        id: String,
        name: String,
        times: [Int],
        days: [Int],
        alertOffset: AlertOffsetValue
    ) -> (reminder: ReminderValue?, errors: [ReminderErrorValue]) {
        let result = ReminderRules.shared.validate(
            id: id,
            name: name,
            times: kotlinInts(times),
            days: kotlinInts(days),
            alertOffset: alertOffset.asShared
        )
        return (result.reminder.map(ReminderValue.init), result.errors.compactMap { ReminderErrorValue(rawValue: $0.name) })
    }

    /// `HH:mm`, the form the notification, the day list and the PDF show.
    static func reminderTimeLabel(_ minuteOfDay: Int) -> String {
        ReminderRules.shared.timeLabel(minuteOfDay: clamped(minuteOfDay))
    }

    // MARK: Schedule (S3)

    /// iOS keeps at most this many pending notifications for the whole app.
    static var reminderPendingLimit: Int { Int(ReminderSchedule.shared.IOS_PENDING_LIMIT) }

    /// The next [limit] alerts strictly after [moment], by alert moment, then scheduled moment, then reminder id.
    static func nextReminderAlerts(_ reminders: [ReminderValue], after moment: LocalMoment, limit: Int) -> [ReminderOccurrenceValue] {
        ReminderSchedule.shared.nextAlerts(
            reminders: reminders.map(\.asShared),
            fromEpochDay: clamped(moment.day),
            fromMinute: clamped(moment.minute),
            limit: clamped(limit)
        ).map(ReminderOccurrenceValue.init)
    }

    // MARK: Log (S3)

    static func reminderOccurrenceKey(reminderId: String, day: Int, minute: Int) -> String {
        ReminderLog.shared.occurrenceKey(reminderId: reminderId, epochDay: clamped(day), minuteOfDay: clamped(minute))
    }

    /// The "Hoy" list of [day]: every occurrence by time, each with its entry in [log].
    static func reminderDayItems(_ reminders: [ReminderValue], log: [ReminderLogValue], day: Int) -> [ReminderDayItem] {
        ReminderLog.shared.dayItems(reminders: reminders.map(\.asShared), log: log.map(\.asShared), epochDay: clamped(day)).map { item in
            ReminderDayItem(occurrence: ReminderOccurrenceValue(item.occurrence), entry: item.entry.map(ReminderLogValue.init))
        }
    }

    /// The entry "Hecho" writes for the occurrence of [reminderId] scheduled on [day] at [minute], with [name] as it is
    /// now, marked at [marked].
    static func reminderLogEntry(reminderId: String, name: String, day: Int, minute: Int, marked: LocalMoment) -> ReminderLogValue {
        let occurrence = Occurrence(
            reminderId: reminderId,
            name: name,
            epochDay: clamped(day),
            minuteOfDay: clamped(minute),
            alertEpochDay: clamped(day),
            alertMinuteOfDay: clamped(minute)
        )
        return ReminderLogValue(ReminderLog.shared.entry(occurrence: occurrence, markedEpochDay: clamped(marked.day), markedMinute: clamped(marked.minute)))
    }

    /// True while [today] is the entry's scheduled day.
    static func canUndoReminder(_ entry: ReminderLogValue, today: Int) -> Bool {
        ReminderLog.shared.canUndo(entry: entry.asShared, todayEpochDay: clamped(today))
    }

    // MARK: PDF "Mis recordatorios" (S4)

    /// The neutral column keys, in table order: `date`, `scheduled_time`, `name`, `marked_time`.
    static var reminderExportColumns: [String] { ReminderExportRules.shared.COLUMNS }

    /// The last 90 days, today included.
    static func reminderExportDefaultFrom(today: LocalDate) -> LocalDate {
        LocalDate(epochDay: Int(ReminderExportRules.shared.defaultFrom(today: clamped(today.epochDay))))
    }

    /// The entries scheduled inside [from]...[to], by date, time, name and id, one per occurrence.
    static func reminderExportRows(from: LocalDate, to: LocalDate, entries: [ReminderLogValue]) -> [ReminderLogValue] {
        ReminderExportRules.shared.rows(
            from: clamped(from.epochDay),
            to: clamped(to.epochDay),
            entries: entries.map(\.asShared)
        ).map(ReminderLogValue.init)
    }

    /// One row's cells in [reminderExportColumns] order.
    static func reminderExportCells(_ entry: ReminderLogValue) -> [String] {
        ReminderExportRules.shared.cells(entry: entry.asShared)
    }

    private static func kotlinInts(_ values: [Int]) -> [KotlinInt] {
        values.map { KotlinInt(int: clamped($0)) }
    }
}

// MARK: - Conversions (nonisolated: plain values, out-of-range numbers keep their side instead of trapping)

extension AlertOffsetValue {
    fileprivate var asShared: AlertOffset {
        switch self {
        case .atTime: return AlertOffset.atTime
        case .min5: return AlertOffset.min5
        case .min10: return AlertOffset.min10
        case .min15: return AlertOffset.min15
        case .min30: return AlertOffset.min30
        case .min60: return AlertOffset.min60
        }
    }
}

extension ReminderValue {
    fileprivate init(_ shared: Reminder) {
        self.init(
            id: shared.id,
            name: shared.name,
            times: shared.times.map { $0.intValue },
            days: shared.days.map { $0.intValue },
            alertOffset: AlertOffsetValue(rawValue: shared.alertOffset.name) ?? .atTime
        )
    }

    fileprivate var asShared: Reminder {
        Reminder(
            id: id,
            name: name,
            times: times.map { KotlinInt(int: Int32(clamping: $0)) },
            days: days.map { KotlinInt(int: Int32(clamping: $0)) },
            alertOffset: alertOffset.asShared
        )
    }
}

extension ReminderLogValue {
    fileprivate init(_ shared: ReminderLogEntry) {
        self.init(
            reminderId: shared.reminderId,
            name: shared.name,
            scheduledDay: Int(shared.scheduledEpochDay),
            scheduledMinute: Int(shared.scheduledMinute),
            markedDay: Int(shared.markedEpochDay),
            markedMinute: Int(shared.markedMinute),
            key: shared.key
        )
    }

    fileprivate var asShared: ReminderLogEntry {
        ReminderLogEntry(
            reminderId: reminderId,
            name: name,
            scheduledEpochDay: Int32(clamping: scheduledDay),
            scheduledMinute: Int32(clamping: scheduledMinute),
            markedEpochDay: Int32(clamping: markedDay),
            markedMinute: Int32(clamping: markedMinute)
        )
    }
}

extension ReminderOccurrenceValue {
    fileprivate init(_ shared: Occurrence) {
        self.init(
            reminderId: shared.reminderId,
            name: shared.name,
            day: Int(shared.epochDay),
            minute: Int(shared.minuteOfDay),
            alertDay: Int(shared.alertEpochDay),
            alertMinute: Int(shared.alertMinuteOfDay),
            key: shared.key
        )
    }
}
