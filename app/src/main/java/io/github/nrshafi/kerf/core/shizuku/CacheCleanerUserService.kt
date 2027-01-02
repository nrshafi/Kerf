package io.github.nrshafi.kerf.core.shizuku

import android.content.Context
import android.os.StatFs
import androidx.annotation.Keep
import io.github.nrshafi.kerf.BuildConfig
import java.nio.file.Files
import java.nio.file.Paths
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

@Keep
class CacheCleanerUserService() : ICacheCleanerService.Stub() {
    @Suppress("UNUSED_PARAMETER")
    constructor(context: Context) : this()

    override fun destroy() {
        exitProcess(0)
    }

    override fun trimSystemCaches(targetFreeBytes: Long): Long {
        val safeTarget = targetFreeBytes.coerceAtLeast(1_000_000_000L)
        val beforeAvailable = readDataAvailableBytes()
        val primaryExit = runCommand(listOf("pm", "trim-caches", safeTarget.toString(), "internal"))
        if (primaryExit != 0) {
            runCommand(listOf("pm", "trim-caches", FALLBACK_FREE_BYTES))
        }
        val afterAvailable = readDataAvailableBytes()
        return (afterAvailable - beforeAvailable).coerceAtLeast(0L)
    }

    override fun scanPublicAppCachesJson(): String {
        val dataRoot = Paths.get(PUBLIC_ANDROID_DATA_ROOT)
        val records = PublicCachePathValidator.scanCachesUnder(dataRoot)
        return PublicCachePathValidator.encodeRecords(records)
    }

    override fun deletePublicAppCaches(packageNames: Array<String>?): Long {
        if (packageNames.isNullOrEmpty()) return 0L
        val dataRoot = Paths.get(PUBLIC_ANDROID_DATA_ROOT)
        return PublicCachePathValidator.deleteCacheContents(dataRoot, packageNames.toList())
    }

    override fun scanLeftoverFoldersJson(installedPackages: Array<String>?): String {
        val pkgSet = installedPackages?.toSet().orEmpty()
        val storageRoot = Paths.get(PUBLIC_STORAGE_ROOT)
        val payload = LeftoverFolderScanner.scanAndroidSubdirs(
            storageRoot = storageRoot,
            installedPackages = pkgSet,
            viaShizuku = true,
        )
        return LeftoverFolderScanner.encodePayload(payload)
    }

    override fun deleteShizukuLeftoverPaths(paths: Array<String>?): Long {
        if (paths.isNullOrEmpty()) return 0L
        val storageRoot = Paths.get(PUBLIC_STORAGE_ROOT)
        return LeftoverFolderScanner.deleteValidatedShizukuLeftovers(storageRoot, paths.toList())
    }

    override fun injectInputTap(x: Int, y: Int): Int {
        if (x < 0 || y < 0) return -1
        return runCommand(
            args = listOf("input", "tap", x.toString(), y.toString()),
            timeoutSeconds = INPUT_TIMEOUT_SECONDS,
        )
    }

    override fun injectInputSwipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Int): Int {
        if (x1 < 0 || y1 < 0 || x2 < 0 || y2 < 0) return -1
        val safeDuration = durationMs.coerceIn(10, 10_000)
        return runCommand(
            args = listOf("input", "swipe", x1.toString(), y1.toString(), x2.toString(), y2.toString(), safeDuration.toString()),
            timeoutSeconds = INPUT_TIMEOUT_SECONDS + (safeDuration / 1_000L),
        )
    }

    override fun injectInputKeyEvent(keyCode: Int): Int {
        if (keyCode !in ALLOWED_INPUT_KEYCODES) return -1
        return runCommand(
            args = listOf("input", "keyevent", keyCode.toString()),
            timeoutSeconds = INPUT_TIMEOUT_SECONDS,
        )
    }

    override fun captureScreenshot(outputPath: String?): Int {
        val safePath = outputPath?.takeIf {
            ScreenshotPathValidator.isAllowedBackdropPath(it, BuildConfig.APPLICATION_ID)
        } ?: return -1
        try {
            Paths.get(safePath).parent?.let { Files.createDirectories(it) }
        } catch (_: Exception) {
            // Best-effort parent creation; screencap will report failure if unavailable.
        }
        return runCommand(
            args = listOf("screencap", "-p", safePath),
            timeoutSeconds = SCREENSHOT_TIMEOUT_SECONDS,
        )
    }

    override fun bringHostAppToFront(): Int {
        return runCommand(
            args = listOf(
                "am",
                "start",
                "-n",
                "${BuildConfig.APPLICATION_ID}/io.github.nrshafi.kerf.shell.MainActivity",
                "--es",
                "io.github.nrshafi.kerf.extra.START_TOOL",
                "auto_clicker",
            ),
            timeoutSeconds = INPUT_TIMEOUT_SECONDS,
        )
    }

    private fun readDataAvailableBytes(): Long {
        return try {
            StatFs("/data").availableBytes
        } catch (_: Exception) {
            0L
        }
    }

    private fun runCommand(
        args: List<String>,
        timeoutSeconds: Long = COMMAND_TIMEOUT_SECONDS,
    ): Int {
        return try {
            val process = ProcessBuilder(args)
                .redirectErrorStream(true)
                .start()
            val readerThread = Thread {
                try {
                    process.inputStream.use { input ->
                        val buffer = ByteArray(4096)
                        while (input.read(buffer) != -1) {
                            // Discard output to prevent subprocess pipe deadlock.
                        }
                    }
                } catch (_: Exception) {
                    // Best-effort stdout drain.
                }
            }.apply { isDaemon = true; start() }
            val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                readerThread.join(1_000L)
                -1
            } else {
                readerThread.join(1_000L)
                process.exitValue()
            }
        } catch (_: Exception) {
            -1
        }
    }

    private companion object {
        const val PUBLIC_STORAGE_ROOT = "/storage/emulated/0"
        const val PUBLIC_ANDROID_DATA_ROOT = "/storage/emulated/0/Android/data"
        const val FALLBACK_FREE_BYTES = "9999999999999"
        const val COMMAND_TIMEOUT_SECONDS = 45L
        const val INPUT_TIMEOUT_SECONDS = 5L
        const val SCREENSHOT_TIMEOUT_SECONDS = 10L
        val ALLOWED_INPUT_KEYCODES = setOf(3, 4, 187) // HOME, BACK, APP_SWITCH
    }
}
