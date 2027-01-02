package io.github.nrshafi.kerf.tools.counter.data

import io.github.nrshafi.kerf.core.storage.SafeFileOps
import io.github.nrshafi.kerf.tools.counter.domain.CounterEngine
import io.github.nrshafi.kerf.tools.counter.domain.CounterImportExport
import io.github.nrshafi.kerf.tools.counter.domain.CounterItem
import io.github.nrshafi.kerf.tools.counter.domain.CounterMutationResult
import io.github.nrshafi.kerf.tools.counter.domain.CounterStorePayload
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.time.ZoneId
import java.util.UUID

/**
 * Thread-safe atomic JSON repository for Counter items and preferences.
 * Shared as a singleton in AppContainer so the UI and Home Screen widget read/write one source of truth.
 */
class CounterRepository(
    private val storagePath: Path,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zoneIdProvider: () -> ZoneId = ZoneId::systemDefault,
) {
    private val mutex = Mutex()
    private val _payload = MutableStateFlow(CounterStorePayload())
    val payload: StateFlow<CounterStorePayload> = _payload.asStateFlow()

    @Volatile
    private var loaded: Boolean = false

    suspend fun loadAndCheckResets(): Int = mutex.withLock {
        val current = ensureLoadedLocked()
        val now = clock()
        val (resetList, resetCount) = CounterEngine.evaluateAutoResets(
            counters = current.counters,
            nowMillis = now,
            zoneId = zoneIdProvider(),
        )
        if (resetCount > 0) {
            val updated = current.copy(counters = resetList)
            persistLocked(updated)
            _payload.value = updated
        } else {
            _payload.value = current
        }
        resetCount
    }

    suspend fun updatePayload(transform: (CounterStorePayload) -> CounterStorePayload): CounterStorePayload =
        mutex.withLock {
            val current = ensureLoadedLocked()
            val transformed = transform(current)
            val now = clock()
            val normalizedCounters = transformed.counters.mapIndexed { idx, item ->
                CounterEngine.normalizeItem(item.copy(sortOrder = idx), now)
            }
            val updated = transformed.copy(schemaVersion = 1, counters = normalizedCounters)
            persistLocked(updated)
            _payload.value = updated
            updated
        }

    suspend fun applyDelta(counterId: String, delta: Long): CounterMutationResult? = mutex.withLock {
        val current = ensureLoadedLocked()
        val idx = current.counters.indexOfFirst { it.id == counterId }
        if (idx == -1) return@withLock null
        val now = clock()
        val (afterResets, _) = CounterEngine.evaluateAutoResets(
            counters = listOf(current.counters[idx]),
            nowMillis = now,
            zoneId = zoneIdProvider(),
        )
        val result = CounterEngine.applyDelta(afterResets.first(), delta, now)
        val mutable = current.counters.toMutableList()
        mutable[idx] = result.item
        val updated = current.copy(counters = mutable)
        persistLocked(updated)
        _payload.value = updated
        result
    }

    suspend fun stepCounterFromWidget(counterId: String, sign: Int): CounterMutationResult? = mutex.withLock {
        val current = ensureLoadedLocked()
        val idx = current.counters.indexOfFirst { it.id == counterId }
        if (idx == -1) return@withLock null
        val now = clock()
        val (afterResets, _) = CounterEngine.evaluateAutoResets(
            counters = listOf(current.counters[idx]),
            nowMillis = now,
            zoneId = zoneIdProvider(),
        )
        val target = afterResets.first()
        val delta = if (sign >= 0) target.step else -target.step
        val result = CounterEngine.applyDelta(target, delta, now)
        val mutable = current.counters.toMutableList()
        mutable[idx] = result.item
        val updated = current.copy(counters = mutable)
        persistLocked(updated)
        _payload.value = updated
        result
    }

    suspend fun readSnapshot(): CounterStorePayload = mutex.withLock {
        ensureLoadedLocked()
    }

    suspend fun reloadFromDisk(): CounterStorePayload = mutex.withLock {
        loaded = false
        ensureLoadedLocked()
    }

    private fun ensureLoadedLocked(): CounterStorePayload {
        if (loaded) return _payload.value
        val now = clock()
        val restored = if (SafeFileOps.existsNoFollow(storagePath)) {
            try {
                val raw = String(Files.readAllBytes(storagePath), StandardCharsets.UTF_8)
                CounterImportExport.importJson(raw, now).getOrNull()
            } catch (_: IOException) {
                null
            }
        } else {
            null
        }
        val initial = restored ?: CounterStorePayload(
            schemaVersion = 1,
            counters = listOf(
                CounterEngine.normalizeItem(
                    CounterItem(
                        id = UUID.randomUUID().toString(),
                        name = "Tally",
                        value = 0L,
                        defaultValue = 0L,
                        step = 1L,
                        quickSteps = listOf(1L, 5L, 10L),
                        colorTokenIndex = 0,
                        createdEpochMillis = now,
                        lastResetEpochMillis = now,
                        sortOrder = 0,
                    ),
                    nowMillis = now,
                ),
            ),
        )
        if (restored == null && !SafeFileOps.existsNoFollow(storagePath)) {
            try {
                persistLocked(initial)
            } catch (_: IOException) {
                // Keep in-memory state if app storage is transiently unwritable.
            }
        }
        loaded = true
        _payload.value = initial
        return initial
    }

    private fun persistLocked(payload: CounterStorePayload) {
        val serialized = CounterImportExport.exportJson(payload)
        SafeFileOps.writeTextAtomically(storagePath, serialized)
    }
}
