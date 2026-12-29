package io.github.nrshafi.kerf.tools.urlclean

import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Pure Kotlin offline URL tracking-parameter stripper and redirect-wrapper unwrapper.
 * Preserves exact percent-encoding of untouched query parameters and fragments (`#...`).
 * Zero Android dependencies.
 */
object UrlSanitizerEngine {
    private const val MAX_UNWRAP_DEPTH = 3
    private const val MAX_VALUE_PREVIEW_CHARS = 32

    private val URL_REGEX = Regex("""https?://[^\s<>"]+""")

    private val UNIVERSAL_PREFIXES = listOf(
        "utm_",
        "mtm_",
        "pk_",
        "hsa_",
        "mc_",
        "fb_action_",
        "_ga",
        "ga_",
        "wicked",
        "vero_",
        "oly_",
        "itm_",
        "wt_",
    )

    private val UNIVERSAL_EXACT = setOf(
        "fbclid", "gclid", "gclsrc", "gbraid", "wbraid", "dclid", "msclkid",
        "twclid", "ttclid", "li_fat_id", "epik", "igshid", "igsh", "si",
        "fb_ref", "fb_source", "_gl", "yclid", "mkt_tok", "icid", "cmpid",
        "ncid", "sr_share", "ref_src", "ref_url", "spm", "scid", "s_cid",
        "ck_subscriber_id", "rb_clickid", "ndclid", "share_id", "share_app_id",
        "sender_device", "is_from_webapp", "is_copy_url", "web_id",
        "guccounter", "guce_referrer", "guce_referrer_sig",
        "ved", "ei", "oq", "gs_lcrp", "sourceid", "aqs", "bih", "biw", "rlz",
        "sxsrf", "sca_esv", "uact", "iflsig", "sclient",
    )

    private val AMAZON_TRACKING_EXACT = setOf(
        "tag", "ref", "ref_", "qid", "sr", "sprefix", "crid", "dib", "dib_tag",
        "linkcode", "camp", "creative", "creativeasin", "ascsubtag",
        "hvadid", "hvdev", "hvlocphy", "hvnetw", "hvqmt", "hvrand", "hvtargid",
        "hydadcr", "mcid", "sbo", "social_share", "starsleft", "skiptwisterog",
    )

    private val AMAZON_TRACKING_PREFIXES = listOf("pf_rd_", "pd_rd_")

    private val AMAZON_REF_PATH_REGEX = Regex("""/ref=[^/?#]*""")

    private val YOUTUBE_TRACKING = setOf("si", "feature", "pp", "kw", "ab_channel")
    private val X_TWITTER_TRACKING = setOf("s", "t", "cxt", "cn")
    private val REDDIT_TRACKING = setOf("share_id", "rdt", "ref", "ref_source")
    private val SPOTIFY_TRACKING = setOf("si", "nd", "dlsi", "context", "sp_cid", "pt")
    private val INSTAGRAM_TRACKING = setOf("igsh", "igshid", "s")
    private val SHOP_SOCIAL_TRACKING = setOf(
        "pvid", "algo_pvid", "algo_exp_id", "aff_fcid", "aff_fsk", "aff_platform",
        "sk", "aff_trace_key", "terminal_id", "afsmartredirect",
        "_r", "_t", "_d", "sec_uid", "u_code", "checksum", "tt_from",
    )

    private data class ParsedUrl(
        val scheme: String,
        val authority: String,
        val hostLower: String,
        val path: String,
        val rawQuery: String?,
        val fragment: String?,
    ) {
        fun rebuild(pathOverride: String = path, queryOverride: String? = rawQuery): String = buildString {
            append(scheme)
            append("://")
            append(authority)
            append(pathOverride)
            if (!queryOverride.isNullOrEmpty()) {
                append('?')
                append(queryOverride)
            }
            if (fragment != null) {
                append('#')
                append(fragment)
            }
        }
    }

    fun sanitizeText(input: String): UrlSanitizeResult {
        if (input.isBlank()) {
            return UrlSanitizeResult(
                originalInput = input,
                cleanedFullText = input,
                entries = emptyList(),
            )
        }

        val entries = mutableListOf<CleanedUrlEntry>()
        val builder = StringBuilder(input.length)
        var cursor = 0

        for (match in URL_REGEX.findAll(input)) {
            val matchStart = match.range.first
            val rawCandidate = match.value
            val trimmedUrl = trimTrailingPunctuation(rawCandidate)
            val matchEndTrimmed = matchStart + trimmedUrl.length

            builder.append(input, cursor, matchStart)
            val entry = sanitizeSingleUrl(trimmedUrl)
            if (entry != null) {
                entries.add(entry)
                builder.append(entry.cleanedUrl)
            } else {
                builder.append(trimmedUrl)
            }
            cursor = matchEndTrimmed
        }
        if (cursor < input.length) {
            builder.append(input, cursor, input.length)
        }

        return UrlSanitizeResult(
            originalInput = input,
            cleanedFullText = builder.toString(),
            entries = entries,
        )
    }

