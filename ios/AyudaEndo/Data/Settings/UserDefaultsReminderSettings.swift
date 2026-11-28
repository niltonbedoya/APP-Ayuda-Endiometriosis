import Foundation

/// The only preference: the daily reminder toggle. Nothing clinical lives outside the encrypted database.
/// [suiteName] `nil` uses the app's standard domain (production); tests pass their own suite.
struct UserDefaultsReminderSettings: ReminderSettings {
    static let reminderKey = "reminder_enabled"

    let suiteName: String?

    init(suiteName: String? = nil) {
        self.suiteName = suiteName
    }

    // `UserDefaults` is thread-safe; it is looked up per call so this type stays a plain `Sendable` value.
    private var defaults: UserDefaults {
        suiteName.flatMap { UserDefaults(suiteName: $0) } ?? .standard
    }

    func isReminderEnabled() -> Bool {
        defaults.bool(forKey: Self.reminderKey)
    }

    func setReminderEnabled(_ enabled: Bool) {
        defaults.set(enabled, forKey: Self.reminderKey)
    }

    /// Erase step 4: removes the whole preferences domain, not only the known keys.
    func clear() throws {
        guard let domain = suiteName ?? Bundle.main.bundleIdentifier else { return }
        defaults.removePersistentDomain(forName: domain)
    }
}
