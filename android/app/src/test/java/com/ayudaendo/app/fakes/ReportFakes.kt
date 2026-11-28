package com.ayudaendo.app.fakes

import com.ayudaendo.app.domain.port.MedicalReportRepository
import com.ayudaendo.app.domain.port.ReportExporter
import com.ayudaendo.app.domain.port.ScanImage
import com.ayudaendo.app.domain.port.TextRecognizer
import com.ayudaendo.app.domain.report.MedicalReport
import com.ayudaendo.app.domain.report.ReportDocument
import com.ayudaendo.shared.scan.RecognizedLine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/** A synthetic report, well above the legibility thresholds, with a date the scan suggests (12/03/2026). */
val LEGIBLE_LINES: List<RecognizedLine> = listOf(
    RecognizedLine("Hospital Sintético · Servicio de Ginecología", 0.95),
    RecognizedLine("Fecha: 12/03/2026", 0.92),
    RecognizedLine("Ecografía transvaginal sin hallazgos que comentar", 0.9),
)

/** Too little text to be a report: illegible by the shared rule. */
val ILLEGIBLE_LINES: List<RecognizedLine> = listOf(RecognizedLine("Fecha 12/03", 0.4))

class FakeMedicalReportRepository : MedicalReportRepository {
    val reports = MutableStateFlow<List<MedicalReport>>(emptyList())
    var failOnSave = false
    var failOnDelete = false

    override fun observeAll(): Flow<List<MedicalReport>> =
        reports.map { all -> all.sortedWith(compareByDescending<MedicalReport> { it.reportDate }.thenByDescending { it.createdAt }) }

    override suspend fun save(report: MedicalReport) {
        if (failOnSave) error("disk full")
        reports.value = reports.value.filterNot { it.id == report.id } + report
    }

    override suspend fun delete(id: String) {
        if (failOnDelete) error("disk busy")
        reports.value = reports.value.filterNot { it.id == id }
    }
}

class FakeTextRecognizer(var lines: List<RecognizedLine> = LEGIBLE_LINES) : TextRecognizer {
    var failure: Exception? = null
    val read = mutableListOf<ScanImage>()
    val discarded = mutableListOf<ScanImage>()

    override suspend fun recognize(image: ScanImage): List<RecognizedLine> {
        read += image
        failure?.let { throw it }
        return lines
    }

    override fun discard(image: ScanImage) {
        discarded += image
    }
}

class FakeReportExporter : ReportExporter {
    val exported = mutableListOf<ReportDocument>()
    var failure: Exception? = null
    var discards = 0
        private set

    override suspend fun export(document: ReportDocument): String {
        failure?.let { throw it }
        exported += document
        return "content://com.ayudaendo.app.fileprovider/reports/informe.pdf"
    }

    override fun discard() {
        discards++
    }
}
