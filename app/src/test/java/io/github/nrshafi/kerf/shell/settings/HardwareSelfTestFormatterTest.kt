package io.github.nrshafi.kerf.shell.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HardwareSelfTestFormatterTest {

    @Test
    fun auditPassesWhenOnlyAllowedPermissionsRequested() {
        val audit = HardwareSelfTestFormatter.auditRequestedPermissions(
            arrayOf(
                "android.permission.MANAGE_EXTERNAL_STORAGE",
                "android.permission.READ_MEDIA_IMAGES",
                "android.permission.QUERY_ALL_PACKAGES",
                "android.permission.VIBRATE",
            ),
        )
        assertTrue(audit.isOfflineClean)
        assertTrue(audit.isAllForbiddenAbsent)
        assertEquals(4, audit.requestedCount)
    }

    @Test
    fun auditFlagsInternetAndAccessibilityAsForbidden() {
        val audit = HardwareSelfTestFormatter.auditRequestedPermissions(
            arrayOf(
                "android.permission.INTERNET",
                "android.permission.BIND_ACCESSIBILITY_SERVICE",
                "android.permission.VIBRATE",
            ),
        )
        assertFalse(audit.isOfflineClean)
        assertFalse(audit.isAllForbiddenAbsent)
        assertEquals(
            listOf("android.permission.BIND_ACCESSIBILITY_SERVICE", "android.permission.INTERNET"),
            audit.forbiddenFound,
        )
    }

    @Test
    fun formatReportIncludesDeviceMetadataChecksAndSummary() {
        val report = HardwareSelfTestFormatter.formatReport(
            appVersionName = "0.11.0",
            appVersionCode = 12,
            deviceModel = "Google Pixel 9",
            androidRelease = "16",
            sdkInt = 36,
            checks = listOf(
                SelfTestCheck("Os.lstat", SelfTestStatus.PASS, "allocated=4096 B"),
                SelfTestCheck("Shizuku", SelfTestStatus.INFO, "Not running"),
            ),
            timestampMillis = 0L,
        )
        assertTrue(report.contains("0.11.0 (12)"))
        assertTrue(report.contains("Google Pixel 9"))
        assertTrue(report.contains("[PASS] Os.lstat"))
        assertTrue(report.contains("[INFO] Shizuku"))
        assertTrue(report.contains("Summary: 1 PASS, 0 WARN, 1 INFO"))
    }
}
