package io.github.nrshafi.kerf.tools.urlclean

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlSanitizerEngineTest {

    @Test
    fun stripsUniversalAndDomainTrackersWhilePreservingFunctionalParamsAndEncoding() {
        val yt = UrlSanitizerEngine.sanitizeSingleUrl(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=42s&si=abc123&feature=share&pp=xyz#t=10",
        )
        assertNotNull(yt)
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=42s#t=10", yt?.cleanedUrl)
        assertEquals(listOf("si", "feature", "pp"), yt?.removedParams?.map { it.key })

        val enc = UrlSanitizerEngine.sanitizeSingleUrl(
            "https://example.org/search?q=hello%20world&utm_source=newsletter&utm_medium=email&fbclid=IwAR0&page=2",
        )
        assertEquals("https://example.org/search?q=hello%20world&page=2", enc?.cleanedUrl)
        assertEquals(listOf("utm_source", "utm_medium", "fbclid"), enc?.removedParams?.map { it.key })

        val ig = UrlSanitizerEngine.sanitizeSingleUrl(
            "https://www.instagram.com/p/C12345/?img_index=3&igsh=MzRlODBiNWFlZA==",
        )
        assertEquals("https://www.instagram.com/p/C12345/?img_index=3", ig?.cleanedUrl)
        assertEquals(listOf("igsh"), ig?.removedParams?.map { it.key })

        val reddit = UrlSanitizerEngine.sanitizeSingleUrl(
            "https://www.reddit.com/r/fossdroid/comments/abc/title/?context=3&share_id=xyz&utm_name=androidcss",
        )
        assertEquals("https://www.reddit.com/r/fossdroid/comments/abc/title/?context=3", reddit?.cleanedUrl)
    }

    @Test
    fun unwrapsNestedRedirectLinksAndCleansDestination() {
        val nested = "https://l.facebook.com/l.php?u=" +
            "https%3A%2F%2Fwww.google.com%2Furl%3Fq%3Dhttps%253A%252F%252Fexample.com%252Farticle%253Fid%253D99%2526utm_campaign%253Dspring%2526gclid%253D123&h=AT0"
        val entry = UrlSanitizerEngine.sanitizeSingleUrl(nested)
        assertNotNull(entry)
        assertEquals("l.facebook.com", entry?.unwrappedFrom)
        assertEquals("https://example.com/article?id=99", entry?.cleanedUrl)
        assertEquals(listOf("utm_campaign", "gclid"), entry?.removedParams?.map { it.key })

        val outlook = UrlSanitizerEngine.sanitizeSingleUrl(
            "https://nam01.safelinks.protection.outlook.com/?url=https%3A%2F%2Fexample.com%2Fdoc%3Futm_source%3Dmail%26tab%3D1&data=05",
        )
        assertEquals("https://example.com/doc?tab=1", outlook?.cleanedUrl)
        assertEquals("nam01.safelinks.protection.outlook.com", outlook?.unwrappedFrom)

        val redditOut = UrlSanitizerEngine.sanitizeSingleUrl(
            "https://out.reddit.com/?url=https%3A%2F%2Fexample.org%2Fpost%3Ffbclid%3Dabc&token=xyz",
        )
        assertEquals("https://example.org/post", redditOut?.cleanedUrl)
    }

    @Test
    fun cleansAmazonRefPathSuffixWhileKeepingProductOptions() {
        val amazon = UrlSanitizerEngine.sanitizeSingleUrl(
            "https://www.amazon.com/dp/B09G9FPHY6/ref=sr_1_1?th=1&psc=1&tag=aff-20&qid=1700000&pd_rd_w=abc&pf_rd_r=xyz",
        )
        assertNotNull(amazon)
        assertEquals("https://www.amazon.com/dp/B09G9FPHY6?th=1&psc=1", amazon?.cleanedUrl)
        assertEquals("/ref=sr_1_1", amazon?.strippedPathSuffix)
        assertTrue(amazon?.changed == true)
    }

    @Test
    fun extractsUrlsFromSurroundingTextWithoutClobberingPunctuation() {
        val msg = "Check this out (https://example.com/page?utm_source=x&ok=1), and https://youtu.be/abc?si=99!"
        val res = UrlSanitizerEngine.sanitizeText(msg)
        assertEquals(2, res.entries.size)
        assertEquals("Check this out (https://example.com/page?ok=1), and https://youtu.be/abc!", res.cleanedFullText)
        assertEquals(2, res.totalRemovedParams)

        val singleWithText = UrlSanitizerEngine.sanitizeText("Read: https://example.org/?fbclid=1.")
        assertTrue(singleWithText.hasSurroundingText)
        assertEquals("https://example.org/", singleWithText.primaryCleanedUrl)
        assertEquals("Read: https://example.org/.", singleWithText.cleanedFullText)
    }

    @Test
    fun ignoresNonHttpSchemesAndMalformedStringsSafely() {
        assertNull(UrlSanitizerEngine.sanitizeSingleUrl("mailto:user@example.com?subject=hi"))
        assertNull(UrlSanitizerEngine.sanitizeSingleUrl("javascript:alert(1)"))
        assertNull(UrlSanitizerEngine.sanitizeSingleUrl("file:///sdcard/secret.txt"))
        assertNull(UrlSanitizerEngine.sanitizeSingleUrl("https://"))

        // Redirect pointing at javascript: must NOT unwrap to javascript:
        val evilRedirect = UrlSanitizerEngine.sanitizeSingleUrl(
            "https://www.google.com/url?q=javascript%3Aalert(1)",
        )
        assertNotNull(evilRedirect)
        assertNull(evilRedirect?.unwrappedFrom)
        assertTrue(evilRedirect?.cleanedUrl?.startsWith("https://www.google.com/url") == true)

        val plain = UrlSanitizerEngine.sanitizeText("Hello world, no links here.")
        assertFalse(plain.anyChanged)
        assertTrue(plain.entries.isEmpty())
    }
}
