import Foundation
import Observation

/// "Ajustes" (Android `SettingsViewModel` + `SettingsRoute`): profile summary, privacy and consent, the guide, the
/// daily reminder and "Borrar todos mis datos".
@MainActor
@Observable
final class SettingsModel {
    private(set) var profile: UserProfile?
    private(set) var reminderEnabled: Bool
    /// Notification permission was refused when the user turned the reminder on.
    private(set) var permissionDenied = false
    let erase: EraseRunner
    let versionName: String

    @ObservationIgnored private let profiles: any ProfileRepository
    @ObservationIgnored private let reminderSettings: any ReminderSettings
    @ObservationIgnored private let reminderScheduler: any ReminderScheduler
    @ObservationIgnored private let permission: any ReminderPermission
    @ObservationIgnored private let onErased: @MainActor @Sendable () -> Void

    init(dependencies: AppDependencies, onErased: @escaping @MainActor @Sendable () -> Void) {
        profiles = dependencies.profiles
        reminderSettings = dependencies.reminderSettings
        reminderScheduler = dependencies.reminderScheduler
        permission = dependencies.reminderPermission
        erase = EraseRunner(eraser: dependencies.eraser)
        versionName = dependencies.versionName
        reminderEnabled = dependencies.reminderSettings.isReminderEnabled()
        self.onErased = onErased
    }

    func observe() async {
        do {
            for try await value in profiles.observe() {
                profile = value
            }
        } catch {
            // The gate reports storage failures.
        }
    }

    /// Asks for notification permission only when the user turns the reminder on.
    func setReminder(_ enabled: Bool) async {
        permissionDenied = false
        if enabled {
            guard await permission.request() else {
                permissionDenied = true
                return
            }
        }
        reminderSettings.setReminderEnabled(enabled)
        reminderEnabled = enabled
        do {
            if enabled { try await reminderScheduler.schedule() } else { try await reminderScheduler.cancel() }
        } catch {
            // The preference is kept; the next toggle schedules again. Not logged.
        }
    }

    /// Call only after the user confirmed.
    func eraseAll() {
        let done = onErased
        erase.start { done() }
    }
}
