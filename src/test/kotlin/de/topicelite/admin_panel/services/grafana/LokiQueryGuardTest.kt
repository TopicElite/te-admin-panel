package de.topicelite.admin_panel.services.grafana

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** Log-Filter der Grafana-Gruppen: jede `{` außerhalb von Zeichenketten bekommt die Matcher der Gruppe. */
class LokiQueryGuardTest {

    private val m = """job="fivem", category=~"(?:crime|economy)""""

    @Test
    fun `einfacher Selektor bekommt die Matcher davor`() {
        assertEquals("""{$m, resource="bl_banking"} | json""",
            LokiQueryGuard.restrict("""{resource="bl_banking"} | json""", m))
    }

    @Test
    fun `leerer Selektor ohne Komma`() {
        assertEquals("{$m}", LokiQueryGuard.restrict("{}", m))
        assertEquals("{$m }", LokiQueryGuard.restrict("{ }", m))
    }

    @Test
    fun `jeder Selektor einer Metrik-Abfrage wird eingeschraenkt`() {
        val q = """sum by (category) (count_over_time({job="fivem"}[5m])) / sum(count_over_time({job="nginx"}[5m]))"""
        assertEquals(
            """sum by (category) (count_over_time({$m, job="fivem"}[5m])) / sum(count_over_time({$m, job="nginx"}[5m]))""",
            LokiQueryGuard.restrict(q, m))
    }

    @Test
    fun `Klammern in Zeichenketten bleiben unberuehrt`() {
        val q = """{job="fivem"} | line_format "{{.name}} \"{x}\"" | label_format a=`{{.b}}` |~ "a{2}""""
        assertEquals(
            """{$m, job="fivem"} | line_format "{{.name}} \"{x}\"" | label_format a=`{{.b}}` |~ "a{2}"""",
            LokiQueryGuard.restrict(q, m))
    }

    @Test
    fun `Kommentare und Zeichenliterale werden abgewiesen`() {
        listOf(
            "{job=\"a\"} # \"\n{job=\"b\"}",
            "/* \" */ {job=\"b\"}",
            "{job=\"a\"} // x",
            "{job='a'}",
            "{job=\"a}",
            "{job=`a}",
        ).forEach { q -> assertFailsWith<LokiQueryRejected>(q) { LokiQueryGuard.restrict(q, m) } }
    }

    @Test
    fun `Division bleibt erlaubt`() {
        assertEquals("1 / 2", LokiQueryGuard.restrict("1 / 2", m))
    }

    @Test
    fun `Regel baut Matcher und ist ohne Job gesperrt`() {
        assertEquals("""job="fivem"""", LokiRule(listOf("fivem")).matchers())
        assertEquals(
            """job=~"(?:fivem|panel-deploy)", resource="bl_logs", level=~"(?:info|warn)"""",
            LokiRule(listOf("fivem", "panel-deploy"), resources = listOf("bl_logs"), levels = listOf("info", "warn")).matchers())
        assertEquals("""job=~"(?:a\\.b|c)"""", LokiRule(listOf("a.b", "c")).matchers())
        assertNull(LokiRule(emptyList(), categories = listOf("crime")).matchers())
        assertNull(LokiRule(listOf("fivem\"}")).matchers())
    }
}
