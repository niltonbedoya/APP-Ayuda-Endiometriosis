package com.ayudaendo.app.data.db

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

@Dao
interface CheckInDao {
    @Upsert
    suspend fun upsert(entity: CheckInEntity)

    @Query("SELECT * FROM check_ins WHERE date = :date")
    fun observe(date: LocalDate): Flow<CheckInEntity?>

    @Query("SELECT * FROM check_ins WHERE date BETWEEN :from AND :to ORDER BY date")
    fun observeRange(from: LocalDate, to: LocalDate): Flow<List<CheckInEntity>>
}

@Dao
interface ProfileDao {
    @Upsert
    suspend fun upsert(entity: ProfileEntity)

    @Query("SELECT * FROM profile WHERE id = $SINGLETON_ID")
    fun observe(): Flow<ProfileEntity?>

    @Query("SELECT * FROM profile WHERE id = $SINGLETON_ID")
    suspend fun get(): ProfileEntity?
}

@Dao
interface ConsentDao {
    @Upsert
    suspend fun upsert(entity: ConsentEntity)

    @Query("SELECT * FROM consent WHERE id = $SINGLETON_ID")
    fun observe(): Flow<ConsentEntity?>
}

@Dao
interface NutritionPlanDao {
    @Upsert
    suspend fun upsert(entity: NutritionPlanEntity)

    @Query("SELECT * FROM nutrition_plan WHERE id = $SINGLETON_ID")
    fun observe(): Flow<NutritionPlanEntity?>

    @Query("SELECT * FROM nutrition_plan WHERE id = $SINGLETON_ID")
    suspend fun get(): NutritionPlanEntity?
}

@Dao
interface InstallTokenDao {
    @Upsert
    suspend fun upsert(entity: InstallTokenEntity)

    @Query("SELECT * FROM install_token WHERE id = $SINGLETON_ID")
    suspend fun get(): InstallTokenEntity?

    @Query("DELETE FROM install_token")
    suspend fun clear()
}

/**
 * Version 3 (Phase 9): adds `medical_report` (ADR-0008). Additive only: no existing table or row is touched. The SQL
 * is the statement Room exported in `3.json`. [MIGRATION_4_5] drops the table again.
 */
val MIGRATION_2_3: Migration = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `medical_report` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, " +
                "`report_date` INTEGER NOT NULL, `recognized_text` TEXT NOT NULL, `created_at` INTEGER NOT NULL, PRIMARY KEY(`id`))",
        )
    }
}

/**
 * Version 4 (M1, WEL-1): drops the removed triage columns from `check_ins` (`pain_onset`, `symptoms`,
 * `safety_status`, `emergency_reasons`). SQLite on API 26 has no `DROP COLUMN`, so the table is rebuilt in one
 * transaction (Room wraps `migrate`): every row is copied with its kept values unchanged, including its stored
 * traffic light. The new table is the statement Room exports in `4.json`.
 */
val MIGRATION_3_4: Migration = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `check_ins_new` (`date` TEXT NOT NULL, `pain_score` INTEGER NOT NULL, " +
                "`energy` INTEGER NOT NULL, `bloating` INTEGER NOT NULL, `bleeding_level` TEXT NOT NULL, `note` TEXT, " +
                "`traffic_light` TEXT NOT NULL, PRIMARY KEY(`date`))",
        )
        db.execSQL(
            "INSERT INTO `check_ins_new` (`date`, `pain_score`, `energy`, `bloating`, `bleeding_level`, `note`, `traffic_light`) " +
                "SELECT `date`, `pain_score`, `energy`, `bloating`, `bleeding_level`, `note`, `traffic_light` FROM `check_ins`",
        )
        db.execSQL("DROP TABLE `check_ins`")
        db.execSQL("ALTER TABLE `check_ins_new` RENAME TO `check_ins`")
    }
}

/**
 * Version 5 (M2, ADR-0009): drops `medical_report`, the saved scans of the removed report scanner, with every row in
 * it. No other table is touched, so every check-in, the profile, the consent, the menu and the install token keep
 * every value. `IF EXISTS` keeps the step safe on a database that never had the table.
 */
val MIGRATION_4_5: Migration = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("DROP TABLE IF EXISTS `medical_report`")
    }
}

/**
 * Version 6 (M3, WEL-4): drops the retired `pregnant`, `breastfeeding` and `anticoagulants` columns from `profile`.
 * No such data is collected any more, so none stays on the device. Rebuilt like [MIGRATION_3_4] (no `DROP COLUMN` on
 * API 26): the singleton row keeps its cycle data unchanged, and no other table is touched. The new table is the
 * statement Room exports in `6.json`.
 */
val MIGRATION_5_6: Migration = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `profile_new` (`id` INTEGER NOT NULL, `last_period_start` TEXT NOT NULL, " +
                "`cycle_length` INTEGER NOT NULL, `period_length` INTEGER NOT NULL, PRIMARY KEY(`id`))",
        )
        db.execSQL(
            "INSERT INTO `profile_new` (`id`, `last_period_start`, `cycle_length`, `period_length`) " +
                "SELECT `id`, `last_period_start`, `cycle_length`, `period_length` FROM `profile`",
        )
        db.execSQL("DROP TABLE `profile`")
        db.execSQL("ALTER TABLE `profile_new` RENAME TO `profile`")
    }
}