    fun sanitizeSingleUrl(rawUrl: String): CleanedUrlEntry? {
        val initialParsed = parseHttpUrl(rawUrl) ?: return null
        var currentUrl = rawUrl
        var currentParsed = initialParsed
        var unwrappedFrom: String? = null

        var depth = 0
        while (depth < MAX_UNWRAP_DEPTH) {
            val target = extractRedirectTarget(currentParsed) ?: break
            val targetParsed = parseHttpUrl(target) ?: break
            if (unwrappedFrom == null) {
                unwrappedFrom = currentParsed.hostLower
            }
            currentUrl = target
            currentParsed = targetParsed
            depth++
        }

        val removed = mutableListOf<RemovedQueryParam>()
        var cleanPath = currentParsed.path
        var strippedPathSuffix: String? = null

        if (isAmazonHost(currentParsed.hostLower)) {
            val refMatch = AMAZON_REF_PATH_REGEX.find(cleanPath)
            if (refMatch != null) {
                strippedPathSuffix = refMatch.value
                val replaced = cleanPath.replaceRange(refMatch.range, "")
                cleanPath = replaced.ifEmpty { "/" }
            }
        }

        val cleanedQuery = filterQueryParams(currentParsed.rawQuery, currentParsed.hostLower, removed)
        val cleanedUrl = currentParsed.rebuild(pathOverride = cleanPath, queryOverride = cleanedQuery)
        if (cleanedUrl == currentUrl && unwrappedFrom == null && strippedPathSuffix == null && removed.isEmpty()) {
            return CleanedUrlEntry(
                originalUrl = rawUrl,
                cleanedUrl = rawUrl,
                unwrappedFrom = null,
                removedParams = emptyList(),
                strippedPathSuffix = null,
            )
        }
        return CleanedUrlEntry(
            originalUrl = rawUrl,
            cleanedUrl = cleanedUrl,
            unwrappedFrom = unwrappedFrom,
            removedParams = removed,
            strippedPathSuffix = strippedPathSuffix,
        )
    }

    private fun extractRedirectTarget(parsed: ParsedUrl): String? {
        val rawQuery = parsed.rawQuery ?: return null
        val host = parsed.hostLower
        val path = parsed.path.lowercase(Locale.US)
        val candidateKey: List<String> = when {
            (host == "l.facebook.com" || host == "lm.facebook.com" || host == "m.facebook.com") &&
                path.startsWith("/l.php") -> listOf("u")
            host == "l.instagram.com" -> listOf("u")
            (host == "google.com" || host == "www.google.com") && path == "/url" -> listOf("q", "url")
            host == "out.reddit.com" -> listOf("url")
            (host == "youtube.com" || host == "www.youtube.com") && path == "/redirect" -> listOf("q")
            host.endsWith("safelinks.protection.outlook.com") -> listOf("url")
            else -> return null
        }

        val pairs = splitQueryPairs(rawQuery)
        for (pair in pairs) {
            val eqIdx = pair.indexOf('=')
            if (eqIdx <= 0) continue
            val key = pair.substring(0, eqIdx).lowercase(Locale.US)
            if (key in candidateKey) {
                val rawValue = pair.substring(eqIdx + 1)
                val decoded = safeUrlDecode(rawValue) ?: continue
                if (decoded.startsWith("http://", ignoreCase = true) ||
                    decoded.startsWith("https://", ignoreCase = true)
                ) {
                    return decoded
                }
            }
        }
        return null
    }

    private fun filterQueryParams(
        rawQuery: String?,
        hostLower: String,
        removedOut: MutableList<RemovedQueryParam>,
    ): String? {
        if (rawQuery.isNullOrEmpty()) return rawQuery
        val kept = mutableListOf<String>()
        for (pair in splitQueryPairs(rawQuery)) {
            if (pair.isEmpty()) continue
            val eqIdx = pair.indexOf('=')
            val rawKey = if (eqIdx >= 0) pair.substring(0, eqIdx) else pair
            val rawVal = if (eqIdx >= 0) pair.substring(eqIdx + 1) else ""
            val keyDecoded = (safeUrlDecode(rawKey) ?: rawKey).lowercase(Locale.US)

            if (shouldStripParam(keyDecoded, hostLower)) {
                removedOut.add(
                    RemovedQueryParam(
                        key = rawKey,
                        valuePreview = rawVal.take(MAX_VALUE_PREVIEW_CHARS),
                    ),
                )
            } else {
                kept.add(pair)
            }
        }
        return if (kept.isEmpty()) null else kept.joinToString("&")
    }

