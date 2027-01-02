package io.github.nrshafi.kerf.tools.autoclicker.data

import io.github.nrshafi.kerf.core.storage.SafeFileOps
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickAction
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickMode
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickProfile
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickProfilesPayload
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickStep
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID

object ClickProfileJson {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encodePayload(payload: ClickProfilesPayload): String =
        json.encodeToString(ClickProfilesPayload.serializer(), payload)

    private val LEGACY_ACCESSIBILITY_REGEX = Regex(""""backend"\s*:\s*"ACCESSIBILITY"""")

    private fun migrateLegacyJson(raw: String): String =
        LEGACY_ACCESSIBILITY_REGEX.replace(raw, """"backend": "SHIZUKU"""")

    fun decodePayload(raw: String): Result<ClickProfilesPayload> {
        val cleaned = raw.removePrefix("\uFEFF").trim()
        if (cleaned.isEmpty()) return Result.failure(IllegalArgumentException("JSON is empty"))
        return runCatching {
            val decoded = json.decodeFromString(ClickProfilesPayload.serializer(), migrateLegacyJson(cleaned))
            decoded.copy(
                schemaVersion = 1,
                profiles = decoded.profiles.map { normalizeProfile(it) },
            )
        }
    }

    fun encodeProfile(profile: ClickProfile): String =
        json.encodeToString(ClickProfile.serializer(), profile)

    fun decodeProfile(raw: String): Result<ClickProfile> {
        val cleaned = raw.removePrefix("\uFEFF").trim()
        if (cleaned.isEmpty()) return Result.failure(IllegalArgumentException("JSON is empty"))
        return runCatching {
            val decoded = json.decodeFromString(ClickProfile.serializer(), migrateLegacyJson(cleaned))
            normalizeProfile(decoded)
        }
    }

    fun normalizeProfile(profile: ClickProfile): ClickProfile {
        val normalizedSteps = profile.steps
            .sortedBy { it.order }
            .mapIndexed { idx, step ->
                step.copy(
                    id = step.id.ifBlank { UUID.randomUUID().toString() },
                    order = idx,
                    label = step.label.trim().ifEmpty { defaultStepLabel(step.action, idx) },
                    delayAfterMs = step.delayAfterMs.coerceAtLeast(15L),
                    repeatCount = step.repeatCount.coerceIn(1, 999),
                )
            }
        return profile.copy(
            id = profile.id.ifBlank { UUID.randomUUID().toString() },
            name = profile.name.trim().ifEmpty { "Profile" },
            steps = normalizedSteps,
            overlayOpacity = profile.overlayOpacity.coerceIn(0.2f, 1.0f),
            overlaySizeDp = profile.overlaySizeDp.coerceIn(36, 60),
            startDelaySeconds = profile.startDelaySeconds.coerceIn(0, 15),
            backend = io.github.nrshafi.kerf.tools.autoclicker.domain.ClickBackend.SHIZUKU,
            targetPackageName = profile.targetPackageName?.trim()?.takeIf { it.isNotEmpty() },
            humanization = profile.humanization.copy(
                delayJitterPercent = profile.humanization.delayJitterPercent.coerceIn(0, 40),
                positionScatterPx = profile.humanization.positionScatterPx.coerceIn(0, 30),
                durationVarianceMs = profile.humanization.durationVarianceMs.coerceIn(0, 40),
            ),
        )
    }

    fun defaultStepLabel(action: ClickAction, index: Int): String = when (action) {
        is ClickAction.Tap -> "Tap ${index + 1}"
        is ClickAction.Hold -> "Hold ${index + 1}"
        is ClickAction.Swipe -> "Swipe ${index + 1}"
        is ClickAction.MultiTap -> "Multi-tap ${index + 1}"
        is ClickAction.GlobalAction -> action.type.label
        is ClickAction.DelayOnly -> "Wait ${action.waitMs}ms"
    }

    fun createStarterProfile(): ClickProfile = ClickProfile(
        id = "starter-single-tap",
        name = "Quick single tap",
        mode = ClickMode.SINGLE_TARGET,
        steps = listOf(
            ClickStep(
                id = UUID.randomUUID().toString(),
                order = 0,
                label = "Tap 1",
                action = ClickAction.Tap(xNorm = 0.5f, yNorm = 0.5f, pressDurationMs = 35L),
                delayAfterMs = 250L,
                repeatCount = 1,
                enabled = true,
            ),
        ),
    )
}

class ClickProfileRepository(
    private val storagePath: Path,
) {
    private val mutex = Mutex()
    private val _payload = MutableStateFlow(ClickProfilesPayload())
    val payload: StateFlow<ClickProfilesPayload> = _payload.asStateFlow()

    @Volatile
    private var loaded: Boolean = false

    suspend fun load(): ClickProfilesPayload = mutex.withLock {
        ensureLoadedLocked()
    }

    suspend fun readSnapshot(): ClickProfilesPayload = mutex.withLock {
        ensureLoadedLocked()
    }

    suspend fun reloadFromDisk(): ClickProfilesPayload = mutex.withLock {
        loaded = false
        ensureLoadedLocked()
    }

    suspend fun updatePayload(transform: (ClickProfilesPayload) -> ClickProfilesPayload): ClickProfilesPayload =
        mutex.withLock {
            val current = ensureLoadedLocked()
            val updatedRaw = transform(current)
            val normalizedProfiles = updatedRaw.profiles.map { ClickProfileJson.normalizeProfile(it) }
            val activeId = updatedRaw.activeProfileId?.takeIf { id -> normalizedProfiles.any { it.id == id } }
                ?: normalizedProfiles.firstOrNull()?.id
            val updated = updatedRaw.copy(
                schemaVersion = 1,
                activeProfileId = activeId,
                profiles = normalizedProfiles,
            )
            persistLocked(updated)
            _payload.value = updated
            updated
        }

    suspend fun upsertProfile(profile: ClickProfile, makeActive: Boolean = false): ClickProfile =
        mutex.withLock {
            val current = ensureLoadedLocked()
            val normalized = ClickProfileJson.normalizeProfile(profile)
            val mutable = current.profiles.toMutableList()
            val existingIndex = mutable.indexOfFirst { it.id == normalized.id }
            if (existingIndex >= 0) {
                mutable[existingIndex] = normalized
            } else {
                mutable.add(normalized)
            }
            val updated = current.copy(
                profiles = mutable,
                activeProfileId = if (makeActive || current.activeProfileId == null) normalized.id else current.activeProfileId,
            )
            persistLocked(updated)
            _payload.value = updated
            normalized
        }

    private fun ensureLoadedLocked(): ClickProfilesPayload {
        if (loaded) return _payload.value
        val restored = if (SafeFileOps.existsNoFollow(storagePath)) {
            try {
                val raw = String(Files.readAllBytes(storagePath), StandardCharsets.UTF_8)
                ClickProfileJson.decodePayload(raw).getOrNull()
            } catch (_: IOException) {
                null
            }
        } else {
            null
        }
        val initial = if (restored != null && restored.profiles.isNotEmpty()) {
            restored
        } else {
            val starter = ClickProfileJson.createStarterProfile()
            ClickProfilesPayload(
                schemaVersion = 1,
                activeProfileId = starter.id,
                profiles = listOf(starter),
            )
        }
        if (restored == null && !SafeFileOps.existsNoFollow(storagePath)) {
            try {
                persistLocked(initial)
            } catch (_: IOException) {
                // Keep in-memory starter profile if write fails transiently.
            }
        }
        loaded = true
        _payload.value = initial
        return initial
    }

    private fun persistLocked(payload: ClickProfilesPayload) {
        SafeFileOps.writeTextAtomically(storagePath, ClickProfileJson.encodePayload(payload))
    }
}
