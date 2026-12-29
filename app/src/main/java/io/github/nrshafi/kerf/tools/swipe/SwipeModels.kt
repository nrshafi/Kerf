package io.github.nrshafi.kerf.tools.swipe

import androidx.compose.ui.graphics.ImageBitmap

enum class SwipePhotoPreset(val label: String) {
    CAMERA("Camera"),
    SCREENSHOTS("Screenshots"),
    DOWNLOADS("Downloads"),
    ALL_PHOTOS("All photos"),
    CUSTOM("Custom folder"),
}

enum class SwipeDecision {
    KEEP,
    TRASH,
}

data class SwipePhotoItem(
    val path: String,
    val name: String,
    val parentPath: String,
    val sizeBytes: Long,
    val lastModifiedMillis: Long,
)

data class SwipeHistoryEntry(
    val item: SwipePhotoItem,
    val decision: SwipeDecision,
)

data class SwipeSessionState(
    val items: List<SwipePhotoItem>,
    val currentIndex: Int = 0,
    val markedForTrash: List<SwipePhotoItem> = emptyList(),
    val keptCount: Int = 0,
    val history: List<SwipeHistoryEntry> = emptyList(),
) {
    val currentItem: SwipePhotoItem?
        get() = items.getOrNull(currentIndex)

    val nextItem: SwipePhotoItem?
        get() = items.getOrNull(currentIndex + 1)

    val isFinished: Boolean
        get() = currentIndex >= items.size

    val canUndo: Boolean
        get() = history.isNotEmpty()

    val reviewedCount: Int
        get() = currentIndex.coerceIn(0, items.size)

    val markedTrashBytes: Long
        get() = markedForTrash.sumOf { it.sizeBytes.coerceAtLeast(0L) }

    fun markTrash(): SwipeSessionState {
        val item = currentItem ?: return this
        return copy(
            currentIndex = currentIndex + 1,
            markedForTrash = markedForTrash + item,
            history = history + SwipeHistoryEntry(item = item, decision = SwipeDecision.TRASH),
        )
    }

    fun markKeep(): SwipeSessionState {
        val item = currentItem ?: return this
        return copy(
            currentIndex = currentIndex + 1,
            keptCount = keptCount + 1,
            history = history + SwipeHistoryEntry(item = item, decision = SwipeDecision.KEEP),
        )
    }

    fun undo(): SwipeSessionState {
        val last = history.lastOrNull() ?: return this
        val restoredIndex = (currentIndex - 1).coerceAtLeast(0)
        return when (last.decision) {
            SwipeDecision.TRASH -> copy(
                currentIndex = restoredIndex,
                markedForTrash = markedForTrash.filterNot { it.path == last.item.path },
                history = history.dropLast(1),
            )
            SwipeDecision.KEEP -> copy(
                currentIndex = restoredIndex,
                keptCount = (keptCount - 1).coerceAtLeast(0),
                history = history.dropLast(1),
            )
        }
    }

    fun unmarkFromSummary(path: String): SwipeSessionState {
        val updatedMarked = markedForTrash.filterNot { it.path == path }
        if (updatedMarked.size == markedForTrash.size) return this
        return copy(
            markedForTrash = updatedMarked,
            keptCount = keptCount + 1,
        )
    }
}

sealed interface SwipeUiState {
    data object NeedsPermission : SwipeUiState
    data class Loading(val presetLabel: String) : SwipeUiState
    data class Reviewing(
        val preset: SwipePhotoPreset,
        val customFolderPath: String = "",
        val session: SwipeSessionState,
        val currentPreview: ImageBitmap? = null,
        val showSummary: Boolean = false,
        val showCustomFolderDialog: Boolean = false,
        val isCommitting: Boolean = false,
        val statusMessage: String? = null,
    ) : SwipeUiState

    data class Error(val message: String) : SwipeUiState
}
