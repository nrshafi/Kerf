package io.github.nrshafi.kerf.tools.textdiff

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextDiffEngineTest {
    @Test
    fun computesInsertDeleteReplaceAndUnifiedDiff() {
        val original = "alpha\nbeta\ngamma\ndelta"
        val modified = "alpha\nBETA\ngamma\nepsilon\ndelta"
        val result = TextDiffEngine.diff(original, modified)
        assertFalse(result.usedFallbackDiff)
        assertEquals(2, result.addedLines)
        assertEquals(1, result.removedLines)
        assertEquals(3, result.equalLines)
        assertTrue(result.unifiedDiff.contains("--- Original"))
        assertTrue(result.unifiedDiff.contains("+++ Modified"))
        assertTrue(result.unifiedDiff.contains("-beta"))
        assertTrue(result.unifiedDiff.contains("+BETA"))
        assertTrue(result.unifiedDiff.contains("+epsilon"))

        val caseInsensitive = TextDiffEngine.diff(
            "Hello   World\nline2",
            "hello world\nLINE2",
            TextDiffOptions(ignoreCase = true, ignoreWhitespace = true),
        )
        assertEquals(0, caseInsensitive.addedLines)
        assertEquals(0, caseInsensitive.removedLines)
        assertEquals(2, caseInsensitive.equalLines)
    }

    @Test
    fun fallsBackLinearlyForLargeChangedMiddleWithoutOom() {
        val left = (0 until 1_200).joinToString("\n") { "left_$it" }
        val right = (0 until 1_200).joinToString("\n") { "right_$it" }
        val result = TextDiffEngine.diff(left, right)
        assertTrue(result.usedFallbackDiff)
        assertEquals(1_200, result.removedLines)
        assertEquals(1_200, result.addedLines)
    }
}
