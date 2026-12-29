package io.github.nrshafi.kerf.core.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files

class ExclusionMatcherTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun segmentAwarePrefixPreventsSiblingFalsePositive() {
        val root = tempFolder.newFolder("storage").toPath()
        val work = root.resolve("Work")
        val workChild = work.resolve("Taxes/2026.pdf")
        val work2 = root.resolve("Work2")
        val work2File = work2.resolve("draft.txt")

        val matcher = ExclusionMatcher(setOf(work.toString()))

        assertTrue(matcher.isExcluded(work))
        assertTrue(matcher.isExcluded(workChild))
        assertTrue(matcher.isExcluded(work.resolve("sub/../receipt.pdf")))
        assertFalse(matcher.isExcluded(work2))
        assertFalse(matcher.isExcluded(work2File))
        assertTrue(matcher.blocksDeletion(root))
        assertTrue(matcher.blocksDeletion(work))
        assertTrue(matcher.blocksDeletion(workChild))
        assertFalse(matcher.blocksDeletion(work2))
    }

    @Test
    fun trashManagerRejectsExcludedFileAndParentOfExcludedFolder() {
        val storage = tempFolder.newFolder("vol").toPath()
        val docs = storage.resolve("Documents")
        val secret = docs.resolve("Private")
        val secretFile = secret.resolve("id.pdf")
        val otherFile = storage.resolve("other.txt")
        Files.createDirectories(secret)
        Files.write(secretFile, "secret".toByteArray())
        Files.write(otherFile, "ok".toByteArray())

        val registry = ExclusionRegistry(setOf(secret.toString()))
        val trashManager = TrashManager(
            manifestPath = tempFolder.newFile("manifest.json").toPath(),
            trashRootForPath = { storage.resolve(TrashManager.TRASH_DIR_NAME) },
            isPathProtectedForDeletion = registry::blocksDeletion,
        )

        val secretResult = trashManager.moveToTrash(secretFile)
        assertTrue(secretResult is TrashMoveResult.Rejected)
        assertTrue(Files.exists(secretFile))

        val parentResult = trashManager.moveToTrash(docs)
        assertTrue(parentResult is TrashMoveResult.Rejected)
        assertTrue(Files.exists(secretFile))

        val otherResult = trashManager.moveToTrash(otherFile)
        assertTrue(otherResult is TrashMoveResult.Moved)
    }

    @Test
    fun safTreePathResolverAcceptsPrimaryAndRejectsTraversalOrSdCard() {
        val root = tempFolder.newFolder("emulated0").toPath()
        val expected = root.resolve("Documents/Taxes").toString()

        assertEquals(
            expected,
            SafTreePathResolver.resolvePrimaryExternalTreePath(
                "content://com.android.externalstorage.documents/tree/primary%3ADocuments%2FTaxes",
                root,
            ),
        )
        assertEquals(
            expected,
            SafTreePathResolver.resolveUserFolderInput("Documents/Taxes", root),
        )
        assertNull(
            SafTreePathResolver.resolvePrimaryExternalTreePath(
                "content://com.android.externalstorage.documents/tree/primary%3A",
                root,
            ),
        )
        assertNull(
            SafTreePathResolver.resolvePrimaryExternalTreePath(
                "content://com.android.externalstorage.documents/tree/1234-5678%3ADocuments",
                root,
            ),
        )
        assertNull(
            SafTreePathResolver.resolveUserFolderInput("../outside", root),
        )
    }
}
