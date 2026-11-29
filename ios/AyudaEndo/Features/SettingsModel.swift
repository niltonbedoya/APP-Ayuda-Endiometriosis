import Foundation
import Observation

/// "Ajustes" (Android `SettingsViewModel` + `SettingsRoute`): profile summary, privacy and consent, the export, the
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
    /// Toggles run one after another, so the last one the user made always wins (an "off" made while the
    /// permission prompt of an "on" is still open is applied after it).
    @ObservationIgnored private var reminderChain: Task<Void, Never>?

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
        await queueReminder(enabled).value
    }

    /// Queues the toggle behind the earlier ones, synchronously, so the order is the order of the taps.
    @discardableResult
    func queueReminder(_ enabled: Bool) -> Task<Void, Never> {
        let previous = reminderChain
        let next = Task { @MainActor in
            await previous?.value
            await self.applyReminder(enabled)
        }
        reminderChain = next
        return next
    }

    private func applyReminder(_ enabled: Bool) async {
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
