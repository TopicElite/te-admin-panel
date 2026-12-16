package de.topicelite.admin_panel.driver.controllers.api.v1

import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.inventory.InventoryFile
import de.topicelite.admin_panel.inventory.InventoryPublishPaths
import de.topicelite.admin_panel.services.fivem.LuaFileWriteService
import de.topicelite.admin_panel.services.deploy.DeployRouteException
import de.topicelite.admin_panel.services.deploy.DeployRoutes
import de.topicelite.admin_panel.configs.MainConfig
import de.topicelite.admin_panel.driver.controllers.api.v1.ApiV1InventoryFields.DRAFT_HINT
import de.topicelite.admin_panel.driver.controllers.api.v1.ApiV1InventoryFields.canEditRawLua
import de.topicelite.admin_panel.driver.controllers.api.v1.ApiV1InventoryFields.notFound
import de.topicelite.admin_panel.driver.controllers.api.v1.ApiV1InventoryFields.requireRawLuaRight
import de.topicelite.admin_panel.driver.controllers.api.v1.ApiV1InventoryFields.validated
import de.topicelite.admin_panel.entities.ItemDefinition
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.enums.DeployCategory
import de.topicelite.admin_panel.enums.DeployChangeType
import de.topicelite.admin_panel.enums.PublishState
import de.topicelite.admin_panel.enums.RemovalScope
import de.topicelite.admin_panel.repositories.DeployRequestRepository
import de.topicelite.admin_panel.repositories.ItemDefinitionRepository
import de.topicelite.admin_panel.repositories.WebUserRepository
import de.topicelite.admin_panel.services.apitoken.ApiPrincipal
import de.topicelite.admin_panel.services.apitoken.ApiRequestException
import de.topicelite.admin_panel.services.apitoken.ApiTokenRateLimiter
import de.topicelite.admin_panel.services.database.DeployRequestService
import de.topicelite.admin_panel.services.fivem.InventoryWorkflowService
import de.topicelite.admin_panel.services.fivem.ItemDefinitionService
import de.topicelite.admin_panel.services.fivem.ItemLuaDeployService
import de.topicelite.admin_panel.services.fivem.ShopCraftingService
import de.topicelite.admin_panel.services.plane.PlaneDeploySyncService
import jakarta.servlet.http.HttpServletRequest
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.Authentication
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.util.Locale

/**
 * Inventar per Token, Teil 1 (`docs/api.md#inventory`): Items, Workflow-Stand,
 * „Auf Dev generieren" und „Veröffentlichen". Shops, Ankauf und Crafting: [ApiV1ShopCraftingController].
 *
 * Gespeichert wird über dieselben Service-Methoden wie in `ItemManagementController` — dort stecken alle
 * fachlichen Prüfungen. Jede Änderung landet als Entwurf (DRAFT); auf den Testserver kommt sie erst mit
 * `generate-dev`, und `publish` legt nur die Deploy-Anfrage an. **Freigeben und übertragen gibt es per Token nicht.**
 */
