package io.github.nrshafi.kerf.tools.sorter

import io.github.nrshafi.kerf.core.storage.SafeFileOps
import io.github.nrshafi.kerf.core.storage.TrashManager
import java.io.IOException
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.Paths
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class SortPlanner(
    private val zoneId: ZoneId = ZoneId.systemDefault(),
    private val isPathExcluded: (Path) -> Boolean = { false },
) {
    private val yearMonthFormatter = DateTimeFormatter.ofPattern("yyyy-MM", Locale.US)

    private data class RootPlanTarget(
        val rootDir: Path,
        val sourceId: SortSourceId,
        val label: String,
    )

    fun plan(
        sourceRoots: Map<SortSourceId, Path>,
        config: SorterConfig,
    ): SortPlan {
        val planned = mutableListOf<PlannedMove>()
        val reservedDestinations = mutableSetOf<String>()
        val seenRoots = mutableSetOf<Path>()
        var skippedCount = 0

        val targets = mutableListOf<RootPlanTarget>()
        for ((sourceId, rootDir) in sourceRoots) {
            val sourceEnabled = when (sourceId) {
                SortSourceId.DOWNLOADS -> config.downloadsEnabled
                SortSourceId.SCREENSHOTS -> config.screenshotsEnabled
            }
            if (!sourceEnabled) continue
            targets.add(
                RootPlanTarget(
                    rootDir = rootDir,
                    sourceId = sourceId,
                    label = if (sourceId == SortSourceId.DOWNLOADS) "Download" else "Screenshots",
                ),
            )
        }

        for (custom in config.customSources) {
            if (!custom.enabled) continue
            val customPath = try {
                Paths.get(custom.path)
            } catch (_: InvalidPathException) {
                skippedCount++
                continue
            }
            targets.add(
                RootPlanTarget(
                    rootDir = customPath,
                    sourceId = SortSourceId.DOWNLOADS,
                    label = custom.label.ifBlank { customPath.fileName?.toString() ?: "Custom" },
                ),
            )
        }

        for (target in targets) {
            val rootDir = target.rootDir.toAbsolutePath().normalize()
            if (!seenRoots.add(rootDir)) continue
            if (Files.isSymbolicLink(rootDir) || !Files.isDirectory(rootDir, LinkOption.NOFOLLOW_LINKS)) continue
            if (TrashManager.isInsideTrash(rootDir) || isPathExcluded(rootDir)) {
                skippedCount++
                continue
            }

            val activeRules = config.rules
                .filter { it.source == target.sourceId && it.enabled }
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
                val normEntry = entry.toAbsolutePath().normalize()
                if (TrashManager.isInsideTrash(normEntry) || isPathExcluded(normEntry)) {
                    skippedCount++
                    continue
                }
                val fileName = normEntry.fileName?.toString().orEmpty()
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
                    Files.getLastModifiedTime(normEntry, LinkOption.NOFOLLOW_LINKS).toMillis()
                } catch (_: IOException) {
                    System.currentTimeMillis()
                }
                val sizeBytes = try {
                    Files.size(normEntry)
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

                val normTargetDir = targetDir.toAbsolutePath().normalize()
                if (normTargetDir == rootDir || isPathExcluded(normTargetDir)) {
                    skippedCount++
                    continue
                }

                val resolvedTarget = SafeFileOps.resolveUniquePath(
                    targetDir = normTargetDir,
                    fileName = fileName,
                    reservedPaths = reservedDestinations,
                ).toAbsolutePath().normalize()
                if (isPathExcluded(resolvedTarget)) {
                    skippedCount++
                    continue
                }

                val bucketLabel = buildString {
                    append(target.label)
                    if (bucketParts.isNotEmpty()) {
                        append("/")
                        append(bucketParts.joinToString("/"))
                    }
                }
                planned.add(
                    PlannedMove(
                        id = normEntry.toString(),
                        source = target.sourceId,
                        ruleId = matchedRule.id,
                        ruleName = matchedRule.name,
                        originalPath = normEntry.toString(),
                        destinationPath = resolvedTarget.toString(),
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
