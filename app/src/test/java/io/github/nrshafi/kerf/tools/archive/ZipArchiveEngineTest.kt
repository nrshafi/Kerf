package io.github.nrshafi.kerf.tools.archive

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ZipArchiveEngineTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun rejectsZipSlipTraversalPaths() {
        val target = tempFolder.newFolder("extract").toPath()
        assertNull(ZipArchiveEngine.validateSafeRelativePath(target, "../evil.txt"))
        assertNull(ZipArchiveEngine.validateSafeRelativePath(target, "foo/../../evil.txt"))
        assertNull(ZipArchiveEngine.validateSafeRelativePath(target, "..\\windows\\evil.txt"))
        assertNull(ZipArchiveEngine.validateSafeRelativePath(target, "/etc/passwd"))
        assertNull(ZipArchiveEngine.validateSafeRelativePath(target, "C:\\Windows\\win.ini"))
        assertNull(ZipArchiveEngine.validateSafeRelativePath(target, "ok\u0000bad.txt"))
        assertNotNull(ZipArchiveEngine.validateSafeRelativePath(target, "docs/report.pdf"))
    }

    @Test
    fun createsInspectsAndSelectivelyExtractsSafely() {
        val out = ByteArrayOutputStream()
        val added = ZipArchiveEngine.createZip(
            sources = listOf(
                "notes.txt" to { ByteArrayInputStream("HELLO".toByteArray()) },
                "notes.txt" to { ByteArrayInputStream("WORLD".toByteArray()) },
                "sub/data.json" to { ByteArrayInputStream("{\"a\":1}".toByteArray()) },
            ),
            outputStream = out,
        )
        assertEquals(3, added)

        val zipBytes = out.toByteArray()
        val inspection = ZipArchiveEngine.inspectZip(ByteArrayInputStream(zipBytes), "demo.zip")
        assertEquals(3, inspection.entries.size)
        assertEquals(0, inspection.skippedUnsafeEntries)

        val dest = tempFolder.newFolder("out").toPath()
        val summary = ZipArchiveEngine.extractEntries(
            ByteArrayInputStream(zipBytes),
            dest,
            selectedNames = setOf("notes.txt"),
        )
        assertEquals(1, summary.extractedFiles.size)
        assertEquals("HELLO", String(Files.readAllBytes(dest.resolve("notes.txt"))))
    }

    @Test
    fun blocksZipSlipEntriesAndEnforcesBombLimit() {
        val maliciousOut = ByteArrayOutputStream()
        ZipOutputStream(maliciousOut).use { zos ->
            zos.putNextEntry(ZipEntry("../../escape.txt"))
            zos.write("BAD".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("safe.txt"))
            zos.write("GOOD".toByteArray())
            zos.closeEntry()
        }
        val dest = tempFolder.newFolder("safe_out").toPath()
        val summary = ZipArchiveEngine.extractEntries(ByteArrayInputStream(maliciousOut.toByteArray()), dest)
        assertEquals(1, summary.skippedUnsafe)
        assertEquals(1, summary.extractedFiles.size)
        assertTrue(Files.exists(dest.resolve("safe.txt")))

        var hitLimit = false
        try {
            ZipArchiveEngine.extractEntries(
                ByteArrayInputStream(maliciousOut.toByteArray()),
                tempFolder.newFolder("tiny").toPath(),
                maxTotalBytes = 2L,
            )
        } catch (_: IOException) {
            hitLimit = true
        }
        assertTrue(hitLimit)
    }
}
