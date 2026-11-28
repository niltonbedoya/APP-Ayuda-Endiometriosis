package com.ayudaendo.app.data.db

import com.ayudaendo.app.domain.model.ConsentRecord
import com.ayudaendo.app.domain.model.DailyCheckIn
import com.ayudaendo.app.domain.model.UserProfile
import com.ayudaendo.app.domain.port.CheckInRepository
import com.ayudaendo.app.domain.port.ConsentRepository
import com.ayudaendo.app.domain.port.ProfileRepository
import com.ayudaendo.shared.model.CheckIn
import com.ayudaendo.shared.model.RiskProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate

class RoomCheckInRepository(private val dao: CheckInDao) : CheckInRepository {
    override suspend fun save(record: DailyCheckIn) = dao.upsert(record.toEntity())

    override fun observe(date: LocalDate): Flow<DailyCheckIn?> = dao.observe(date).map { it?.toDomain() }.distinctUntilChanged()

    override fun observeRange(from: LocalDate, to: LocalDate): Flow<List<DailyCheckIn>> =
        dao.observeRange(from, to).map { rows -> rows.map { it.toDomain() } }.distinctUntilChanged()
}

class RoomProfileRepository(private val dao: ProfileDao) : ProfileRepository {
    override fun observe(): Flow<UserProfile?> = dao.observe().map { it?.toDomain() }.distinctUntilChanged()

    override suspend fun get(): UserProfile? = dao.get()?.toDomain()

    override suspend fun save(profile: UserProfile) = dao.upsert(profile.toEntity())
}

class RoomConsentRepository(private val dao: ConsentDao) : ConsentRepository {
    override fun observe(): Flow<ConsentRecord?> =
        dao.observe().map { it?.let { e -> ConsentRecord(e.version, Instant.ofEpochMilli(e.acceptedAtEpochMs)) } }.distinctUntilChanged()

    override suspend fun save(record: ConsentRecord) =
        dao.upsert(ConsentEntity(version = record.version, acceptedAtEpochMs = record.acceptedAt.toEpochMilli()))
}

private fun DailyCheckIn.toEntity() = CheckInEntity(
    date = date,
    painScore = checkIn.painScore,
    painOnset = checkIn.painOnset,
    energy = checkIn.energy,
    bloating = checkIn.bloating,
    bleedingLevel = checkIn.bleedingLevel,
    symptoms = checkIn.symptoms,
    note = note,
    trafficLight = trafficLight,
    safetyStatus = safetyStatus,
    emergencyReasons = emergencyReasons,
)

private fun CheckInEntity.toDomain() = DailyCheckIn(
    date = date,
    checkIn = CheckIn(painScore, painOnset, energy, bloating, bleedingLevel, symptoms),
    note = note,
    trafficLight = trafficLight,
    safetyStatus = safetyStatus,
    emergencyReasons = emergencyReasons,
)

private fun UserProfile.toEntity() = ProfileEntity(
    lastPeriodStart = lastPeriodStart,
    cycleLength = cycleLength,
    periodLength = periodLength,
    pregnant = risk.pregnant,
    breastfeeding = risk.breastfeeding,
    anticoagulants = risk.anticoagulants,
)

private fun ProfileEntity.toDomain() = UserProfile(
    lastPeriodStart = lastPeriodStart,
    cycleLength = cycleLength,
    periodLength = periodLength,
    risk = RiskProfile(pregnant = pregnant, breastfeeding = breastfeeding, anticoagulants = anticoagulants),
)
