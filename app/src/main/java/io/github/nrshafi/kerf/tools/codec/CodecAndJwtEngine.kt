package io.github.nrshafi.kerf.tools.codec

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

object CodecAndJwtEngine {
    private val prettyJson = Json {
        prettyPrint = true
        prettyPrintIndent = "  "
    }
    private val compactJson = Json { prettyPrint = false }
    private val HEX_LOWER = "0123456789abcdef".toCharArray()
    private val HEX_UPPER = "0123456789ABCDEF".toCharArray()

    fun encodeBase64(input: String, urlSafe: Boolean, noPadding: Boolean): String {
        val bytes = input.toByteArray(StandardCharsets.UTF_8)
        var encoder = if (urlSafe) Base64.getUrlEncoder() else Base64.getEncoder()
        if (noPadding) encoder = encoder.withoutPadding()
        return encoder.encodeToString(bytes)
    }

    fun decodeBase64(input: String, urlSafe: Boolean): Result<String> {
        val cleaned = input.filterNot { it.isWhitespace() }
        if (cleaned.isEmpty()) return Result.success("")
        return try {
            val padded = if (cleaned.length % 4 == 0) {
                cleaned
            } else {
                cleaned + "=".repeat(4 - (cleaned.length % 4))
            }
            val decoder = if (urlSafe) Base64.getUrlDecoder() else Base64.getDecoder()
            val bytes = decoder.decode(padded)
            Result.success(String(bytes, StandardCharsets.UTF_8))
        } catch (ex: IllegalArgumentException) {
            Result.failure(IllegalArgumentException(ex.message ?: "Invalid Base64 input"))
        }
    }

    fun encodeUrl(input: String, usePlusForSpace: Boolean): String {
        val bytes = input.toByteArray(StandardCharsets.UTF_8)
        val out = StringBuilder(bytes.size * 2)
        for (raw in bytes) {
            val b = raw.toInt() and 0xFF
            val ch = b.toChar()
            val isUnreserved = (ch in 'A'..'Z') || (ch in 'a'..'z') || (ch in '0'..'9') ||
                ch == '-' || ch == '_' || ch == '.' || ch == '~'
            when {
                isUnreserved -> out.append(ch)
                ch == ' ' && usePlusForSpace -> out.append('+')
                else -> {
                    out.append('%')
                    out.append(HEX_UPPER[b ushr 4])
                    out.append(HEX_UPPER[b and 0x0F])
                }
            }
        }
        return out.toString()
    }

    fun decodeUrl(input: String): Result<String> {
        val out = ByteArrayOutputStream(input.length)
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            when {
                ch == '+' -> out.write(' '.code)
                ch == '%' -> {
                    if (i + 2 >= input.length) {
                        return Result.failure(IllegalArgumentException("Incomplete percent escape at index $i"))
                    }
                    val hi = hexDigit(input[i + 1])
                    val lo = hexDigit(input[i + 2])
                    if (hi < 0 || lo < 0) {
                        return Result.failure(IllegalArgumentException("Invalid percent escape '${input.substring(i, i + 3)}'"))
                    }
                    out.write((hi shl 4) or lo)
                    i += 2
                }
                else -> {
                    val encoded = ch.toString().toByteArray(StandardCharsets.UTF_8)
                    out.write(encoded)
                }
            }
            i++
        }
        return Result.success(String(out.toByteArray(), StandardCharsets.UTF_8))
    }

    fun encodeHex(input: String, spacedUppercase: Boolean): String {
        val bytes = input.toByteArray(StandardCharsets.UTF_8)
        val table = if (spacedUppercase) HEX_UPPER else HEX_LOWER
        val out = StringBuilder(bytes.size * if (spacedUppercase) 3 else 2)
        for (i in bytes.indices) {
            if (spacedUppercase && i > 0) out.append(' ')
            val v = bytes[i].toInt() and 0xFF
            out.append(table[v ushr 4])
            out.append(table[v and 0x0F])
        }
        return out.toString()
    }

    fun decodeHex(input: String): Result<String> {
        val cleaned = input.filterNot { it.isWhitespace() || it == ':' || it == '-' }.lowercase(Locale.ROOT)
        if (cleaned.isEmpty()) return Result.success("")
        if (cleaned.length % 2 != 0) {
            return Result.failure(IllegalArgumentException("Hex input must have an even number of digits"))
        }
        val bytes = ByteArray(cleaned.length / 2)
        for (i in bytes.indices) {
            val hi = hexDigit(cleaned[i * 2])
            val lo = hexDigit(cleaned[i * 2 + 1])
            if (hi < 0 || lo < 0) {
                return Result.failure(IllegalArgumentException("Invalid hex digit near position ${i * 2}"))
            }
            bytes[i] = ((hi shl 4) or lo).toByte()
        }
        return Result.success(String(bytes, StandardCharsets.UTF_8))
    }

    fun inspectJwt(rawToken: String, nowMillis: Long = System.currentTimeMillis()): JwtInspection {
        val cleaned = rawToken.trim().removePrefix("Bearer ").removePrefix("bearer ").trim()
        if (cleaned.isEmpty()) return JwtInspection(errorMessage = "Paste a JWT token")
        val parts = cleaned.split('.')
        if (parts.size != 3) {
            return JwtInspection(errorMessage = "Expected 3 dot-separated JWT segments (header.payload.signature)")
        }
        val headerStr = decodeBase64(parts[0], urlSafe = true).getOrElse {
            return JwtInspection(errorMessage = "Invalid JWT header encoding: ${it.message}")
        }
        val payloadStr = decodeBase64(parts[1], urlSafe = true).getOrElse {
            return JwtInspection(errorMessage = "Invalid JWT payload encoding: ${it.message}")
        }

        val headerObj = try {
            compactJson.parseToJsonElement(headerStr) as? JsonObject
        } catch (_: Exception) {
            return JwtInspection(errorMessage = "JWT header is not valid JSON")
        } ?: return JwtInspection(errorMessage = "JWT header must be a JSON object")

        val payloadObj = try {
            compactJson.parseToJsonElement(payloadStr) as? JsonObject
        } catch (_: Exception) {
            return JwtInspection(errorMessage = "JWT payload is not valid JSON")
        } ?: return JwtInspection(errorMessage = "JWT payload must be a JSON object")

        val alg = headerObj["alg"]?.jsonPrimitive?.content
        val iatMs = payloadObj["iat"]?.jsonPrimitive?.longOrNull?.let { it * 1_000L }
        val nbfMs = payloadObj["nbf"]?.jsonPrimitive?.longOrNull?.let { it * 1_000L }
        val expMs = payloadObj["exp"]?.jsonPrimitive?.longOrNull?.let { it * 1_000L }
        val expired = expMs?.let { nowMillis >= it }

        return JwtInspection(
            headerJson = prettyJson.encodeToString(JsonElement.serializer(), headerObj),
            payloadJson = prettyJson.encodeToString(JsonElement.serializer(), payloadObj),
            signatureBase64Url = parts[2],
            algorithm = alg,
            issuedAtMillis = iatMs,
            notBeforeMillis = nbfMs,
            expiresAtMillis = expMs,
            isExpired = expired,
        )
    }

    private fun hexDigit(ch: Char): Int = when (ch) {
        in '0'..'9' -> ch - '0'
        in 'a'..'f' -> ch - 'a' + 10
        in 'A'..'F' -> ch - 'A' + 10
        else -> -1
    }
}
