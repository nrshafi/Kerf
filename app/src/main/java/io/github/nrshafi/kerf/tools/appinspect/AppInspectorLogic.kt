package io.github.nrshafi.kerf.tools.appinspect

import java.security.MessageDigest
import java.util.Locale

object AppInspectorLogic {
    fun shortPermissionName(fullName: String): String {
        val trimmed = fullName.trim()
        return if (trimmed.contains('.')) trimmed.substringAfterLast('.') else trimmed
    }

    fun formatCertSha256(certBytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(certBytes)
        return digest.joinToString(":") { byte ->
            String.format(Locale.US, "%02X", byte.toInt() and 0xFF)
        }
    }

    fun classifyUnguardedExported(exported: Boolean, requiredPermission: String?): Boolean {
        return exported && requiredPermission.isNullOrBlank()
    }

    fun buildTextReport(detail: AppInspectDetail): String {
        val s = detail.summary
        return buildString {
            appendLine("Kerf App Inspection Report")
            appendLine("App: ${s.label} (${s.packageName})")
            appendLine("Version: ${s.versionName} (${s.versionCode})")
            appendLine("SDK: min ${s.minSdk} / target ${s.targetSdk}")
            appendLine("Flags: system=${s.isSystemApp}, debuggable=${s.isDebuggable}, allowBackup=${s.allowBackup}, splits=${s.splitCount}")
            appendLine("Permissions: ${detail.permissions.size} total, ${detail.dangerousCount} dangerous (${detail.grantedDangerousCount} granted)")
            appendLine("Components: ${detail.components.size} total, ${detail.unguardedExportedCount} exported without permission")
            if (detail.signingCertSha256List.isNotEmpty()) {
                appendLine("Signing Cert SHA-256 (multiple=${detail.hasMultipleSigners}):")
                detail.signingCertSha256List.forEach { cert ->
                    appendLine("  $cert")
                }
            }
            val dangerous = detail.permissions.filter { it.isDangerous }
            if (dangerous.isNotEmpty()) {
                appendLine()
                appendLine("Dangerous permissions:")
                dangerous.forEach { perm ->
                    val status = if (perm.isGranted) "GRANTED" else "DENIED"
                    appendLine("  [$status] ${perm.name}")
                }
            }
            val unguarded = detail.components.filter { it.isUnguardedExported }
            if (unguarded.isNotEmpty()) {
                appendLine()
                appendLine("Unguarded exported components:")
                unguarded.forEach { comp ->
                    appendLine("  [${comp.kind}] ${comp.name}")
                }
            }
        }.trimEnd()
    }
}
