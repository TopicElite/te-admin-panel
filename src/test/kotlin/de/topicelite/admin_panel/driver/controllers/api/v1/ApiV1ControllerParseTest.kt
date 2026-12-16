package de.topicelite.admin_panel.driver.controllers.api.v1

import de.topicelite.admin_panel.services.deploy.DeployRoutes
import de.topicelite.admin_panel.configs.MainConfig
import de.topicelite.admin_panel.discord.services.NotificationService
import de.topicelite.admin_panel.enums.DeployCategory
import de.topicelite.admin_panel.enums.DeployChangeType
import de.topicelite.admin_panel.enums.DeployTransferMode
import de.topicelite.admin_panel.repositories.DeployRequestRepository
import de.topicelite.admin_panel.repositories.WebUserRepository
import de.topicelite.admin_panel.services.apitoken.ApiRequestException
import de.topicelite.admin_panel.services.apitoken.ApiTokenRateLimiter
import de.topicelite.admin_panel.services.database.DeployRequestService
import de.topicelite.admin_panel.services.deploy.DeployTransferService
import de.topicelite.admin_panel.services.plane.PlaneDeploySyncService
import org.mockito.Mockito.mock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Der Rumpf von `POST /api/v1/deploy-requests` wird streng geprüft — eine KI schickt gern Felder, die es nicht gibt. */
class ApiV1ControllerParseTest {

    private val controller = ApiV1Controller(
        mock(DeployRequestService::class.java),
        mock(DeployRequestRepository::class.java),
        mock(DeployTransferService::class.java),
        mock(DeployRoutes::class.java),
        mock(NotificationService::class.java),
        mock(PlaneDeploySyncService::class.java),
        mock(WebUserRepository::class.java),
        ApiTokenRateLimiter(),
        mock(MainConfig::class.java),
    )

    private val valid = mapOf<String, Any?>(
        "filePaths" to listOf("[te]/te_jobs", " [te]/te_world/config.lua "),
        "changelogMessage" to "Jobs: Ränge lassen sich umsortieren",
        "category" to "script",
        "changeType" to "CHANGED",
    )

    private fun code(body: Map<String, Any?>): String =
        assertFailsWith<ApiRequestException> { controller.parseCreate(body) }.code

    @Test
    fun `gueltiger Rumpf mit Standardwerten`() {
        val input = controller.parseCreate(valid + ("planeTickets" to listOf("scripting-121")))
        assertEquals("[te]/te_jobs\n[te]/te_world/config.lua", input.filePaths)
        assertEquals(DeployCategory.SCRIPT, input.category)
        assertEquals(DeployChangeType.CHANGED, input.changeType)
        assertEquals(DeployTransferMode.COPY, input.transferMode)
        assertEquals(setOf("SCRIPTING-121"), input.planeTickets)
        assertEquals(false, input.changelogInternal)
    }

    @Test
    fun `unbekannte Felder wie status werden abgewiesen`() {
        assertEquals("UNKNOWN_FIELD", code(valid + ("status" to "DEPLOYED")))
    }

    @Test
    fun `Nur-loeschen gibt es ueber die API nicht`() {
        assertEquals("TRANSFER_MODE_NOT_ALLOWED", code(valid + ("transferMode" to "DELETE_ONLY")))
        assertEquals(DeployTransferMode.DELETE_AND_REUPLOAD,
            controller.parseCreate(valid + ("transferMode" to "DELETE_AND_REUPLOAD")).transferMode)
    }

    @Test
    fun `Pflichtfelder und Grenzen`() {
        assertEquals("INVALID_FIELD", code(valid - "changelogMessage"))
        assertEquals("INVALID_FIELD", code(valid - "category"))
        assertEquals("INVALID_FIELD", code(valid + ("filePaths" to emptyList<String>())))
        assertEquals("INVALID_FIELD", code(valid + ("filePaths" to listOf("a", "a"))))
        assertEquals("INVALID_FIELD", code(valid + ("filePaths" to (1..31).map { "res$it" })))
        assertEquals("INVALID_FIELD", code(valid + ("changelogMessage" to "x".repeat(501))))
        assertEquals("INVALID_FIELD", code(valid + ("category" to "WAFFEN")))
        assertEquals("INVALID_FIELD", code(valid + ("changelogInternal" to "ja")))
    }

