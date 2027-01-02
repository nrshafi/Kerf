package io.github.nrshafi.kerf.core.storage

import io.github.nrshafi.kerf.core.designsystem.ThemeMode
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path

enum class BackupRestoreMode(val label: String) {
    MERGE("Merge"),
    REPLACE("Replace"),
}

@Serializable
data class KerfBackupPreferences(
    val themeMode: String = ThemeMode.SYSTEM.name,
    val dynamicColorEnabled: Boolean = true,
    val oledBlackEnabled: Boolean = false,
    val toolOrderIds: List<String> = emptyList(),
    val hiddenToolIds: List<String> = emptyList(),
    val pinnedStartToolId: String? = null,
    val recentToolIds: List<String> = emptyList(),
    val hubCompactMode: Boolean = false,
    val defaultImageQuality: Int = 85,
    val excludedFolderPaths: List<String> = emptyList(),
    val lightDefaultLedStrength: Int = 0,
    val lightScreenColorArgb: Int = 0xFFFFFFFF.toInt(),
    val lightScreenKelvin: Int = 4500,
    val lightScreenBrightness: Float = 0.85f,
    val lightStrobeBpm: Int = 120,
    val lightMorseWpm: Int = 12,
    val lightAutoOffMinutes: Int = 0,
    val lightBatteryGuardPercent: Int = 0,
    val lightFavoriteSwatches: List<String> = emptyList(),
)

/**
 * Versioned single-file local backup payload (`kerf_backup_v1.json`).
 * Intentionally uses [JsonElement] for tool-specific stores to preserve zero `core -> tools` coupling.
 * Excludes `.kerfvault`, `.KerfTrash`, `trash_manifest.json`, and `crash_logs/`.
 */
