package com.ayudaendo.app.domain.port

import com.ayudaendo.app.domain.model.ConsentRecord
import com.ayudaendo.app.domain.model.DailyCheckIn
import com.ayudaendo.app.domain.model.UserProfile
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

/**
 * The encrypted storage exists but can no longer be opened on this device (for example, the OS
 * invalidated the key that protects it). Nothing can be recovered; the user can only start over.
 */
open class StorageLockedException(cause: Throwable? = null) :
    IllegalStateException("local storage can no longer be unlocked", cause)

/** Stored check-ins, at most one per local date. */
interface CheckInRepository {
    /** Inserts or replaces the check-in for [DailyCheckIn.date]. */
    suspend fun save(record: DailyCheckIn)

    fun observe(date: LocalDate): Flow<DailyCheckIn?>

    /** Check-ins with `from <= date <= to`, ordered by date. */
    fun observeRange(from: LocalDate, to: LocalDate): Flow<List<DailyCheckIn>>
}

interface ProfileRepository {
    fun observe(): Flow<UserProfile?>

    suspend fun get(): UserProfile?

    suspend fun save(profile: UserProfile)
}

interface ConsentRepository {
    fun observe(): Flow<ConsentRecord?>

    suspend fun save(record: ConsentRecord)
}

/** Non-clinical app preferences (kept outside the encrypted database). */
interface ReminderSettings {
    val enabled: Flow<Boolean>

    suspend fun setEnabled(enabled: Boolean)

    suspend fun clear()
}

/** Schedules the optional daily check-in reminder. */
interface ReminderScheduler {
    fun schedule()

    fun cancel()
}

/** Irreversibly removes every piece of local data: database, its passphrase and preferences. */
interface LocalDataEraser {
    suspend fun eraseAll()
}
