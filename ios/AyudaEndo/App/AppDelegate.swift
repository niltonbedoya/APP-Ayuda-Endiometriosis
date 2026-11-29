import UIKit
import UserNotifications

/// Owns the app model, so a reminder's "Hecho" acted on while the app is not running reaches the data stack before
/// any window exists. It is the notification centre's delegate from launch, registers the "Hecho" category, and
/// refills the personal reminder notifications when the app becomes active and when the time zone or the clock
/// changes (S3). Unit tests run inside this app: then nothing is built.
@MainActor
final class AppDelegate: NSObject, UIApplicationDelegate {
    let model: AppModel?
    private let notifications = ReminderNotificationHandler()
    private var observers: [NSObjectProtocol] = []

    override init() {
        model = AyudaEndoApp.runningTests ? nil : AppModel()
        super.init()
    }

    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil
    ) -> Bool {
        guard let model else { return true }
        notifications.model = model
        UNUserNotificationCenter.current().delegate = notifications
        ReminderNotifications.registerCategory()
        let names: [Notification.Name] = [
            UIApplication.didBecomeActiveNotification,
            UIApplication.significantTimeChangeNotification,
            .NSSystemTimeZoneDidChange,
        ]
        for name in names {
            observers.append(NotificationCenter.default.addObserver(forName: name, object: nil, queue: .main) { _ in
                MainActor.assumeIsolated { model.refillReminders() }
            })
        }
        model.refillReminders()
        return true
    }
}

/// The notification centre's delegate. A reminder notification shows while the app is open and refills the pending
/// set; "Hecho" writes the log entry; a tap opens "Recordatorios". The check-in reminder keeps its behaviour: it is
/// not shown while the app is open, and a tap only opens the app.
@MainActor
final class ReminderNotificationHandler: NSObject, UNUserNotificationCenterDelegate {
    weak var model: AppModel?

    nonisolated func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        willPresent notification: UNNotification
    ) async -> UNNotificationPresentationOptions {
        guard ReminderNotifications.isReminder(notification.request.identifier) else { return [] }
        await delivered()
        return [.banner, .list, .sound]
    }

    nonisolated func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse) async {
        let request = response.notification.request
        guard let payload = ReminderNotificationPayload(identifier: request.identifier, userInfo: request.content.userInfo) else { return }
        await received(action: response.actionIdentifier, payload: payload)
    }

    private func delivered() {
        model?.refillReminders()
    }

    private func received(action: String, payload: ReminderNotificationPayload) async {
        guard let model else { return }
        switch action {
        case ReminderNotifications.doneActionIdentifier:
            await model.reminderDone(payload)
        case UNNotificationDefaultActionIdentifier:
            model.openReminders()
        default:
            break
        }
        model.refillReminders()
    }
}