    private fun shouldStripParam(keyLower: String, hostLower: String): Boolean {
        if (isUniversalTracker(keyLower)) return true
        return when {
            isYouTubeHost(hostLower) -> keyLower in YOUTUBE_TRACKING
            isXOrTwitterHost(hostLower) -> keyLower in X_TWITTER_TRACKING
            isAmazonHost(hostLower) -> keyLower in AMAZON_TRACKING_EXACT ||
                AMAZON_TRACKING_PREFIXES.any { keyLower.startsWith(it) }
            isRedditHost(hostLower) -> keyLower in REDDIT_TRACKING
            hostLower == "open.spotify.com" -> keyLower in SPOTIFY_TRACKING
            isInstagramHost(hostLower) -> keyLower in INSTAGRAM_TRACKING
            isShopOrSocialHost(hostLower) -> keyLower in SHOP_SOCIAL_TRACKING
            else -> false
        }
    }

    private fun isUniversalTracker(keyLower: String): Boolean {
        if (keyLower in UNIVERSAL_EXACT) return true
        return UNIVERSAL_PREFIXES.any { keyLower.startsWith(it) }
    }

    private fun isYouTubeHost(host: String): Boolean =
        host == "youtube.com" || host.endsWith(".youtube.com") || host == "youtu.be"

    private fun isXOrTwitterHost(host: String): Boolean =
        host == "x.com" || host.endsWith(".x.com") || host == "twitter.com" || host.endsWith(".twitter.com")

    private fun isAmazonHost(host: String): Boolean {
        val parts = host.split('.')
        return parts.any { it == "amazon" || it == "amzn" }
    }

    private fun isRedditHost(host: String): Boolean =
        host == "reddit.com" || host.endsWith(".reddit.com")

    private fun isInstagramHost(host: String): Boolean =
        host == "instagram.com" || host.endsWith(".instagram.com")

    private fun isShopOrSocialHost(host: String): Boolean =
        host.contains("aliexpress.") ||
            host.contains("daraz.") ||
            host.contains("shopee.") ||
            host == "tiktok.com" ||
            host.endsWith(".tiktok.com")

    private fun splitQueryPairs(rawQuery: String): List<String> = rawQuery.split('&')

    private fun parseHttpUrl(rawUrl: String): ParsedUrl? {
        val schemeSep = rawUrl.indexOf("://")
        if (schemeSep <= 0) return null
        val scheme = rawUrl.substring(0, schemeSep).lowercase(Locale.US)
        if (scheme != "http" && scheme != "https") return null

        val afterScheme = rawUrl.substring(schemeSep + 3)
        if (afterScheme.isEmpty()) return null

        val hashIdx = afterScheme.indexOf('#')
        val beforeHash = if (hashIdx >= 0) afterScheme.substring(0, hashIdx) else afterScheme
        val fragment = if (hashIdx >= 0) afterScheme.substring(hashIdx + 1) else null

        val queryIdx = beforeHash.indexOf('?')
        val beforeQuery = if (queryIdx >= 0) beforeHash.substring(0, queryIdx) else beforeHash
        val rawQuery = if (queryIdx >= 0) beforeHash.substring(queryIdx + 1) else null

        val slashIdx = beforeQuery.indexOf('/')
        val authority = if (slashIdx >= 0) beforeQuery.substring(0, slashIdx) else beforeQuery
        val path = if (slashIdx >= 0) beforeQuery.substring(slashIdx) else ""
        if (authority.isBlank() || authority.any { it.isWhitespace() }) return null

        val hostPort = authority.substringAfterLast('@')
        val hostLower = if (hostPort.startsWith("[")) {
            hostPort.substringBefore(']').lowercase(Locale.US) + "]"
        } else {
            hostPort.substringBefore(':').lowercase(Locale.US)
        }
        if (hostLower.isBlank()) return null

        return ParsedUrl(
            scheme = scheme,
            authority = authority,
            hostLower = hostLower,
            path = path,
            rawQuery = rawQuery,
            fragment = fragment,
        )
    }

    private fun trimTrailingPunctuation(candidate: String): String {
        var end = candidate.length
        while (end > 0) {
            val ch = candidate[end - 1]
            val shouldTrim = when (ch) {
                '.', ',', ';', ':', '!', '?' -> true
                ')' -> countChar(candidate, end, '(') < countChar(candidate, end, ')')
                ']' -> countChar(candidate, end, '[') < countChar(candidate, end, ']')
                '}' -> countChar(candidate, end, '{') < countChar(candidate, end, '}')
                else -> false
            }
            if (!shouldTrim) break
            end--
        }
        return candidate.substring(0, end)
    }

    private fun countChar(text: String, endExclusive: Int, target: Char): Int {
        var count = 0
        for (i in 0 until endExclusive) {
            if (text[i] == target) count++
        }
        return count
    }

    private fun safeUrlDecode(value: String): String? {
        return try {
            URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8.name())
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}
