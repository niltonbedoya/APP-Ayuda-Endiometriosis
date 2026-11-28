package com.ayudaendo.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.data.crypto.KeyWrapper
import com.ayudaendo.app.data.crypto.PassphraseManager
import com.ayudaendo.app.data.db.AppDatabase
import com.ayudaendo.app.data.db.RoomMedicalReportRepository
import com.ayudaendo.app.data.db.clearAndClose
import com.ayudaendo.app.domain.report.MedicalReport
import com.ayudaendo.app.fakes.FakeReminderScheduler
import com.ayudaendo.app.fakes.FakeReminderSettings
import com.ayudaendo.app.fakes.TODAY
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant

/** P9-S3: saved reports live in the encrypted database, newest first, and "Borrar todos mis datos" removes them. */
@RunWith(AndroidJUnit4::class)
class MedicalReportStorageTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val name = "medical-report-test.db"

    @After
    fun cleanUp() {
        context.deleteDatabase(name)
    }

    private fun report(id: String, date: java.time.LocalDate, savedAtMs: Long, text: String = "Texto sintético $id") =
        MedicalReport(id, "Informe $id", date, text, Instant.ofEpochMilli(savedAtMs))

    @Test
    fun reportsAreListedNewestReportDateFirstThenMostRecentlySavedAndCanBeDeleted() = runTest {
        val db = AppDatabase.create(context, name = null, openHelperFactory = null)
        try {
            val reports = RoomMedicalReportRepository(db.medicalReportDao())
            val old = report("old", TODAY.minusDays(40), savedAtMs = 3_000)
            val sameDayFirst = report("first", TODAY.minusDays(2), savedAtMs = 1_000)
            val sameDayLater = report("later", TODAY.minusDays(2), savedAtMs = 2_000)
            listOf(old, sameDayFirst, sameDayLater).forEach { reports.save(it) }

            assertEquals(listOf(sameDayLater, sameDayFirst, old), reports.observeAll().first())

            reports.delete("first")
            assertEquals(listOf(sameDayLater, old), reports.observeAll().first())
        } finally {
            db.close()
        }
    }

    @Test
    fun erasingAllDataClearsTheSavedReportsAndTheCachedScansAndReports() = runTest {
        val db = AppDatabase.create(context, name, openHelperFactory = null)
        RoomMedicalReportRepository(db.medicalReportDao()).save(report("r-1", TODAY, savedAtMs = 1_000))
        val cached = listOf(File(tmp.root, "scans/capture.jpg"), File(tmp.root, "reports/informe.pdf"))
        cached.forEach { it.parentFile?.mkdirs(); it.writeText("synthetic") }
        val eraser = DeviceDataEraser(
            clearDatabase = { db.clearAndClose() },
            passphrases = PassphraseManager(tmp.root.resolve("db_passphrase.bin"), PlainKeyWrapper, { ByteArray(it) }),
            reminderSettings = FakeReminderSettings(),
            reminderScheduler = FakeReminderScheduler(),
            // The file is kept here, so reopening it shows that clearing alone removed every report.
            deleteDatabaseFiles = {},
            deleteCachedFiles = { cached.forEach { it.parentFile?.deleteRecursively() } },
        )

        eraser.eraseAll()

        cached.forEach { assertFalse("$it survived the erase", it.exists()) }
        val reopened = AppDatabase.create(context, name, openHelperFactory = null)
        try {
            assertEquals(emptyList<MedicalReport>(), RoomMedicalReportRepository(reopened.medicalReportDao()).observeAll().first())
        } finally {
            reopened.close()
        }
    }
}

private object PlainKeyWrapper : KeyWrapper {
    override fun wrap(plain: ByteArray) = plain.copyOf()

    override fun unwrap(wrapped: ByteArray) = wrapped.copyOf()

    override fun deleteKey() = Unit
}
