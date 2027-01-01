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
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=42s&si=abc123&feature=share&pp=xyz&is=def456#t=10",
        )
        assertNotNull(yt)
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=42s#t=10", yt?.cleanedUrl)
        assertEquals(listOf("si", "feature", "pp", "is"), yt?.removedParams?.map { it.key })

        val enc = UrlSanitizerEngine.sanitizeSingleUrl(
            "https://example.org/search?q=hello%20world&utm_source=newsletter&utm_medium=email&fbclid=IwAR0&srsltid=AfmBO&page=2",
        )
        assertEquals("https://example.org/search?q=hello%20world&page=2", enc?.cleanedUrl)
        assertEquals(listOf("utm_source", "utm_medium", "fbclid", "srsltid"), enc?.removedParams?.map { it.key })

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
    fun stripsModernAndFutureRotatingXShareTokensWhileKeepingSearchAndIntentParams() {
        // Late-2026 X rotating 2-char token names (EC, WB, M5, 2N) + Oct 2026 a= + legacy t= and s=
        val xEc = UrlSanitizerEngine.sanitizeSingleUrl(
            "https://x.com/KennyTheCat5883/status/2129844649544265928?EC=KmDykfEKW87Z4OqFdjk&s=19",
        )
        assertEquals("https://x.com/KennyTheCat5883/status/2129844649544265928", xEc?.cleanedUrl)
        assertEquals(listOf("EC", "s"), xEc?.removedParams?.map { it.key })
        assertEquals("X / Twitter", xEc?.matchedRuleLabel)
        assertTrue(xEc?.removedParams?.first()?.reason?.contains("Rotating share token") == true)

        val xWb = UrlSanitizerEngine.sanitizeSingleUrl(
            "https://x.com/airaniiofifteen/status/2137769856426770593?WB=kC7AWfDqYzqon5wS8WY&s=20",
        )
        assertEquals("https://x.com/airaniiofifteen/status/2137769856426770593", xWb?.cleanedUrl)

        val xA = UrlSanitizerEngine.sanitizeSingleUrl(
            "https://x.com/handle/status/1234567890123456789?a=QzX4n-Rt7_KpLm2Vb9w&s=46",
        )
        assertEquals("https://x.com/handle/status/1234567890123456789", xA?.cleanedUrl)

        // Unknown future token name on post/profile path is stripped by allowlist
        val xFuture = UrlSanitizerEngine.sanitizeSingleUrl(
            "https://twitter.com/someuser/status/999?future_tok=xyz&lang=en",
        )
        assertEquals("https://twitter.com/someuser/status/999?lang=en", xFuture?.cleanedUrl)
        assertEquals(listOf("future_tok"), xFuture?.removedParams?.map { it.key })

        // Functional /search and /intent/tweet params stay intact
        val xSearch = UrlSanitizerEngine.sanitizeSingleUrl(
            "https://x.com/search?q=android&src=typed_query&f=live&utm_source=x",
        )
        assertEquals("https://x.com/search?q=android&src=typed_query&f=live", xSearch?.cleanedUrl)

        val xIntent = UrlSanitizerEngine.sanitizeSingleUrl(
            "https://x.com/intent/tweet?text=hello&url=https%3A%2F%2Fexample.com&s=20",
        )
        assertEquals("https://x.com/intent/tweet?text=hello&url=https%3A%2F%2Fexample.com", xIntent?.cleanedUrl)
    }

    @Test
    fun stripsModernAndFutureRotatingInstagramAndThreadsTokens() {
        val igStkn = UrlSanitizerEngine.sanitizeSingleUrl(
            "https://www.instagram.com/p/DAbCdEfGhIj/?stkn=YWFka240aDVmMXBj",
        )
        assertEquals("https://www.instagram.com/p/DAbCdEfGhIj/", igStkn?.cleanedUrl)
        assertEquals("Instagram", igStkn?.matchedRuleLabel)

        val igSrtk = UrlSanitizerEngine.sanitizeSingleUrl(
            "https://www.instagram.com/reel/DeOPRnZhCDj/?srtk=MWQxZkFiQ2QxMjM0&utm_source=ig_web_copy_link",
        )
        assertEquals("https://www.instagram.com/reel/DeOPRnZhCDj/", igSrtk?.cleanedUrl)
        assertEquals(listOf("srtk", "utm_source"), igSrtk?.removedParams?.map { it.key })

        // Brand-new unseen rotating 4-letter share token on Reel/Post/Profile
        val igNewRotating = UrlSanitizerEngine.sanitizeSingleUrl(
            "https://www.instagram.com/reel/XYZ987/?qzmp=AbCdEfGhIjKlMnOp",
        )
        assertEquals("https://www.instagram.com/reel/XYZ987/", igNewRotating?.cleanedUrl)
        assertEquals(listOf("qzmp"), igNewRotating?.removedParams?.map { it.key })
        assertTrue(igNewRotating?.removedParams?.first()?.reason?.contains("Rotating share token") == true)

        val igProfile = UrlSanitizerEngine.sanitizeSingleUrl(
            "https://www.instagram.com/somecreator/?igsi=MTIzNDU2Nzg5MDEy",
        )
        assertEquals("https://www.instagram.com/somecreator/", igProfile?.cleanedUrl)

        val igUnknownProfileParam = UrlSanitizerEngine.sanitizeSingleUrl(
            "https://www.instagram.com/somecreator/?img_index=2&new_share_tag=abc",
        )
        assertEquals("https://www.instagram.com/somecreator/?img_index=2", igUnknownProfileParam?.cleanedUrl)

        val threads = UrlSanitizerEngine.sanitizeSingleUrl(
            "https://www.threads.com/@user/post/C999/?xmt=AQG123&slof=1&igshid=abc",
        )
        assertEquals("https://www.threads.com/@user/post/C999/", threads?.cleanedUrl)
        assertEquals("Threads", threads?.matchedRuleLabel)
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

        val bsky = UrlSanitizerEngine.sanitizeSingleUrl(
            "https://go.bsky.app/redirect?u=https%3A%2F%2Fx.com%2Fuser%2Fstatus%2F42%3FEC%3DAbCdEfGhIjKlMnOpQrS%26s%3D20",
        )
        assertEquals("https://x.com/user/status/42", bsky?.cleanedUrl)
        assertEquals("go.bsky.app", bsky?.unwrappedFrom)

        val redditMail = UrlSanitizerEngine.sanitizeSingleUrl(
            "https://click.redditmail.com/CL0/https:%2F%2Fwww.reddit.com%2Fr%2Fandroid%2Fcomments%2F1%2Ftitle%2F%3Futm_source%3Demail/1/abc",
        )
        assertEquals("https://www.reddit.com/r/android/comments/1/title/", redditMail?.cleanedUrl)
        assertEquals("click.redditmail.com", redditMail?.unwrappedFrom)

        val linkedin = UrlSanitizerEngine.sanitizeSingleUrl(
            "https://www.linkedin.com/safety/go/?url=https%3A%2F%2Fexample.com%2Fblog%3Futm_source%3Dli",
        )
        assertEquals("https://example.com/blog", linkedin?.cleanedUrl)

        val whatsapp = UrlSanitizerEngine.sanitizeSingleUrl(
            "https://l.wl.co/l?u=https%3A%2F%2Fexample.org%2Fnews%3Fgclid%3D99",
        )
        assertEquals("https://example.org/news", whatsapp?.cleanedUrl)
    }

    @Test
    fun cleansAmazonRefPathSuffixAndTrackingFragmentsWhileKeepingProductOptions() {
        val amazon = UrlSanitizerEngine.sanitizeSingleUrl(
            "https://www.amazon.com/dp/B09G9FPHY6/ref=sr_1_1?th=1&psc=1&tag=aff-20&qid=1700000&pd_rd_w=abc&pf_rd_r=xyz",
        )
        assertNotNull(amazon)
        assertEquals("https://www.amazon.com/dp/B09G9FPHY6?th=1&psc=1", amazon?.cleanedUrl)
        assertEquals("/ref=sr_1_1", amazon?.strippedPathSuffix)
        assertTrue(amazon?.changed == true)

        val echobox = UrlSanitizerEngine.sanitizeSingleUrl(
            "https://example.com/story#Echobox=1700000000",
        )
        assertEquals("https://example.com/story", echobox?.cleanedUrl)
        assertEquals("#Echobox=1700000000", echobox?.strippedFragment)
    }

    @Test
    fun supportsBareSocialUrlsManualRemovalStripAllAndShortenerDetection() {
        val bare = UrlSanitizerEngine.sanitizeText(
            "Check x.com/user/status/123?EC=KmDykfEKW87Z4OqFdjk&s=19 now",
        )
        assertEquals(1, bare.entries.size)
        assertEquals("https://x.com/user/status/123", bare.primaryCleanedUrl)
        assertEquals("Check https://x.com/user/status/123 now", bare.cleanedFullText)

        val manual = UrlSanitizerEngine.sanitizeSingleUrl(
            "https://example.com/item?id=10&custom_ref=abc",
            options = UrlSanitizeOptions(manualRemoveKeys = setOf("custom_ref")),
        )
        assertEquals("https://example.com/item?id=10", manual?.cleanedUrl)
        assertEquals(listOf("id"), manual?.keptParams?.map { it.key })

        val stripAll = UrlSanitizerEngine.sanitizeSingleUrl(
            "https://example.com/item?id=10&foo=bar",
            options = UrlSanitizeOptions(stripAllParams = true),
        )
        assertEquals("https://example.com/item", stripAll?.cleanedUrl)
        assertTrue(stripAll?.keptParams?.isEmpty() == true)

        val shortener = UrlSanitizerEngine.sanitizeSingleUrl("https://t.co/AbCdEfGh")
        assertTrue(shortener?.isOpaqueShortener == true)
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

        // Scheme-prefixed non-http URL must not be picked up as bare social URL
        val nonHttp = UrlSanitizerEngine.sanitizeText("ftp://instagram.com/reel/abc")
        assertTrue(nonHttp.entries.isEmpty())

        val plain = UrlSanitizerEngine.sanitizeText("Hello world, no links here.")
        assertFalse(plain.anyChanged)
        assertTrue(plain.entries.isEmpty())
    }
}
