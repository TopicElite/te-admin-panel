package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.branding.ImageFormat
import de.topicelite.admin_panel.branding.ImageInspector
import de.topicelite.admin_panel.services.deploy.DeployRouteException
import de.topicelite.admin_panel.services.deploy.DeployRoutes
import de.topicelite.admin_panel.utils.ChangelogLines
import de.topicelite.admin_panel.gameserver.files.FileAccessException
import de.topicelite.admin_panel.i18n.InvalidInputException
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.inventory.images.ItemImageNames
import de.topicelite.admin_panel.inventory.images.ItemImageUnavailable
import de.topicelite.admin_panel.inventory.images.ItemImages
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.enums.ChangelogVisibility
import de.topicelite.admin_panel.enums.ConsumeType
import de.topicelite.admin_panel.enums.DeployCategory
import de.topicelite.admin_panel.enums.SmokeCategory
import de.topicelite.admin_panel.services.database.DeployRequestService
import de.topicelite.admin_panel.services.fivem.ConsumeDefaults
import de.topicelite.admin_panel.services.fivem.ItemDefinitionService
import de.topicelite.admin_panel.services.fivem.InventoryWorkflowService
import de.topicelite.admin_panel.services.fivem.ItemForm
import de.topicelite.admin_panel.services.fivem.ItemImageVersionService
import de.topicelite.admin_panel.services.fivem.ItemLuaDeployService
import de.topicelite.admin_panel.services.fivem.SmokeDefaults
import de.topicelite.admin_panel.inventory.InventoryFile
import de.topicelite.admin_panel.inventory.InventoryPublishPaths
import de.topicelite.admin_panel.inventory.ItemRawLua
import de.topicelite.admin_panel.inventory.extensions.BasicneedsExtension
import de.topicelite.admin_panel.inventory.extensions.ItemEditorSection
import de.topicelite.admin_panel.inventory.extensions.ItemExtensionSettings
import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerRoles
import de.topicelite.admin_panel.gameserver.ServerRole
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Controller
import org.springframework.security.core.Authentication
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.multipart.MultipartFile
import org.springframework.web.servlet.mvc.support.RedirectAttributes
import de.topicelite.admin_panel.settings.AuditActor

