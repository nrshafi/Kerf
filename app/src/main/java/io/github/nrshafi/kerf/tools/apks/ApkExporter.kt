package io.github.nrshafi.kerf.tools.apks

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import io.github.nrshafi.kerf.core.storage.SafeFileOps
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object ApkExporter {
    private const val BUFFER_BYTES = 64 * 1024

    fun listInstalledApps(packageManager: PackageManager): List<InstalledAppItem> {
        val packages = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getInstalledPackages(PackageManager.PackageInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            packageManager.getInstalledPackages(0)
        }
        return packages.mapNotNull { info ->
            val appInfo = info.applicationInfo ?: return@mapNotNull null
            val sourceDir = appInfo.sourceDir ?: return@mapNotNull null
            val sourceFile = File(sourceDir)
            if (!sourceFile.exists() || !sourceFile.canRead()) return@mapNotNull null
            val splits = appInfo.splitSourceDirs?.filter { File(it).exists() } ?: emptyList()
            val totalSize = sourceFile.length() + splits.sumOf { File(it).length() }
            val label = try {
                appInfo.loadLabel(packageManager).toString().ifBlank { info.packageName }
            } catch (_: Exception) {
                info.packageName
            }
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
            InstalledAppItem(
                packageName = info.packageName,
                appLabel = label,
                versionName = info.versionName,
                versionCode = PackageInfoCompat.getLongVersionCode(info),
                sourcePath = sourceDir,
                splitPaths = splits,
                totalSizeBytes = totalSize,
                isSystemApp = isSystem,
            )
        }.sortedBy { it.appLabel.lowercase() }
    }

    fun sanitizeExportStem(label: String, versionName: String?): String {
        val cleanLabel = label
            .replace(Regex("[^a-zA-Z0-9._-]+"), "_")
            .trim('_', '.')
            .ifBlank { "app" }
            .take(48)
        val cleanVersion = versionName
            ?.replace(Regex("[^a-zA-Z0-9._-]+"), "_")
            ?.trim('_', '.')
            ?.take(20)
            .orEmpty()
        return if (cleanVersion.isNotEmpty()) "${cleanLabel}_v$cleanVersion" else cleanLabel
    }

    fun exportToDirectory(app: InstalledAppItem, outputDir: Path): ExportedApkResult {
        Files.createDirectories(outputDir)
        val stem = sanitizeExportStem(app.appLabel, app.versionName)
        val isSplit = app.splitPaths.isNotEmpty()
        val targetName = if (isSplit) "$stem.zip" else "$stem.apk"
        val targetPath = SafeFileOps.resolveUniquePath(outputDir, targetName)
        val buffer = ByteArray(BUFFER_BYTES)

        if (!isSplit) {
            FileInputStream(app.sourcePath).use { input ->
                FileOutputStream(targetPath.toFile()).use { output ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            }
        } else {
            ZipOutputStream(BufferedOutputStream(FileOutputStream(targetPath.toFile()))).use { zos ->
                // APKs are already ZIP-compressed internally; store for fast, compact bundling.
                zos.setLevel(Deflater.NO_COMPRESSION)
                val allParts = listOf(app.sourcePath) + app.splitPaths
                val usedNames = mutableSetOf<String>()
                for ((index, partPath) in allParts.withIndex()) {
                    val rawName = File(partPath).name.ifBlank {
                        if (index == 0) "base.apk" else "split_$index.apk"
                    }
                    val entryName = if (usedNames.add(rawName)) rawName else "${index}_$rawName"
                    zos.putNextEntry(ZipEntry(entryName))
                    FileInputStream(partPath).use { input ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            zos.write(buffer, 0, read)
                        }
                    }
                    zos.closeEntry()
                }
                zos.finish()
            }
        }
        return ExportedApkResult(
            appLabel = app.appLabel,
            outputPath = targetPath.toString(),
            isSplitBundle = isSplit,
            sizeBytes = Files.size(targetPath),
        )
    }
}
