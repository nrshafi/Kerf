package io.github.nrshafi.kerf.tools.appinspect

import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.PermissionInfo
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import androidx.core.content.pm.PermissionInfoCompat
import java.io.File
import java.util.Locale

class AppInspectorRepository {
    fun listInstalledApps(
        pm: PackageManager,
        includeSystem: Boolean,
    ): List<InstalledAppSummary> {
        val packages = getInstalledPackagesCompat(pm)
        return packages.mapNotNull { info ->
            val appInfo = info.applicationInfo ?: return@mapNotNull null
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            if (!includeSystem && isSystem) return@mapNotNull null
            toSummary(pm, info, appInfo)
        }.sortedWith(
            compareBy<InstalledAppSummary> { it.label.lowercase(Locale.ROOT) }
                .thenBy { it.packageName },
        )
    }

    fun inspectPackage(pm: PackageManager, packageName: String): AppInspectDetail? {
        val flags = PackageManager.GET_PERMISSIONS or
            PackageManager.GET_ACTIVITIES or
            PackageManager.GET_SERVICES or
            PackageManager.GET_RECEIVERS or
            PackageManager.GET_PROVIDERS or
            PackageManager.GET_SIGNING_CERTIFICATES
        val info = getPackageInfoCompat(pm, packageName, flags) ?: return null
        val appInfo = info.applicationInfo ?: return null
        val summary = toSummary(pm, info, appInfo)

        val requested = info.requestedPermissions.orEmpty()
        val reqFlags = info.requestedPermissionsFlags
        val permissions = requested.mapIndexed { idx, permName ->
            val isGranted = reqFlags != null &&
                idx < reqFlags.size &&
                (reqFlags[idx] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0
            val isDangerous = try {
                val permInfo = pm.getPermissionInfo(permName, 0)
                PermissionInfoCompat.getProtection(permInfo) == PermissionInfo.PROTECTION_DANGEROUS
            } catch (_: Exception) {
                false
            }
            AppPermissionEntry(
                name = permName,
                shortName = AppInspectorLogic.shortPermissionName(permName),
                isDangerous = isDangerous,
                isGranted = isGranted,
            )
        }.sortedWith(
            compareByDescending<AppPermissionEntry> { it.isDangerous }
                .thenByDescending { it.isGranted }
                .thenBy { it.shortName },
        )

        val components = mutableListOf<AppComponentEntry>()
        info.activities?.forEach { act ->
            components.add(AppComponentEntry("Activity", act.name, act.exported, act.permission))
        }
        info.services?.forEach { srv ->
            components.add(AppComponentEntry("Service", srv.name, srv.exported, srv.permission))
        }
        info.receivers?.forEach { rcv ->
            components.add(AppComponentEntry("Receiver", rcv.name, rcv.exported, rcv.permission))
        }
        info.providers?.forEach { prv ->
            val perm = prv.readPermission ?: prv.writePermission
            components.add(AppComponentEntry("Provider", prv.name, prv.exported, perm))
        }
        val sortedComponents = components.sortedWith(
            compareByDescending<AppComponentEntry> { it.isUnguardedExported }
                .thenByDescending { it.exported }
                .thenBy { it.kind }
                .thenBy { it.name },
        )

        val signingInfo = info.signingInfo
        val hasMultipleSigners = signingInfo?.hasMultipleSigners() == true
        val rawSigners = when {
            signingInfo == null -> emptyList()
            hasMultipleSigners -> signingInfo.apkContentsSigners.orEmpty().toList()
            else -> signingInfo.signingCertificateHistory.orEmpty().toList()
        }
        val certs = rawSigners.map { sig ->
            AppInspectorLogic.formatCertSha256(sig.toByteArray())
        }.distinct()

        return AppInspectDetail(
            summary = summary,
            permissions = permissions,
            components = sortedComponents,
            signingCertSha256List = certs,
            hasMultipleSigners = hasMultipleSigners,
            dangerousCount = permissions.count { it.isDangerous },
            grantedDangerousCount = permissions.count { it.isDangerous && it.isGranted },
            unguardedExportedCount = sortedComponents.count { it.isUnguardedExported },
        )
    }

    private fun toSummary(
        pm: PackageManager,
        info: PackageInfo,
        appInfo: ApplicationInfo,
    ): InstalledAppSummary {
        val label = try {
            appInfo.loadLabel(pm).toString().takeIf { it.isNotBlank() } ?: info.packageName
        } catch (_: Exception) {
            info.packageName
        }
        val baseFile = appInfo.sourceDir?.let { File(it) }
        val splitFiles = appInfo.splitSourceDirs.orEmpty().map { File(it) }
        val totalSize = (listOfNotNull(baseFile) + splitFiles).sumOf { f ->
            try {
                if (f.exists()) f.length() else 0L
            } catch (_: SecurityException) {
                0L
            }
        }
        return InstalledAppSummary(
            packageName = info.packageName,
            label = label,
            versionName = info.versionName ?: "—",
            versionCode = PackageInfoCompat.getLongVersionCode(info),
            minSdk = appInfo.minSdkVersion,
            targetSdk = appInfo.targetSdkVersion,
            isSystemApp = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
            isDebuggable = (appInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0,
            allowBackup = (appInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP) != 0,
            splitCount = splitFiles.size,
            apkSizeBytes = totalSize,
        )
    }

    private fun getInstalledPackagesCompat(pm: PackageManager): List<PackageInfo> {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(0)
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun getPackageInfoCompat(pm: PackageManager, packageName: String, flags: Int): PackageInfo? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, flags)
            }
        } catch (_: Exception) {
            null
        }
    }
}
