package io.github.nrshafi.kerf.tools.urlclean

import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Pure Kotlin offline URL tracking-parameter stripper and redirect-wrapper unwrapper.
 * Preserves exact percent-encoding of untouched query parameters and non-tracking fragments (`#...`).
 * Zero Android dependencies.
 */
object UrlSanitizerEngine {
    private const val MAX_UNWRAP_DEPTH = 3
    private const val MAX_VALUE_PREVIEW_CHARS = 32

    private val URL_REGEX = Regex(
        """https?://[^\s<>"]+""",
    )

    private val BARE_SOCIAL_OR_WWW_REGEX = Regex(
        """(?:www\.[A-Za-z0-9-]+(?:\.[A-Za-z0-9-]+)+|(?:x|twitter|instagram|threads|tiktok|youtube|reddit|facebook|linkedin|spotify|bilibili)\.com|youtu\.be|instagr\.am|threads\.net|redd\.it|fxtwitter\.com|vxtwitter\.com|fixupx\.com|t\.co|vm\.tiktok\.com|vt\.tiktok\.com)/[^\s<>"]+""",
        RegexOption.IGNORE_CASE,
    )

    private data class ParsedUrl(
        val scheme: String,
        val authority: String,
        val hostLower: String,
        val path: String,
        val rawQuery: String?,
        val fragment: String?,
    ) {
        fun rebuild(
            pathOverride: String = path,
            queryOverride: String? = rawQuery,
            fragmentOverride: String? = fragment,
        ): String = buildString {
            append(scheme)
            append("://")
            append(authority)
            append(pathOverride)
            if (!queryOverride.isNullOrEmpty()) {
                append('?')
                append(queryOverride)
            }
            if (fragmentOverride != null) {
                append('#')
                append(fragmentOverride)
            }
        }
    }

    private data class MatchedUrl(
        val range: IntRange,
        val rawMatch: String,
        val parseCandidate: String,
    )