/**
 * Version 7 (M4, ADR-0009): renames the `check_ins` columns to the wellness contract names, `pain_score` to
 * `discomfort` and `bleeding_level` to `flow_level`. SQLite on API 26 has no `RENAME COLUMN`, so the table is rebuilt
 * like [MIGRATION_3_4]: every row is copied with every value unchanged (the flow values keep their names), its stored
 * traffic light included, and no other table is touched. The new table is the statement Room exports in `7.json`.
 */
val MIGRATION_6_7: Migration = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `check_ins_new` (`date` TEXT NOT NULL, `discomfort` INTEGER NOT NULL, " +
                "`energy` INTEGER NOT NULL, `bloating` INTEGER NOT NULL, `flow_level` TEXT NOT NULL, `note` TEXT, " +
                "`traffic_light` TEXT NOT NULL, PRIMARY KEY(`date`))",
        )
        db.execSQL(
            "INSERT INTO `check_ins_new` (`date`, `discomfort`, `energy`, `bloating`, `flow_level`, `note`, `traffic_light`) " +
                "SELECT `date`, `pain_score`, `energy`, `bloating`, `bleeding_level`, `note`, `traffic_light` FROM `check_ins`",
        )
        db.execSQL("DROP TABLE `check_ins`")
        db.execSQL("ALTER TABLE `check_ins_new` RENAME TO `check_ins`")
    }
}

/**
 * Version 8 (personal reminders, S2, S3): adds `reminders` and `reminder_log`. Additive only: no existing table or
 * row is touched. The SQL is the statements Room exports in `8.json`.
 */
val MIGRATION_7_8: Migration = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `reminders` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `times` TEXT NOT NULL, " +
                "`days` TEXT NOT NULL, `alert_offset` TEXT NOT NULL, `position` INTEGER NOT NULL, PRIMARY KEY(`id`))",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `reminder_log` (`occurrence_key` TEXT NOT NULL, `reminder_id` TEXT NOT NULL, " +
                "`name` TEXT NOT NULL, `scheduled_day` INTEGER NOT NULL, `scheduled_minute` INTEGER NOT NULL, " +
                "`marked_day` INTEGER NOT NULL, `marked_minute` INTEGER NOT NULL, PRIMARY KEY(`occurrence_key`))",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_reminder_log_scheduled_day` ON `reminder_log` (`scheduled_day`)")
    }
}

/**
 * Version 9 (day notes, S4): adds `day_notes`. Additive only: no existing table or row is touched. The SQL is the
 * statement Room exports in `9.json`.
 */
val MIGRATION_8_9: Migration = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `day_notes` (`date` TEXT NOT NULL, `text` TEXT NOT NULL, " +
                "`updated_at` INTEGER NOT NULL, PRIMARY KEY(`date`))",
        )
    }
}

/**
 * Version history (schemas in `android/app/schemas/`, migrations tested by `AppDatabaseMigrationTest`):
 * 1. Phase 2: check-ins, profile, consent.
 * 2. Phase 5: `nutrition_plan` (the accepted weekly menu) and `install_token`. Only new tables, so Room's
 *    auto-migration adds them and every existing row is kept.
 * 3. Phase 9: `medical_report` (saved report scans), added by [MIGRATION_2_3]. Every existing row is kept.
 * 4. M1: `check_ins` without the removed triage columns, rebuilt by [MIGRATION_3_4]. Every row and kept value survive.
 * 5. M2: no `medical_report` (the report scanner is gone), dropped by [MIGRATION_4_5]. Every other row is kept.
 * 6. M3: `profile` without the pregnancy, breastfeeding and anticoagulant columns, rebuilt by [MIGRATION_5_6]. The
 *    cycle data and every other row survive.
 * 7. M4: `check_ins` with the wellness names `discomfort` and `flow_level`, rebuilt by [MIGRATION_6_7]. Every row and
 *    value survive.
 * 8. Personal reminders: `reminders` and `reminder_log`, added by [MIGRATION_7_8]. Every existing row is kept.
 * 9. Day notes: `day_notes`, added by [MIGRATION_8_9]. Every existing row is kept.
 */
@Database(
    entities = [
        CheckInEntity::class,
        ProfileEntity::class,
        ConsentEntity::class,
        NutritionPlanEntity::class,
        InstallTokenEntity::class,
        ReminderEntity::class,
        ReminderLogEntity::class,
        DayNoteEntity::class,
    ],
    version = AppDatabase.VERSION,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun checkInDao(): CheckInDao

    abstract fun profileDao(): ProfileDao

    abstract fun consentDao(): ConsentDao

    abstract fun nutritionPlanDao(): NutritionPlanDao

    abstract fun installTokenDao(): InstallTokenDao

    abstract fun personalReminderDao(): PersonalReminderDao

    abstract fun reminderLogDao(): ReminderLogDao

    abstract fun dayNoteDao(): DayNoteDao

    companion object {
        const val NAME: String = "marea.db"

        /** The schema version; every bump adds a migration and its exported schema (see the version history above). */
        const val VERSION: Int = 9

        /**
         * [name] `null` builds an in-memory database. [openHelperFactory] is SQLCipher's factory in
         * production and `null` (the framework SQLite) in JVM tests.
         */
        fun create(context: Context, name: String?, openHelperFactory: SupportSQLiteOpenHelper.Factory?): AppDatabase {
            val builder = if (name == null) {
                Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            } else {
                Room.databaseBuilder(context, AppDatabase::class.java, name)
            }
            return builder.addMigrations(MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9).apply { openHelperFactory?.let(::openHelperFactory) }.build()
        }
    }
}

/** Erase step: deletes every row, then closes the database, even when clearing failed. */
fun AppDatabase.clearAndClose() {
    try {
        clearAllTables()
    } finally {
        close()
    }
}
