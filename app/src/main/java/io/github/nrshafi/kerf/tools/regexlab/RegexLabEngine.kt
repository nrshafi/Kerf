package io.github.nrshafi.kerf.tools.regexlab

import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

object RegexLabEngine {
    val PRESETS = listOf(
        RegexPreset(
            label = "Email",
            pattern = "([A-Za-z0-9._%+-]+)@([A-Za-z0-9.-]+\\.[A-Za-z]{2,})",
            sampleText = "Reach alice@example.org or support+kerf@foss.dev today.",
        ),
        RegexPreset(
            label = "URL",
            pattern = "https?://([^\\s/]+)(/[^\\s]*)?",
            sampleText = "Docs: https://example.org/docs/v1 and http://localhost:8080/health",
        ),
        RegexPreset(
            label = "IPv4",
            pattern = "\\b((?:25[0-5]|2[0-4]\\d|1?\\d?\\d)(?:\\.(?:25[0-5]|2[0-4]\\d|1?\\d?\\d)){3})\\b",
            sampleText = "Gateway 192.168.1.1, loopback 127.0.0.1, invalid 999.1.1.1",
        ),
        RegexPreset(
            label = "ISO Date",
            pattern = "\\b(\\d{4})-(\\d{2})-(\\d{2})\\b",
            sampleText = "Builds shipped on 2026-12-29 and 2026-12-30.",
        ),
        RegexPreset(
            label = "Hex Color",
            pattern = "#([0-9A-Fa-f]{6}|[0-9A-Fa-f]{3})\\b",
            sampleText = "Surface #101316, OLED #000, accent #7BDFF2.",
        ),
        RegexPreset(
            label = "SemVer",
            pattern = "\\b(\\d+)\\.(\\d+)\\.(\\d+)(?:-([0-9A-Za-z.-]+))?\\b",
            sampleText = "Upgrading 0.8.0-dogfood.1 -> 0.9.0",
        ),
    )

    fun evaluate(
        pattern: String,
        input: String,
        flags: RegexFlags = RegexFlags(),
        replacement: String? = null,
        maxMatches: Int = 500,
    ): RegexEvalResult {
        if (pattern.isEmpty()) {
            return RegexEvalResult(
                isValid = true,
                errorMessage = null,
                errorIndex = null,
                matches = emptyList(),
                truncatedAtLimit = false,
                replacedPreview = if (replacement != null) input else null,
                replaceError = null,
            )
        }

        var bitmask = 0
        if (flags.ignoreCase) bitmask = bitmask or Pattern.CASE_INSENSITIVE
        if (flags.multiline) bitmask = bitmask or Pattern.MULTILINE
        if (flags.dotMatchesAll) bitmask = bitmask or Pattern.DOTALL

        val compiled = try {
            Pattern.compile(pattern, bitmask)
        } catch (ex: PatternSyntaxException) {
            return RegexEvalResult(
                isValid = false,
                errorMessage = ex.description ?: ex.message ?: "Invalid regex pattern",
                errorIndex = ex.index.takeIf { it >= 0 },
                matches = emptyList(),
                truncatedAtLimit = false,
                replacedPreview = null,
                replaceError = null,
            )
        }

        val matcher = compiled.matcher(input)
        val matches = mutableListOf<RegexMatchItem>()
        var truncated = false
        var searchFrom = 0
        var matchIndex = 0
        val groupCount = matcher.groupCount()

        while (searchFrom <= input.length) {
            val found = matcher.find(searchFrom)
            if (!found) break
            if (matches.size >= maxMatches) {
                truncated = true
                break
            }
            val start = matcher.start()
            val end = matcher.end()
            val groups = ArrayList<RegexGroupMatch>(groupCount)
            for (g in 1..groupCount) {
                groups.add(
                    RegexGroupMatch(
                        groupIndex = g,
                        value = matcher.group(g),
                        start = matcher.start(g),
                        end = matcher.end(g),
                    ),
                )
            }
            matches.add(
                RegexMatchItem(
                    matchIndex = ++matchIndex,
                    value = matcher.group(),
                    start = start,
                    end = end,
                    groups = groups,
                ),
            )
            searchFrom = if (start == end) end + 1 else end
        }

        var replacedPreview: String? = null
        var replaceError: String? = null
        if (replacement != null) {
            try {
                replacedPreview = compiled.matcher(input).replaceAll(replacement)
            } catch (ex: IllegalArgumentException) {
                replaceError = ex.message ?: "Invalid replacement expression"
            } catch (ex: IndexOutOfBoundsException) {
                replaceError = ex.message ?: "Replacement references missing capture group"
            }
        }

        return RegexEvalResult(
            isValid = true,
            errorMessage = null,
            errorIndex = null,
            matches = matches,
            truncatedAtLimit = truncated,
            replacedPreview = replacedPreview,
            replaceError = replaceError,
        )
    }
}
