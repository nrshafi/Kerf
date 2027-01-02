package io.github.nrshafi.kerf.shell.settings

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.MediaCodecList
import android.os.Build
import android.system.Os
import androidx.core.content.FileProvider
import io.github.nrshafi.kerf.core.shizuku.ShizukuBridge
import java.io.File
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class SelfTestStatus(val label: String) {
    PASS("PASS"),
    WARN("WARN"),
    INFO("INFO"),
}

data class SelfTestCheck(
    val title: String,
    val status: SelfTestStatus,
    val detail: String,
)

data class ForbiddenPermissionAudit(
    val forbiddenFound: List<String>,
    val requestedCount: Int,
) {
    val isOfflineClean: Boolean
        get() = forbiddenFound.none { it == "android.permission.INTERNET" || it == "android.permission.ACCESS_NETWORK_STATE" }

    val isAllForbiddenAbsent: Boolean
        get() = forbiddenFound.isEmpty()
}

object HardwareSelfTestFormatter {
    val FORBIDDEN_PERMISSIONS: Set<String> = setOf(
        "android.permission.INTERNET",
        "android.permission.ACCESS_NETWORK_STATE",
        "android.permission.BIND_ACCESSIBILITY_SERVICE",
        "android.permission.CAMERA",
        "android.permission.WRITE_SETTINGS",
        "android.permission.FOREGROUND_SERVICE",
        "android.permission.SYSTEM_ALERT_WINDOW",
    )

    fun auditRequestedPermissions(requestedPermissions: Array<String>?): ForbiddenPermissionAudit {
        val list = requestedPermissions?.toList().orEmpty()
        val found = list.filter { it in FORBIDDEN_PERMISSIONS }.distinct().sorted()
        return ForbiddenPermissionAudit(
            forbiddenFound = found,
            requestedCount = list.size,
        )
    }

    fun formatReport(
        appVersionName: String,
        appVersionCode: Int,
        deviceModel: String,
        androidRelease: String,
        sdkInt: Int,
        checks: List<SelfTestCheck>,
        timestampMillis: Long = System.currentTimeMillis(),
    ): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US)
        val sb = StringBuilder()
        sb.appendLine("Kerf Hardware Self-Test & QA Report")
        sb.appendLine("Version: $appVersionName ($appVersionCode)")
        sb.appendLine("Device: $deviceModel | Android $androidRelease (API $sdkInt)")
        sb.appendLine("Run at: ${fmt.format(Date(timestampMillis))}")
        sb.appendLine("---")
        for (check in checks) {
            sb.appendLine("[${check.status.label}] ${check.title}")
            sb.appendLine("  ${check.detail}")
        }
        val passCount = checks.count { it.status == SelfTestStatus.PASS }
        val warnCount = checks.count { it.status == SelfTestStatus.WARN }
        val infoCount = checks.count { it.status == SelfTestStatus.INFO }
        sb.appendLine("---")
        sb.appendLine("Summary: $passCount PASS, $warnCount WARN, $infoCount INFO")
        return sb.toString().trimEnd()
    }
}

object HardwareSelfTestRunner {
    private val MEDIA_MIMETYPES = listOf(
        "H.264" to "video/avc",
        "HEVC" to "video/hevc",
        "VP9" to "video/x-vnd.on2.vp9",
        "Opus" to "audio/opus",
    )

