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
 * Version history (schemas in `android/app/schemas/`, migrations tested by `AppDatabaseMigrationTest`):
 * 1. Phase 2: check-ins, profile, consent.
 * 2. Phase 5: `nutrition_plan` (the accepted weekly menu) and `install_token`. Only new tables, so Room's
 *    auto-migration adds them and every existing row is kept.
 */
@Database(
    entities = [
        CheckInEntity::class,
        ProfileEntity::class,
        ConsentEntity::class,
        NutritionPlanEntity::class,
        InstallTokenEntity::class,
    ],
    version = 2,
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

    companion object {
        const val NAME: String = "marea.db"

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
            return builder.apply { openHelperFactory?.let(::openHelperFactory) }.build()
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