    @Test
    fun `Changelog mit mehreren Punkten als Liste oder Zeilen`() {
        assertEquals("Erster Punkt\nZweiter Punkt",
            controller.parseCreate(valid + ("changelogMessage" to listOf("Erster Punkt", " - Zweiter Punkt"))).changelogMessage)
        assertEquals("Erster Punkt\nZweiter Punkt",
            controller.parseCreate(valid + ("changelogMessage" to "Erster Punkt\n\n• Zweiter Punkt")).changelogMessage)
        assertEquals("INVALID_FIELD", code(valid + ("changelogMessage" to (1..11).map { "Punkt $it" })))
        assertEquals("INVALID_FIELD", code(valid + ("changelogMessage" to listOf("ok", "x".repeat(201)))))
    }

    @Test
    fun `zu langer Punkt erklaert, wie es mit mehreren Punkten geht`() {
        val e = assertFailsWith<ApiRequestException> { controller.parseCreate(valid + ("changelogMessage" to "x".repeat(250))) }
        assertEquals(listOf(250), e.extra["pointLengths"])
        assertEquals(true, (e.extra["hint"] as String).contains("Liste"))
    }

    @Test
    fun `unveraenderter langer Alttext geht beim Bearbeiten durch`() {
        val old = existing().apply { changelogMessage = "x".repeat(450) }
        assertEquals("x".repeat(450), controller.parseEdit(mapOf("changelogMessage" to "x".repeat(450)), old).changelogMessage)
        assertEquals("INVALID_FIELD", editCode(mapOf("changelogMessage" to "y".repeat(450)), old))
    }

    @Test
    fun `ungueltige Plane-Kuerzel werden gemeldet statt verschluckt`() {
        assertEquals("INVALID_FIELD", code(valid + ("planeTickets" to listOf("SCRIPTING-121", "kaputt"))))
    }

    // ── PATCH /deploy-requests/{id} ───────────────────────────────────────

    private fun existing() = de.topicelite.admin_panel.entities.DeployRequest(
        filePaths = "[te]/te_jobs",
        changelogMessage = "Alter Text",
        devNote = "erst Sonntag",
        category = DeployCategory.SCRIPT,
        changeType = DeployChangeType.NEW,
        transferMode = DeployTransferMode.COPY,
    )

    private fun editCode(body: Map<String, Any?>, request: de.topicelite.admin_panel.entities.DeployRequest = existing()): String =
        assertFailsWith<ApiRequestException> { controller.parseEdit(body, request) }.code

    @Test
    fun `Bearbeiten aendert nur gesendete Felder`() {
        val input = controller.parseEdit(mapOf("changelogMessage" to "Neuer Text"), existing())
        assertEquals("Neuer Text", input.changelogMessage)
        assertEquals("[te]/te_jobs", input.filePaths)
        assertEquals(false, input.pathsChanged)
        assertEquals("erst Sonntag", input.devNote)
        assertEquals(DeployTransferMode.COPY, input.transferMode)
    }

    @Test
    fun `devNote gesendet und leer loescht sie`() {
        assertEquals(null, controller.parseEdit(mapOf("devNote" to ""), existing()).devNote)
    }

    @Test
    fun `neue Pfade werden erkannt`() {
        val input = controller.parseEdit(mapOf("filePaths" to listOf("[te]/te_jobs", "[te]/te_world")), existing())
        assertEquals(true, input.pathsChanged)
    }

    @Test
    fun `Bearbeiten weist leeren Rumpf, unbekannte Felder und DELETE_ONLY ab`() {
        assertEquals("EMPTY_BODY", editCode(emptyMap()))
        assertEquals("UNKNOWN_FIELD", editCode(mapOf("status" to "DEPLOYED")))
        assertEquals("TRANSFER_MODE_NOT_ALLOWED", editCode(mapOf("transferMode" to "DELETE_ONLY")))
        val deleteOnly = existing().apply { transferMode = DeployTransferMode.DELETE_ONLY }
        assertEquals("DELETE_ONLY_IN_BROWSER", editCode(mapOf("transferMode" to "COPY"), deleteOnly))
    }
}
