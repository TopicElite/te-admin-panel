package de.topicelite.admin_panel.services.roadmap

import de.topicelite.admin_panel.configs.RoadmapConfig
import de.topicelite.admin_panel.entities.PlaneDeployStage
import de.topicelite.admin_panel.entities.PlaneState
import de.topicelite.admin_panel.services.plane.PlaneMappingService
import de.topicelite.admin_panel.services.plane.PlaneMappings
import de.topicelite.admin_panel.settings.RoadmapSettings
import de.topicelite.admin_panel.settings.TestSettings
import de.topicelite.admin_panel.entities.RoadmapItem
import de.topicelite.admin_panel.enums.RoadmapSection
import de.topicelite.admin_panel.repositories.RoadmapItemRepository
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.`when`
import org.mockito.Mockito.mock
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RoadmapTest {

    private fun memoryRepo(items: MutableMap<String, RoadmapItem>): RoadmapItemRepository =
        mock(RoadmapItemRepository::class.java).also { r ->
            `when`(r.findAll()).thenAnswer { items.values.toList() }
            `when`(r.findByTicketKey(anyString())).thenAnswer { items[it.getArgument<String>(0)] }
            `when`(r.findByPlaneIssueId(anyString())).thenAnswer { inv -> items.values.firstOrNull { it.planeIssueId == inv.getArgument<String>(0) } }
            `when`(r.save(any(RoadmapItem::class.java))).thenAnswer { inv ->
                inv.getArgument<RoadmapItem>(0).also { items[it.ticketKey ?: "manual-${items.size}"] = it }
            }
        }

    private val config = roadmapConfig()

    private val service = RoadmapService(config, memoryRepo(mutableMapOf()))

    private fun item(state: String?, group: String? = null) =
        RoadmapItem(ticketKey = "SCRIPTING-1", planeState = state, planeStateGroup = group, labelCandidate = true)

    @Test
    fun `Abschnitt aus dem Statusnamen`() {
        assertEquals(RoadmapSection.TESTING, service.section(item("Testen", "started")))
        assertEquals(RoadmapSection.IN_PROGRESS, service.section(item("In Progress", "started")))
        assertEquals(RoadmapSection.TESTING, service.section(item("Auf dem Test Server Fertig", "completed")))
        assertEquals(RoadmapSection.RELEASE_PLANNED, service.section(item("Deploy offen", "completed")))
        assertEquals(RoadmapSection.RELEASE_PLANNED, service.section(item("Deployed", "completed")))
        assertEquals(RoadmapSection.HIDDEN, service.section(item("On Hold Freezed", "backlog")))
        assertEquals(RoadmapSection.REMOVED, service.section(item("Cancelled", "cancelled")))
        assertEquals(RoadmapSection.IN_PROGRESS, service.section(item("Modell/Assets in Arbeit", "started")), "unbekannt fällt auf die Gruppe")
    }

    @Test
    fun `Auf Dem Live bleibt bis der Changelog gesendet ist`() {
        val i = item("Auf Dem Live", "completed")
        assertEquals(RoadmapSection.RELEASE_PLANNED, service.section(i))
        i.changelogSentAt = LocalDateTime.now()
        assertEquals(RoadmapSection.RELEASED, service.section(i))
        val deployed = item("Deployed", "completed").apply { changelogSentAt = LocalDateTime.now() }
        assertEquals(RoadmapSection.RELEASE_PLANNED, deployed.let { service.section(it) }, "gesendet, aber noch nicht live")
    }

    @Test
    fun `Wechsel auf Auf Dem Live markiert als erschienen, wie der Knopf`() {
        val i = item("Deployed", "completed")
        service.applyPlaneState(i, "Auf Dem Live")
        i.planeState = "Auf Dem Live"
        assertEquals(RoadmapService.AUTO_RELEASED, i.releasedBy)
        assertEquals(RoadmapSection.RELEASED, service.section(i))
        service.applyPlaneState(i, "In Progress")
        i.planeState = "In Progress"
        assertNull(i.releasedBy, "automatisches Erschienen geht mit dem Status zurück")
        assertEquals(RoadmapSection.IN_PROGRESS, service.section(i))
    }

    @Test
    fun `automatic release of an earlier version is taken back too`() {
        assertEquals("Plane", RoadmapService.AUTO_RELEASED)
        val i = item("Auf Dem Live", "completed").apply { releasedBy = "Plane: Auf Dem Live" }
        service.applyPlaneState(i, "In Progress")
        assertNull(i.releasedBy)
    }

    @Test
    fun `Doch nicht erschienen wird vom Abgleich nicht überstimmt`() {
        val i = item("Auf Dem Live", "completed").apply { releasedBy = RoadmapService.AUTO_RELEASED; changelogSentAt = LocalDateTime.now() }
        service.markReleased(i, false, "Test")
        service.applyPlaneState(i, "Auf Dem Live")
        assertNull(i.releasedBy)
        assertEquals(RoadmapSection.RELEASE_PLANNED, service.section(i))
    }

    @Test
    fun `Händisch erschienen bleibt beim Statuswechsel`() {
        val i = item("Auf Dem Live", "completed")
        service.markReleased(i, true, "Test")
        service.applyPlaneState(i, "In Progress")
        assertEquals("Test", i.releasedBy)
    }

    @Test
    fun `Punkt ohne Ticket und von Hand erschienen`() {
        val manual = RoadmapItem(manualSection = RoadmapSection.TESTING)
        assertEquals(RoadmapSection.TESTING, service.section(manual))
        service.markReleased(manual, true, "Test")
        assertEquals(RoadmapSection.RELEASED, service.section(manual))
    }

    @Test
    fun `Freischalten braucht Bereich und Spielertitel`() {
        val i = item("Testen")
        assertEquals("deploy.roadmap.blocker.area", service.setPublished(i, true, "Test")!!.key)
        i.planeArea = "Freizeit"
        assertEquals("deploy.roadmap.blocker.title", service.setPublished(i, true, "Test")!!.key)
        i.playerTitle = "Racing"
        assertNull(service.setPublished(i, true, "Test"))
        assertTrue(i.published)
        service.update(i, "Racing", null, "", null)
        assertTrue(i.published, "Bereich aus Plane bleibt")
    }

    @Test
    fun `Post-Text hat den Aufbau des alten Posts`() {
        val publish = RoadmapPublishService(config, service, mock(de.topicelite.admin_panel.repositories.SentEmbedRepository::class.java),
            mock(de.topicelite.admin_panel.discord.services.SentEmbedService::class.java),
            mock(de.topicelite.admin_panel.repositories.RoadmapPublicationRepository::class.java),
            mock(WebsiteExportService::class.java),
            mock(de.topicelite.admin_panel.branding.Branding::class.java).also { `when`(it.teamSignature).thenReturn("Euer Example-RP-Team") })
        val text = publish.buildText(
            listOf(
                WebsiteExportService.SnapshotItem(1, "Custom Battlepass", RoadmapSection.RELEASE_PLANNED),
                WebsiteExportService.SnapshotItem(2, "Autoraub System", RoadmapSection.IN_PROGRESS),
            ),
            java.time.LocalDate.of(2026, 11, 15),
        )
        assertEquals(
            "# Roadmap | Stand: 15.11.2026\n" +
                "Es sind aktuell folgende Punkte in Planung/in Arbeit (keine Reihenfolge):\n" +
                "\n**Release geplant:**\n- Custom Battlepass\n" +
                "\n**In Progress:**\n- Autoraub System\n" +
                "\nEuer Example-RP-Team",
            text,
        )
    }
}

