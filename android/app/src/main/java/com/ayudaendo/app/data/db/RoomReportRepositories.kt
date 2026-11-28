package com.ayudaendo.app.data.db

import com.ayudaendo.app.domain.port.MedicalReportRepository
import com.ayudaendo.app.domain.report.MedicalReport
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate

/** Saved medical reports in the encrypted database (PRIV-1). */
class RoomMedicalReportRepository(private val dao: MedicalReportDao) : MedicalReportRepository {
    override fun observeAll(): Flow<List<MedicalReport>> = dao.observeAll().map { rows -> rows.map { it.toDomain() } }.distinctUntilChanged()

    override suspend fun save(report: MedicalReport) = dao.upsert(report.toEntity())

    override suspend fun delete(id: String) = dao.delete(id)
}

private fun MedicalReport.toEntity() = MedicalReportEntity(
    id = id,
    title = title,
    reportDate = reportDate.toEpochDay(),
    recognizedText = recognizedText,
    createdAt = createdAt.toEpochMilli(),
)

private fun MedicalReportEntity.toDomain() = MedicalReport(
    id = id,
    title = title,
    reportDate = LocalDate.ofEpochDay(reportDate),
    recognizedText = recognizedText,
    createdAt = Instant.ofEpochMilli(createdAt),
)
