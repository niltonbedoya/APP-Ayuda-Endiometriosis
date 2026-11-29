package com.ayudaendo.app.domain.port

import com.ayudaendo.app.domain.export.ExportFormat
import com.ayudaendo.app.domain.export.RecordsDocument

/** Writes "Exportar mis registros" (R4) into a temporary file the user can share. Nothing is uploaded. */
interface RecordExporter {
    /**
     * Deletes every earlier export, writes [document] as [format] to a fresh cache file and returns its shareable
     * content URI. Throws when writing fails.
     */
    suspend fun export(document: RecordsDocument, format: ExportFormat): String

    /** Deletes every exported file. Never throws. */
    fun discard()
}
