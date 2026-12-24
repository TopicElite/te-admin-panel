package de.topicelite.admin_panel.driver.controllers.api.v1

import de.topicelite.admin_panel.i18n.UiMessage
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
import de.topicelite.admin_panel.services.apitoken.ApiErrors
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

/**
 * Inventory via token, part 1 (`docs/api.md#inventory`): items, workflow state,
 * "generate on dev" and "publish". Shops, buyback and crafting: [ApiV1ShopCraftingController].
 *
 * Saves through the same service methods as `ItemManagementController` — all domain checks live there.
 * Every change lands as a draft (DRAFT); it reaches the test server only with `generate-dev`, and
 * `publish` only creates the deploy request. **Approving and transferring is not possible via token.**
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
    private val planeDeploySyncService: PlaneDeploySyncService,
    private val webUserRepository: WebUserRepository,
    private val rateLimiter: ApiTokenRateLimiter,
    private val mainConfig: MainConfig,
    private val luaFileWriteService: LuaFileWriteService,
) {
    private val log = LoggerFactory.getLogger(ApiV1InventoryController::class.java)
    private val limits = ApiDeployRequestLimits(rateLimiter, deployRequestRepository)

    /** Areas per "publish" button in the browser, with their right. */
    enum class Area(val right: String, val file: InventoryFile, val allowed: (ApiPrincipal) -> Boolean) {
        ITEMS("Manage items", InventoryFile.ITEMS, { it.permissions.canManageItems }),
        SHOPS("Manage shops", InventoryFile.SHOPS, { it.permissions.canManageShops }),
        SELLSHOPS("Manage shops", InventoryFile.SELLSHOPS, { it.permissions.canManageShops }),
        CRAFTING("Manage crafting", InventoryFile.CRAFTING, { it.permissions.canManageCrafting }),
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

    /** Only the sent fields change; `name` in the body renames. */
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

    /** Like "Delete" in the browser: the row goes, a placeholder (`PendingRemoval`) carries the deletion through the workflow. */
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

    /** What is where in the workflow — only the areas the owner has the right for. */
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
            "workflow" to "DRAFT (saved) → TESTING (on the test server, after generate-dev) → REVIEW (deploy request, after publish) → PUBLISHED (after the transfer by the team)",
        )
    }

    /**
     * "Generate on dev": writes all seven inventory files to the **working server** and sets all drafts to
     * TESTING — like the button, so other people's drafts too (`ItemLuaDeployService.regenerateDev`).
     * Without a working server with file access `422 NOT_CONFIGURED`.
     */
    @PostMapping("/inventory/generate-dev")
    fun generateDev(
        authentication: Authentication,
        @RequestBody(required = false) body: Map<String, Any?>?,
        request: HttpServletRequest,
    ): Map<String, Any?> = ApiV1.logged(request) {
        val principal = ApiV1.principal(authentication)
        ApiV1.requireRight(principal, "Manage items, shops or crafting") {
            it.canManageItems || it.canManageShops || it.canManageCrafting
        }
        ApiV1.rejectUnknown(body.orEmpty(), emptySet())
        if (luaFileWriteService.target() == null) {
            throw ApiRequestException(422, "NOT_CONFIGURED", ApiErrors.text(UiMessage("inventory.generate.no-target")))
        }
        rateLimiter.tryAcquire("inventory-generate:${principal.tokenId}", GENERATES_PER_HOUR, ApiV1.HOUR_SECONDS)?.let { retry ->
            throw ApiV1.rateLimited(retry, "At most $GENERATES_PER_HOUR generate runs per hour and token. Try again in $retry s.")
        }
        // Data Lua and numbers are checked before the first write: after an error nothing is written.
        val result = try {
            itemLuaDeployService.regenerateDev("API-Token ${principal.displayPrefix}")
        } catch (e: IllegalArgumentException) {
            throw ApiRequestException(422, "GENERATE_ABORTED", ItemLuaDeployService.DevWriteResult.aborted(e).parts.joinToString(" ", transform = ApiErrors::text))
        }
        val text = result.parts.joinToString(" ", transform = ApiErrors::text)
        if (!result.written) throw ApiRequestException(422, "GENERATE_FAILED", text)
        val marked = workflowService.markAllTesting()
        log.info("API token {} ({}): inventory generated on dev, {} entries set to TESTING",
            principal.tokenId, principal.displayPrefix, marked)
        linkedMapOf(
            "written" to true,
            "message" to text,
            "markedTesting" to marked,
            "nextStep" to "Check it on the test server. Some resources read their config only on a restart. " +
                "Then POST /api/v1/inventory/publish per area.",
        )
    }

    /**
     * "Publish" of an area: TESTING → REVIEW (including recorded deletions) and a deploy request with the same
     * paths, category and visibility as in the browser. The request counts towards the API limits of
     * `POST /deploy-requests` (10 per hour, 20 open).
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
                "Nothing in the area ${input.area.name} is in TESTING. Save first, then POST /api/v1/inventory/generate-dev.")
        }
        val route = try {
            deployRoutes.publishing()
        } catch (e: DeployRouteException) {
            throw ApiRequestException(422, "NOT_CONFIGURED", ApiErrors.text(e.ui))
        }
        val paths = publishPaths.paths(input.area.file, route)
        if (paths.isEmpty()) {
            if (input.area == Area.ITEMS && publishPaths.itemsViaDatabase(route)) {
                throw ApiRequestException(409, "DATABASE_ROUTE",
                    "${route.target.name} gets items through the database route: no deploy request needed. Publish the tested " +
                        "list there in the panel under “Items in the game database” (/fivem/items/database).")
            }
            throw ApiRequestException(422, "NOT_CONFIGURED",
                "No file path is set for ${input.area.name} on ${route.source?.name ?: route.target.name} " +
                    "(Settings → Servers → Inventory).")
        }
        limits.check(principal, "new deploy requests")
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
            "nextStep" to "The team approves it and transfers it to the live server in the panel (/deploy). " +
                "Read it with GET /api/v1/deploy-requests/${saved.id} (Scope deploy:read).",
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

    private fun requireItems(p: ApiPrincipal) = ApiV1.requireRight(p, "Manage items") { it.canManageItems }

    private fun findItem(name: String): ItemDefinition = itemRepository.findByName(name.trim()) ?: notFound("Item", name)

    private fun owner(p: ApiPrincipal): WebUser = ApiV1.owner(webUserRepository, p)

    private fun parseState(raw: String): PublishState =
        PublishState.entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) }
            ?: throw ApiRequestException(400, "INVALID_PARAMETER",
                "Parameter “state”: allowed: ${PublishState.entries.joinToString(", ") { it.name }}.")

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
        const val REMOVAL_HINT = "Deleted. The deletion waits as a placeholder in DRAFT; bring it to the test server with " +
            "POST /api/v1/inventory/generate-dev, then POST /api/v1/inventory/publish."
    }
}
