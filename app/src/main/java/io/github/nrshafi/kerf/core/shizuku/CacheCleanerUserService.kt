package io.github.nrshafi.kerf.core.shizuku

import android.content.Context
import android.os.StatFs
import androidx.annotation.Keep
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

    private fun readDataAvailableBytes(): Long {
        return try {
            StatFs("/data").availableBytes
        } catch (_: Exception) {
            0L
        }
    }

    private fun runCommand(args: List<String>): Int {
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
            val finished = process.waitFor(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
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
    }
}
