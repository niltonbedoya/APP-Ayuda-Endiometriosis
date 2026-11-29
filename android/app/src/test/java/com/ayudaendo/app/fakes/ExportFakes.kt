package com.ayudaendo.app.fakes

import com.ayudaendo.app.domain.export.ExportFormat
import com.ayudaendo.app.domain.export.RecordsDocument
import com.ayudaendo.app.domain.port.RecordExporter

class FakeRecordExporter : RecordExporter {
    val exported = mutableListOf<Pair<RecordsDocument, ExportFormat>>()
    var failure: Exception? = null
    var discards = 0
        private set

    override suspend fun export(document: RecordsDocument, format: ExportFormat): String {
        failure?.let { throw it }
        exported += document to format
        return "content://com.servicesnba.marea.fileprovider/exports/mis-registros.${format.extension}"
    }

    override fun discard() {
        discards++
    }
}
