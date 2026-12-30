package io.github.nrshafi.kerf.core.plugin

import androidx.compose.runtime.staticCompositionLocalOf

enum class VolumeKeyDirection {
    UP,
    DOWN,
}

fun interface VolumeKeyHandler {
    fun onVolumeKey(direction: VolumeKeyDirection): Boolean
}

/**
 * Lifecycle-scoped registry allowing an active tool (Counter or Screen Light)
 * to opt in to intercepting hardware volume keys without affecting other screens.
 */
class VolumeKeyRegistry {
    private val handlers = ArrayDeque<VolumeKeyHandler>()

    fun register(handler: VolumeKeyHandler) {
        if (!handlers.contains(handler)) {
            handlers.addLast(handler)
        }
    }

    fun unregister(handler: VolumeKeyHandler) {
        handlers.remove(handler)
    }

    fun dispatch(direction: VolumeKeyDirection): Boolean {
        for (i in handlers.lastIndex downTo 0) {
            if (handlers[i].onVolumeKey(direction)) {
                return true
            }
        }
        return false
    }
}

val LocalVolumeKeyRegistry = staticCompositionLocalOf<VolumeKeyRegistry?> { null }
