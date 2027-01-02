package io.github.nrshafi.kerf.core.storage

import io.github.nrshafi.kerf.core.designsystem.ThemeMode
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.charset.StandardCharsets
import java.nio.file.Files

class KerfBackupManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun exportAndImportRoundTripPreservesPreferencesAndExcludesVaultTrashLogs() = runTest {
        val dir = tempFolder.newFolder("files").toPath()
        Files.write(
            dir.resolve("counters_v1.json"),
            """{"schemaVersion":1,"counters":[{"id":"c1","name":"Water"}]}""".toByteArray(StandardCharsets.UTF_8),
        )
        Files.write(
            dir.resolve("autoclicker_profiles_v1.json"),
            """{"schemaVersion":1,"activeProfileId":"p1","profiles":[{"id":"p1","name":"Tapper"}]}""".toByteArray(StandardCharsets.UTF_8),
        )
        Files.write(
            dir.resolve("sorter_rules.json"),
            """{"rules":[{"id":"r1","name":"Docs"}],"customRules":[{"id":"cr1","name":"Invoices"}]}""".toByteArray(StandardCharsets.UTF_8),
        )
        // Sensitive stores that MUST NEVER appear in backup JSON.
        Files.write(
            dir.resolve("trash_manifest.json"),
            """{"secret":"trash-item-should-not-export"}""".toByteArray(StandardCharsets.UTF_8),
        )
        Files.createDirectories(dir.resolve(".kerfvault"))
        Files.write(
            dir.resolve(".kerfvault/secret.bin"),
            "vault-secret-payload".toByteArray(StandardCharsets.UTF_8),
        )
        Files.createDirectories(dir.resolve("crash_logs"))
        Files.write(
            dir.resolve("crash_logs/crash.log"),
            "stacktrace-secret".toByteArray(StandardCharsets.UTF_8),
        )

        var prefs = KerfPreferences(
            themeMode = ThemeMode.DARK,
            oledBlackEnabled = true,
            hubCompactMode = true,
            recentToolIds = listOf("media", "device_info", "counter"),
            excludedFolderPaths = setOf("/storage/emulated/0/Private"),
            defaultImageQuality = 78,
        )

        val manager = KerfBackupManager(
            filesDir = dir,
            appVersionName = "0.11.0",
            readPreferences = { prefs },
            writePreferences = { prefs = it },
        )

        val exported = manager.buildBackupJson(exportedAtEpochMs = 123456789L)
        assertFalse(exported.contains("trash-item-should-not-export"))
        assertFalse(exported.contains("vault-secret-payload"))
        assertFalse(exported.contains("stacktrace-secret"))

        val previewResult = manager.previewBackup(exported)
        assertTrue(previewResult.isSuccess)
        val preview = previewResult.getOrThrow()
        assertEquals(1, preview.counterCount)
        assertEquals(1, preview.clickProfileCount)
        assertEquals(2, preview.sorterRuleCount)
        assertEquals(1, preview.excludedFolderCount)
        assertTrue(preview.hasPreferences)
    }

    @Test
    fun rejectsUnsupportedSchemaAndMalformedJson() {
        assertTrue(KerfBackupCodec.parseAndValidate("").isFailure)
        assertTrue(KerfBackupCodec.parseAndValidate("{not json").isFailure)
        assertTrue(KerfBackupCodec.parseAndValidate("""{"preferences":{}}""").isFailure)
        val futureSchema = """{"schemaVersion":99,"exportedAtEpochMs":0,"appVersionName":"9.0.0"}"""
        val res = KerfBackupCodec.parseAndValidate(futureSchema)
        assertTrue(res.isFailure)
        assertTrue(res.exceptionOrNull()?.message?.contains("99") == true)
    }

    @Test
    fun mergeAndReplaceModesBehaveProperly() = runTest {
        val dir = tempFolder.newFolder("target").toPath()
        Files.write(
            dir.resolve("counters_v1.json"),
            """{"schemaVersion":1,"counters":[{"id":"existing","name":"Steps"}]}""".toByteArray(StandardCharsets.UTF_8),
        )
        Files.write(
            dir.resolve("autoclicker_profiles_v1.json"),
            """{"schemaVersion":1,"profiles":[{"id":"p-old","name":"Old"}]}""".toByteArray(StandardCharsets.UTF_8),
        )

        var currentPrefs = KerfPreferences(
            excludedFolderPaths = setOf("/storage/emulated/0/Existing"),
            pinnedStartToolId = "treemap",
        )
        var reloaded = false
        val manager = KerfBackupManager(
            filesDir = dir,
            appVersionName = "0.11.0",
            readPreferences = { currentPrefs },
            writePreferences = { currentPrefs = it },
            onAfterRestore = { reloaded = true },
        )

        val incomingJson = """
            {
              "schemaVersion": 1,
              "exportedAtEpochMs": 42,
              "appVersionName": "0.11.0",
              "preferences": {
                "themeMode": "LIGHT",
                "excludedFolderPaths": ["/storage/emulated/0/Incoming"],
                "hubCompactMode": true
              },
              "counters": {
                "schemaVersion": 1,
                "counters": [{"id": "new", "name": "Books"}]
              },
              "autoClickerProfiles": {
                "schemaVersion": 1,
                "profiles": [{"id": "p-new", "name": "New"}]
              }
            }
        """.trimIndent()

        val preview = manager.previewBackup(incomingJson).getOrThrow()
        val mergeRes = manager.applyBackup(preview, BackupRestoreMode.MERGE)
        assertTrue(reloaded)
        assertEquals(2, mergeRes.restoredCounters)
        assertEquals(2, mergeRes.restoredClickProfiles)
        assertEquals(
            setOf("/storage/emulated/0/Existing", "/storage/emulated/0/Incoming"),
            currentPrefs.excludedFolderPaths,
        )
        assertEquals("treemap", currentPrefs.pinnedStartToolId)

        val mergedCounters = json.parseToJsonElement(
            String(Files.readAllBytes(dir.resolve("counters_v1.json")), StandardCharsets.UTF_8),
        ).jsonObject["counters"]?.jsonArray?.map { it.jsonObject["id"]?.jsonPrimitive?.content }
        assertEquals(listOf("existing", "new"), mergedCounters)

        val replaceRes = manager.applyBackup(preview, BackupRestoreMode.REPLACE)
        assertEquals(1, replaceRes.restoredCounters)
        assertEquals(1, replaceRes.restoredClickProfiles)
        assertEquals(setOf("/storage/emulated/0/Incoming"), currentPrefs.excludedFolderPaths)
    }
}
