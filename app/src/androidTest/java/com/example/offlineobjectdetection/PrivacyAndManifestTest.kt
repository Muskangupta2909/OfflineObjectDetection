package com.example.offlineobjectdetection

import android.content.pm.PackageManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Checks the offline/privacy guarantees and component exposure of the installed app. */
@RunWith(AndroidJUnit4::class)
class PrivacyAndManifestTest {

    private val context = TestSupport.appContext
    private val pm = context.packageManager

    @Suppress("DEPRECATION")
    private val info = pm.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS or PackageManager.GET_ACTIVITIES)
    private val permissions = info.requestedPermissions.orEmpty().toSet()

    @Test
    fun noInternetPermission_soTheAppCannotUseTheNetwork() {
        assertFalse("INTERNET must not be requested: $permissions", "android.permission.INTERNET" in permissions)
        assertEquals(PackageManager.PERMISSION_DENIED, context.checkSelfPermission("android.permission.INTERNET"))
    }

    @Test
    fun noModelDownloadOrLocationPermissions() {
        val forbidden = listOf(
            "android.permission.FOREGROUND_SERVICE",
            "android.permission.FOREGROUND_SERVICE_DATA_SYNC",
            "android.permission.ACCESS_FINE_LOCATION",
            "android.permission.ACCESS_COARSE_LOCATION",
            "android.permission.RECORD_AUDIO",
            "android.permission.READ_EXTERNAL_STORAGE",
            "android.permission.WRITE_EXTERNAL_STORAGE",
        )
        val present = forbidden.filter { it in permissions }
        assertTrue("Unexpected permissions: $present", present.isEmpty())
    }

    @Test
    fun cameraPermissionIsDeclared() {
        assertTrue("android.permission.CAMERA" in permissions)
    }

    @Test
    fun onlyTheLauncherActivityIsExported() {
        val exported = info.activities.orEmpty()
            .filter { it.exported && it.packageName == context.packageName && it.name.startsWith(context.packageName) }
            .map { it.name }
        assertEquals(listOf("${context.packageName}.MainActivity"), exported)
    }

    @Test
    fun bundledModelsArePresentInAssets() {
        val assets = context.assets.list("").orEmpty().toSet()
        assertTrue("efficientdet_lite0.tflite" in assets)
        assertTrue("efficientdet_lite0_labels.txt" in assets)
    }
}
