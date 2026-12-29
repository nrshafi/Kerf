package io.github.nrshafi.kerf.core.shizuku

sealed interface ShizukuState {
    data object NotInstalled : ShizukuState
    data object NotRunning : ShizukuState
    data class Outdated(val version: Int) : ShizukuState
    data object PermissionRequired : ShizukuState
    data class Ready(val uid: Int, val version: Int) : ShizukuState

    val shortLabel: String
        get() = when (this) {
            NotInstalled -> "Not installed"
            NotRunning -> "Not running"
            is Outdated -> "Update required (v$version)"
            PermissionRequired -> "Permission needed"
            is Ready -> "Ready (uid $uid)"
        }
}
