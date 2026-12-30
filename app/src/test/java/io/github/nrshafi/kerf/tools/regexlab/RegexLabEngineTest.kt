package io.github.nrshafi.kerf.tools.regexlab

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RegexLabEngineTest {
    @Test
    fun evaluatesGroupsFlagsAndReplacement() {
        val res = RegexLabEngine.evaluate(
            pattern = "([a-z]+)=(\\d+)",
            input = "FOO=12\nbar=34",
            flags = RegexFlags(ignoreCase = true, multiline = true, dotMatchesAll = false),
            replacement = "$1:$2",
        )
        assertTrue(res.isValid)
        assertEquals(2, res.matches.size)
        assertEquals("FOO", res.matches[0].groups[0].value)
        assertEquals("12", res.matches[0].groups[1].value)
        assertEquals("FOO:12\nbar:34", res.replacedPreview)
        assertNull(res.replaceError)

        val dotAll = RegexLabEngine.evaluate(
            pattern = "a.b",
            input = "a\nb",
            flags = RegexFlags(dotMatchesAll = true),
        )
        assertEquals(1, dotAll.matches.size)
    }

    @Test
    fun handlesZeroLengthMatchesCapSyntaxErrorsAndBadReplacement() {
        val zeroLen = RegexLabEngine.evaluate("(?<=a)", "aba")
        assertTrue(zeroLen.isValid)
        assertEquals(2, zeroLen.matches.size)

        val capped = RegexLabEngine.evaluate("x", "x".repeat(20), maxMatches = 5)
        assertTrue(capped.truncatedAtLimit)
        assertEquals(5, capped.matches.size)

        val syntaxErr = RegexLabEngine.evaluate("[unclosed", "abc")
        assertFalse(syntaxErr.isValid)
        assertNotNull(syntaxErr.errorMessage)

        val badReplace = RegexLabEngine.evaluate("(a)", "a", replacement = "$9")
        assertTrue(badReplace.isValid)
        assertNotNull(badReplace.replaceError)
    }
}
