package com.ayudaendo.app.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith

/** M2 (S3): the report scanner is gone, with its camera permission and the ML Kit text recognizer. */
@RunWith(AndroidJUnit4::class)
class ScannerRemovedTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun theMergedManifestRequestsNoCameraAndDeclaresNoCameraFeature() {
        @Suppress("DEPRECATION")
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS or PackageManager.GET_CONFIGURATIONS)

        assertFalse(Manifest.permission.CAMERA in info.requestedPermissions.orEmpty().toList())
        assertFalse(info.reqFeatures.orEmpty().any { it.name?.startsWith("android.hardware.camera") == true })
    }

    @Test
    fun noMlKitTextRecognitionClassIsOnTheAppClasspath() {
        listOf(
            "com.google.mlkit.vision.text.TextRecognition",
            "com.google.mlkit.vision.text.latin.TextRecognizerOptions",
            "com.google.mlkit.vision.common.InputImage",
        ).forEach { name ->
            assertThrows(name, ClassNotFoundException::class.java) { Class.forName(name) }
        }
    }
}
