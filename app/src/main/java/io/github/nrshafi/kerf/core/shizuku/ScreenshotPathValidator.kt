package io.github.nrshafi.kerf.core.shizuku

import java.nio.file.InvalidPathException
import java.nio.file.Paths

/**
 * Validates paths passed to Shizuku `screencap -p` so the shell-privileged UserService
 * can write exclusively to Kerf's own external cache backdrop file.
 */
object ScreenshotPathValidator {
    const val BACKDROP_FILENAME = "autoclicker_backdrop.png"

    private val APP_ID_REGEX = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")

    fun expectedBackdropPath(applicationId: String): String =
        "/storage/emulated/0/Android/data/$applicationId/cache/$BACKDROP_FILENAME"

    fun isAllowedBackdropPath(rawPath: String, applicationId: String): Boolean {
        if (rawPath.isBlank() || !APP_ID_REGEX.matches(applicationId)) return false
        if (rawPath.contains('\u0000') || rawPath.contains('\\') || rawPath.contains("..")) return false
        val normalized = try {
            Paths.get(rawPath).normalize().toString()
        } catch (_: InvalidPathException) {
            return false
        }
        return normalized == expectedBackdropPath(applicationId)
    }
}
