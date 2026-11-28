package com.ayudaendo.app.fakes

import com.ayudaendo.app.domain.model.ConsentRecord
import com.ayudaendo.app.domain.model.DailyCheckIn
import com.ayudaendo.app.domain.model.UserProfile
import com.ayudaendo.app.domain.port.CheckInRepository
import com.ayudaendo.app.domain.port.ConsentRepository
import com.ayudaendo.app.domain.port.LocalDataEraser
import com.ayudaendo.app.domain.port.ProfileRepository
import com.ayudaendo.app.domain.port.ReminderScheduler
import com.ayudaendo.app.domain.port.ReminderSettings
import com.ayudaendo.shared.model.RiskProfile
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

val TODAY: LocalDate = LocalDate.of(2026, 11, 28)

fun fixedClock(date: LocalDate = TODAY): Clock =
    Clock.fixed(date.atTime(10, 0).toInstant(ZoneOffset.UTC), ZoneId.of("UTC"))

/** A clock the test moves forward, e.g. past midnight while a screen stays open. */
class MutableClock(date: LocalDate = TODAY) : Clock() {
    var current: Instant = date.atTime(10, 0).toInstant(ZoneOffset.UTC)

    fun advanceDays(days: Long) {
        current = current.plus(java.time.Duration.ofDays(days))
    }

    override fun getZone(): ZoneId = ZoneId.of("UTC")

    override fun withZone(zone: ZoneId?): Clock = this

    override fun instant(): Instant = current
}

fun sampleProfile(
    lastPeriodStart: LocalDate = TODAY.minusDays(22),
    risk: RiskProfile = RiskProfile(),
): UserProfile = UserProfile(lastPeriodStart = lastPeriodStart, cycleLength = 28, periodLength = 5, risk = risk)

/** Shared, ordered log so tests can assert that one side effect happened before another. */
class EventLog {
    val events = mutableListOf<String>()
}

class FakeCheckInRepository(private val log: EventLog = EventLog()) : CheckInRepository {
    val records = MutableStateFlow<Map<LocalDate, DailyCheckIn>>(emptyMap())
    var failOnSave = false

    /** Every read fails, e.g. storage that cannot be decrypted. */
    var failOnRead = false

    override suspend fun save(record: DailyCheckIn) {
        log.events += "save"
        if (failOnSave) error("disk full")
        records.value = records.value + (record.date to record)
    }

    override fun observe(date: LocalDate): Flow<DailyCheckIn?> = readable({ failOnRead }, records.map { it[date] })

    override fun observeRange(from: LocalDate, to: LocalDate): Flow<List<DailyCheckIn>> =
        readable({ failOnRead }, records.map { all -> all.values.filter { it.date in from..to }.sortedBy { it.date } })
}

/** [source], or a flow that fails when collected while [failing] is true. */
private fun <T> readable(failing: () -> Boolean, source: Flow<T>): Flow<T> = flow {
    if (failing()) error("storage unreadable")
    emitAll(source)
}

class FakeProfileRepository(initial: UserProfile? = null) : ProfileRepository {
    val profile = MutableStateFlow(initial)

    /** Every read fails, e.g. storage that cannot be decrypted. */
    var failOnRead = false

    override fun observe(): Flow<UserProfile?> = readable({ failOnRead }, profile)

    override suspend fun get(): UserProfile? = if (failOnRead) error("storage unreadable") else profile.value

    override suspend fun save(profile: UserProfile) {
        this.profile.value = profile
    }
}

class FakeConsentRepository(initial: ConsentRecord? = null) : ConsentRepository {
    val record = MutableStateFlow(initial)

    /** Every read fails, e.g. storage that cannot be decrypted. */
    var failOnRead = false

    override fun observe(): Flow<ConsentRecord?> = readable({ failOnRead }, record)

    override suspend fun save(record: ConsentRecord) {
        this.record.value = record
    }
}

class FakeReminderSettings : ReminderSettings {
    private val state = MutableStateFlow(false)
    override val enabled: Flow<Boolean> = state

    override suspend fun setEnabled(enabled: Boolean) {
        state.value = enabled
    }

    override suspend fun clear() {
        state.value = false
    }
}

class FakeReminderScheduler : ReminderScheduler {
    var scheduled = false
        private set

    override fun schedule() {
        scheduled = true
    }

    override fun cancel() {
        scheduled = false
    }
}

class FakeEraser : LocalDataEraser {
    var calls = 0
        private set
    var failing = false

    /** When set, an erase stays in progress until the gate completes. */
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun eraseAll() {
        calls++
        gate?.await()
        if (failing) throw IllegalStateException("could not erase")
    }
}
