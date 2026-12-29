package io.github.nrshafi.kerf.tools.treemap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StorageInsightsTest {
    private val sampleRoot = StorageNode(
        path = "/root",
        name = "Internal",
        sizeBytes = 1000L,
        isDirectory = true,
        fileCount = 4,
        lastModifiedMillis = 400L,
        extension = "",
        children = listOf(
            StorageNode(
                path = "/root/Videos",
                name = "Videos",
                sizeBytes = 600L,
                isDirectory = true,
                fileCount = 2,
                lastModifiedMillis = 300L,
                extension = "",
                children = listOf(
                    StorageNode("/root/Videos/big.mp4", "big.mp4", 450L, false, 1, 200L, "mp4"),
                    StorageNode("/root/Videos/small.mp4", "small.mp4", 150L, false, 1, 300L, "mp4"),
                ),
            ),
            StorageNode(
                path = "/root/Photos",
                name = "Photos",
                sizeBytes = 300L,
                isDirectory = true,
                fileCount = 1,
                lastModifiedMillis = 400L,
                extension = "",
                children = listOf(
                    StorageNode("/root/Photos/cat.jpg", "cat.jpg", 300L, false, 1, 400L, "jpg"),
                ),
            ),
            StorageNode(
                path = "/root/app.apk",
                name = "app.apk",
                sizeBytes = 100L,
                isDirectory = false,
                fileCount = 1,
                lastModifiedMillis = 100L,
                extension = "apk",
            ),
        ),
    )

    @Test
    fun categoryBreakdownAggregatesAndOrdersDescending() {
        val slices = StorageInsights.categoryBreakdown(sampleRoot)
        assertEquals(
            listOf(TreemapCategory.VIDEO, TreemapCategory.IMAGE, TreemapCategory.ARCHIVE_APK),
            slices.map { it.category },
        )
        assertEquals(600L, slices[0].sizeBytes)
        assertEquals(2, slices[0].fileCount)
        assertEquals(0.6f, slices[0].fraction, 0.001f)
        assertEquals(300L, slices[1].sizeBytes)
        assertEquals(100L, slices[2].sizeBytes)
    }

    @Test
    fun topLargestFilesReturnsBoundedDescendingList() {
        val top2 = StorageInsights.topLargestFiles(sampleRoot, limit = 2)
        assertEquals(listOf("big.mp4", "cat.jpg"), top2.map { it.name })
        assertTrue(StorageInsights.topLargestFiles(sampleRoot, limit = 0).isEmpty())
    }

    @Test
    fun filterAndSortCoversAllSortOrders() {
        val children = sampleRoot.children
        assertEquals(
            listOf("Videos", "Photos", "app.apk"),
            StorageInsights.filterAndSort(children, "", TreemapSortOrder.SIZE_DESC).map { it.name },
        )
        assertEquals(
            listOf("app.apk", "Photos", "Videos"),
            StorageInsights.filterAndSort(children, "", TreemapSortOrder.NAME_ASC).map { it.name },
        )
        assertEquals(
            listOf("Photos", "Videos", "app.apk"),
            StorageInsights.filterAndSort(children, "", TreemapSortOrder.MODIFIED_DESC).map { it.name },
        )
        assertEquals(
            listOf("Videos", "Photos", "app.apk"),
            StorageInsights.filterAndSort(children, "", TreemapSortOrder.FILES_DESC).map { it.name },
        )
        assertEquals(
            listOf("Photos"),
            StorageInsights.filterAndSort(children, "PHO", TreemapSortOrder.SIZE_DESC).map { it.name },
        )
    }
}
