package com.ayudaendo.app.data

import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.MareaApplication
import com.ayudaendo.app.data.export.CacheRecordExporter
import com.ayudaendo.app.data.export.ExportFiles
import com.ayudaendo.app.domain.export.ExportFormat
import com.ayudaendo.app.domain.export.RecordsDocument
import com.ayudaendo.app.fakes.TODAY
import com.ayudaendo.shared.export.ExportDay
import com.ayudaendo.shared.export.ExportRules
import com.ayudaendo.shared.model.BleedingLevel
import com.ayudaendo.shared.model.CheckIn
import com.ayudaendo.shared.model.TrafficLight
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.xmlpull.v1.XmlPullParser
import java.io.File

/**
 * R4: the export is written to one temporary folder, `cacheDir/exports/`, and shared through the app's FileProvider.
 * Every earlier file there is deleted before each new export and when the app starts.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExportFilesTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    // FileProvider matches roots with '/' separators, so it cannot run on a Windows JVM; the URI is the file path here.
    private val exporter = CacheRecordExporter(context) { file -> file.toURI().toString() }
    private val exportsDir = File(context.cacheDir, "exports")

    private val document = RecordsDocument(
        from = TODAY.minusDays(6),
        to = TODAY,
        rows = listOf(ExportDay(Math.toIntExact(TODAY.toEpochDay()), CheckIn(4, 3, 1, BleedingLevel.MODERATE), TrafficLight.YELLOW, "=cena, \"ligera\"")),
    )

    @After
    fun cleanUp() {
        exportsDir.deleteRecursively()
    }

    private fun plantStrayFile(): File = File(exportsDir, "olvidado.pdf").apply {
        parentFile!!.mkdirs()
        writeText("viejo")
    }

    private fun fileOf(uri: String): File = File(java.net.URI(uri))

    @Test
    fun theCsvIsTheSharedRuleBytesInUtf8WithItsBomInTheExportFolder() = runTest {
        val uri = exporter.export(document, ExportFormat.CSV)

        assertEquals(exportsDir.canonicalFile, fileOf(uri).parentFile!!.canonicalFile)
        assertEquals("mis-registros-2026-11-22-2026-11-28.csv", fileOf(uri).name)
        val bytes = fileOf(uri).readBytes()
        assertArrayEquals(ExportRules.csv(document.rows).toByteArray(Charsets.UTF_8), bytes)
        assertArrayEquals(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()), bytes.copyOfRange(0, 3))
    }

    @Test
    fun theFileProviderSharesOnlyTheExportFolder() {
        val parser = context.packageManager
            .resolveContentProvider(ExportFiles.authority(context), PackageManager.GET_META_DATA)!!
            .loadXmlMetaData(context.packageManager, "android.support.FILE_PROVIDER_PATHS")
        val roots = buildList {
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType == XmlPullParser.START_TAG && parser.name != "paths") add(parser.name to parser.getAttributeValue(null, "path"))
            }
        }

        assertEquals(listOf("cache-path" to "exports/"), roots)
    }

    @Test
    fun eachNewExportFirstDeletesEveryEarlierFile() = runTest {
        val stray = plantStrayFile()
        val first = fileOf(exporter.export(document, ExportFormat.CSV))
        assertFalse(stray.exists())

        val second = fileOf(exporter.export(document.copy(from = TODAY.minusDays(1)), ExportFormat.CSV))

        assertFalse(first.exists())
        assertEquals(listOf(second.name), exportsDir.list()!!.toList())
    }

    @Test
    @Config(application = MareaApplication::class)
    fun startingTheAppDeletesEveryLeftoverExport() {
        val stray = plantStrayFile()

        (context as MareaApplication).onCreate()

        assertFalse(stray.exists())
        assertTrue(exportsDir.list().orEmpty().isEmpty())
    }

    @Test
    fun eraseRemovesTheExportFolder() {
        plantStrayFile()

        ExportFiles.deleteAll(context)

        assertFalse(exportsDir.exists())
    }
}
