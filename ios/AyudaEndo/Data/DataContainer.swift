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
    let medicalReports: any MedicalReportRepository
    let installTokens: any InstallTokenStore
    let gateway: any AgentGateway
    let reminderSettings: any ReminderSettings

    init(
        location: DatabaseLocation = .applicationSupport(),
        keychain: any KeychainStore = SystemKeychain(),
        edgeBaseURL: String? = EdgeConfiguration.baseURL(),
        reminderSettings: any ReminderSettings = UserDefaultsReminderSettings()
    ) {
        self.location = location
        let passphrases = PassphraseManager(keychain: keychain, databaseExists: { location.databaseExists })
        self.passphrases = passphrases
        let database = EncryptedDatabase(location: location, passphrases: passphrases)
        self.database = database
        checkIns = SQLiteCheckInRepository(database: database)
        profile = SQLiteProfileRepository(database: database)
        consent = SQLiteConsentRepository(database: database)
        nutritionPlan = SQLiteNutritionPlanRepository(database: database)
        medicalReports = SQLiteMedicalReportRepository(database: database)
        let tokens = SQLiteInstallTokenStore(database: database)
        installTokens = tokens
        gateway = HttpAgentGateway(baseURL: edgeBaseURL, tokens: tokens)
        self.reminderSettings = reminderSettings
    }

    /// The eraser for "Borrar todos mis datos" and "Empezar de nuevo". [reminders] is the notification
    /// scheduler, which the UI layer owns.
    func makeEraser(reminders: any ReminderScheduler) -> DeviceDataEraser {
        let database = self.database
        let location = self.location
        let passphrases = self.passphrases
        let settings = self.reminderSettings
        return DeviceDataEraser(
            cancelReminder: { try await reminders.cancel() },
            clearDatabase: { try await database.clearAndClose() },
            deleteDatabaseFiles: { try location.deleteFiles() },
            wipePassphrase: { try passphrases.wipe() },
            deleteCachedFiles: { try ReportPdfFiles.temporary.deleteAll() },
            clearPreferences: { try settings.clear() }
        )
    }
}
