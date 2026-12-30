package io.github.nrshafi.kerf.tools.codec

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CodecAndJwtEngineTest {
    @Test
    fun roundTripsBase64StandardAndUrlSafe() {
        val sample = "Kerf offline + UTF-8: café"
        val std = CodecAndJwtEngine.encodeBase64(sample, urlSafe = false, noPadding = false)
        assertEquals(sample, CodecAndJwtEngine.decodeBase64(std, urlSafe = false).getOrThrow())

        val url = CodecAndJwtEngine.encodeBase64("a+b/c=", urlSafe = true, noPadding = true)
        assertFalse(url.contains('='))
        assertEquals("a+b/c=", CodecAndJwtEngine.decodeBase64(url, urlSafe = true).getOrThrow())

        assertTrue(CodecAndJwtEngine.decodeBase64("!!!not-base64!!!", urlSafe = false).isFailure)
    }

    @Test
    fun roundTripsUrlAndHexEncodingAndRejectsMalformedInput() {
        val text = "hello world & café!"
        val encodedPct = CodecAndJwtEngine.encodeUrl(text, usePlusForSpace = false)
        assertTrue(encodedPct.contains("%20"))
        assertEquals(text, CodecAndJwtEngine.decodeUrl(encodedPct).getOrThrow())

        val encodedPlus = CodecAndJwtEngine.encodeUrl("a b", usePlusForSpace = true)
        assertEquals("a+b", encodedPlus)
        assertEquals("a b", CodecAndJwtEngine.decodeUrl(encodedPlus).getOrThrow())
        assertTrue(CodecAndJwtEngine.decodeUrl("bad%ZZ").isFailure)

        val hex = CodecAndJwtEngine.encodeHex("Kerf", spacedUppercase = true)
        assertEquals("4B 65 72 66", hex)
        assertEquals("Kerf", CodecAndJwtEngine.decodeHex(hex).getOrThrow())
        assertTrue(CodecAndJwtEngine.decodeHex("abc").isFailure)
        assertTrue(CodecAndJwtEngine.decodeHex("zz").isFailure)
    }

    @Test
    fun inspectsJwtHeaderPayloadAndExpiryWithDeterministicClock() {
        val h = CodecAndJwtEngine.encodeBase64("{\"alg\":\"HS256\",\"typ\":\"JWT\"}", urlSafe = true, noPadding = true)
        val p = CodecAndJwtEngine.encodeBase64("{\"sub\":\"42\",\"iat\":1700000000,\"exp\":1700003600}", urlSafe = true, noPadding = true)
        val token = "Bearer $h.$p.fakesig"

        val active = CodecAndJwtEngine.inspectJwt(token, nowMillis = 1_700_000_500_000L)
        assertEquals("HS256", active.algorithm)
        assertEquals(false, active.isExpired)
        assertTrue(active.payloadJson.contains("\"sub\": \"42\""))

        val expired = CodecAndJwtEngine.inspectJwt(token, nowMillis = 1_700_003_600_000L)
        assertEquals(true, expired.isExpired)

        val bad = CodecAndJwtEngine.inspectJwt("only.two")
        assertNotNull(bad.errorMessage)
    }
}