/** Items of the inventory panel `/fivem/items`: editor, image upload, generate on dev, publish. */
@Controller
class ItemManagementController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val itemDefinitionService: ItemDefinitionService,
    private val itemLuaDeployService: ItemLuaDeployService,
    private val publishPaths: InventoryPublishPaths,
    private val deployRequestService: DeployRequestService,
    private val deployRoutes: DeployRoutes,
    private val inventoryWorkflowService: InventoryWorkflowService,
    private val itemImageVersionService: ItemImageVersionService,
    private val itemImages: ItemImages,
    private val messages: PanelMessages,
    private val extensionSettings: ItemExtensionSettings,
    private val roles: GameServerRoles,
) {
    private val logger = LoggerFactory.getLogger(ItemManagementController::class.java)

    @GetMapping("/fivem/items")
    fun list(
        model: Model,
        authentication: Authentication,
        @RequestParam(required = false) selectedId: Long?,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageItems) return NO_PERMISSION

        val items = itemDefinitionService.getAll()
        val selected = selectedId?.let { itemDefinitionService.getById(it) }

        model.addAttribute("webUser", webUser)
        model.addAttribute("items", items)
        model.addAttribute("selectedItem", selected)
        model.addAttribute("testingItems", itemDefinitionService.testingItems())
        model.addAttribute("testingRemovals", itemDefinitionService.testingRemovals())
        model.addAttribute("canEditRawLua", canEditRawLua(webUser))
        model.addAttribute("itemImageUploadProblem", itemImages.uploadProblem()?.let(messages::get))
        // Food/drink presets — the same values the generator uses as defaults
        model.addAttribute("consumeDefaults", ConsumeDefaults)
        // devcore_smoke: templates per kind/category (preset + placeholder), the generator uses the same
        model.addAttribute("smokeDefaultsJson", SmokeDefaults.json)
        model.addAttribute("smokeCategories", SmokeCategory.entries)
        // Extensions per server: only sections enabled on the working or target server (docs/items.md)
        val servers = editorServers()
        val sections = extensionSettings.editorSections(servers)
        model.addAttribute("editorSections", sections.map { it.name }.toSet())
        model.addAttribute("sectionsHidden", sections.size < ItemEditorSection.entries.size)
        model.addAttribute("consumeViaBasicneeds", servers.any { extensionSettings.isEnabled(it, BasicneedsExtension.KEY) })
        model.addAttribute("codeServers", servers.filter { extensionSettings.codeAllowed(it) }.joinToString { it.name })
        return "inventory/items"
    }

    @PostMapping("/fivem/items")
    fun create(
        @RequestParam form: Map<String, String>,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageItems) return NO_PERMISSION

        return try {
            val item = itemDefinitionService.create(parseForm(form, editorSections()), webUser, canEditRawLua(webUser))
            redirectAttributes.addFlashAttribute("success", messages.get("inventory.items.msg.created", item.name, workshopName()))
            "redirect:/fivem/items?selectedId=${item.id}"
        } catch (e: IllegalArgumentException) {
            redirectAttributes.addFlashAttribute("error", messages.get(InvalidInputException.problemOf(e)))
            "redirect:/fivem/items"
        }
    }

    @PostMapping("/fivem/items/{id}/edit")
    fun update(
        @PathVariable id: Long,
        @RequestParam form: Map<String, String>,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageItems) return NO_PERMISSION

        return try {
            val saved = itemDefinitionService.update(id, parseForm(form, editorSections()), webUser, canEditRawLua(webUser))
            redirectAttributes.addFlashAttribute("success", messages.get("inventory.items.msg.saved", workshopName()))
            withheldCodeWarning(saved.name, saved.rawLua)?.let { redirectAttributes.addFlashAttribute("warning", it) }
            // item-editor.js discards the browser draft of this item on this flag. Not detected via the success
            // banner: the image upload sets it too, and there the form draft is not saved.
            redirectAttributes.addFlashAttribute("savedItemId", id)
            itemPage(id)
        } catch (e: IllegalArgumentException) {
            redirectAttributes.addFlashAttribute("error", messages.get(InvalidInputException.problemOf(e)))
            itemPage(id)
        }
    }

    @PostMapping("/fivem/items/{id}/delete")
    fun delete(
        @PathVariable id: Long,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageItems) return NO_PERMISSION

        itemDefinitionService.delete(id)
        redirectAttributes.addFlashAttribute("success", messages.get("inventory.items.msg.deleted", workshopName()))
        return "redirect:/fivem/items"
    }

    @PostMapping("/fivem/items/{id}/image")
    fun uploadImage(
        @PathVariable id: Long,
        @RequestParam("image") image: MultipartFile,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageItems) return NO_PERMISSION

        val item = itemDefinitionService.getById(id)
            ?: return "redirect:/fivem/items".also {
                redirectAttributes.addFlashAttribute("error", messages.get("inventory.items.error.not-found"))
            }

        val bytes = lazy { image.bytes }
        val name = ItemImageNames.pngOf(item.name)
        imageProblem(image, bytes, name, item.name)?.let {
            redirectAttributes.addFlashAttribute("error", it)
            return itemPage(id)
        }
        val fileName = name ?: return itemPage(id)

        return try {
            // Target is the configured source (Settings → Item images); without a write path its hint is shown.
            itemImages.store(fileName, bytes.value)
            itemDefinitionService.setImage(id, fileName)
            // New image address (?v=), otherwise every browser keeps showing its old copy.
            itemImageVersionService.bump()
            redirectAttributes.addFlashAttribute("success", messages.get("inventory.items.image.msg.uploaded", fileName, UiMessage(itemImages.source().labelKey)))
            itemPage(id)
        } catch (e: ItemImageUnavailable) {
            redirectAttributes.addFlashAttribute("error", messages.get("inventory.items.image.error.not-uploaded", e.problem))
            itemPage(id)
        } catch (e: FileAccessException) {
            redirectAttributes.addFlashAttribute("error", messages.get("inventory.items.image.error.not-uploaded", e.userMessage))
            itemPage(id)
        } catch (e: Exception) {
            logger.error("Image upload failed: {}", e.message, e)
            redirectAttributes.addFlashAttribute("error", messages.get("inventory.items.image.error.failed", e.message.orEmpty()))
            itemPage(id)
        }
    }

    @PostMapping("/fivem/items/regenerate")
    fun regenerate(
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageItems) return NO_PERMISSION

        // The generator refuses non-numbers and code in data blocks before the first write, so nothing is
        // written. This controller has no IllegalArgumentException handler.
        val result = try {
            itemLuaDeployService.regenerateDev(AuditActor.of(webUser))
        } catch (e: IllegalArgumentException) {
            ItemLuaDeployService.DevWriteResult.aborted(e)
        }
        if (result.written) inventoryWorkflowService.markAllTesting()
        redirectAttributes.addFlashAttribute(if (result.written) "success" else "error", result.text(messages))
        return "redirect:/fivem/items"
    }

    @PostMapping("/fivem/items/publish")
    fun publish(
        @RequestParam changelogMessage: String,
        @RequestParam(required = false) devNote: String?,
        @RequestParam(required = false, defaultValue = "false") changelogInternal: Boolean,
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageItems) return NO_PERMISSION

        ChangelogLines.problemMessage(changelogMessage)?.let {
            redirectAttributes.addFlashAttribute("error", messages.get(it))
            return "redirect:/fivem/items"
        }

        val route = try {
            deployRoutes.publishing()
        } catch (e: DeployRouteException) {
            redirectAttributes.addFlashAttribute("error", messages.get(e.ui))
            return "redirect:/fivem/items"
        }
        if (itemDefinitionService.testingItems().isEmpty() && itemDefinitionService.testingRemovals().isEmpty()) {
            redirectAttributes.addFlashAttribute("error", messages.get("inventory.publish.nothing", workshopName()))
            return "redirect:/fivem/items"
        }
        // Deploy request (governance), shown in /deploy for approval. If the target takes its items over the database
        // route, the item file is not part of it: the items go through "Items into the game DB" (/fivem/items/database),
        // which has its own approval right, revisions and rollback. Without any other file (extensions switched on at
        // the target) no request is created and nothing moves to REVIEW: an empty request could never be carried out.
        val viaDatabase = publishPaths.itemsViaDatabase(route)
        val paths = publishPaths.paths(InventoryFile.ITEMS, route)
        if (paths.isEmpty()) {
            if (viaDatabase) {
                redirectAttributes.addFlashAttribute("success", messages.get("inventory.items.msg.database-route", route.target.name))
                return "redirect:/fivem/items/database"
            }
            redirectAttributes.addFlashAttribute("error", messages.get(publishPaths.missingNote(InventoryFile.ITEMS, route)))
            return "redirect:/fivem/items"
        }
        // Only items in status TESTING (actually on dev) move → REVIEW.
        val changeType = itemDefinitionService.testingChangeType()
        val count = itemDefinitionService.publishTesting()
        deployRequestService.createRequest(
            filePaths = paths.joinToString("\n"),
            changelogMessage = changelogMessage,
            devNote = devNote,
            category = DeployCategory.SCRIPT,
            changeType = changeType,
            createdBy = webUser,
            route = route,
            visibility = ChangelogVisibility.of(changelogInternal),
        )
        redirectAttributes.addFlashAttribute(
            "success",
            messages.get(if (viaDatabase) "inventory.items.msg.published-extensions" else "inventory.items.msg.published", count, route.target.name),
        )
        Flash.successLink("/deploy", "nav.deploy")
        return "redirect:/fivem/items"
    }

    /**
     * Why an upload is refused, or `null`. The content is checked, not the extension: the file is always called
     * `<name>.png` and depending on the source can be fetched without login. The item name becomes the file name,
     * a `../` in it would write anywhere as root; [fileName] is `null` for such names (capital letters stay allowed
     * for old names like `petrolCan`, new names are checked more strictly by ItemDefinitionService).
     */
    private fun imageProblem(image: MultipartFile, bytes: Lazy<ByteArray>, fileName: String?, itemName: String): String? = when {
        image.isEmpty -> messages.get("inventory.items.image.error.no-file")
        image.size > MAX_IMAGE_BYTES -> messages.get("inventory.items.image.error.too-large", MAX_IMAGE_BYTES / BYTES_PER_MB)
        ImageInspector.inspect(bytes.value)?.format != ImageFormat.PNG -> messages.get("inventory.items.image.error.png")
        fileName == null -> messages.get("inventory.items.image.error.name", itemName)
        else -> null
    }

    private fun itemPage(id: Long): String = "redirect:/fivem/items?selectedId=$id"

    /** Raw Lua: own right. Checked again on save — hiding it in the template protects nothing. */
    private fun canEditRawLua(webUser: WebUser): Boolean =
        webUser.permissions.canEditItemRawLua || webUser.administrator

    private fun workshopName(): Any = InventoryControllerBase.workshopName(roles)

    /** Working server and publish target: their extensions decide the editor's sections. */
    private fun editorServers(): List<GameServer> = listOfNotNull(
        roles.server(ServerRole.WORKSHOP),
        runCatching { deployRoutes.publishing().target }.getOrNull(),
    ).distinctBy { it.id }

    private fun editorSections(): Set<ItemEditorSection> = extensionSettings.editorSections(editorServers())

    /** Hint when raw Lua contains functions a server (code off) does not receive; the data part still goes. */
    private fun withheldCodeWarning(name: String, rawLua: String?): String? {
        val raw = runCatching { ItemRawLua.split(rawLua) }.getOrNull()?.takeIf { it.hasCode } ?: return null
        val off = editorServers().filterNot { extensionSettings.codeAllowed(it) }.takeIf { it.isNotEmpty() } ?: return null
        return messages.get("item.editor.raw.withheld", name, raw.codeKeys.joinToString(), off.joinToString { it.name })
    }

    private fun parseForm(form: Map<String, String>, sections: Set<ItemEditorSection>?): ItemForm {
        fun str(key: String): String? = form[key]?.trim()?.takeIf { it.isNotBlank() }
        fun int(key: String): Int? = str(key)?.toIntOrNull()
        fun bool(key: String): Boolean = form[key] == "true" || form[key] == "on"
        // Accept a comma as decimal separator — input like "0,3"
        fun dbl(key: String): Double? = str(key)?.replace(',', '.')?.toDoubleOrNull()

        val consumeType = str("consumeType")?.let {
            runCatching { ConsumeType.valueOf(it.uppercase()) }.getOrNull()
        }
        return ItemForm(
            name = form["name"].orEmpty(),
            label = form["label"].orEmpty(),
            weight = int("weight") ?: 0,
            stackable = bool("stackable"),
            closeOnUse = bool("closeOnUse"),
            description = str("description"),
            degradeMinutes = int("degradeMinutes"),
            rawLua = str("rawLua"),
            consumable = bool("consumable"),
            consumeType = consumeType,
            consumeStatus = int("consumeStatus"),
            consumeProp = str("consumeProp"),
            consumeRemove = bool("consumeRemove"),
            consumeAnimOverride = str("consumeAnimOverride"),
            devcoreEnabled = bool("devcoreEnabled"),
            devcoreType = str("devcoreType"),
            devcoreSize = int("devcoreSize"),
            devcoreStatus = int("devcoreStatus"),
            devcoreAlcohol = str("devcoreAlcohol")?.toDoubleOrNull(),
            devcoreStress = int("devcoreStress"),
            devcoreBiteMin = int("devcoreBiteMin"),
            devcoreBiteMax = int("devcoreBiteMax"),
            devcorePropAnimLua = str("devcorePropAnimLua"),
            smokeCategory = str("smokeCategory")?.let { runCatching { SmokeCategory.valueOf(it) }.getOrNull() },
            smokeType = str("smokeType"),
            smokeProp = str("smokeProp"),
            smokePropAlt = str("smokePropAlt"),
            smokeSize = dbl("smokeSize"),
            smokeBurnAmount = dbl("smokeBurnAmount"),
            smokeBurnSeconds = int("smokeBurnSeconds"),
            smokeExhaleMin = int("smokeExhaleMin"),
            smokeExhaleMax = int("smokeExhaleMax"),
            smokeExhaleAmount = dbl("smokeExhaleAmount"),
            smokeScreenEffect = bool("smokeScreenEffect"),
            smokeScreenIntensity = int("smokeScreenIntensity"),
            smokeScreenFx = str("smokeScreenFx"),
            smokeShakeCam = bool("smokeShakeCam"),
            smokeCoughChance = int("smokeCoughChance"),
            smokeStress = int("smokeStress"),
            smokeArmor = int("smokeArmor"),
            smokeHigh = int("smokeHigh"),
            smokeAllowedItems = str("smokeAllowedItems"),
            smokeQuantity = int("smokeQuantity"),
            smokeItemInPack = str("smokeItemInPack"),
            smokeDurabilityMin = int("smokeDurabilityMin"),
            smokeDurabilityMax = int("smokeDurabilityMax"),
            smokeRollingItems = str("smokeRollingItems"),
            smokeLua = str("smokeLua"),
            sections = sections,
        )
    }

    private companion object {
        /** The multipart limit is set for the import area (64 MB); item images stay small. */
        const val BYTES_PER_MB = 1024L * 1024
        const val MAX_IMAGE_BYTES = 10L * BYTES_PER_MB
    }
}
