package io.github.nrshafi.kerf.tools.appinspect

import java.nio.charset.StandardCharsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppInspectorLogicTest {
    @Test
    fun formatsPermissionsCertsAndUnguardedComponentsAndReport() {
        assertEquals("CAMERA", AppInspectorLogic.shortPermissionName("android.permission.CAMERA"))
        assertEquals("CUSTOM_PERM", AppInspectorLogic.shortPermissionName("CUSTOM_PERM"))

        val certHex = AppInspectorLogic.formatCertSha256("kerf".toByteArray(StandardCharsets.UTF_8))
        val parts = certHex.split(':')
        assertEquals(32, parts.size)
        assertTrue(parts.all { it.length == 2 && it.all { ch -> ch in '0'..'9' || ch in 'A'..'F' } })

        assertTrue(AppInspectorLogic.classifyUnguardedExported(exported = true, requiredPermission = null))
        assertTrue(AppInspectorLogic.classifyUnguardedExported(exported = true, requiredPermission = "  "))
        assertFalse(AppInspectorLogic.classifyUnguardedExported(exported = true, requiredPermission = "android.permission.BIND_JOB_SERVICE"))
        assertFalse(AppInspectorLogic.classifyUnguardedExported(exported = false, requiredPermission = null))

        val detail = AppInspectDetail(
            summary = InstalledAppSummary(
                packageName = "io.github.nrshafi.kerf",
                label = "Kerf",
                versionName = "0.9.0",
                versionCode = 9L,
                minSdk = 29,
                targetSdk = 37,
                isSystemApp = false,
                isDebuggable = false,
                allowBackup = true,
                splitCount = 0,
                apkSizeBytes = 3_000_000L,
            ),
            permissions = listOf(AppPermissionEntry("android.permission.CAMERA", "CAMERA", isDangerous = true, isGranted = false)),
            components = listOf(AppComponentEntry("Activity", ".MainActivity", exported = true, requiredPermission = null)),
            signingCertSha256List = listOf(certHex),
            hasMultipleSigners = false,
            dangerousCount = 1,
            grantedDangerousCount = 0,
            unguardedExportedCount = 1,
        )
        val report = AppInspectorLogic.buildTextReport(detail)
        assertTrue(report.contains("io.github.nrshafi.kerf"))
        assertTrue(report.contains("[DENIED] android.permission.CAMERA"))
        assertTrue(report.contains("[Activity] .MainActivity"))
        assertTrue(report.contains(certHex))
    }
}