/** The roadmap of the tests: a team with German Plane states, mapped like on the settings page. */
private fun roadmapConfig(): RoadmapConfig {
    val sections = mapOf(
        "Planung" to RoadmapSection.PLANNING, "Backlog" to RoadmapSection.PLANNING, "Todo" to RoadmapSection.PLANNING,
        "In Progress" to RoadmapSection.IN_PROGRESS, "Testen" to RoadmapSection.TESTING,
        "Auf dem Test Server Fertig" to RoadmapSection.TESTING, "Deploy offen" to RoadmapSection.RELEASE_PLANNED,
        "Deployed" to RoadmapSection.RELEASE_PLANNED, "Auf Dem Live" to RoadmapSection.RELEASE_PLANNED,
        "On Hold Freezed" to RoadmapSection.HIDDEN, "Cancelled" to RoadmapSection.REMOVED,
    )
    val mappings = mock(PlaneMappingService::class.java)
    `when`(mappings.current()).thenReturn(
        PlaneMappings(
            states = sections.map { (name, section) -> PlaneState(stateName = name, roadmapSection = section) },
            deployStages = mapOf(PlaneDeployStage.LIVE to "Auf Dem Live"),
        ),
    )
    val settings = TestSettings.service(RoadmapSettings.AREAS to "Crime, Zivil & Jobs, Freizeit, Wirtschaft")
    return RoadmapConfig(settings, mappings)
}
