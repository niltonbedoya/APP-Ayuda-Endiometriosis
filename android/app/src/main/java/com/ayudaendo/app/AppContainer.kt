package com.ayudaendo.app

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import com.ayudaendo.app.data.DeviceDataEraser
import com.ayudaendo.app.data.avatar.FileAvatarStore
import com.ayudaendo.app.data.crypto.KeystoreKeyWrapper
import com.ayudaendo.app.data.crypto.PassphraseManager
import com.ayudaendo.app.data.db.AppDatabase
import com.ayudaendo.app.data.db.RoomCheckInRepository
import com.ayudaendo.app.data.db.RoomConsentRepository
import com.ayudaendo.app.data.db.RoomDayNoteRepository
import com.ayudaendo.app.data.db.RoomInstallTokenStore
import com.ayudaendo.app.data.db.RoomNutritionPlanRepository
import com.ayudaendo.app.data.db.RoomPersonalReminderRepository
import com.ayudaendo.app.data.db.RoomProfileRepository
import com.ayudaendo.app.data.db.RoomReminderLogRepository
import com.ayudaendo.app.data.db.clearAndClose
import com.ayudaendo.app.data.export.CacheRecordExporter
import com.ayudaendo.app.data.export.CacheReminderLogExporter
import com.ayudaendo.app.data.export.ExportFiles
import com.ayudaendo.app.data.network.HttpAgentGateway
import com.ayudaendo.app.data.reminder.AlarmManagerReminderAlarms
import com.ayudaendo.app.data.reminder.WorkManagerReminderScheduler
import com.ayudaendo.app.data.settings.DataStoreReminderSettings
import com.ayudaendo.app.domain.port.AgentGateway
import com.ayudaendo.app.domain.port.CheckInRepository
import com.ayudaendo.app.domain.port.ConsentRepository
import com.ayudaendo.app.domain.port.DayNoteRepository
import com.ayudaendo.app.domain.port.AvatarStore
import com.ayudaendo.app.domain.port.LocalDataEraser
import com.ayudaendo.app.domain.port.NutritionPlanRepository
import com.ayudaendo.app.domain.port.PersonalReminderRepository
import com.ayudaendo.app.domain.port.ProfileRepository
import com.ayudaendo.app.domain.port.RecordExporter
import com.ayudaendo.app.domain.port.ReminderAlarms
import com.ayudaendo.app.domain.port.ReminderLogExporter
import com.ayudaendo.app.domain.port.ReminderLogRepository
import com.ayudaendo.app.domain.port.ReminderScheduler
import com.ayudaendo.app.domain.port.ReminderSettings
import kotlinx.coroutines.sync.Mutex
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.security.SecureRandom
import java.time.Clock

/** Manual dependency injection (ADR-0004): every screen gets its collaborators from here. */
interface AppContainer {
    val clock: Clock
    val checkIns: CheckInRepository
    val profiles: ProfileRepository
    val consents: ConsentRepository
    val reminderSettings: ReminderSettings
    val reminderScheduler: ReminderScheduler
    val dataEraser: LocalDataEraser

    /** The user's own avatar photo (S8): app-private, never sent, never backed up, erased with the rest. */
    val avatarStore: AvatarStore
    val nutritionPlans: NutritionPlanRepository

    /** One lock for every read-modify-write of the active plan (accept and grocery ticks), shared by all screens. */
    val nutritionPlanLock: Mutex
    val agentGateway: AgentGateway

    /** Writes "Exportar mis registros" (R4) to a temporary cache file for the share sheet. */
    val recordExporter: RecordExporter

    /** The personal reminders (S2) and what was marked "Hecho" (S3), in the encrypted database only (S6). */
    val reminders: PersonalReminderRepository
    val reminderLog: ReminderLogRepository

    /** One pending system alarm per personal reminder, for its next alert (S3). */
    val reminderAlarms: ReminderAlarms
    val reminderExporter: ReminderLogExporter

    /** The quick note of each calendar date (S4), in the encrypted database only (PRIV-1): never sent, never exported. */
    val dayNotes: DayNoteRepository
}

/** The application that holds the [AppContainer]; broadcast receivers reach their collaborators through it. */
interface AppContainerOwner {
    val container: AppContainer
}

