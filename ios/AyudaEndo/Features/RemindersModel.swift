import Foundation
import Observation

// "Recordatorios" (S2, S3), from Settings: today's occurrences with their "Hecho" button, the list of reminders and
// the editor. Every rule is shared (`SharedReminderRules.swift`); this layer only holds what the screen shows. The
// name is user content (S5): it is trimmed and its length is checked, and nothing else. Nothing here reaches the
// edge, a log or analytics (S6).

@MainActor
@Observable
final class RemindersModel {
    private(set) var reminders: [ReminderValue] = []
    /// Today's occurrences by time, each with its entry once marked.
    private(set) var todayItems: [ReminderDayItem] = []
    private(set) var loaded = false
    private(set) var failed = false
    /// A save, delete, "Hecho" or undo that did not go through.
    private(set) var actionFailed = false
    /// Notifications are off for the app: reminders are kept and listed, but no alert shows.
    private(set) var notificationsDenied = false
    /// Follows the clock: the screen calls [refreshToday] when it becomes active and when the day changes.
    private(set) var today: LocalDate

    @ObservationIgnored private let repository: any PersonalReminderRepository
    @ObservationIgnored private let log: any ReminderLogRepository
    @ObservationIgnored private let alerts: ReminderAlertScheduler
    @ObservationIgnored private let actions: ReminderActions
    @ObservationIgnored private let permission: any ReminderPermission
    @ObservationIgnored private let clock: any AppClock
    @ObservationIgnored private var todayLog: [ReminderLogValue] = []

    init(dependencies: AppDependencies) {
        repository = dependencies.reminders
        log = dependencies.reminderLog
        alerts = dependencies.reminderAlerts
        actions = dependencies.reminderActions
        permission = dependencies.reminderPermission
        clock = dependencies.clock
        today = dependencies.clock.today()
    }

    /// Re-reads the date; a no-op unless the day changed.
    func refreshToday() {
        let now = clock.today()
        if now != today { today = now }
    }

    /// Observes the reminders and today's log until cancelled. Run it again (`.task(id: today)`) when the day changes.
    func observe() async {
        let day = today.epochDay
        let reminderStream = repository.observeAll()
        let logStream = log.observeEntries(scheduledFrom: day, to: day)
        do {
            try await withThrowingTaskGroup(of: Void.self) { group in
                group.addTask { [weak self] in
                    for try await value in reminderStream { await self?.receive(reminders: value) }
                }
                group.addTask { [weak self] in
                    for try await value in logStream { await self?.receive(log: value) }
                }
                defer { group.cancelAll() }
                while try await group.next() != nil {}
            }
        } catch is CancellationError {
            return
        } catch {
            // Never logged: the error could describe stored content (PRIV-1).
            if Task.isCancelled { return }
            failed = true
            loaded = true
        }
    }

    private func receive(reminders value: [ReminderValue]) {
        reminders = value
        loaded = true
        failed = false
        rebuildToday()
    }

    private func receive(log value: [ReminderLogValue]) {
        todayLog = value
        rebuildToday()
    }

    private func rebuildToday() {
        todayItems = SharedRules.reminderDayItems(reminders, log: todayLog, day: today.epochDay)
    }

    // MARK: "Hecho" and undo (S3)

    func markDone(_ item: ReminderDayItem) async {
        actionFailed = false
        do {
            try await actions.markDone(reminderId: item.occurrence.reminderId, day: item.occurrence.day, minute: item.occurrence.minute)
        } catch {
            actionFailed = !(error is CancellationError)
        }
    }

    /// True while today is the entry's scheduled day.
    func canUndo(_ item: ReminderDayItem) -> Bool {
        guard let entry = item.entry else { return false }
        return SharedRules.canUndoReminder(entry, today: clock.today().epochDay)
    }

    func undo(_ item: ReminderDayItem) async {
        guard let entry = item.entry else { return }
        actionFailed = false
        do {
            try await actions.undo(entry)
        } catch {
            actionFailed = !(error is CancellationError)
        }
    }

    // MARK: Editing (S2)

