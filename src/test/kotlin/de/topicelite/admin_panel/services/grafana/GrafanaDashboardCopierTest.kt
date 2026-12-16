package de.topicelite.admin_panel.services.grafana

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import de.topicelite.admin_panel.entities.GrafanaLogGroup
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** Dashboard copies for a Grafana group must never keep a second, unfiltered datasource. */
class GrafanaDashboardCopierTest {

    private val mapper = jacksonObjectMapper()
    private val sources = listOf(
        GrafanaDatasource("loki-main", "Loki", "loki", "http://127.0.0.1:3100"),
        GrafanaDatasource("prom-main", "Prometheus", "prometheus", "http://127.0.0.1:9090"),
    )

    @Test
    fun `loki references point to the filtered datasource, other panels are dropped`() {
        val source = mapper.readTree(
            """
            {"id": 7, "version": 3, "panels": [
              {"title": "logs", "datasource": {"type": "loki", "uid": "loki-main"}, "targets": [{"datasource": "loki-main"}]},
              {"title": "cpu", "datasource": {"uid": "prom-main"}},
              {"title": "row", "type": "row", "panels": [
                {"title": "nested", "datasource": "Prometheus"},
                {"title": "library", "libraryPanel": {"uid": "x"}}
              ]}
            ]}
            """.trimIndent()
        )
        val result = GrafanaDashboardCopier.copy(source, "filtered", sources)

        assertEquals(3, result.droppedPanels)
        assertFalse(result.dashboard.has("id"))
        assertFalse(result.dashboard.has("version"))
        val panels = result.dashboard.path("panels")
        assertEquals(listOf("logs", "row"), panels.map { it.path("title").asText() })
        assertEquals("filtered", panels[0].path("datasource").path("uid").asText())
        assertEquals("filtered", panels[0].path("targets")[0].path("datasource").path("uid").asText())
        assertEquals(0, panels[1].path("panels").size())
    }

    @Test
    fun `variables with another datasource go, the built-in annotation stays`() {
        val source = mapper.readTree(
            """
            {"templating": {"list": [
              {"name": "ds", "type": "datasource", "query": "prometheus"},
              {"name": "job", "type": "query", "datasource": "loki-main"},
              {"name": "host", "type": "query", "datasource": {"uid": "prom-main"}},
              {"name": "text", "type": "textbox"}
            ]},
             "annotations": {"list": [
              {"builtIn": 1, "datasource": {"uid": "-- Grafana --"}},
              {"name": "deploys", "datasource": {"uid": "prom-main"}}
            ]}}
            """.trimIndent()
        )
        val result = GrafanaDashboardCopier.copy(source, "filtered", sources)

        assertEquals(2, result.droppedVariables)
        assertEquals(listOf("job", "text"), result.dashboard.path("templating").path("list").map { it.path("name").asText() })
        assertEquals(1, result.dashboard.path("annotations").path("list").size())
    }

    @Test
    fun `rule of a group takes its stored labels`() {
        val group = GrafanaLogGroup(name = "Crime", jobs = "fivem", categories = "crime,economy")
        assertEquals(LokiRule(listOf("fivem"), listOf("crime", "economy")), LokiRule.of(group))
    }
}