private val Context.settingsStore by preferencesDataStore(name = "marea_settings")

/**
 * Production graph. The database (and SQLCipher's native library) is opened lazily on first use,
 * never on application start. After [dataEraser] runs, the process-wide container is replaced
 * (see [MareaApplication.resetContainer]) so a fresh database and passphrase are created.
 */
class DefaultAppContainer(private val context: Context) : AppContainer {
    override val clock: Clock = Clock.systemDefaultZone()

    private val passphrases by lazy {
        PassphraseManager(
            file = context.noBackupFilesDir.resolve(PASSPHRASE_FILE),
            keyWrapper = KeystoreKeyWrapper(),
            randomBytes = { size -> ByteArray(size).also(SecureRandom()::nextBytes) },
        )
    }

    /** Throws [com.ayudaendo.app.domain.port.StorageLockedException] when the passphrase can no longer be unwrapped. */
    private val database: AppDatabase by lazy {
        System.loadLibrary("sqlcipher")
        // The factory keeps the passphrase in memory to re-open the database; it is never written in clear.
        AppDatabase.create(context, AppDatabase.NAME, SupportOpenHelperFactory(passphrases.getOrCreate()))
    }

    override val checkIns: CheckInRepository by lazy { RoomCheckInRepository(database.checkInDao()) }
    override val profiles: ProfileRepository by lazy { RoomProfileRepository(database.profileDao()) }
    override val consents: ConsentRepository by lazy { RoomConsentRepository(database.consentDao()) }
    override val reminderSettings: ReminderSettings by lazy { DataStoreReminderSettings(context.settingsStore) }
    override val reminderScheduler: ReminderScheduler by lazy { WorkManagerReminderScheduler(context, clock) }
    override val nutritionPlans: NutritionPlanRepository by lazy { RoomNutritionPlanRepository(database.nutritionPlanDao()) }
    override val nutritionPlanLock: Mutex = Mutex()

    /**
     * PRIV-2: no keys in the app. The install token is kept in the encrypted database and erased with it. The gateway
     * re-reads the consent before every exchange: without the current version (v5) nothing reaches the edge.
     */
    override val agentGateway: AgentGateway by lazy {
        HttpAgentGateway(BuildConfig.EDGE_BASE_URL, RoomInstallTokenStore(database.installTokenDao()), consents)
    }

    override val recordExporter: RecordExporter by lazy { CacheRecordExporter(context) }

    override val reminders: PersonalReminderRepository by lazy { RoomPersonalReminderRepository(database.personalReminderDao()) }
    override val reminderLog: ReminderLogRepository by lazy { RoomReminderLogRepository(database.reminderLogDao()) }

    /** Turns local moments into instants with the device's zone at the time of scheduling, never a cached one. */
    override val reminderAlarms: ReminderAlarms by lazy { AlarmManagerReminderAlarms(context, reminders, clock) }
    override val reminderExporter: ReminderLogExporter by lazy { CacheReminderLogExporter(context) }

    override val dayNotes: DayNoteRepository by lazy { RoomDayNoteRepository(database.dayNoteDao(), clock) }

    override val avatarStore: AvatarStore by lazy { FileAvatarStore(FileAvatarStore.dirIn(context.filesDir)) }

    override val dataEraser: LocalDataEraser by lazy {
        DeviceDataEraser(
            // Opened only while erasing; if it cannot be opened or cleared, the files are still deleted.
            clearDatabase = { database.clearAndClose() },
            passphrases = passphrases,
            reminderSettings = reminderSettings,
            reminderScheduler = reminderScheduler,
            // Read from the reminders table, so before it is cleared.
            cancelReminderAlarms = { reminderAlarms.cancelAll() },
            deleteDatabaseFiles = { context.deleteDatabase(AppDatabase.NAME) },
            // An export left behind by an interrupted share.
            deleteCachedFiles = { ExportFiles.deleteAll(context) },
            // Deleted from disk even when the store was never opened, so a photo from an earlier run goes too.
            deleteAvatar = { FileAvatarStore.deleteFiles(FileAvatarStore.dirIn(context.filesDir)) },
        )
    }

    private companion object {
        const val PASSPHRASE_FILE = "db_passphrase.bin"
    }
}
