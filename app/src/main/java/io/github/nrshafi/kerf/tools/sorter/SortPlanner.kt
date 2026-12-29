package io.github.nrshafi.kerf.tools.sorter

import io.github.nrshafi.kerf.core.storage.SafeFileOps
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class SortPlanner(
    private val zoneId: ZoneId = ZoneId.systemDefault(),
) {
    private val yearMonthFormatter = DateTimeFormatter.ofPattern("yyyy-MM", Locale.US)

    fun plan(
        sourceRoots: Map<SortSourceId, Path>,
        config: SorterConfig,
    ): SortPlan {
        val planned = mutableListOf<PlannedMove>()
        val reservedDestinations = mutableSetOf<String>()
        var skippedCount = 0

        for ((sourceId, rootDir) in sourceRoots) {
            val sourceEnabled = when (sourceId) {
                SortSourceId.DOWNLOADS -> config.downloadsEnabled
                SortSourceId.SCREENSHOTS -> config.screenshotsEnabled
            }
            if (!sourceEnabled) continue
            if (!Files.isDirectory(rootDir, LinkOption.NOFOLLOW_LINKS)) continue

            val activeRules = config.rules
                .filter { it.source == sourceId && it.enabled }
                .sortedByDescending { if (it.nameContains.isNotBlank()) 1 else 0 }
            if (activeRules.isEmpty()) continue

            val entries = try {
                Files.list(rootDir).use { stream ->
                    stream.sorted().collect(java.util.stream.Collectors.toList())
                }
            } catch (_: IOException) {
                continue
            } catch (_: SecurityException) {
                continue
            }

            for (entry in entries) {
                if (Files.isSymbolicLink(entry) || !Files.isRegularFile(entry, LinkOption.NOFOLLOW_LINKS)) {
                    skippedCount++
                    continue
                }
                val fileName = entry.fileName?.toString().orEmpty()
                if (fileName.isBlank() || fileName.startsWith(".")) {
                    skippedCount++
                    continue
                }
                val extension = fileName.substringAfterLast('.', "").lowercase(Locale.US)
                if (extension in DefaultSortRules.ignoredPartialExtensions) {
                    skippedCount++
                    continue
                }
                val matchedRule = activeRules.firstOrNull { rule ->
                    val cleanedExts = rule.extensions.map { it.trim().lowercase(Locale.US) }.filter { it.isNotEmpty() }
                    val pattern = rule.nameContains.trim()
                    if (cleanedExts.isEmpty() && pattern.isEmpty()) {
                        false
                    } else {
                        val extOk = cleanedExts.isEmpty() || extension in cleanedExts
                        val nameOk = pattern.isEmpty() || fileName.contains(pattern, ignoreCase = true)
                        extOk && nameOk
                    }
                }
                if (matchedRule == null) {
                    skippedCount++
                    continue
                }

                val lastModifiedMillis = try {
                    Files.getLastModifiedTime(entry, LinkOption.NOFOLLOW_LINKS).toMillis()
                } catch (_: IOException) {
                    System.currentTimeMillis()
                }
                val sizeBytes = try {
                    Files.size(entry)
                } catch (_: IOException) {
                    0L
                }

                var targetDir = rootDir
                val bucketParts = mutableListOf<String>()
                val sanitizedSub = matchedRule.destinationSubfolder.trim().trim('/', '\\')
                if (sanitizedSub.isNotEmpty() && !sanitizedSub.contains("..")) {
                    targetDir = targetDir.resolve(sanitizedSub)
                    bucketParts.add(sanitizedSub)
                }
                if (matchedRule.groupByYearMonth) {
                    val ym = Instant.ofEpochMilli(lastModifiedMillis)
                        .atZone(zoneId)
                        .format(yearMonthFormatter)
                    targetDir = targetDir.resolve(ym)
                    bucketParts.add(ym)
                }

                if (targetDir.toAbsolutePath().normalize() == rootDir.toAbsolutePath().normalize()) {
                    skippedCount++
                    continue
                }

                val resolvedTarget = SafeFileOps.resolveUniquePath(
                    targetDir = targetDir,
                    fileName = fileName,
                    reservedPaths = reservedDestinations,
                )
                val bucketLabel = buildString {
                    append(if (sourceId == SortSourceId.DOWNLOADS) "Download" else "Screenshots")
                    if (bucketParts.isNotEmpty()) {
                        append("/")
                        append(bucketParts.joinToString("/"))
                    }
                }
                planned.add(
                    PlannedMove(
                        id = entry.toAbsolutePath().normalize().toString(),
                        source = sourceId,
                        ruleId = matchedRule.id,
                        ruleName = matchedRule.name,
                        originalPath = entry.toAbsolutePath().normalize().toString(),
                        destinationPath = resolvedTarget.toAbsolutePath().normalize().toString(),
                        fileName = fileName,
                        sizeBytes = sizeBytes,
                        destinationBucket = bucketLabel,
                        included = true,
                    ),
                )
            }
        }
        return SortPlan(items = planned, skippedCount = skippedCount)
    }
}
