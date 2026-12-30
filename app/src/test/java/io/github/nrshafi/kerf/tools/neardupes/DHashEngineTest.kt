package io.github.nrshafi.kerf.tools.neardupes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DHashEngineTest {
    @Test
    fun computesDeterministicDHashAndHammingDistance() {
        // Strictly descending rows -> every bit = 1 (0xFFFFFFFFFFFFFFFFL)
        val desc = IntArray(DHashEngine.REQUIRED_SAMPLES) { idx ->
            val x = idx % DHashEngine.GRID_WIDTH
            255 - x * 20
        }
        val hashDesc = DHashEngine.computeDHash(desc)
        assertEquals(-1L, hashDesc)

        // Strictly ascending rows -> every bit = 0 (0L)
        val asc = IntArray(DHashEngine.REQUIRED_SAMPLES) { idx ->
            val x = idx % DHashEngine.GRID_WIDTH
            x * 20
        }
        val hashAsc = DHashEngine.computeDHash(asc)
        assertEquals(0L, hashAsc)
        assertEquals(64, DHashEngine.hammingDistance(hashDesc, hashAsc))

        val argb = IntArray(DHashEngine.REQUIRED_SAMPLES) { idx ->
            val x = idx % DHashEngine.GRID_WIDTH
            val v = 255 - x * 20
            (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        assertEquals(hashDesc, DHashEngine.computeDHashFromArgb9x8(argb))
    }

    @Test
    fun groupsBySimilarityAndEnforcesKeepAtLeastOneGuard() {
        val base = HashedPhoto("/a.jpg", "a.jpg", "/", 1_000L, 100L, 1000, 1000, 0L)
        val resized = HashedPhoto("/b.jpg", "b.jpg", "/", 600L, 200L, 500, 500, 0b11L) // dist 2
        val looseMatch = HashedPhoto("/c.jpg", "c.jpg", "/", 700L, 300L, 800, 800, 0b11111111L) // dist 8 from base, 6 from resized
        val distinct = HashedPhoto("/d.jpg", "d.jpg", "/", 900L, 400L, 1000, 1000, 0xFFFF_0000L) // dist 16

        val strict = DHashEngine.groupBySimilarity(listOf(base, resized, looseMatch, distinct), 4)
        assertEquals(1, strict.size)
        assertEquals(listOf("/a.jpg", "/b.jpg"), strict.first().photos.map { it.path })

        val balanced = DHashEngine.groupBySimilarity(listOf(base, resized, looseMatch, distinct), 8)
        assertEquals(1, balanced.size)
        assertEquals(3, balanced.first().photos.size)
        val group = balanced.first()

        // Guard prevents selecting every photo in a group.
        var sel = emptySet<String>()
        sel = NearDuplicateSelectionGuard.toggle(balanced, sel, "/b.jpg")
        sel = NearDuplicateSelectionGuard.toggle(balanced, sel, "/c.jpg")
        assertFalse(NearDuplicateSelectionGuard.canSelect(group, sel, "/a.jpg"))
        sel = NearDuplicateSelectionGuard.toggle(balanced, sel, "/a.jpg")
        assertEquals(setOf("/b.jpg", "/c.jpg"), sel)

        // Presets keep best (index 0 = /a.jpg) or newest (/c.jpg).
        assertEquals(setOf("/c.jpg", "/b.jpg"), NearDuplicateSelectionGuard.selectKeepBest(balanced))
        assertEquals(setOf("/a.jpg", "/b.jpg"), NearDuplicateSelectionGuard.selectKeepNewest(balanced))

        // Defensive sanitize drops excess even if caller passed all 3 paths.
        val sanitized = NearDuplicateSelectionGuard.sanitizeForDeletion(balanced, setOf("/a.jpg", "/b.jpg", "/c.jpg"))
        assertEquals(2, sanitized.size)
        assertTrue(sanitized.size < group.photos.size)
    }
}