@RestController
@RequestMapping("/api/v1")
class ApiV1InventoryController(
    private val itemService: ItemDefinitionService,
    private val itemRepository: ItemDefinitionRepository,
    private val shopService: ShopCraftingService,
    private val itemLuaDeployService: ItemLuaDeployService,
    private val workflowService: InventoryWorkflowService,
    private val deployRequestService: DeployRequestService,
    private val deployRoutes: DeployRoutes,
    private val deployRequestRepository: DeployRequestRepository,
    private val publishPaths: InventoryPublishPaths,
    private val messages: PanelMessages,
    private val planeDeploySyncService: PlaneDeploySyncService,
    private val webUserRepository: WebUserRepository,
    private val rateLimiter: ApiTokenRateLimiter,
    private val mainConfig: MainConfig,
    private val luaFileWriteService: LuaFileWriteService,
) {
    private val log = LoggerFactory.getLogger(ApiV1InventoryController::class.java)
    private val limits = ApiDeployRequestLimits(rateLimiter, deployRequestRepository)

    /** Bereiche je „Veröffentlichen"-Knopf im Browser, mit ihrem Recht. */
    enum class Area(val right: String, val file: InventoryFile, val allowed: (ApiPrincipal) -> Boolean) {
        ITEMS("Items verwalten", InventoryFile.ITEMS, { it.permissions.canManageItems }),
        SHOPS("Shops verwalten", InventoryFile.SHOPS, { it.permissions.canManageShops }),
        SELLSHOPS("Shops verwalten", InventoryFile.SELLSHOPS, { it.permissions.canManageShops }),
        CRAFTING("Crafting verwalten", InventoryFile.CRAFTING, { it.permissions.canManageCrafting }),
    }

    @Transactional(readOnly = true)
    @GetMapping("/items")
    fun items(
        authentication: Authentication,
        @RequestParam(required = false) q: String?,
        @RequestParam(required = false) state: String?,
    ): Map<String, Any?> {
        requireItems(ApiV1.principal(authentication))
        val wanted = state?.let { parseState(it) }
        val needle = q?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        val list = itemService.getAll()
            .filter { wanted == null || it.publishState == wanted }
            .filter { needle == null || it.name.lowercase().contains(needle) || it.label.lowercase().contains(needle) }
        return linkedMapOf("count" to list.size, "items" to list.map(::itemSummary))
    }

    @Transactional(readOnly = true)
    @GetMapping("/items/{name}")
    fun item(authentication: Authentication, @PathVariable name: String): Map<String, Any?> {
        val principal = ApiV1.principal(authentication)
        requireItems(principal)
        return itemDto(findItem(name), canEditRawLua(principal))
    }

    @Transactional
    @PostMapping("/items")
    fun createItem(
        authentication: Authentication,
        @RequestBody body: Map<String, Any?>,
        request: HttpServletRequest,
    ): ResponseEntity<Map<String, Any?>> = ApiV1.logged(request) {
        val principal = ApiV1.principal(authentication)
        requireItems(principal)
        ApiV1.rejectUnknown(body, ApiV1InventoryFields.ITEM_FIELDS)
        requireRawLuaRight(principal, sent = (body["rawLua"] as? String)?.isNotBlank() == true)
        val form = ApiV1InventoryFields.itemForm(body)
        val saved = validated { itemService.create(form, owner(principal), canEditRawLua(principal)) }
        ApiV1.target(request, saved.id)
        log.info("API token {} ({}): item {} created", principal.tokenId, principal.displayPrefix, saved.name)
        ResponseEntity.status(HttpStatus.CREATED).body(itemDto(saved, canEditRawLua(principal)) + ("nextStep" to DRAFT_HINT))
    }

    /** Nur die gesendeten Felder ändern sich; `name` im Rumpf benennt um. */
    @Transactional
    @PatchMapping("/items/{name}")
    fun updateItem(
        authentication: Authentication,
        @PathVariable name: String,
        @RequestBody body: Map<String, Any?>,
        request: HttpServletRequest,
    ): Map<String, Any?> = ApiV1.logged(request) {
        val principal = ApiV1.principal(authentication)
        requireItems(principal)
        val item = findItem(name)
        ApiV1.target(request, item.id)
        val raw = canEditRawLua(principal)
        requireRawLuaRight(principal, sent = body.containsKey("rawLua"))
        val merged = ApiV1InventoryFields.merge(ApiV1InventoryFields.itemValues(item, raw), body, ApiV1InventoryFields.ITEM_FIELDS)
        val form = ApiV1InventoryFields.itemForm(merged)
        val saved = validated { itemService.update(item.id!!, form, owner(principal), raw) }
        log.info("API token {} ({}): item {} updated", principal.tokenId, principal.displayPrefix, saved.name)
        itemDto(saved, raw) + ("nextStep" to DRAFT_HINT)
    }

    /** Wie „Löschen" im Browser: die Zeile geht, ein Platzhalter (`PendingRemoval`) trägt die Löschung durch den Workflow. */
    @Transactional
    @DeleteMapping("/items/{name}")
    fun deleteItem(authentication: Authentication, @PathVariable name: String, request: HttpServletRequest): Map<String, Any?> =
        ApiV1.logged(request) {
            val principal = ApiV1.principal(authentication)
            requireItems(principal)
            val item = findItem(name)
            ApiV1.target(request, item.id)
            itemService.delete(item.id!!)
            log.info("API token {} ({}): item {} deleted", principal.tokenId, principal.displayPrefix, item.name)
            linkedMapOf("name" to item.name, "deleted" to true, "nextStep" to REMOVAL_HINT)
        }

    /** Was steht wo im Workflow — nur die Bereiche, für die der Besitzer das Recht hat. */
    @Transactional(readOnly = true)
    @GetMapping("/inventory/status")
    fun status(authentication: Authentication): Map<String, Any?> {
        val p = ApiV1.principal(authentication).permissions
        val areas = linkedMapOf<String, Any?>()
        if (p.canManageItems) {
            areas["items"] = areaDto(itemService.getAll().map { it.name to it.publishState }, RemovalScope.ITEM)
        }
        if (p.canManageShops) {
            areas["shops"] = areaDto(shopService.allShops().map { it.shopKey to it.publishState }, RemovalScope.SHOP)
            areas["sellshops"] = areaDto(shopService.allSellShops().map { it.sellKey to it.publishState }, RemovalScope.SELL_SHOP)
        }
        if (p.canManageCrafting) {
            areas["crafting"] = areaDto(
                shopService.allCategories().map { "Kategorie ${it.catKey}" to it.publishState } +
                    shopService.allRecipes().map { "Rezept ${it.label.ifBlank { it.itemName }} (#${it.id})" to it.publishState } +
                    shopService.allWorkbenches().map { "Werkbank ${it.label} (#${it.id})" to it.publishState },
                RemovalScope.CRAFTING,
            )
        }
        return linkedMapOf(
            "areas" to areas,
            "generateDevAvailable" to (luaFileWriteService.target() != null),
            "workflow" to "DRAFT (gespeichert) → TESTING (auf dem Testserver, nach generate-dev) → REVIEW (Deploy-Anfrage, nach publish) → PUBLISHED (nach dem Transfer durch das Team)",
        )
    }

    /**
     * „Auf Dev generieren": schreibt alle sieben Inventar-Dateien auf den **Arbeitsserver** und setzt alle Entwürfe
     * auf TESTING — wie der Knopf, also auch die Entwürfe anderer (`ItemLuaDeployService.regenerateDev`).
     * Ohne Arbeitsserver mit Dateizugriff `422 NOT_CONFIGURED`.
     */
    @PostMapping("/inventory/generate-dev")
    fun generateDev(
        authentication: Authentication,
        @RequestBody(required = false) body: Map<String, Any?>?,
        request: HttpServletRequest,
    ): Map<String, Any?> = ApiV1.logged(request) {
        val principal = ApiV1.principal(authentication)
        ApiV1.requireRight(principal, "Items, Shops oder Crafting verwalten") {
            it.canManageItems || it.canManageShops || it.canManageCrafting
        }
        ApiV1.rejectUnknown(body.orEmpty(), emptySet())
        if (luaFileWriteService.target() == null) {
            throw ApiRequestException(422, "NOT_CONFIGURED", LuaFileWriteService.NO_TARGET)
        }
        rateLimiter.tryAcquire("inventory-generate:${principal.tokenId}", GENERATES_PER_HOUR, ApiV1.HOUR_SECONDS)?.let { retry ->
            throw ApiV1.rateLimited(retry, "Höchstens $GENERATES_PER_HOUR Generier-Läufe je Stunde und Token. In $retry s erneut versuchen.")
        }
        // Data Lua and numbers are checked before the first write: after an error nothing is written.
        val result = try {
            itemLuaDeployService.regenerateDev("API-Token ${principal.displayPrefix}")
        } catch (e: IllegalArgumentException) {
            throw ApiRequestException(422, "GENERATE_ABORTED", "Generieren abgebrochen, nichts geschrieben: ${e.message}")
        }
        val text = result.text(messages, Locale.GERMAN)
        if (!result.written) throw ApiRequestException(422, "GENERATE_FAILED", text)
        val marked = workflowService.markAllTesting()
        log.info("API token {} ({}): inventory generated on dev, {} entries set to TESTING",
            principal.tokenId, principal.displayPrefix, marked)
        linkedMapOf(
            "written" to true,
            "message" to text,
            "markedTesting" to marked,
            "nextStep" to "Auf dem Testserver prüfen. Manche Resources lesen ihre Config erst beim Neustart. " +
                "Danach POST /api/v1/inventory/publish je Bereich.",
        )
    }

    /**
     * „Veröffentlichen" eines Bereichs: TESTING → REVIEW (samt gemerkter Löschungen) und eine Deploy-Anfrage mit
     * denselben Pfaden, derselben Kategorie und Sichtbarkeit wie im Browser. Die Anfrage zählt zu den API-Grenzen
     * von `POST /deploy-requests` (10 je Stunde, 20 offene).
     */
    @Transactional
    @PostMapping("/inventory/publish")
    fun publish(
        authentication: Authentication,
        @RequestBody body: Map<String, Any?>,
        request: HttpServletRequest,
    ): ResponseEntity<Map<String, Any?>> = ApiV1.logged(request) {
        val principal = ApiV1.principal(authentication)
        val input = parsePublish(body)
        ApiV1.requireRight(principal, input.area.right) { input.area.allowed(principal) }

        val pending = testingCount(input.area)
        if (pending == 0) {
            throw ApiRequestException(409, "NOTHING_TESTING",
                "Im Bereich ${input.area.name} steht nichts auf TESTING. Erst speichern, dann POST /api/v1/inventory/generate-dev.")
        }
        val route = try {
            deployRoutes.publishing()
        } catch (e: DeployRouteException) {
            throw ApiRequestException(422, "NOT_CONFIGURED", e.message ?: "Quell- oder Zielserver fehlt.")
        }
        val paths = publishPaths.paths(input.area.file, route)
        if (paths.isEmpty()) {
            if (input.area == Area.ITEMS && publishPaths.itemsViaDatabase(route)) {
                throw ApiRequestException(409, "DATABASE_ROUTE",
                    "${route.target.name} bekommt Items über den Datenbank-Weg: keine Deploy-Anfrage nötig. Die getestete " +
                        "Liste dort im Panel unter „Items in der Spiel-Datenbank“ veröffentlichen (/fivem/items/database).")
            }
            throw ApiRequestException(422, "NOT_CONFIGURED",
                "Für ${input.area.name} ist auf ${route.source?.name ?: route.target.name} kein Dateipfad eingestellt " +
                    "(Einstellungen → Server → Inventar).")
        }
        limits.check(principal, "neue Deploy-Anfragen")
        val owner = owner(principal)
        val changeType = if (input.area == Area.ITEMS) itemService.testingChangeType() else DeployChangeType.CHANGED
        val promoted = when (input.area) {
            Area.ITEMS -> itemService.publishTesting()
            Area.SHOPS -> shopService.publishShops()
            Area.SELLSHOPS -> shopService.publishSells()
            Area.CRAFTING -> shopService.publishCrafting()
        }
        val saved = deployRequestService.createRequest(
            filePaths = paths.joinToString("\n"),
            changelogMessage = input.changelogMessage,
            devNote = input.devNote,
            category = DeployCategory.SCRIPT,
            changeType = changeType,
            createdBy = owner,
            route = route,
            planeTickets = input.planeTickets,
            visibility = ApiV1.visibility(input.changelogInternal),
            createdViaTokenId = principal.tokenId,
        )
        ApiV1.target(request, saved.id)
        log.info("API token {} ({}): {} published ({} entries), deploy request {}",
            principal.tokenId, principal.displayPrefix, input.area, promoted, saved.id)
        runCatching { planeDeploySyncService.onCreated(saved) }
            .onFailure { log.warn("Deploy request {}: Plane sync failed: {}", saved.id, it.message) }

        ResponseEntity.status(HttpStatus.CREATED).body<Map<String, Any?>>(linkedMapOf(
            "area" to input.area.name,
            "promoted" to promoted,
            "deployRequestId" to saved.id,
            "status" to saved.status.name,
            "filePaths" to saved.filePaths.lines(),
            "changelogPoints" to saved.changelogMessage.lines().filter { it.isNotBlank() },
            "changelogInternal" to input.changelogInternal,
            "panelUrl" to ApiV1.deployPageUrl(mainConfig),
            "nextStep" to "Freigabe und Übertragung auf den Live-Server macht das Team im Panel (/deploy). " +
                "Lesen mit GET /api/v1/deploy-requests/${saved.id} (Scope deploy:read).",
        ))
    }

    data class PublishInput(
        val area: Area,
        val changelogMessage: String,
        val devNote: String?,
        val changelogInternal: Boolean,
        val planeTickets: Set<String>,
    )

    internal fun parsePublish(body: Map<String, Any?>): PublishInput {
        ApiV1.rejectUnknown(body, PUBLISH_FIELDS)
        val area = ApiV1.enumValue<Area>(body, "area", required = true)!!
        val changelog = ApiV1.changelogText(body, "changelogMessage", required = true)!!
        val devNote = ApiV1.checkDevNote(ApiV1InventoryFields.str(body, "devNote"))
        val tickets = ApiV1.planeTickets(body) ?: emptySet()
        return PublishInput(area, changelog, devNote, ApiV1.bool(body, "changelogInternal") ?: false, tickets)
    }

    private fun requireItems(p: ApiPrincipal) = ApiV1.requireRight(p, "Items verwalten") { it.canManageItems }

    private fun findItem(name: String): ItemDefinition = itemRepository.findByName(name.trim()) ?: notFound("Item", name)

    private fun owner(p: ApiPrincipal): WebUser = ApiV1.owner(webUserRepository, p)

    private fun parseState(raw: String): PublishState =
        PublishState.entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) }
            ?: throw ApiRequestException(400, "INVALID_PARAMETER",
                "Parameter „state“: erlaubt ${PublishState.entries.joinToString(", ") { it.name }}.")

    private fun testingCount(area: Area): Int = when (area) {
        Area.ITEMS -> itemService.testingItems().size + itemService.testingRemovals().size
        Area.SHOPS -> shopService.testingShops().size + shopService.testingRemovals(RemovalScope.SHOP).size
        Area.SELLSHOPS -> shopService.testingSells().size + shopService.testingRemovals(RemovalScope.SELL_SHOP).size
        Area.CRAFTING -> shopService.testingCategories().size + shopService.testingRecipes().size +
            shopService.testingWorkbenches().size + shopService.testingRemovals(RemovalScope.CRAFTING).size
    }

    private fun areaDto(entries: List<Pair<String, PublishState>>, scope: RemovalScope): Map<String, Any?> = linkedMapOf(
        "counts" to PublishState.entries.associate { s -> s.name to entries.count { it.second == s } },
        "drafts" to entries.filter { it.second == PublishState.DRAFT }.map { it.first }.sorted().take(LIST_LIMIT),
        "testing" to entries.filter { it.second == PublishState.TESTING }.map { it.first }.sorted().take(LIST_LIMIT),
        "review" to entries.filter { it.second == PublishState.REVIEW }.map { it.first }.sorted().take(LIST_LIMIT),
        "testingRemovals" to shopService.testingRemovals(scope).map { it.entryKey },
    )

    private fun itemSummary(i: ItemDefinition): Map<String, Any?> = linkedMapOf(
        "id" to i.id, "name" to i.name, "label" to i.label, "weight" to i.weight, "stackable" to i.stackable,
        "consumable" to i.consumable, "consumeType" to i.consumeType?.name, "devcoreEnabled" to i.devcoreEnabled,
        "smokeCategory" to i.smokeCategory?.name, "image" to i.image, "publishState" to i.publishState.name,
        "updatedAt" to ApiV1.iso(i.updatedAt),
    )

    private fun itemDto(i: ItemDefinition, withRawLua: Boolean): Map<String, Any?> =
        linkedMapOf<String, Any?>("id" to i.id).apply {
            putAll(ApiV1InventoryFields.itemValues(i, withRawLua))
            if (!withRawLua && !i.rawLua.isNullOrBlank()) put("rawLuaHidden", true)
            put("image", i.image)
            put("rawOnly", i.rawOnly)
            put("publishState", i.publishState.name)
            put("createdAt", ApiV1.iso(i.createdAt))
            put("updatedAt", ApiV1.iso(i.updatedAt))
            put("updatedBy", i.updatedBy?.user?.username)
        }

    companion object {
        const val GENERATES_PER_HOUR = 6
        private const val LIST_LIMIT = 200
        val PUBLISH_FIELDS = setOf("area", "changelogMessage", "devNote", "changelogInternal", "planeTickets")
        const val REMOVAL_HINT = "Gelöscht. Die Löschung steht als Platzhalter auf DRAFT; mit POST /api/v1/inventory/generate-dev " +
            "auf den Testserver bringen, danach POST /api/v1/inventory/publish."
    }
}