    fun sanitizeText(
        input: String,
        options: UrlSanitizeOptions = UrlSanitizeOptions(),
    ): UrlSanitizeResult {
        if (input.isBlank()) {
            return UrlSanitizeResult(
                originalInput = input,
                cleanedFullText = input,
                entries = emptyList(),
            )
        }

        val matches = findUrlMatches(input)
        val entries = mutableListOf<CleanedUrlEntry>()
        val builder = StringBuilder(input.length)
        var cursor = 0

        for (match in matches) {
            if (match.range.first < cursor) continue
            val matchStart = match.range.first
            val trimmedRaw = trimTrailingPunctuation(match.rawMatch)
            val matchEndTrimmed = matchStart + trimmedRaw.length
            val parseCandidate = if (trimmedRaw.startsWith("http://", ignoreCase = true) ||
                trimmedRaw.startsWith("https://", ignoreCase = true)
            ) {
                trimmedRaw
            } else {
                "https://$trimmedRaw"
            }

            builder.append(input, cursor, matchStart)
            val entry = sanitizeSingleUrl(parseCandidate, options)
            if (entry != null) {
                val normalizedEntry = if (parseCandidate != trimmedRaw) {
                    entry.copy(originalUrl = trimmedRaw)
                } else {
                    entry
                }
                entries.add(normalizedEntry)
                builder.append(normalizedEntry.cleanedUrl)
            } else {
                builder.append(trimmedRaw)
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

    fun sanitizeSingleUrl(
        rawUrl: String,
        options: UrlSanitizeOptions = UrlSanitizeOptions(),
    ): CleanedUrlEntry? {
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

        val domainRule = UrlSanitizerRules.DOMAIN_RULES.firstOrNull { rule ->
            rule.matchesHost(currentParsed.hostLower)
        }
        val removed = mutableListOf<RemovedQueryParam>()
        val kept = mutableListOf<KeptQueryParam>()
        var cleanPath = currentParsed.path
        var strippedPathSuffix: String? = null

        if (UrlSanitizerRules.isAmazonHost(currentParsed.hostLower)) {
            val refMatch = UrlSanitizerRules.AMAZON_REF_REGEX.find(cleanPath)
            if (refMatch != null) {
                strippedPathSuffix = refMatch.value
                val replaced = cleanPath.replaceRange(refMatch.range, "")
                cleanPath = replaced.ifEmpty { "/" }
            }
        }

        val cleanedQuery = filterQueryParams(
            rawQuery = currentParsed.rawQuery,
            pathLower = cleanPath.lowercase(Locale.US),
            domainRule = domainRule,
            options = options,
            removedOut = removed,
            keptOut = kept,
        )

        var cleanFragment = currentParsed.fragment
        var strippedFragment: String? = null
        if (cleanFragment != null && isTrackingFragment(cleanFragment)) {
            strippedFragment = "#$cleanFragment"
            cleanFragment = null
        }

        val cleanedUrl = currentParsed.rebuild(
            pathOverride = cleanPath,
            queryOverride = cleanedQuery,
            fragmentOverride = cleanFragment,
        )
        val isOpaqueShortener = currentParsed.hostLower in UrlSanitizerRules.REDIRECT_SHORTENER_ONLY_HOSTS
        val unchanged = cleanedUrl == currentUrl &&
            unwrappedFrom == null &&
            strippedPathSuffix == null &&
            strippedFragment == null &&
            removed.isEmpty()

        return CleanedUrlEntry(
            originalUrl = rawUrl,
            cleanedUrl = if (unchanged) rawUrl else cleanedUrl,
            unwrappedFrom = unwrappedFrom,
            removedParams = removed,
            keptParams = kept,
            strippedPathSuffix = strippedPathSuffix,
            strippedFragment = strippedFragment,
            matchedRuleLabel = domainRule?.label ?: if (removed.isNotEmpty() || strippedFragment != null) "General" else null,
            isOpaqueShortener = isOpaqueShortener,
        )
    }

    private fun findUrlMatches(input: String): List<MatchedUrl> {
        val httpMatches = URL_REGEX.findAll(input).map { match ->
            MatchedUrl(range = match.range, rawMatch = match.value, parseCandidate = match.value)
        }.toList()

        val bareMatches = BARE_SOCIAL_OR_WWW_REGEX.findAll(input).mapNotNull { match ->
            val overlapsHttp = httpMatches.any { existing ->
                match.range.first <= existing.range.last && match.range.last >= existing.range.first
            }
            if (overlapsHttp) {
                null
            } else {
                val start = match.range.first
                val hasValidLeftBoundary = start == 0 ||
                    input[start - 1].isWhitespace() ||
                    input[start - 1] in "([<\"'`"
                if (!hasValidLeftBoundary) {
                    null
                } else {
                    MatchedUrl(
                        range = match.range,
                        rawMatch = match.value,
                        parseCandidate = "https://${match.value}",
                    )
                }
            }
        }.toList()

        return (httpMatches + bareMatches).sortedBy { it.range.first }
    }

    private fun extractRedirectTarget(parsed: ParsedUrl): String? {
        val host = parsed.hostLower
        val pathLower = parsed.path.lowercase(Locale.US)
        val rule = UrlSanitizerRules.REDIRECT_RULES.firstOrNull { it.matches(host, pathLower) }
            ?: return null

        rule.pathExtractor?.let { extractor ->
            val rawExtracted = extractor(parsed.path)
            if (rawExtracted != null) {
                val decoded = safeUrlDecode(rawExtracted)
                if (decoded != null && isHttpUrlString(decoded)) {
                    return decoded
                }
            }
        }

        val rawQuery = parsed.rawQuery ?: return null
        if (rule.queryKeys.isEmpty()) return null
        val pairs = splitQueryPairs(rawQuery)
        for (pair in pairs) {
            val eqIdx = pair.indexOf('=')
            if (eqIdx <= 0) continue
            val key = pair.substring(0, eqIdx).lowercase(Locale.US)
            if (key in rule.queryKeys) {
                val rawValue = pair.substring(eqIdx + 1)
                val decoded = safeUrlDecode(rawValue) ?: continue
                if (isHttpUrlString(decoded)) {
                    return decoded
                }
            }
        }
        return null
    }

    private fun filterQueryParams(
        rawQuery: String?,
        pathLower: String,
        domainRule: DomainRule?,
        options: UrlSanitizeOptions,
        removedOut: MutableList<RemovedQueryParam>,
        keptOut: MutableList<KeptQueryParam>,
    ): String? {
        if (rawQuery.isNullOrEmpty()) return rawQuery
        val manualLower = options.manualRemoveKeys.mapTo(mutableSetOf()) { it.lowercase(Locale.US) }
        val allowlist = domainRule?.allowlistForPath?.invoke(pathLower)
        val kept = mutableListOf<String>()

        for (pair in splitQueryPairs(rawQuery)) {
            if (pair.isEmpty()) continue
            val eqIdx = pair.indexOf('=')
            val rawKey = if (eqIdx >= 0) pair.substring(0, eqIdx) else pair
            val rawVal = if (eqIdx >= 0) pair.substring(eqIdx + 1) else ""
            val keyDecoded = (safeUrlDecode(rawKey) ?: rawKey)
            val keyLower = keyDecoded.lowercase(Locale.US)
            val valueDecoded = safeUrlDecode(rawVal) ?: rawVal

            val reason = classifyRemoval(
                rawKey = keyDecoded,
                keyLower = keyLower,
                valueDecoded = valueDecoded,
                pathLower = pathLower,
                domainRule = domainRule,
                allowlist = allowlist,
                options = options,
                manualLower = manualLower,
            )
            if (reason != null) {
                val label = if (domainRule != null &&
                    reason != ParamMatchReason.MANUAL &&
                    reason != ParamMatchReason.STRIP_ALL &&
                    reason != ParamMatchReason.CAMPAIGN &&
                    reason != ParamMatchReason.CLICK_ID &&
                    reason != ParamMatchReason.EMAIL
                ) {
                    "${domainRule.label} · ${reason.label}"
                } else {
                    reason.label
                }
                removedOut.add(
                    RemovedQueryParam(
                        key = rawKey,
                        valuePreview = rawVal.take(MAX_VALUE_PREVIEW_CHARS),
                        reason = label,
                    ),
                )
            } else {
                kept.add(pair)
                keptOut.add(
                    KeptQueryParam(
                        key = rawKey,
                        valuePreview = rawVal.take(MAX_VALUE_PREVIEW_CHARS),
                    ),
                )
            }
        }
        return if (kept.isEmpty()) null else kept.joinToString("&")
    }

    private fun classifyRemoval(
        rawKey: String,
        keyLower: String,
        valueDecoded: String,
        pathLower: String,
        domainRule: DomainRule?,
        allowlist: Set<String>?,
        options: UrlSanitizeOptions,
        manualLower: Set<String>,
    ): ParamMatchReason? {
        if (options.stripAllParams) return ParamMatchReason.STRIP_ALL
        if (keyLower in manualLower) return ParamMatchReason.MANUAL

        domainRule?.stripExact?.get(keyLower)?.let { return it }
        domainRule?.stripPrefixes?.firstOrNull { (prefix, _) -> keyLower.startsWith(prefix) }?.let { return it.second }
        domainRule?.stripDynamic?.invoke(rawKey, keyLower, valueDecoded, pathLower)?.let { return it }

        UrlSanitizerRules.UNIVERSAL_EXACT[keyLower]?.let { return it }
        UrlSanitizerRules.UNIVERSAL_PREFIXES.firstOrNull { (prefix, _) -> keyLower.startsWith(prefix) }?.let { return it.second }

        if (allowlist != null && keyLower !in allowlist) {
            return ParamMatchReason.ALLOWLIST
        }
        return null
    }

    private fun isTrackingFragment(fragment: String): Boolean {
        val lower = fragment.lowercase(Locale.US)
        return UrlSanitizerRules.TRACKING_FRAGMENTS.any { lower.startsWith(it) }
    }

    private fun isHttpUrlString(value: String): Boolean =
        value.startsWith("http://", ignoreCase = true) ||
            value.startsWith("https://", ignoreCase = true)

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
                '.', ',', ';', ':', '!', '?', '`', '\'' -> true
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
