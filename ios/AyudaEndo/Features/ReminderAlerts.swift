import Foundation
import UserNotifications

// The personal reminder notifications (S3). iOS keeps at most 64 pending local notifications per app, so the app keeps
// one non-repeating request per upcoming alert moment, the next ones from the shared `nextAlerts`, and refills them when
// it becomes active, after a save or a delete, after a reminder notification is shown or acted on, and when the time
// zone or the clock changes. Scheduled notifications survive a reboot (the system keeps them). Every request has the
// `reminder.` prefix, so the daily check-in reminder (`daily_check_in_reminder`) is never touched, and a slot is always
// left for it. Moments are wall-clock time: a trigger is built without a time zone and fires at that local time.

enum ReminderNotifications {
    static let identifierPrefix = "reminder."
    static let categoryIdentifier = "reminder.occurrence"
    /// "Hecho": writes the log entry without opening the app (the device must be unlocked).
    static let doneActionIdentifier = "reminder.done"

    static let reminderIdKey = "reminder_id"
    static let dayKey = "scheduled_day"
    static let minuteKey = "scheduled_minute"

    static func identifier(forKey key: String) -> String { identifierPrefix + key }

    static func isReminder(_ identifier: String) -> Bool { identifier.hasPrefix(identifierPrefix) }

    /// The identifiers of [reminderId]'s notifications among [identifiers] (keys are `<id>:<day>:<minute>`).
    static func identifiers(ofReminder reminderId: String, in identifiers: [String]) -> [String] {
        let prefix = identifierPrefix + reminderId + ":"
        return identifiers.filter { $0.hasPrefix(prefix) }
    }

    /// The category with its "Hecho" action. It is registered at launch, before any notification can be acted on.
    static func registerCategory() {
        let done = UNNotificationAction(
            identifier: doneActionIdentifier,
            title: L10n.string(.reminders_notification_done),
            options: [.authenticationRequired]
        )
        let category = UNNotificationCategory(identifier: categoryIdentifier, actions: [done], intentIdentifiers: [], options: [])
        UNUserNotificationCenter.current().setNotificationCategories([category])
    }
}

/// One notification to schedule: the alert moment of one occurrence, titled with the reminder's name.
struct ReminderAlertRequest: Sendable, Equatable {
    let identifier: String
    let title: String
    let body: String
    /// The alert's local wall-clock moment, without a time zone.
    let fireAt: DateComponents
    let reminderId: String
    let day: Int
    let minute: Int
}

/// What an acted-on reminder notification carries: its occurrence.
struct ReminderNotificationPayload: Sendable, Equatable {
    let reminderId: String
    let day: Int
    let minute: Int

    init(reminderId: String, day: Int, minute: Int) {
        self.reminderId = reminderId
        self.day = day
        self.minute = minute
    }

    /// `nil` for any notification that is not a personal reminder occurrence.
    init?(identifier: String, userInfo: [AnyHashable: Any]) {
        guard ReminderNotifications.isReminder(identifier),
              let reminderId = userInfo[ReminderNotifications.reminderIdKey] as? String,
              let day = userInfo[ReminderNotifications.dayKey] as? Int,
              let minute = userInfo[ReminderNotifications.minuteKey] as? Int else { return nil }
        self.init(reminderId: reminderId, day: day, minute: minute)
    }
}

/// The slice of `UNUserNotificationCenter` the personal reminders use, so tests run on a fake.
protocol ReminderNotificationCenter: Sendable {
    func pendingIdentifiers() async -> [String]
    func deliveredIdentifiers() async -> [String]
    func add(_ request: ReminderAlertRequest) async throws
    func removePending(_ identifiers: [String]) async
    func removeDelivered(_ identifiers: [String]) async
}

struct SystemReminderNotificationCenter: ReminderNotificationCenter {
    func pendingIdentifiers() async -> [String] {
        await UNUserNotificationCenter.current().pendingNotificationRequests().map(\.identifier)
    }

    func deliveredIdentifiers() async -> [String] {
        await UNUserNotificationCenter.current().deliveredNotifications().map(\.request.identifier)
    }

    func add(_ request: ReminderAlertRequest) async throws {
        let content = UNMutableNotificationContent()
        content.title = request.title
        content.body = request.body
        content.sound = .default
        content.categoryIdentifier = ReminderNotifications.categoryIdentifier
        content.threadIdentifier = ReminderNotifications.categoryIdentifier
        content.userInfo = [
            ReminderNotifications.reminderIdKey: request.reminderId,
            ReminderNotifications.dayKey: request.day,
            ReminderNotifications.minuteKey: request.minute,
        ]
        let trigger = UNCalendarNotificationTrigger(dateMatching: request.fireAt, repeats: false)
        try await UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: request.identifier, content: content, trigger: trigger))
    }

    func removePending(_ identifiers: [String]) async {
        guard !identifiers.isEmpty else { return }
        UNUserNotificationCenter.current().removePendingNotificationRequests(withIdentifiers: identifiers)
    }

    func removeDelivered(_ identifiers: [String]) async {
        guard !identifiers.isEmpty else { return }
        UNUserNotificationCenter.current().removeDeliveredNotifications(withIdentifiers: identifiers)
    }
}

