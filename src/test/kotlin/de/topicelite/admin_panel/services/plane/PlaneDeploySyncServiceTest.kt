package de.topicelite.admin_panel.services.plane

import de.topicelite.admin_panel.configs.PlaneConfig
import de.topicelite.admin_panel.discord.texts.BotTexts
import de.topicelite.admin_panel.i18n.PanelLanguage
import de.topicelite.admin_panel.entities.DeployRequest
import de.topicelite.admin_panel.entities.PlaneDeployTicket
import de.topicelite.admin_panel.enums.DeployRequestStatus
import de.topicelite.admin_panel.repositories.DeployRequestRepository
import de.topicelite.admin_panel.repositories.PlaneDeployTicketRepository
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerKind
import de.topicelite.admin_panel.services.txadmin.TxAdminService
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyCollection
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.`when`
import org.mockito.Mockito.mock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Optional
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class PlaneDeploySyncServiceTest {

    class FakePlane : PlaneDeployClient {
        val states = listOf(
            PlaneApiService.StateEntry("s-prog", "In Progress", "started"),
            PlaneApiService.StateEntry("s-test", "Testen", "started"),
            PlaneApiService.StateEntry("s-td", "Auf dem Test Server Fertig", "completed"),
            PlaneApiService.StateEntry("s-do", "Deploy offen", "completed"),
            PlaneApiService.StateEntry("s-de", "Deployed", "completed"),
            PlaneApiService.StateEntry("s-live", "Auf Dem Live", "completed"),
            PlaneApiService.StateEntry("s-can", "Cancelled", "cancelled"),
        )
        val issueState = mutableMapOf<String, String>()
        val comments = mutableListOf<Pair<String, String>>()

        fun stateOf(key: String) = states.first { it.id == issueState[key] }.name
        fun setByName(key: String, name: String) { issueState[key] = states.first { it.name == name }.id }

        override fun findIssueByKey(key: String) =
            issueState[key]?.let { PlaneApiService.IssueRef(id = "id-$key", state = it, project = "P") }

        override fun getIssue(projectId: String, issueId: String) =
            issueState[issueId.removePrefix("id-")]?.let { PlaneApiService.IssueRef(id = issueId, state = it, project = projectId) }

        override fun projectStates(projectId: String) = states

        override fun setIssueState(projectId: String, issueId: String, stateId: String) {
            issueState[issueId.removePrefix("id-")] = stateId
        }

        override fun addComment(projectId: String, issueId: String, commentHtml: String) {
            comments += issueId.removePrefix("id-") to commentHtml
        }
    }

    class Harness(client: PlaneDeployClient) {
        val requests = mutableMapOf<Long, DeployRequest>()
        val tickets = mutableMapOf<String, PlaneDeployTicket>()
        var serverStart: Instant? = null
        private var nextId = 1L

        private val requestRepo: DeployRequestRepository = mock(DeployRequestRepository::class.java).also { r ->
            `when`(r.findById(anyLong())).thenAnswer { Optional.ofNullable(requests[it.getArgument<Long>(0)]) }
            `when`(r.findByPlaneTicket(anyString())).thenAnswer { inv ->
                requests.values.filter { inv.getArgument<String>(0) in it.planeTickets }
            }
            `when`(r.findWaitingForRestart(anyCollection())).thenAnswer { inv ->
                val st = inv.getArgument<Collection<DeployRequestStatus>>(0)
                requests.values.filter { it.planeTickets.isNotEmpty() && it.status in st && it.liveAt == null && it.deployedAt != null }
            }
            `when`(r.save(any(DeployRequest::class.java))).thenAnswer { inv ->
                inv.getArgument<DeployRequest>(0).also { requests[it.id!!] = it }
            }
        }

        private val ticketRepo: PlaneDeployTicketRepository = mock(PlaneDeployTicketRepository::class.java).also { r ->
            `when`(r.findByTicketKey(anyString())).thenAnswer { tickets[it.getArgument<String>(0)] }
            `when`(r.findByLastStateIn(anyCollection())).thenAnswer { inv ->
                val st = inv.getArgument<Collection<String>>(0)
                tickets.values.filter { it.lastState in st }
            }
            `when`(r.save(any(PlaneDeployTicket::class.java))).thenAnswer { inv ->
                inv.getArgument<PlaneDeployTicket>(0).also { tickets[it.ticketKey] = it }
            }
        }

        val target = GameServer(key = "live", name = "Live", kind = GameServerKind.LIVE, id = 1)

        private val txAdmin: TxAdminService = mock(TxAdminService::class.java).also { t ->
            `when`(t.serverStartedAt(target)).thenAnswer { serverStart }
        }

        var planeOn = true

        val config: PlaneConfig = mock(PlaneConfig::class.java).also { c ->
            `when`(c.apiReady()).thenAnswer { planeOn }
            `when`(c.deployStates).thenReturn(
                PlaneConfig.DeployStates(
                    testing = "Testen",
                    testDone = "Auf dem Test Server Fertig",
                    deployOpen = "Deploy offen",
                    deployed = "Deployed",
                    live = "Auf Dem Live",
                ),
            )
        }

        val sync = PlaneDeploySyncService(config, client, requestRepo, ticketRepo, txAdmin, BotTexts.fixed(PanelLanguage.GERMAN)).also {
            it.runner = { r -> r.run() }
        }

        fun create(vararg keys: String): DeployRequest {
            val r = DeployRequest(changelogMessage = "Test-Änderung", planeTickets = keys.toMutableSet(), targetServer = target, id = nextId++)
            requests[r.id!!] = r
            sync.onCreated(r)
            return r
        }

        fun deploy(r: DeployRequest, at: LocalDateTime = LocalDateTime.now()) {
            r.status = DeployRequestStatus.DEPLOYED
            r.deployedAt = at
            sync.onDeployed(r.id!!)
        }

        fun withdraw(r: DeployRequest) {
            requests.remove(r.id)
            sync.onWithdrawn(r.id!!, r.planeTickets.toSet())
        }

        fun rollback(r: DeployRequest) {
            r.status = DeployRequestStatus.ROLLED_BACK
            sync.onRolledBack(r.id!!)
        }

        fun restart(at: LocalDateTime) {
            serverStart = at.atZone(ZoneId.systemDefault()).toInstant()
            sync.checkRestart()
        }
    }

    private val key = "SCRIPTING-1"

    private fun setup(initial: String = "Auf dem Test Server Fertig"): Pair<FakePlane, Harness> {
        val plane = FakePlane().apply { setByName(key, initial) }
        return plane to Harness(plane)
    }

    @Test
    fun `Durchlauf bis Auf Dem Live erst nach dem Neustart`() {
        val (plane, h) = setup()
        val r = h.create(key)
        assertEquals("Deploy offen", plane.stateOf(key))

        val deployedAt = LocalDateTime.now().minusMinutes(30)
        h.deploy(r, deployedAt)
        assertEquals("Deployed", plane.stateOf(key))

        h.restart(deployedAt.minusMinutes(10))
        assertEquals("Deployed", plane.stateOf(key), "Neustart vor dem Transfer zählt nicht")

        h.restart(deployedAt.plusMinutes(5))
        assertEquals("Auf Dem Live", plane.stateOf(key))
        assertNotNull(r.liveAt)
        assertEquals(3, plane.comments.size)
        assertTrue(plane.comments.last().second.contains("Live seit dem Neustart"))

        h.restart(deployedAt.plusMinutes(60))
        assertEquals(3, plane.comments.size, "Nach Live keine weiteren Kommentare")
    }

    @Test
    fun `txAdmin ohne Antwort setzt nichts`() {
        val (plane, h) = setup()
        val r = h.create(key)
        h.deploy(r, LocalDateTime.now().minusMinutes(5))
        h.serverStart = null
        h.sync.checkRestart()
        assertEquals("Deployed", plane.stateOf(key))
    }

    @Test
    fun `Live erst wenn alle Anfragen uebertragen und neu gestartet`() {
        val (plane, h) = setup()
        val a = h.create(key)
        val b = h.create(key)
        val t0 = LocalDateTime.now().minusHours(2)
        h.deploy(a, t0)
        assertEquals("Deploy offen", plane.stateOf(key))
        assertTrue(plane.comments.last().second.contains("Noch offen: #${b.id}"))

        h.restart(t0.plusMinutes(10))
        assertEquals("Deploy offen", plane.stateOf(key), "B fehlt noch")

        h.deploy(b, t0.plusMinutes(20))
        assertEquals("Deployed", plane.stateOf(key))
        h.sync.checkRestart()
        assertEquals("Deployed", plane.stateOf(key), "B lief nach dem letzten Neustart")

        h.restart(t0.plusMinutes(30))
        assertEquals("Auf Dem Live", plane.stateOf(key))
    }

    @Test
    fun `Zurueckziehen setzt auf Test Server Fertig, solange keine andere Anfrage offen ist`() {
        val (plane, h) = setup("In Progress")
        val a = h.create(key)
        val b = h.create(key)
        h.withdraw(a)
        assertEquals("Deploy offen", plane.stateOf(key))
        h.withdraw(b)
        assertEquals("Auf dem Test Server Fertig", plane.stateOf(key))
    }

    @Test
    fun `Zurueckziehen neben schon uebertragener Anfrage geht auf deren Stand`() {
        val (plane, h) = setup()
        val a = h.create(key)
        h.deploy(a, LocalDateTime.now().minusMinutes(5))
        val b = h.create(key)
        assertEquals("Deploy offen", plane.stateOf(key))
        h.withdraw(b)
        assertEquals("Deployed", plane.stateOf(key))
    }

    @Test
    fun `Ticket an schon uebertragene Anfrage gehaengt`() {
        val (plane, h) = setup("Testen")
        val r = h.create()
        val t = LocalDateTime.now().minusHours(1)
        h.deploy(r, t)
        r.planeTickets.add(key)
        h.sync.onEdited(r, emptySet())
        assertEquals("Deployed", plane.stateOf(key))
        h.restart(t.plusMinutes(10))
        assertEquals("Auf Dem Live", plane.stateOf(key))
    }

    @Test
    fun `Ticket nachtraeglich geloest`() {
        val (plane, h) = setup()
        val r = h.create(key)
        val before = r.planeTickets.toSet()
        r.planeTickets.clear()
        r.planeTickets.add("SCRIPTING-2")
        plane.setByName("SCRIPTING-2", "Testen")
        h.sync.onEdited(r, before)
        assertEquals("Auf dem Test Server Fertig", plane.stateOf(key))
        assertEquals("Deploy offen", plane.stateOf("SCRIPTING-2"))
    }

    @Test
    fun `Rollback vor dem Neustart geht auf Test Server Fertig`() {
        val (plane, h) = setup()
        val r = h.create(key)
        val t = LocalDateTime.now().minusMinutes(20)
        h.deploy(r, t)
        h.serverStart = t.minusHours(1).atZone(ZoneId.systemDefault()).toInstant()
        h.rollback(r)
        assertEquals("Auf dem Test Server Fertig", plane.stateOf(key))
    }

    @Test
    fun `Rollback nach dem Neustart geht auf Testen`() {
        val (plane, h) = setup()
        val r = h.create(key)
        val t = LocalDateTime.now().minusHours(3)
        h.deploy(r, t)
        h.restart(t.plusHours(1))
        assertEquals("Auf Dem Live", plane.stateOf(key))
        h.rollback(r)
        assertEquals("Testen", plane.stateOf(key))
    }

    @Test
    fun `Von Hand geaenderter Status bleibt stehen`() {
        val (plane, h) = setup()
        val r = h.create(key)
        plane.setByName(key, "In Progress")
        val t = LocalDateTime.now().minusMinutes(30)
        h.deploy(r, t)
        assertEquals("In Progress", plane.stateOf(key))
        assertTrue(plane.comments.last().second.contains("von Hand"))
        val count = plane.comments.size

        h.restart(t.plusMinutes(5))
        assertEquals("In Progress", plane.stateOf(key))
        assertEquals(count, plane.comments.size, "Job schreibt nicht alle 5 Minuten erneut")

        h.create(key)
        assertEquals("Deploy offen", plane.stateOf(key), "Neue Verknüpfung beginnt einen neuen Durchlauf")
    }

    @Test
    fun `Abgebrochenes Ticket wird nicht angefasst`() {
        val (plane, h) = setup("Cancelled")
        h.create(key)
        assertEquals("Cancelled", plane.stateOf(key))
        assertTrue(plane.comments.last().second.contains("abgeschlossen"))
    }

    @Test
    fun `Unbekanntes Ticket wird uebersprungen`() {
        val (plane, h) = setup()
        h.create("SCRIPTING-999")
        assertTrue(plane.comments.isEmpty())
    }

    @Test
    fun `Plane aus heisst keine Aufrufe`() {
        val (plane, h) = setup()
        h.planeOn = false
        h.create(key)
        assertEquals("Auf dem Test Server Fertig", plane.stateOf(key))
        assertTrue(plane.comments.isEmpty())
    }

    @Test
    fun `Kuerzel werden bereinigt`() {
        assertEquals(
            setOf("SCRIPTING-12", "CARS-3"),
            PlaneDeploySyncService.parseKeys(" scripting-12, CARS-3 ;scripting-12, <b>, ABC-, 12"),
        )
    }
}
