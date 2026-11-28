package com.ayudaendo.app.domain.port

import com.ayudaendo.app.domain.report.MedicalReport
import com.ayudaendo.app.domain.report.ReportDocument
import com.ayudaendo.shared.scan.RecognizedLine
import kotlinx.coroutines.flow.Flow

/** Saved medical reports (P9-S3), kept only in the encrypted database (PRIV-1). */
interface MedicalReportRepository {
    /** Newest report date first; reports with the same date, the most recently saved first. */
    fun observeAll(): Flow<List<MedicalReport>>

    suspend fun save(report: MedicalReport)

    suspend fun delete(id: String)
}

/**
 * A photo to read: the system photo picker's URI, or a camera capture in the app cache ([temporary]). A temporary
 * photo is deleted once it was read (ADR-0008: the photo is not kept).
 */
data class ScanImage(val uri: String, val temporary: Boolean)

/** On-device text recognition (ML Kit, bundled Latin model). Nothing it reads leaves the device (PRIV-1, PRIV-2). */
interface TextRecognizer {
    /** The recognized lines in reading order. Throws when the image cannot be opened or read. */
    suspend fun recognize(image: ScanImage): List<RecognizedLine>

    /** Deletes [image] when it is [ScanImage.temporary]; a picked photo belongs to the user and is left alone. Never throws. */
    fun discard(image: ScanImage)
}

/** Draws the gynecologist report (P9-S5) into a temporary file the user can share. Nothing is uploaded. */
interface ReportExporter {
    /** Writes [document] to a fresh cache file and returns its shareable content URI. Throws when writing fails. */
    suspend fun export(document: ReportDocument): String

    /** Deletes every exported file. Never throws. */
    fun discard()
}
