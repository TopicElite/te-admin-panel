package de.topicelite.admin_panel.services.update

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SemanticVersionTest {

    private fun v(text: String) = SemanticVersion.parse(text) ?: error("not a version: $text")

    @Test
    fun `parses tags with and without v and drops build metadata`() {
        assertEquals(SemanticVersion(1, 2, 3), v("v1.2.3"))
        assertEquals(SemanticVersion(1, 2, 3), v("1.2.3"))
        assertEquals(SemanticVersion(1, 2, 3), v("1.2.3+build.7"))
        assertEquals(SemanticVersion(1, 0, 0, listOf("rc", "1")), v("V1.0.0-rc.1"))
        assertEquals("0.1.0-SNAPSHOT", v("0.1.0-SNAPSHOT").toString())
    }

    @Test
    fun `rejects everything that is no version`() {
        listOf(null, "", "@version@", "unknown", "1.2", "1.2.3.4", "01.2.3", "1.2.3-01", "1.2.3-", "latest", "v" + "9".repeat(80))
            .forEach { assertNull(SemanticVersion.parse(it), "$it") }
    }

    @Test
    fun `orders numbers numerically`() {
        assertTrue(v("1.10.0") > v("1.9.9"))
        assertTrue(v("2.0.0") > v("1.99.99"))
        assertTrue(v("1.0.10") > v("1.0.2"))
        assertEquals(0, v("v1.2.3").compareTo(v("1.2.3+meta")))
    }

    @Test
    fun `a pre-release and a snapshot are older than the release of the same number`() {
        assertTrue(v("1.0.0-rc.1") < v("1.0.0"))
        assertTrue(v("1.0.0-SNAPSHOT") < v("1.0.0"))
        assertTrue(v("1.0.0-SNAPSHOT") > v("0.9.9"))
        assertTrue(v("1.1.0-SNAPSHOT") > v("1.0.0"))
    }

    @Test
    fun `orders pre-releases by the rules of semver`() {
        val ordered = listOf("1.0.0-alpha", "1.0.0-alpha.1", "1.0.0-alpha.beta", "1.0.0-beta", "1.0.0-beta.2", "1.0.0-beta.11", "1.0.0-rc.1", "1.0.0")
        assertEquals(ordered, ordered.shuffled().map(::v).sorted().map { it.toString() })
    }

    @Test
    fun `knows snapshots and pre-releases`() {
        assertTrue(v("0.1.0-SNAPSHOT").isSnapshot)
        assertTrue(v("0.1.0-SNAPSHOT").isPreRelease)
        assertFalse(v("1.0.0-rc.1").isSnapshot)
        assertFalse(v("1.0.0").isPreRelease)
    }
}