/// Keeps the pending reminder notifications in step with the stored reminders. Calls run one after another, so a
/// refill never interleaves with another refill, a delete or the erase.
@MainActor
final class ReminderAlertScheduler {
    private let reminders: any PersonalReminderRepository
    private let center: any ReminderNotificationCenter
    private let clock: any AppClock
    private var chain: Task<Void, Never>?

    init(reminders: any PersonalReminderRepository, center: any ReminderNotificationCenter, clock: any AppClock) {
        self.reminders = reminders
        self.center = center
        self.clock = clock
    }

    /// Replaces every pending reminder request with the next alerts. At most 64 requests stay pending for the whole
    /// app, one slot is always left for the check-in reminder, and requests without the prefix are never touched.
    /// A storage that cannot be read keeps what is pending.
    func refill() async {
        await serially { [self] in
            let stored: [ReminderValue]
            do {
                stored = try await reminders.all()
            } catch {
                return
            }
            let pending = await center.pendingIdentifiers()
            let others = pending.filter { !ReminderNotifications.isReminder($0) }.count
            let limit = max(0, SharedRules.reminderPendingLimit - max(others, 1))
            let next = SharedRules.nextReminderAlerts(stored, after: LocalMoment.of(clock.now()), limit: limit)
            await center.removePending(pending.filter(ReminderNotifications.isReminder))
            for occurrence in next {
                // One failed request (never expected) leaves the others scheduled; the next refill tries again.
                try? await center.add(Self.request(for: occurrence))
            }
        }
    }

    /// A deleted reminder: its pending and delivered notifications go at once, then the set is refilled.
    func forget(reminderId: String) async {
        await serially { [self] in
            let pending = await center.pendingIdentifiers()
            await center.removePending(ReminderNotifications.identifiers(ofReminder: reminderId, in: pending))
            let delivered = await center.deliveredIdentifiers()
            await center.removeDelivered(ReminderNotifications.identifiers(ofReminder: reminderId, in: delivered))
        }
        await refill()
    }

    /// An occurrence marked done in the app: its notification leaves the notification centre.
    func removeDelivered(key: String) async {
        await serially { [self] in
            await center.removeDelivered([ReminderNotifications.identifier(forKey: key)])
        }
    }

    /// Erase (S6): every pending and delivered reminder notification, never the check-in reminder.
    func cancelAll() async {
        await serially { [self] in
            await center.removePending(await center.pendingIdentifiers().filter(ReminderNotifications.isReminder))
            await center.removeDelivered(await center.deliveredIdentifiers().filter(ReminderNotifications.isReminder))
        }
    }

    /// The notification of [occurrence]: the name as title, its scheduled time as body, at the alert moment.
    static func request(for occurrence: ReminderOccurrenceValue) -> ReminderAlertRequest {
        ReminderAlertRequest(
            identifier: ReminderNotifications.identifier(forKey: occurrence.key),
            title: occurrence.name,
            body: L10n.format(.reminders_notification_body, SharedRules.reminderTimeLabel(occurrence.minute)),
            fireAt: LocalMoment(day: occurrence.alertDay, minute: occurrence.alertMinute).components,
            reminderId: occurrence.reminderId,
            day: occurrence.day,
            minute: occurrence.minute
        )
    }

    private func serially(_ work: @escaping @MainActor @Sendable () async -> Void) async {
        let previous = chain
        let next = Task { @MainActor in
            await previous?.value
            await work()
        }
        chain = next
        await next.value
    }
}

/// "Hecho" (S3), from the notification and from the "Hoy" list, and its same-day undo.
@MainActor
struct ReminderActions {
    let reminders: any PersonalReminderRepository
    let log: any ReminderLogRepository
    let alerts: ReminderAlertScheduler
    let clock: any AppClock

    /// Writes one entry for the occurrence, with the reminder's name now and the time it was marked. Marking it again
    /// keeps the first entry. False when nothing was written: a deleted reminder, a bad minute, or already marked.
    @discardableResult
    func markDone(reminderId: String, day: Int, minute: Int) async throws -> Bool {
        guard (0..<1440).contains(minute), let reminder = try await reminders.get(id: reminderId) else { return false }
        let entry = SharedRules.reminderLogEntry(reminderId: reminder.id, name: reminder.name, day: day, minute: minute, marked: LocalMoment.of(clock.now()))
        let written = try await log.mark(entry)
        await alerts.removeDelivered(key: entry.key)
        return written
    }

    /// Removes [entry] only while today is its scheduled day. False when undo is no longer allowed.
    @discardableResult
    func undo(_ entry: ReminderLogValue) async throws -> Bool {
        let today = clock.today().epochDay
        guard SharedRules.canUndoReminder(entry, today: today) else { return false }
        try await log.undo(key: entry.key, today: today)
        return true
    }
}