    func newReminder() -> ReminderEditorModel {
        ReminderEditorModel(id: UUID().uuidString, isNew: true, name: "", times: [ReminderEditorModel.defaultTime], days: Set(1...7), alertOffset: .atTime)
    }

    func edit(_ reminder: ReminderValue) -> ReminderEditorModel {
        ReminderEditorModel(id: reminder.id, isNew: false, name: reminder.name, times: reminder.times, days: Set(reminder.days), alertOffset: reminder.alertOffset)
    }

    /// Saves the editor's reminder when it is valid, then refills the notifications. Notification permission is asked
    /// the first time (as the daily reminder does); a refusal keeps the reminder and shows a calm note. True when saved.
    func save(_ editor: ReminderEditorModel) async -> Bool {
        guard let reminder = editor.validated() else { return false }
        actionFailed = false
        do {
            try await repository.save(reminder)
        } catch {
            actionFailed = !(error is CancellationError)
            return false
        }
        notificationsDenied = !(await permission.request())
        await alerts.refill()
        return true
    }

    /// Deletes the reminder and cancels its alerts; its past log entries stay. True when deleted.
    func delete(_ editor: ReminderEditorModel) async -> Bool {
        actionFailed = false
        do {
            try await repository.delete(id: editor.id)
        } catch {
            actionFailed = !(error is CancellationError)
            return false
        }
        await alerts.forget(reminderId: editor.id)
        return true
    }
}

/// The editor of one reminder: a name of at most 60 code points with its counter, one or more times, the seven
/// day toggles and the alert. [validated] applies the shared rules and keeps every error to show.
@MainActor
@Observable
final class ReminderEditorModel: Identifiable {
    /// 09:00, the first time of a new reminder and the start for an added one.
    static let defaultTime = 9 * 60

    let id: String
    let isNew: Bool
    private(set) var name: String
    /// Minutes of the day, in the order the user added them; saved sorted and deduplicated.
    private(set) var times: [Int]
    private(set) var days: Set<Int>
    var alertOffset: AlertOffsetValue
    private(set) var errors: [ReminderErrorValue] = []

    init(id: String, isNew: Bool, name: String, times: [Int], days: Set<Int>, alertOffset: AlertOffsetValue) {
        self.id = id
        self.isNew = isNew
        self.name = name
        self.times = times
        self.days = days
        self.alertOffset = alertOffset
    }

    var nameMaxLength: Int { SharedRules.reminderNameMaxLength }

    /// The shared count: Unicode code points, so an emoji counts once, as on Android.
    var nameLength: Int { SharedRules.reminderNameLength(name) }

    /// An edit that would pass the limit is not applied, so the field never holds more than 60 code points.
    func setName(_ value: String) {
        guard SharedRules.reminderNameLength(value) <= nameMaxLength else { return }
        name = value
        errors.removeAll { $0 == .nameRequired || $0 == .nameTooLong }
    }

    func setTime(at index: Int, minute: Int) {
        guard times.indices.contains(index) else { return }
        times[index] = minute
    }

    /// One hour after the last time (wrapping at midnight), or 09:00 when there is none.
    func addTime() {
        let next = times.last.map { ($0 + 60) % (24 * 60) } ?? Self.defaultTime
        times.append(next)
        errors.removeAll { $0 == .noTimes }
    }

    /// The last time cannot be removed: a reminder needs one.
    var canRemoveTime: Bool { times.count > 1 }

    func removeTime(at index: Int) {
        guard canRemoveTime, times.indices.contains(index) else { return }
        times.remove(at: index)
    }

    func toggleDay(_ day: Int) {
        if days.contains(day) {
            days.remove(day)
        } else {
            days.insert(day)
            errors.removeAll { $0 == .noDays }
        }
    }

    /// The reminder to save, or `nil` with [errors] set to every problem found, in the shared order.
    func validated() -> ReminderValue? {
        let result = SharedRules.validateReminder(id: id, name: name, times: times, days: days.sorted(), alertOffset: alertOffset)
        errors = result.errors
        return result.reminder
    }
}
