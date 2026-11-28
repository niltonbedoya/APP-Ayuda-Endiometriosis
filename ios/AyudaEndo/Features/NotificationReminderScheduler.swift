import Foundation
import UserNotifications

/// The optional daily check-in reminder (Android `WorkManagerReminderScheduler`): one repeating local notification
/// at 20:00. Its copy never mentions health data.
struct NotificationReminderScheduler: ReminderScheduler {
    static let identifier = "daily_check_in_reminder"
    static let hour = 20
    static let minute = 0

    func schedule() async throws {
        let content = UNMutableNotificationContent()
        content.title = L10n.string(.reminder_title)
        content.body = L10n.string(.reminder_text)
        content.sound = .default
        var time = DateComponents()
        time.hour = Self.hour
        time.minute = Self.minute
        let trigger = UNCalendarNotificationTrigger(dateMatching: time, repeats: true)
        let request = UNNotificationRequest(identifier: Self.identifier, content: content, trigger: trigger)
        let center = UNUserNotificationCenter.current()
        center.removePendingNotificationRequests(withIdentifiers: [Self.identifier])
        try await center.add(request)
    }

    func cancel() async throws {
        let center = UNUserNotificationCenter.current()
        center.removePendingNotificationRequests(withIdentifiers: [Self.identifier])
        center.removeDeliveredNotifications(withIdentifiers: [Self.identifier])
    }
}

/// Asks for alert permission only when the user turns the reminder on (like Android's POST_NOTIFICATIONS request).
struct NotificationReminderPermission: ReminderPermission {
    func request() async -> Bool {
        let center = UNUserNotificationCenter.current()
        let settings = await center.notificationSettings()
        switch settings.authorizationStatus {
        case .authorized, .provisional, .ephemeral:
            return true
        case .denied:
            return false
        default:
            return (try? await center.requestAuthorization(options: [.alert, .sound])) ?? false
        }
    }
}
