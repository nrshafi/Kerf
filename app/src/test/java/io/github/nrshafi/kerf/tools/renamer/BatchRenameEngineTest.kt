package io.github.nrshafi.kerf.tools.renamer

import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BatchRenameEngineTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun supportsPrefixSuffixRegexCaseNumberingAndDetectsErrors() {
        val dir = tempFolder.newFolder("pics").toPath()
        val files = listOf(
            RenameSourceFile(dir.resolve("IMG_01.jpg").toString(), "IMG_01.jpg", 1_700_000_000_000L),
            RenameSourceFile(dir.resolve("IMG_02.jpg").toString(), "IMG_02.jpg", 1_700_000_000_000L),
        )
        val engine = BatchRenameEngine()

        val plan = engine.plan(
            dir,
            files,
            RenameConfig(
                findText = "IMG_\\d+",
                replaceText = "trip",
                useRegex = true,
                prefix = "v_",
                numberingEnabled = true,
                padDigits = 3,
                caseMode = RenameCaseMode.UPPERCASE,
            ),
        )
        assertTrue(plan.canApply)
        assertEquals("V_TRIP_001.jpg", plan.items[0].targetName)
        assertEquals("V_TRIP_002.jpg", plan.items[1].targetName)

        val badRegex = engine.plan(dir, files, RenameConfig(findText = "[unclosed", useRegex = true))
        assertNotNull(badRegex.regexError)
        assertFalse(badRegex.canApply)

        val collision = engine.plan(dir, files, RenameConfig(findText = "01", replaceText = "02"))
        assertEquals(2, collision.conflictCount)
        assertFalse(collision.canApply)
    }

    @Test
    fun executesSwapCycleTwoPhaseRenameAndUndoesCleanly() {
        val dir = tempFolder.newFolder("swap").toPath()
        val journalPath = tempFolder.newFolder("journal").toPath().resolve("renamer_undo.json")
        val a = dir.resolve("a.txt")
        val b = dir.resolve("b.txt")
        Files.write(a, "ALPHA".toByteArray())
        Files.write(b, "BETA".toByteArray())

        val store = RenameUndoStore(journalPath)
        val engine = BatchRenameEngine(undoStore = store)
        val sources = engine.listFolderFiles(dir)
        val swapPlan = RenamePlan(
            items = listOf(
                PlannedRename(a.toString(), "a.txt", b.toString(), "b.txt"),
                PlannedRename(b.toString(), "b.txt", a.toString(), "a.txt"),
            ),
        )
        val result = engine.execute(dir, swapPlan)
        assertEquals(2, result.succeeded)
        assertEquals(0, result.skipped)
        assertEquals("BETA", String(Files.readAllBytes(a)))
        assertEquals("ALPHA", String(Files.readAllBytes(b)))

        val batch = store.load().batches.first()
        val (restored, skipped) = engine.undoBatch(batch)
        assertEquals(2, restored)
        assertEquals(0, skipped)
        assertEquals("ALPHA", String(Files.readAllBytes(a)))
        assertEquals("BETA", String(Files.readAllBytes(b)))
        assertTrue(store.load().batches.first().reverted)
        assertEquals(2, sources.size)
    }
}
