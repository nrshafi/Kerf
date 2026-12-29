package io.github.nrshafi.kerf.tools.treemap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SquarifiedTreemapLayoutTest {
    private fun fileNode(name: String, size: Long): StorageNode = StorageNode(
        path = "/storage/$name",
        name = name,
        sizeBytes = size,
        isDirectory = false,
        fileCount = 1,
        lastModifiedMillis = 0L,
        extension = name.substringAfterLast('.', ""),
    )

    @Test
    fun rectsCoverUnitSquareWithoutOverlapAndIgnoreZeroByteNodes() {
        val items = listOf(
            fileNode("a.mp4", 600L),
            fileNode("b.mp4", 600L),
            fileNode("c.jpg", 400L),
            fileNode("d.zip", 300L),
            fileNode("e.mp3", 200L),
            fileNode("f.txt", 100L),
            fileNode("empty.bin", 0L),
        )
        val rects = SquarifiedTreemapLayout.layout(items)
        assertEquals(6, rects.size)

        var areaSum = 0.0
        for (rect in rects) {
            assertTrue("left out of bounds: ${rect.left}", rect.left >= 0f && rect.left <= 1f)
            assertTrue("right out of bounds: ${rect.right}", rect.right >= rect.left && rect.right <= 1f)
            assertTrue("top out of bounds: ${rect.top}", rect.top >= 0f && rect.top <= 1f)
            assertTrue("bottom out of bounds: ${rect.bottom}", rect.bottom >= rect.top && rect.bottom <= 1f)
            areaSum += ((rect.right - rect.left) * (rect.bottom - rect.top)).toDouble()
        }
        assertEquals(1.0, areaSum, 0.002)

        for (i in rects.indices) {
            for (j in i + 1 until rects.size) {
                val a = rects[i]
                val b = rects[j]
                val overlapX = minOf(a.right, b.right) - maxOf(a.left, b.left)
                val overlapY = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
                assertTrue(
                    "Tiles ${a.node.name} and ${b.node.name} overlap by ($overlapX, $overlapY)",
                    overlapX <= 0.0001f || overlapY <= 0.0001f,
                )
            }
        }
    }

    @Test
    fun capsVisualTilesAt24AndGroupsTailIntoOther() {
        val items = (1..30).map { i -> fileNode("file_$i.dat", (31 - i) * 100L) }
        val rects = SquarifiedTreemapLayout.layout(items, maxTiles = 24)
        assertEquals(24, rects.size)
        val other = rects.firstOrNull { it.node.isSyntheticOther }
        assertTrue(other != null)
        assertEquals("Other (7 items)", other?.node?.name)
        assertEquals((1..7).sum() * 100L, other?.node?.sizeBytes)
    }

    @Test
    fun emptyOrAllZeroReturnsEmptyList() {
        assertTrue(SquarifiedTreemapLayout.layout(emptyList()).isEmpty())
        assertTrue(SquarifiedTreemapLayout.layout(listOf(fileNode("z.txt", 0L))).isEmpty())
    }
}
