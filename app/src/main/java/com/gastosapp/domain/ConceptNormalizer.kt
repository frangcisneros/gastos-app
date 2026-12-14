package com.gastosapp.domain

import java.text.Normalizer
import java.util.Locale
import kotlin.math.min

data class ConceptUsage(
    val concept: String,
    val count: Int,
)

data class ConceptSuggestion(
    val concept: String,
    val count: Int,
    val isExactOrVariantMatch: Boolean,
)

/**
 * Offline Spanish normalization and fuzzy matching for transaction concepts/tags
 * (e.g., unifying "milanesas", "milanesita", "mialnesa" -> "Milanesa").
 */
object ConceptNormalizer {

    private val whitespaceRegex = Regex("""\s+""")
    private val diacriticsRegex = Regex("""\p{Mn}+""")

    fun cleanDisplay(input: String): String {
        return input.trim().replace(whitespaceRegex, " ")
    }

    fun normalizeKey(input: String): String {
        val cleaned = cleanDisplay(input).lowercase(Locale.ROOT)
        val decomposed = Normalizer.normalize(cleaned, Normalizer.Form.NFD)
        return diacriticsRegex.replace(decomposed, "")
    }

    /**
     * Produces a light Spanish root form to collapse plurals and common diminutives.
     */
    fun spanishStem(input: String): String = canonicalStem(input)

    /**
     * Refined stemmer that preserves the gender vowel of diminutives ("milanesita" -> "milanesa",
     * "cafecito" -> "cafe", "medialunitas" -> "medialuna").
     */
    fun canonicalStem(input: String): String {
        val normalized = normalizeKey(input)
        if (normalized.isEmpty()) return ""
        return normalized
            .split(" ")
            .filter { it.isNotEmpty() }
            .joinToString(" ") { stemWordPreservingVowel(it) }
    }

    private fun stemWordPreservingVowel(word: String): String {
        if (word.length <= 3) return word

        var w = when {
            word.endsWith("ces") && word.length > 5 -> word.dropLast(3) + "z"
            word.endsWith("es") && word.length > 5 && !word.endsWith("nes") -> word.dropLast(2)
            word.endsWith("s") && word.length > 4 -> word.dropLast(1)
            else -> word
        }

        w = when {
            w.endsWith("citos") -> w.dropLast(5)
            w.endsWith("citas") -> w.dropLast(5)
            w.endsWith("cito") && w.length >= 8 -> w.dropLast(4)
            w.endsWith("cita") && w.length >= 8 -> w.dropLast(4)
            w.endsWith("ito") && w.length >= 7 -> w.dropLast(3) + "o"
            w.endsWith("ita") && w.length >= 7 -> w.dropLast(3) + "a"
            else -> w
        }

        return w
    }

    /**
     * Optimal String Alignment / Damerau-Levenshtein distance (counts adjacent transpositions as cost 1).
     */
    fun damerauLevenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length

        val lenA = a.length
        val lenB = b.length
        val dp = Array(lenA + 1) { IntArray(lenB + 1) }

        for (i in 0..lenA) dp[i][0] = i
        for (j in 0..lenB) dp[0][j] = j

        for (i in 1..lenA) {
            for (j in 1..lenB) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var best = min(
                    min(dp[i - 1][j] + 1, dp[i][j - 1] + 1),
                    dp[i - 1][j - 1] + cost
                )
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    best = min(best, dp[i - 2][j - 2] + 1)
                }
                dp[i][j] = best
            }
        }
        return dp[lenA][lenB]
    }

    fun isNearMatch(query: String, candidate: String): Boolean {
        val normQ = normalizeKey(query)
        val normC = normalizeKey(candidate)
        if (normQ.isEmpty() || normC.isEmpty()) return false
        if (normC.contains(normQ) || normQ.contains(normC)) return true

        val stemQ = canonicalStem(query)
        val stemC = canonicalStem(candidate)
        if (stemQ == stemC || stemC.contains(stemQ) || stemQ.contains(stemC)) return true

        val maxLen = maxOf(stemQ.length, stemC.length)
        val maxAllowedDistance = when {
            maxLen <= 3 -> 0
            maxLen <= 5 -> 1
            else -> 2
        }
        return damerauLevenshtein(stemQ, stemC) <= maxAllowedDistance
    }

    /**
     * Groups distinct stored concepts by canonical stem for analytics so minor variants
     * ("Milanesas", "milanesa", "milanesita") roll up cleanly under the most frequent label.
     */
    fun canonicalGroupKey(input: String): String = canonicalStem(input)

    fun suggestConcepts(
        query: String,
        history: List<ConceptUsage>,
        limit: Int = 6,
    ): List<ConceptSuggestion> {
        val cleanedQuery = cleanDisplay(query)
        if (cleanedQuery.isEmpty()) {
            return history
                .sortedByDescending { it.count }
                .take(limit)
                .map { ConceptSuggestion(it.concept, it.count, isExactOrVariantMatch = false) }
        }

        val normQuery = normalizeKey(cleanedQuery)
        val stemQuery = canonicalStem(cleanedQuery)

        return history
            .mapNotNull { usage ->
                val normCand = normalizeKey(usage.concept)
                val stemCand = canonicalStem(usage.concept)
                val dist = damerauLevenshtein(stemQuery, stemCand)
                val maxDist = when {
                    maxOf(stemQuery.length, stemCand.length) <= 3 -> 0
                    maxOf(stemQuery.length, stemCand.length) <= 5 -> 1
                    else -> 2
                }

                val matchTier = when {
                    normCand == normQuery -> 0
                    stemCand == stemQuery -> 1
                    normCand.startsWith(normQuery) -> 2
                    normCand.contains(normQuery) -> 3
                    dist <= maxDist -> 4 + dist
                    else -> return@mapNotNull null
                }

                Triple(matchTier, -usage.count, usage)
            }
            .sortedWith(compareBy({ it.first }, { it.second }, { it.third.concept }))
            .take(limit)
            .map { (tier, _, usage) ->
                ConceptSuggestion(
                    concept = usage.concept,
                    count = usage.count,
                    isExactOrVariantMatch = tier <= 1 || tier >= 4,
                )
            }
    }
}
