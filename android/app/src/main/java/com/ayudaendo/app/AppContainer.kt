package com.ayudaendo.app

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import com.ayudaendo.app.data.DeviceDataEraser
import com.ayudaendo.app.data.crypto.KeystoreKeyWrapper
import com.ayudaendo.app.data.crypto.PassphraseManager
import com.ayudaendo.app.data.db.AppDatabase
import com.ayudaendo.app.data.db.RoomCheckInRepository
import com.ayudaendo.app.data.db.RoomConsentRepository
import com.ayudaendo.app.data.db.RoomInstallTokenStore
import com.ayudaendo.app.data.db.RoomMedicalReportRepository
import com.ayudaendo.app.data.db.RoomNutritionPlanRepository
import com.ayudaendo.app.data.db.RoomProfileRepository
import com.ayudaendo.app.data.db.clearAndClose
import com.ayudaendo.app.data.knowledge.AssetKnowledgeRepository
import com.ayudaendo.app.data.network.HttpAgentGateway
import com.ayudaendo.app.data.report.PdfReportExporter
import com.ayudaendo.app.data.reminder.WorkManagerReminderScheduler
import com.ayudaendo.app.data.scan.CacheFiles
import com.ayudaendo.app.data.scan.MlKitTextRecognizer
import com.ayudaendo.app.data.settings.DataStoreReminderSettings
import com.ayudaendo.app.domain.port.AgentGateway
import com.ayudaendo.app.domain.port.CheckInRepository
import com.ayudaendo.app.domain.port.ConsentRepository
import com.ayudaendo.app.domain.port.KnowledgeRepository
import com.ayudaendo.app.domain.port.LocalDataEraser
import com.ayudaendo.app.domain.port.MedicalReportRepository
import com.ayudaendo.app.domain.port.NutritionPlanRepository
import com.ayudaendo.app.domain.port.ProfileRepository
import com.ayudaendo.app.domain.port.ReminderScheduler
import com.ayudaendo.app.domain.port.ReminderSettings
import com.ayudaendo.app.domain.port.ReportExporter
import com.ayudaendo.app.domain.port.TextRecognizer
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
    val nutritionPlans: NutritionPlanRepository

    /** One lock for every read-modify-write of the active plan (accept and grocery ticks), shared by all screens. */
    val nutritionPlanLock: Mutex
    val agentGateway: AgentGateway

    /** The curated guide content bundled with the app (P7-S1): read-only, offline, never sent anywhere. */
    val knowledge: KnowledgeRepository

    /** Saved report scans (P9-S3), in the encrypted database. */
    val medicalReports: MedicalReportRepository

    /** On-device OCR (ADR-0008): nothing it reads leaves the device. */
    val textRecognizer: TextRecognizer

    /** Writes the gynecologist PDF to a temporary cache file for the share sheet. */
    val reportExporter: ReportExporter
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

    /** PRIV-2: no keys in the app. The install token is kept in the encrypted database and erased with it. */
    override val agentGateway: AgentGateway by lazy {
        HttpAgentGateway(BuildConfig.EDGE_BASE_URL, RoomInstallTokenStore(database.installTokenDao()))
    }

    override val knowledge: KnowledgeRepository by lazy { AssetKnowledgeRepository(context.assets) }
    override val medicalReports: MedicalReportRepository by lazy { RoomMedicalReportRepository(database.medicalReportDao()) }
    override val textRecognizer: TextRecognizer by lazy { MlKitTextRecognizer(context) }
    override val reportExporter: ReportExporter by lazy { PdfReportExporter(context) }

    override val dataEraser: LocalDataEraser by lazy {
        DeviceDataEraser(
            // Opened only while erasing; if it cannot be opened or cleared, the files are still deleted.
            clearDatabase = { database.clearAndClose() },
            passphrases = passphrases,
            reminderSettings = reminderSettings,
            reminderScheduler = reminderScheduler,
            deleteDatabaseFiles = { context.deleteDatabase(AppDatabase.NAME) },
            // A camera capture or a PDF left behind by an interrupted scan or share.
            deleteCachedFiles = { CacheFiles.deleteAll(context) },
        )
    }

    private companion object {
        const val PASSPHRASE_FILE = "db_passphrase.bin"
    }
}