@Serializable
data class KerfBackupPayload(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val exportedAtEpochMs: Long = 0L,
    val appVersionName: String = "",
    val preferences: KerfBackupPreferences = KerfBackupPreferences(),
    val sorterRules: JsonElement? = null,
    val counters: JsonElement? = null,
    val autoClickerProfiles: JsonElement? = null,
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

data class BackupDryRunPreview(
    val payload: KerfBackupPayload,
    val counterCount: Int,
    val clickProfileCount: Int,
    val sorterRuleCount: Int,
    val excludedFolderCount: Int,
    val hasPreferences: Boolean,
)

data class BackupApplyResult(
    val restoredCounters: Int,
    val restoredClickProfiles: Int,
    val restoredSorterRules: Int,
    val preferencesApplied: Boolean,
)

object KerfBackupCodec {
    val EXCLUDED_STORE_MARKERS = listOf(".kerfvault", ".KerfTrash", "trash_manifest.json", "crash_logs")

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun fromKerfPreferences(prefs: KerfPreferences): KerfBackupPreferences = KerfBackupPreferences(
        themeMode = prefs.themeMode.name,
        dynamicColorEnabled = prefs.dynamicColorEnabled,
        oledBlackEnabled = prefs.oledBlackEnabled,
        toolOrderIds = prefs.toolOrderIds,
        hiddenToolIds = prefs.hiddenToolIds.sorted(),
        pinnedStartToolId = prefs.pinnedStartToolId,
        recentToolIds = prefs.recentToolIds.take(3),
        hubCompactMode = prefs.hubCompactMode,
        defaultImageQuality = prefs.defaultImageQuality.coerceIn(10, 100),
        excludedFolderPaths = prefs.excludedFolderPaths.sorted(),
        lightDefaultLedStrength = prefs.light.defaultLedStrength.coerceAtLeast(0),
        lightScreenColorArgb = prefs.light.screenColorArgb,
        lightScreenKelvin = prefs.light.screenKelvin.coerceIn(1800, 9000),
        lightScreenBrightness = prefs.light.screenBrightness.coerceIn(0.05f, 1.0f),
        lightStrobeBpm = prefs.light.strobeBpm.coerceIn(10, 600),
        lightMorseWpm = prefs.light.morseWpm.coerceIn(5, 25),
        lightAutoOffMinutes = prefs.light.autoOffMinutes.coerceIn(0, 240),
        lightBatteryGuardPercent = prefs.light.batteryGuardPercent.coerceIn(0, 50),
        lightFavoriteSwatches = prefs.light.favoriteSwatches.sorted(),
    )

    fun toKerfPreferences(backup: KerfBackupPreferences): KerfPreferences = KerfPreferences(
        themeMode = ThemeMode.entries.firstOrNull { it.name == backup.themeMode } ?: ThemeMode.SYSTEM,
        dynamicColorEnabled = backup.dynamicColorEnabled,
        oledBlackEnabled = backup.oledBlackEnabled,
        toolOrderIds = backup.toolOrderIds,
        hiddenToolIds = backup.hiddenToolIds.toSet(),
        pinnedStartToolId = backup.pinnedStartToolId?.takeIf { it.isNotBlank() },
        recentToolIds = backup.recentToolIds.distinct().take(3),
        hubCompactMode = backup.hubCompactMode,
        defaultImageQuality = backup.defaultImageQuality.coerceIn(10, 100),
        excludedFolderPaths = backup.excludedFolderPaths.filter { it.isNotBlank() }.toSet(),
        light = LightPreferences(
            defaultLedStrength = backup.lightDefaultLedStrength.coerceAtLeast(0),
            screenColorArgb = backup.lightScreenColorArgb,
            screenKelvin = backup.lightScreenKelvin.coerceIn(1800, 9000),
            screenBrightness = backup.lightScreenBrightness.coerceIn(0.05f, 1.0f),
            strobeBpm = backup.lightStrobeBpm.coerceIn(10, 600),
            morseWpm = backup.lightMorseWpm.coerceIn(5, 25),
            autoOffMinutes = backup.lightAutoOffMinutes.coerceIn(0, 240),
            batteryGuardPercent = backup.lightBatteryGuardPercent.coerceIn(0, 50),
            favoriteSwatches = backup.lightFavoriteSwatches.toSet(),
        ),
    )

    fun encode(payload: KerfBackupPayload): String =
        json.encodeToString(KerfBackupPayload.serializer(), payload)

    fun parseAndValidate(rawJson: String): Result<BackupDryRunPreview> {
        val cleaned = rawJson.removePrefix("\uFEFF").trim()
        if (cleaned.isEmpty()) {
            return Result.failure(IllegalArgumentException("Backup file is empty"))
        }
        val rootObj = runCatching { json.parseToJsonElement(cleaned).jsonObject }.getOrElse {
            return Result.failure(IllegalArgumentException("Backup file is not valid JSON"))
        }
        val versionPrimitive = rootObj["schemaVersion"] as? JsonPrimitive
            ?: return Result.failure(IllegalArgumentException("Missing schemaVersion field"))
        val schemaVersion = versionPrimitive.contentOrNull?.toIntOrNull()
            ?: return Result.failure(IllegalArgumentException("Invalid schemaVersion field"))
        if (schemaVersion != KerfBackupPayload.CURRENT_SCHEMA_VERSION) {
            return Result.failure(
                IllegalArgumentException("Unsupported backup schema version: $schemaVersion (expected ${KerfBackupPayload.CURRENT_SCHEMA_VERSION})"),
            )
        }
        val payload = runCatching {
            json.decodeFromString(KerfBackupPayload.serializer(), cleaned)
        }.getOrElse {
            return Result.failure(IllegalArgumentException("Backup payload structure is invalid: ${it.message ?: "parse error"}"))
        }

        val counterCount = arrayCount(payload.counters, "counters")
        val clickProfileCount = arrayCount(payload.autoClickerProfiles, "profiles")
        val sorterRuleCount = arrayCount(payload.sorterRules, "customRules") +
            arrayCount(payload.sorterRules, "rules")
        return Result.success(
            BackupDryRunPreview(
                payload = payload,
                counterCount = counterCount,
                clickProfileCount = clickProfileCount,
                sorterRuleCount = sorterRuleCount,
                excludedFolderCount = payload.preferences.excludedFolderPaths.size,
                hasPreferences = "preferences" in rootObj,
            ),
        )
    }

    fun mergePreferences(
        existing: KerfPreferences,
        incoming: KerfBackupPreferences,
        mode: BackupRestoreMode,
    ): KerfPreferences {
        val parsed = toKerfPreferences(incoming)
        return when (mode) {
            BackupRestoreMode.REPLACE -> parsed
            BackupRestoreMode.MERGE -> existing.copy(
                themeMode = parsed.themeMode,
                dynamicColorEnabled = parsed.dynamicColorEnabled,
                oledBlackEnabled = parsed.oledBlackEnabled,
                toolOrderIds = parsed.toolOrderIds.ifEmpty { existing.toolOrderIds },
                hiddenToolIds = existing.hiddenToolIds + parsed.hiddenToolIds,
                pinnedStartToolId = parsed.pinnedStartToolId ?: existing.pinnedStartToolId,
                recentToolIds = (parsed.recentToolIds + existing.recentToolIds).distinct().take(3),
                hubCompactMode = parsed.hubCompactMode,
                defaultImageQuality = parsed.defaultImageQuality,
                excludedFolderPaths = existing.excludedFolderPaths + parsed.excludedFolderPaths,
                light = parsed.light.copy(
                    favoriteSwatches = existing.light.favoriteSwatches + parsed.light.favoriteSwatches,
                ),
            )
        }
    }

    fun mergeJsonArraySection(
        existingRaw: String?,
        incomingElement: JsonElement?,
        arrayKey: String,
        idKey: String,
        mode: BackupRestoreMode,
    ): JsonElement? {
        if (incomingElement == null) return null
        if (mode == BackupRestoreMode.REPLACE || existingRaw.isNullOrBlank()) return incomingElement
        val existingObj = runCatching { json.parseToJsonElement(existingRaw).jsonObject }.getOrNull()
            ?: return incomingElement
        val incomingObj = (incomingElement as? JsonObject) ?: return incomingElement
        val existingItems = (existingObj[arrayKey] as? JsonArray).orEmpty()
        val incomingItems = (incomingObj[arrayKey] as? JsonArray).orEmpty()

        val mergedMap = LinkedHashMap<String, JsonElement>()
        val unkeyed = mutableListOf<JsonElement>()
        fun insert(item: JsonElement) {
            val id = (item as? JsonObject)?.get(idKey)?.jsonPrimitive?.contentOrNull
            if (id.isNullOrBlank()) {
                unkeyed += item
            } else {
                mergedMap[id] = item
            }
        }
        existingItems.forEach(::insert)
        incomingItems.forEach(::insert)

        val mergedArray = JsonArray(mergedMap.values.toList() + unkeyed)
        return buildJsonObject {
            for ((k, v) in existingObj) {
                put(k, v)
            }
            for ((k, v) in incomingObj) {
                if (k != arrayKey) put(k, v)
            }
            put(arrayKey, mergedArray)
        }
    }

    fun readOptionalJsonFile(path: Path): JsonElement? {
        if (!SafeFileOps.existsNoFollow(path)) return null
        val fileName = path.fileName?.toString().orEmpty()
        if (EXCLUDED_STORE_MARKERS.any { marker -> fileName.equals(marker, ignoreCase = true) }) {
            return null
        }
        return try {
            val raw = String(Files.readAllBytes(path), StandardCharsets.UTF_8).trim()
            if (raw.isEmpty()) null else json.parseToJsonElement(raw)
        } catch (_: Exception) {
            null
        }
    }

    private fun arrayCount(element: JsonElement?, key: String): Int {
        val obj = element as? JsonObject ?: return 0
        return try {
            obj[key]?.jsonArray?.size ?: 0
        } catch (_: Exception) {
            0
        }
    }
}

class KerfBackupManager(
    private val filesDir: Path,
    private val appVersionName: String,
    private val readPreferences: suspend () -> KerfPreferences,
    private val writePreferences: suspend (KerfPreferences) -> Unit,
    private val onAfterRestore: suspend () -> Unit = {},
) {
    private val json = Json { prettyPrint = true; encodeDefaults = true }

    private val sorterRulesPath: Path = filesDir.resolve("sorter_rules.json")
    private val countersPath: Path = filesDir.resolve("counters_v1.json")
    private val clickProfilesPath: Path = filesDir.resolve("autoclicker_profiles_v1.json")

    suspend fun buildBackupJson(exportedAtEpochMs: Long = System.currentTimeMillis()): String {
        val prefs = readPreferences()
        val payload = KerfBackupPayload(
            schemaVersion = KerfBackupPayload.CURRENT_SCHEMA_VERSION,
            exportedAtEpochMs = exportedAtEpochMs,
            appVersionName = appVersionName,
            preferences = KerfBackupCodec.fromKerfPreferences(prefs),
            sorterRules = KerfBackupCodec.readOptionalJsonFile(sorterRulesPath),
            counters = KerfBackupCodec.readOptionalJsonFile(countersPath),
            autoClickerProfiles = KerfBackupCodec.readOptionalJsonFile(clickProfilesPath),
        )
        return KerfBackupCodec.encode(payload)
    }

    fun previewBackup(rawJson: String): Result<BackupDryRunPreview> =
        KerfBackupCodec.parseAndValidate(rawJson)

    suspend fun applyBackup(preview: BackupDryRunPreview, mode: BackupRestoreMode): BackupApplyResult {
        val payload = preview.payload
        val existingPrefs = readPreferences()
        val nextPrefs = KerfBackupCodec.mergePreferences(existingPrefs, payload.preferences, mode)
        writePreferences(nextPrefs)

        val mergedCounters = writeSection(
            path = countersPath,
            incoming = payload.counters,
            arrayKey = "counters",
            idKey = "id",
            mode = mode,
        )
        val mergedClickProfiles = writeSection(
            path = clickProfilesPath,
            incoming = payload.autoClickerProfiles,
            arrayKey = "profiles",
            idKey = "id",
            mode = mode,
        )
        val mergedSorter = writeSorterSection(payload.sorterRules, mode)

        onAfterRestore()

        return BackupApplyResult(
            restoredCounters = arrayCount(mergedCounters, "counters"),
            restoredClickProfiles = arrayCount(mergedClickProfiles, "profiles"),
            restoredSorterRules = arrayCount(mergedSorter, "customRules") + arrayCount(mergedSorter, "rules"),
            preferencesApplied = preview.hasPreferences,
        )
    }

    private fun writeSection(
        path: Path,
        incoming: JsonElement?,
        arrayKey: String,
        idKey: String,
        mode: BackupRestoreMode,
    ): JsonElement? {
        if (incoming == null) return null
        val existingRaw = readRawOrNull(path)
        val merged = KerfBackupCodec.mergeJsonArraySection(existingRaw, incoming, arrayKey, idKey, mode)
            ?: return null
        val encoded = json.encodeToString(JsonElement.serializer(), merged)
        SafeFileOps.writeTextAtomically(path, encoded)
        return merged
    }

    private fun writeSorterSection(incoming: JsonElement?, mode: BackupRestoreMode): JsonElement? {
        if (incoming == null) return null
        val existingRaw = readRawOrNull(sorterRulesPath)
        val step1 = KerfBackupCodec.mergeJsonArraySection(existingRaw, incoming, "rules", "id", mode)
            ?: return null
        val step1Encoded = json.encodeToString(JsonElement.serializer(), step1)
        val merged = KerfBackupCodec.mergeJsonArraySection(existingRaw, step1, "customRules", "id", mode)
            ?: step1
        val finalEncoded = if (mode == BackupRestoreMode.REPLACE) {
            step1Encoded
        } else {
            json.encodeToString(JsonElement.serializer(), merged)
        }
        SafeFileOps.writeTextAtomically(sorterRulesPath, finalEncoded)
        return if (mode == BackupRestoreMode.REPLACE) step1 else merged
    }

    private fun readRawOrNull(path: Path): String? {
        if (!SafeFileOps.existsNoFollow(path)) return null
        return try {
            String(Files.readAllBytes(path), StandardCharsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    private fun arrayCount(element: JsonElement?, key: String): Int {
        val obj = element as? JsonObject ?: return 0
        return try {
            obj[key]?.jsonArray?.size ?: 0
        } catch (_: Exception) {
            0
        }
    }
}
