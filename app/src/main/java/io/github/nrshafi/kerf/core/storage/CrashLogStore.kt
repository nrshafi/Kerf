package io.github.nrshafi.kerf.core.storage

import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CrashLogEntry(
    val fileName: String,
    val timestampMillis: Long,
    val content: String,
)

class CrashLogStore(
    private val crashDir: File,
    private val maxStoredFiles: Int = 20,
) {
    fun recordCrash(threadName: String, throwable: Throwable, nowMillis: Long = System.currentTimeMillis()) {
        try {
            if (!crashDir.exists()) {
                crashDir.mkdirs()
            }
            val writer = StringWriter()
            throwable.printStackTrace(PrintWriter(writer))
            val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US)
            val body = buildString {
                appendLine("Time: ${formatter.format(Date(nowMillis))}")
                appendLine("Thread: $threadName")
                appendLine("Exception: ${throwable::class.java.name}: ${throwable.message.orEmpty()}")
                appendLine()
                append(writer.toString())
            }
            val file = File(crashDir, "crash_${nowMillis}.txt")
            file.writeText(body)
            pruneOldLogs()
        } catch (_: Exception) {
            // Diagnostics persistence must never mask the original uncaught exception.
        }
    }

    fun readRecentLogs(limit: Int = 5): List<CrashLogEntry> {
        if (!crashDir.exists()) return emptyList()
        val files = crashDir.listFiles { file ->
            file.isFile && file.name.startsWith("crash_") && file.name.endsWith(".txt")
        } ?: return emptyList()

        return files
            .sortedByDescending { it.lastModified() }
            .take(limit)
            .mapNotNull { file ->
                runCatching {
                    CrashLogEntry(
                        fileName = file.name,
                        timestampMillis = file.lastModified(),
                        content = file.readText(),
                    )
                }.getOrNull()
            }
    }

    fun clearLogs() {
        try {
            crashDir.listFiles()?.forEach { file ->
                if (file.isFile) file.delete()
            }
        } catch (_: Exception) {
            // Ignore cleanup failures for app-private diagnostic files.
        }
    }

    private fun pruneOldLogs() {
        val files = crashDir.listFiles { file ->
            file.isFile && file.name.startsWith("crash_") && file.name.endsWith(".txt")
        } ?: return
        if (files.size <= maxStoredFiles) return
        files
            .sortedByDescending { it.lastModified() }
            .drop(maxStoredFiles)
            .forEach { it.delete() }
    }
}
