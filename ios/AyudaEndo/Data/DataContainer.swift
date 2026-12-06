import Foundation

/// The data layer's object graph (manual DI, like Android's `AppContainer`, ADR-0004). Built once at launch and
/// rebuilt after a complete erase, because the erased database refuses further use. Nothing opens until the
/// first repository call: the passphrase and SQLCipher load lazily.
final class DataContainer: Sendable {
    let location: DatabaseLocation
    let passphrases: PassphraseManager
    let database: EncryptedDatabase
    let checkIns: any CheckInRepository
    let profile: any ProfileRepository
    let consent: any ConsentRepository
    let nutritionPlan: any NutritionPlanRepository
    let installTokens: any InstallTokenStore
    /// The personal reminders and their log (S2, S3): local only, never given to the gateway (S6).
    let reminders: any PersonalReminderRepository
    let reminderLog: any ReminderLogRepository
    /// The quick note of each calendar date (S4): local only, never given to the gateway or the records export.
    let dayNotes: any DayNoteRepository
    let gateway: any AgentGateway
    let reminderSettings: any ReminderSettings
    /// The user's own avatar photo (S8): app-private, never sent, never backed up, erased with the rest.
    let avatar: AvatarFile

    init(
        location: DatabaseLocation = .applicationSupport(),
        keychain: any KeychainStore = SystemKeychain(),
        edgeBaseURL: String? = EdgeConfiguration.baseURL(),
        reminderSettings: any ReminderSettings = UserDefaultsReminderSettings(),
        avatar: AvatarFile = .applicationSupport()
    ) {
        self.location = location
        let passphrases = PassphraseManager(keychain: keychain, databaseExists: { location.databaseExists })
        self.passphrases = passphrases
        let database = EncryptedDatabase(location: location, passphrases: passphrases)
        self.database = database
        checkIns = SQLiteCheckInRepository(database: database)
        profile = SQLiteProfileRepository(database: database)
        let consents = SQLiteConsentRepository(database: database)
        consent = consents
        nutritionPlan = SQLiteNutritionPlanRepository(database: database)
        let tokens = SQLiteInstallTokenStore(database: database)
        installTokens = tokens
        reminders = SQLiteReminderRepository(database: database)
        reminderLog = SQLiteReminderLogRepository(database: database)
        dayNotes = SQLiteDayNoteRepository(database: database)
        // The gateway re-reads the consent before every exchange: without the current version nothing is sent.
        gateway = HttpAgentGateway(baseURL: edgeBaseURL, tokens: tokens, consents: consents)
        self.reminderSettings = reminderSettings
        self.avatar = avatar
    }

    /// The eraser for "Borrar todos mis datos" and "Empezar de nuevo". [checkInReminder] is the daily check-in
    /// notification scheduler and [cancelReminderAlerts] removes every personal reminder notification; the UI layer
    /// owns both.
    func makeEraser(
        checkInReminder: any ReminderScheduler,
        cancelReminderAlerts: @escaping @Sendable () async -> Void
    ) -> DeviceDataEraser {
        let database = self.database
        let location = self.location
        let passphrases = self.passphrases
        let settings = self.reminderSettings
        let avatar = self.avatar
        return DeviceDataEraser(
            cancelReminder: { try await checkInReminder.cancel() },
            cancelReminderAlerts: cancelReminderAlerts,
            clearDatabase: { try await database.clearAndClose() },
            deleteDatabaseFiles: { try location.deleteFiles() },
            wipePassphrase: { try passphrases.wipe() },
            deleteCachedFiles: { try ExportFiles.temporary.deleteAll() },
            deleteAvatar: { try avatar.delete() },
            clearPreferences: { try settings.clear() }
        )
    }
}