    fun auditManifestPermissions(context: Context): ForbiddenPermissionAudit {
        return try {
            @Suppress("DEPRECATION")
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()),
                )
            } else {
                context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
            }
            HardwareSelfTestFormatter.auditRequestedPermissions(pkgInfo.requestedPermissions)
        } catch (_: Exception) {
            ForbiddenPermissionAudit(emptyList(), 0)
        }
    }

    fun runAll(
        context: Context,
        shizukuBridge: ShizukuBridge,
        isAutoClickerRunnerAttached: Boolean,
    ): List<SelfTestCheck> {
        val checks = mutableListOf<SelfTestCheck>()
        checks += checkOsLstatBlocks(context)
        checks += checkFileProviderRoundTrip(context)
        checks += checkMediaCodecMatrix()
        checks += checkRearTorch(context)
        checks += checkShizukuState(shizukuBridge)
        checks += checkAutoClickerSafety(context, isAutoClickerRunnerAttached)
        checks += checkForbiddenPermissions(context)
        return checks
    }

    private fun checkOsLstatBlocks(context: Context): SelfTestCheck {
        val tmp = File(context.cacheDir, "kerf_selftest_lstat.bin")
        return try {
            tmp.writeBytes(ByteArray(4096) { 0x4B })
            val st = Os.lstat(tmp.absolutePath)
            val allocatedBytes = st.st_blocks * 512L
            if (allocatedBytes > 0L) {
                SelfTestCheck(
                    title = "Os.lstat disk blocks",
                    status = SelfTestStatus.PASS,
                    detail = "st_size=${st.st_size} B, allocated=${allocatedBytes} B (st_blocks=${st.st_blocks})",
                )
            } else {
                SelfTestCheck(
                    title = "Os.lstat disk blocks",
                    status = SelfTestStatus.WARN,
                    detail = "Filesystem reported st_blocks=0; scanner falls back to apparent size",
                )
            }
        } catch (ex: Exception) {
            SelfTestCheck(
                title = "Os.lstat disk blocks",
                status = SelfTestStatus.WARN,
                detail = "Probe failed: ${ex.message ?: ex.javaClass.simpleName}",
            )
        } finally {
            tmp.delete()
        }
    }

    private fun checkFileProviderRoundTrip(context: Context): SelfTestCheck {
        val tmp = File(context.cacheDir, "kerf_selftest_fp.txt")
        val payload = "kerf-fileprovider-selftest-ok".toByteArray(StandardCharsets.UTF_8)
        return try {
            tmp.writeBytes(payload)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", tmp)
            val readBack = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            if (readBack != null && readBack.contentEquals(payload)) {
                SelfTestCheck(
                    title = "FileProvider URI round-trip",
                    status = SelfTestStatus.PASS,
                    detail = "Verified content:// read-back (${payload.size} B)",
                )
            } else {
                SelfTestCheck(
                    title = "FileProvider URI round-trip",
                    status = SelfTestStatus.WARN,
                    detail = "Read-back mismatch or null stream",
                )
            }
        } catch (ex: Exception) {
            SelfTestCheck(
                title = "FileProvider URI round-trip",
                status = SelfTestStatus.WARN,
                detail = "Round-trip failed: ${ex.message ?: ex.javaClass.simpleName}",
            )
        } finally {
            tmp.delete()
        }
    }

    private fun checkMediaCodecMatrix(): SelfTestCheck {
        return try {
            val infos = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            val summary = MEDIA_MIMETYPES.joinToString("; ") { (label, mime) ->
                val matches = infos.filter { info ->
                    !info.isAlias && info.supportedTypes.any { it.equals(mime, ignoreCase = true) }
                }
                val hwEnc = matches.any { it.isEncoder && it.isHardwareAccelerated }
                val swEnc = matches.any { it.isEncoder && !it.isHardwareAccelerated }
                val hwDec = matches.any { !it.isEncoder && it.isHardwareAccelerated }
                val swDec = matches.any { !it.isEncoder && !it.isHardwareAccelerated }
                val enc = when {
                    hwEnc -> "HW"
                    swEnc -> "SW"
                    else -> "no"
                }
                val dec = when {
                    hwDec -> "HW"
                    swDec -> "SW"
                    else -> "no"
                }
                "$label(enc:$enc/dec:$dec)"
            }
            SelfTestCheck(
                title = "MediaCodec matrix",
                status = SelfTestStatus.INFO,
                detail = summary,
            )
        } catch (ex: Exception) {
            SelfTestCheck(
                title = "MediaCodec matrix",
                status = SelfTestStatus.WARN,
                detail = "Codec query failed: ${ex.message ?: ex.javaClass.simpleName}",
            )
        }
    }

    private fun checkRearTorch(context: Context): SelfTestCheck {
        return try {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
                ?: return SelfTestCheck(
                    title = "Rear flash / torch",
                    status = SelfTestStatus.INFO,
                    detail = "CameraManager unavailable",
                )
            val rearId = cm.cameraIdList.firstOrNull { id ->
                val chars = cm.getCameraCharacteristics(id)
                chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK &&
                    chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
            if (rearId == null) {
                return SelfTestCheck(
                    title = "Rear flash / torch",
                    status = SelfTestStatus.INFO,
                    detail = "No rear flash unit detected",
                )
            }
            val chars = cm.getCameraCharacteristics(rearId)
            val detail = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val maxLevel = chars.get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) ?: 1
                val defLevel = chars.get(CameraCharacteristics.FLASH_INFO_STRENGTH_DEFAULT_LEVEL) ?: 1
                "Present (cameraId=$rearId, variable strength default=$defLevel / max=$maxLevel)"
            } else {
                "Present (cameraId=$rearId, binary on/off on API ${Build.VERSION.SDK_INT})"
            }
            SelfTestCheck(
                title = "Rear flash / torch",
                status = SelfTestStatus.PASS,
                detail = detail,
            )
        } catch (ex: Exception) {
            SelfTestCheck(
                title = "Rear flash / torch",
                status = SelfTestStatus.WARN,
                detail = "Flash check failed: ${ex.message ?: ex.javaClass.simpleName}",
            )
        }
    }

    private fun checkShizukuState(shizukuBridge: ShizukuBridge): SelfTestCheck {
        shizukuBridge.refresh()
        val label = shizukuBridge.state.value.shortLabel
        return SelfTestCheck(
            title = "Shizuku / Sui bridge",
            status = if (label.startsWith("Ready")) SelfTestStatus.PASS else SelfTestStatus.INFO,
            detail = label,
        )
    }

    private fun checkAutoClickerSafety(
        context: Context,
        isAutoClickerRunnerAttached: Boolean,
    ): SelfTestCheck {
        val audit = auditManifestPermissions(context)
        val hasAccessibility = "android.permission.BIND_ACCESSIBILITY_SERVICE" in audit.forbiddenFound
        val hasOverlay = "android.permission.SYSTEM_ALERT_WINDOW" in audit.forbiddenFound
        return when {
            hasAccessibility || hasOverlay -> SelfTestCheck(
                title = "Auto Clicker safety audit",
                status = SelfTestStatus.WARN,
                detail = "Unexpected high-risk permission(s): ${audit.forbiddenFound.joinToString()}",
            )
            isAutoClickerRunnerAttached -> SelfTestCheck(
                title = "Auto Clicker safety audit",
                status = SelfTestStatus.PASS,
                detail = "Shizuku-only runner attached; zero AccessibilityService and zero SYSTEM_ALERT_WINDOW",
            )
            else -> SelfTestCheck(
                title = "Auto Clicker safety audit",
                status = SelfTestStatus.INFO,
                detail = "Zero AccessibilityService and zero SYSTEM_ALERT_WINDOW (runner initializes on launch)",
            )
        }
    }

    private fun checkForbiddenPermissions(context: Context): SelfTestCheck {
        val audit = auditManifestPermissions(context)
        return if (audit.isAllForbiddenAbsent) {
            SelfTestCheck(
                title = "Zero-network & forbidden permissions",
                status = SelfTestStatus.PASS,
                detail = "All 7 forbidden permissions absent (INTERNET, ACCESS_NETWORK_STATE, BIND_ACCESSIBILITY_SERVICE, CAMERA, WRITE_SETTINGS, FOREGROUND_SERVICE, SYSTEM_ALERT_WINDOW); ${audit.requestedCount} total requested",
            )
        } else {
            SelfTestCheck(
                title = "Zero-network & forbidden permissions",
                status = SelfTestStatus.WARN,
                detail = "Forbidden permission(s) found: ${audit.forbiddenFound.joinToString()}",
            )
        }
    }
}
