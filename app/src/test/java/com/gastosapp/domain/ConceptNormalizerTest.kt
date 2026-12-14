package com.gastosapp.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConceptNormalizerTest {

    @Test
    fun `unifies Spanish plurals, diminutives, and accents`() {
        val base = ConceptNormalizer.canonicalGroupKey("Milanesa")
        assertEquals(base, ConceptNormalizer.canonicalGroupKey("milanesas"))
        assertEquals(base, ConceptNormalizer.canonicalGroupKey("milanesita"))
        assertEquals(base, ConceptNormalizer.canonicalGroupKey("Milanesitas"))

        assertEquals(
            ConceptNormalizer.canonicalGroupKey("Café"),
            ConceptNormalizer.canonicalGroupKey("cafecito")
        )
    }

    @Test
    fun `detects typos via Damerau-Levenshtein and ranks by match and frequency`() {
        val history = listOf(
            ConceptUsage("Milanesa", 12),
            ConceptUsage("Supermercado", 8),
            ConceptUsage("Medialunas", 3),
            ConceptUsage("Nafta", 5),
        )

        assertTrue(ConceptNormalizer.isNearMatch("mialnesa", "Milanesa"))

        val suggestions = ConceptNormalizer.suggestConcepts("mialnesa", history)
        assertEquals("Milanesa", suggestions.first().concept)
        assertTrue(suggestions.first().isExactOrVariantMatch)
    }

    @Test
    fun `empty query returns most frequent concepts first`() {
        val history = listOf(
            ConceptUsage("Nafta", 2),
            ConceptUsage("Café", 15),
            ConceptUsage("Verdulería", 7),
        )
        val suggestions = ConceptNormalizer.suggestConcepts("", history)
        assertEquals(listOf("Café", "Verdulería", "Nafta"), suggestions.map { it.concept })
    }
}
