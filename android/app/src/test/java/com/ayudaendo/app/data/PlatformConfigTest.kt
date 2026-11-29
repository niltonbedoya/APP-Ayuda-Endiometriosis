package com.ayudaendo.app.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ayudaendo.app.BuildConfig
import com.ayudaendo.app.data.export.ExportFiles
import com.ayudaendo.app.data.reminder.WorkManagerReminderScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(AndroidJUnit4::class)
class PlatformConfigTest {
    @Test
    fun mergedManifestRequestsOnlyTheNetworkTheEdgeGatewayNeeds() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val permissions = context.packageManager
            .getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
            .requestedPermissions.orEmpty().toList()

        // PRIV-2: the menu is requested from the edge gateway; health data stays on the device (PRIV-1).
        assertTrue(Manifest.permission.INTERNET in permissions)
        assertFalse(Manifest.permission.CALL_PHONE in permissions)
        assertTrue(Manifest.permission.POST_NOTIFICATIONS in permissions)
    }

    @Test
    fun theApplicationIdIsTheStoreIdAndKeysTheFileProvider() {
        // ADR-0010: the store ID is permanent after the first upload and names no condition. The Kotlin namespace stays.
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("com.servicesnba.marea", BuildConfig.APPLICATION_ID)
        assertEquals("com.servicesnba.marea", context.packageName)
        assertEquals("com.servicesnba.marea.fileprovider", ExportFiles.authority(context))
    }

    @Test
    fun debugBuildsTalkToAnHttpOriginWithoutATrailingSlash() {
        // The default (the local wrangler dev server) can be overridden with -Pmarea.edgeBaseUrl, so only the shape is pinned.
        assertTrue(BuildConfig.EDGE_BASE_URL, Regex("""https?://[A-Za-z0-9.-]+(:[0-9]{1,5})?(/[A-Za-z0-9._~/-]*[^/])?""").matches(BuildConfig.EDGE_BASE_URL))
    }

    @Test
    fun reminderFiresAtEightInTheEveningToday() {
        val zone = ZoneId.of("Europe/Madrid")
        val morning = ZonedDateTime.of(2026, 11, 28, 9, 30, 0, 0, zone)

        assertEquals(Duration.ofHours(10).plusMinutes(30), WorkManagerReminderScheduler.delayUntilNextReminder(morning))
    }

    @Test
    fun reminderMovesToTomorrowOnceEightHasPassed() {
        val zone = ZoneId.of("Europe/Madrid")
        val evening = ZonedDateTime.of(2026, 11, 28, 20, 0, 0, 0, zone)

        assertEquals(Duration.ofHours(24), WorkManagerReminderScheduler.delayUntilNextReminder(evening))
    }
}
