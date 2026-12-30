package io.github.nrshafi.kerf.tools.renamer

import io.github.nrshafi.kerf.core.storage.MediaScanHelper
import io.github.nrshafi.kerf.core.storage.NoOpMediaScanHelper
import io.github.nrshafi.kerf.core.storage.SafeFileOps
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardCopyOption
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.regex.PatternSyntaxException

class BatchRenameEngine(
    private val undoStore: RenameUndoStore? = null,
    private val mediaScanHelper: MediaScanHelper = NoOpMediaScanHelper,
    private val isPathExcluded: (Path) -> Boolean = { false },
    private val clockMillis: () -> Long = System::currentTimeMillis,
) {
    fun listFolderFiles(folder: Path): List<RenameSourceFile> {
        val normFolder = folder.toAbsolutePath().normalize()
        if (!Files.exists(normFolder) || !Files.isDirectory(normFolder)) return emptyList()
        if (isPathExcluded(normFolder)) return emptyList()
        val results = mutableListOf<RenameSourceFile>()
        Files.newDirectoryStream(normFolder).use { stream ->
            for (entry in stream) {
                val norm = entry.toAbsolutePath().normalize()
                if (Files.isSymbolicLink(norm)) continue
                if (!Files.isRegularFile(norm, LinkOption.NOFOLLOW_LINKS)) continue
                if (isPathExcluded(norm)) continue
                val name = norm.fileName?.toString() ?: continue
                if (name.startsWith(".")) continue
                val mtime = try {
                    Files.getLastModifiedTime(norm, LinkOption.NOFOLLOW_LINKS).toMillis()
                } catch (_: IOException) {
                    0L
                }
                results.add(RenameSourceFile(path = norm.toString(), name = name, lastModifiedMillis = mtime))
            }
        }
        return results.sortedBy { it.name.lowercase(Locale.ROOT) }
    }

    fun plan(
        folder: Path,
        files: List<RenameSourceFile>,
        config: RenameConfig,
    ): RenamePlan {
        val normFolder = folder.toAbsolutePath().normalize()
        val compiledRegex: Regex? = if (config.useRegex && config.findText.isNotEmpty()) {
            try {
                Regex(config.findText)
            } catch (ex: PatternSyntaxException) {
                return RenamePlan(regexError = ex.description ?: "Invalid regex pattern")
            }
        } else {
            null
        }

        val extFilter = config.extensionFilter
            .split(',', ';', ' ')
            .map { it.trim().trimStart('.').lowercase(Locale.ROOT) }
            .filter { it.isNotEmpty() }
            .toSet()

        val filteredFiles = if (extFilter.isEmpty()) {
            files
        } else {
            files.filter { file ->
                val ext = file.name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                ext in extFilter
            }
        }

        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val rawPlanned = mutableListOf<Pair<RenameSourceFile, String>>()
        for ((index, file) in filteredFiles.withIndex()) {
            val counter = config.startNumber + index
            val paddedCounter = counter.toString().padStart(config.padDigits.coerceIn(1, 6), '0')
            val dateStr = if (file.lastModifiedMillis > 0L) dateFormat.format(Date(file.lastModifiedMillis)) else "0000-00-00"
            val (origStem, origExt) = SafeFileOps.splitName(file.name)

            var stem = origStem
            if (config.findText.isNotEmpty()) {
                stem = if (compiledRegex != null) {
                    try {
                        compiledRegex.replace(stem, config.replaceText)
                    } catch (_: IllegalArgumentException) {
                        stem
                    }
                } else {
                    stem.replace(config.findText, config.replaceText)
                }
            }

            val prefix = expandTokens(config.prefix, counter, paddedCounter, dateStr)
            val suffix = expandTokens(config.suffix, counter, paddedCounter, dateStr)
            stem = buildString {
                if (config.datePrefixEnabled) {
                    append(dateStr)
                    append('_')
                }
                append(prefix)
                append(stem)
                append(suffix)
                if (config.numberingEnabled && !config.prefix.contains("{n}") && !config.suffix.contains("{n}") &&
                    !config.prefix.contains("{00n}") && !config.suffix.contains("{00n}")
                ) {
                    append('_')
                    append(paddedCounter)
                }
            }
            stem = applyCase(stem, config.caseMode)
            val newName = "$stem$origExt"
            rawPlanned.add(file to newName)
        }

        val movingOriginals = rawPlanned.map { it.first.name }.toSet()
        val existingOnDisk = files.map { it.name }.toSet()
        val targetCounts = mutableMapOf<String, Int>()
        rawPlanned.forEach { (_, name) ->
            val key = name.lowercase(Locale.ROOT)
            targetCounts[key] = (targetCounts[key] ?: 0) + 1
        }

        var conflicts = 0
        var unchanged = 0
        val plannedItems = rawPlanned.map { (source, newName) ->
            val isUnchanged = newName == source.name
            val error = when {
                newName.isBlank() || newName == "." || newName == ".." -> "Empty or reserved name"
                newName.contains('/') || newName.contains('\\') || newName.contains('\u0000') -> "Illegal filename character"
                SafeFileOps.splitName(newName).first.isBlank() -> "Filename stem cannot be blank"
                (targetCounts[newName.lowercase(Locale.ROOT)] ?: 0) > 1 -> "Duplicate target name in batch"
                !isUnchanged && newName in existingOnDisk && newName !in movingOriginals -> "File already exists"
                else -> null
            }
            if (isUnchanged) unchanged++
            if (error != null) conflicts++
            PlannedRename(
                originalPath = source.path,
                originalName = source.name,
                targetPath = normFolder.resolve(newName).toString(),
                targetName = newName,
                conflictError = error,
                unchanged = isUnchanged,
            )
        }

        return RenamePlan(
            items = plannedItems,
            conflictCount = conflicts,
            unchangedCount = unchanged,
        )
    }

    fun execute(folder: Path, plan: RenamePlan): RenameExecutionResult {
        if (!plan.canApply) return RenameExecutionResult(0, plan.items.size, null)
        val active = plan.activeRenames
        var skipped = 0
        val staged = mutableListOf<Triple<PlannedRename, Path, Path>>()
        val batchToken = UUID.randomUUID().toString().take(8)

        // Phase 1: move each source to a unique temporary sibling name to safely handle swap cycles (a->b, b->a).
        for ((index, item) in active.withIndex()) {
            val src = Paths.get(item.originalPath).toAbsolutePath().normalize()
            val dst = Paths.get(item.targetPath).toAbsolutePath().normalize()
            if (!SafeFileOps.existsNoFollow(src) || Files.isSymbolicLink(src) || isPathExcluded(src) || isPathExcluded(dst)) {
                skipped++
                continue
            }
            val temp = src.parent.resolve(".kerf_ren_${batchToken}_$index.tmp")
            try {
                Files.move(src, temp)
                staged.add(Triple(item, temp, dst))
            } catch (_: IOException) {
                skipped++
            }
        }

        // Phase 2: move each temp file into its final destination.
        val completed = mutableListOf<CompletedRename>()
        val scanPaths = mutableListOf<String>()
        for ((item, temp, dst) in staged) {
            try {
                Files.move(temp, dst, StandardCopyOption.REPLACE_EXISTING)
                completed.add(CompletedRename(originalPath = item.originalPath, newPath = dst.toString()))
                scanPaths.add(item.originalPath)
                scanPaths.add(dst.toString())
            } catch (_: IOException) {
                // Roll back temp file to original path on failure.
                try {
                    Files.move(temp, Paths.get(item.originalPath), StandardCopyOption.REPLACE_EXISTING)
                } catch (_: IOException) {
                    // Leave temp path intact rather than losing data.
                }
                skipped++
            }
        }

        val batchId = if (completed.isNotEmpty()) {
            val id = UUID.randomUUID().toString()
            undoStore?.appendBatch(
                RenameBatchRecord(
                    batchId = id,
                    timestampMillis = clockMillis(),
                    folderPath = folder.toAbsolutePath().normalize().toString(),
                    renames = completed,
                ),
            )
            mediaScanHelper.scanPaths(scanPaths)
            id
        } else {
            null
        }
        return RenameExecutionResult(
            succeeded = completed.size,
            skipped = skipped,
            batchId = batchId,
        )
    }

    fun undoBatch(record: RenameBatchRecord): Pair<Int, Int> {
        var restored = 0
        var skipped = 0
        val scanPaths = mutableListOf<String>()
        val reversed = record.renames.reversed()
        val staged = mutableListOf<Triple<CompletedRename, Path, Path>>()
        val batchToken = UUID.randomUUID().toString().take(8)

        for ((index, move) in reversed.withIndex()) {
            val current = Paths.get(move.newPath).toAbsolutePath().normalize()
            val original = Paths.get(move.originalPath).toAbsolutePath().normalize()
            if (!SafeFileOps.existsNoFollow(current) || Files.isSymbolicLink(current)) {
                skipped++
                continue
            }
            val temp = current.parent.resolve(".kerf_undo_${batchToken}_$index.tmp")
            try {
                Files.move(current, temp)
                staged.add(Triple(move, temp, original))
            } catch (_: IOException) {
                skipped++
            }
        }

        for ((move, temp, original) in staged) {
            val finalDst = if (SafeFileOps.existsNoFollow(original)) {
                val (stem, ext) = SafeFileOps.splitName(original.fileName.toString())
                SafeFileOps.resolveUniquePath(original.parent, "${stem}_restored$ext")
            } else {
                original
            }
            try {
                Files.move(temp, finalDst)
                restored++
                scanPaths.add(move.newPath)
                scanPaths.add(finalDst.toString())
            } catch (_: IOException) {
                skipped++
            }
        }

        undoStore?.markReverted(record.batchId)
        mediaScanHelper.scanPaths(scanPaths)
        return restored to skipped
    }

    private fun expandTokens(template: String, counter: Int, paddedCounter: String, dateStr: String): String {
        return template
            .replace("{00n}", paddedCounter)
            .replace("{n}", counter.toString())
            .replace("{date}", dateStr)
            .replace("{yyyy-MM-dd}", dateStr)
    }

    private fun applyCase(text: String, mode: RenameCaseMode): String {
        return when (mode) {
            RenameCaseMode.UNCHANGED -> text
            RenameCaseMode.LOWERCASE -> text.lowercase(Locale.ROOT)
            RenameCaseMode.UPPERCASE -> text.uppercase(Locale.ROOT)
            RenameCaseMode.TITLE_CASE -> text.split(Regex("(?<=[ _-])|(?=[ _-])")).joinToString("") { part ->
                part.replaceFirstChar { ch -> if (ch.isLowerCase()) ch.titlecase(Locale.ROOT) else ch.toString() }
            }
        }
    }
}
