package com.github.vgirotto.prism.services

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** `devin list --format json` read through the catalog: parsing, fail-closed lookups and its cache. */
class DevinSessionCatalogTest {

    /** A real listing payload, verified live against the CLI. */
    private val liveListing =
        """[{"id":"luxurious-blizzard","short_id":"luxurious-blizzard","working_directory":"/p","working_directory_display":"./","last_activity_at":1798420288,"last_activity_ago":"just now","title":"Add Devin","state":null}]"""

    private val blizzard = DevinSessionRow("luxurious-blizzard", "Add Devin", "/p", 1798420288L)
    private val otter = DevinSessionRow("luxurious-otter", "Fix the parser", "/q", 1798420100L)

    /** Two sessions sharing the "luxurious" prefix, one of them older, for prefix and ambiguity cases. */
    private val twoListings = """
        [
          {"id":"luxurious-otter","working_directory":"/q","last_activity_at":1798420100,"title":"Fix the parser"},
          {"id":"luxurious-blizzard","working_directory":"/p","last_activity_at":1798420288,"title":"Add Devin"}
        ]
    """.trimIndent()

    private fun catalog(listOutput: () -> String?, now: () -> Long = { 0L }) =
        DevinSessionCatalog(null, listOutput = listOutput, ttlMs = 1_000, now = now)

    @Test
    fun `parse reads the live listing shape`() {
        assertEquals(listOf(blizzard), DevinSessionCatalog.parse(liveListing))
    }

    @Test
    fun `malformed json parses to null`() {
        assertNull(DevinSessionCatalog.parse("not json"))
        assertNull(DevinSessionCatalog.parse("[{\"id\":"))
    }

    @Test
    fun `an entry without an id is skipped`() {
        val json = """[{"title":"No id"},{"id":"kept","working_directory":"/p","last_activity_at":7}]"""
        assertEquals(listOf(DevinSessionRow("kept", "", "/p", 7L)), DevinSessionCatalog.parse(json))
    }

    @Test
    fun `sessions lists the parsed rows`() {
        assertEquals(listOf(otter, blizzard), catalog({ twoListings }).sessions())
    }

    @Test
    fun `a failed listing fails closed everywhere`() {
        var calls = 0
        val catalog = catalog({ calls++; null })
        assertNull(catalog.sessions())
        assertFalse(catalog.contains("luxurious-blizzard"))
        assertNull(catalog.titleOf("luxurious-blizzard"))
        assertNull(catalog.complete("luxurious"))
        // The failure is cached like any result: no respawn per caller within the ttl.
        assertNull(catalog.sessions())
        assertEquals(1, calls)
    }

    @Test
    fun `contains and titleOf answer for listed sessions only`() {
        val catalog = catalog({ twoListings })
        assertTrue(catalog.contains("luxurious-blizzard"))
        assertTrue(catalog.contains("luxurious-otter"))
        assertFalse(catalog.contains("bold"))
        assertEquals("Add Devin", catalog.titleOf("luxurious-blizzard"))
        assertNull(catalog.titleOf("nonexistent"))
    }

    @Test
    fun `complete resolves a full id or a unique prefix, and nothing ambiguous`() {
        val catalog = catalog({ twoListings })
        assertEquals(blizzard, catalog.complete("luxurious-blizzard"))
        assertEquals(blizzard, catalog.complete("luxurious-b"))
        assertNull(catalog.complete("luxurious")) // Names both sessions.
        assertNull(catalog.complete("nonexistent"))
    }

    @Test
    fun `results are cached within the ttl and re-listed after it`() {
        var calls = 0
        var now = 0L
        val catalog = DevinSessionCatalog(null, listOutput = { calls++; twoListings }, ttlMs = 1_000, now = { now })

        assertEquals(listOf(otter, blizzard), catalog.sessions())
        catalog.sessions()
        catalog.sessions()
        assertEquals(1, calls)

        now = 1_000 // Past the ttl: the next call pays for a fresh listing.
        assertEquals(listOf(otter, blizzard), catalog.sessions())
        assertEquals(2, calls)
    }
}