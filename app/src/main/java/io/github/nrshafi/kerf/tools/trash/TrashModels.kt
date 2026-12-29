package io.github.nrshafi.kerf.tools.trash

import io.github.nrshafi.kerf.core.storage.TrashEntry
import io.github.nrshafi.kerf.core.storage.TrashManager

sealed interface TrashUiState {
    data object NeedsPermission : TrashUiState
    data object Loading : TrashUiState
    data class Loaded(
        val entries: List<TrashEntry>,
        val totalSizeBytes: Long,
        val selectedIds: Set<String> = emptySet(),
        val pendingPermanentDeleteIds: Set<String>? = null,
        val showEmptyTrashDialog: Boolean = false,
        val isBusy: Boolean = false,
        val statusMessage: String? = null,
    ) : TrashUiState {
        val selectedSizeBytes: Long
            get() = entries.filter { it.id in selectedIds }.sumOf { it.sizeBytes.coerceAtLeast(0L) }
    }

    data class Error(val message: String) : TrashUiState
}

fun daysRemainingInTrash(deletedAtMillis: Long, nowMillis: Long = System.currentTimeMillis()): Int {
    val ageMillis = (nowMillis - deletedAtMillis).coerceAtLeast(0L)
    val remainingMillis = (TrashManager.RETENTION_MILLIS - ageMillis).coerceAtLeast(0L)
    val dayMillis = 24L * 60L * 60L * 1000L
    return ((remainingMillis + dayMillis - 1L) / dayMillis).toInt().coerceIn(0, TrashManager.RETENTION_DAYS.toInt())
}
