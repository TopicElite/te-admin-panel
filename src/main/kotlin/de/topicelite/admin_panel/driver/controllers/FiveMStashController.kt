package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.gameserver.GameDataPage
import de.topicelite.admin_panel.gameschema.CharacterId
import de.topicelite.admin_panel.gameschema.CharacterIds
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.services.fivem.CharacterChangeNoteService
import de.topicelite.admin_panel.services.fivem.FiveMStashService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import org.slf4j.LoggerFactory
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.servlet.mvc.support.RedirectAttributes

/**
 * Lager (ox_inventory-Stashes): Suche, Detailansicht, Item entfernen.
 *
 * Ein Lager ist über `(name, owner)` eindeutig. Beide kommen als **Query-Parameter**, nicht als
 * Pfadteil: Lagernamen sind freier Text aus fremden Resources (Leerzeichen, Umlaute, Schrägstriche).
 *
 * Rechte: `canViewFiveMStashes` zum Ansehen, `canRemoveItemFromFiveMStash` zum Entfernen — bewusst
 * getrennt von `canViewFiveMCharacterDetails`/`canRemoveItemForFiveMCharacter`, weil hier auch
 * Fraktions- und Firmenlager liegen, die an keinem einzelnen Charakter hängen.
 */
@Controller
@GameDataPage
@RequestMapping("/fivem/stash")
class FiveMStashController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val fiveMStashService: FiveMStashService,
    private val characterChangeNoteService: CharacterChangeNoteService,
    private val characterIds: CharacterIds,
    private val messages: PanelMessages,
) {
    private val logger = LoggerFactory.getLogger(FiveMStashController::class.java)

    companion object {
        private const val PAGE_SIZE = 25
    }

    @GetMapping
    fun stash(
        model: Model,
        authentication: Authentication,
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(required = false) name: String?,
        @RequestParam(required = false) ownerName: String?,
        @RequestParam(required = false) item: String?,
        @RequestParam(required = false) linked: String?,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canViewFiveMStashes) return NO_PERMISSION

        val safePage = page.coerceAtLeast(0)
        val (stashes, total) = fiveMStashService.searchPaged(safePage, PAGE_SIZE, name, ownerName, item, linked)

        model.addAttribute("webUser", webUser)
        model.addAttribute("stashes", stashes)
        model.addAttribute("total", total)
        model.addAttribute("currentPage", safePage)
        model.addAttribute("totalPages", if (total == 0L) 0 else ((total - 1) / PAGE_SIZE + 1).toInt())
        model.addAttribute("hasFilter", !name.isNullOrBlank() || !ownerName.isNullOrBlank() || !item.isNullOrBlank() || !linked.isNullOrBlank())
        model.addAttribute("filter_name", name ?: "")
        model.addAttribute("filter_ownerName", ownerName ?: "")
        model.addAttribute("filter_item", item ?: "")
        model.addAttribute("filter_linked", linked ?: "")
        return "fivem/stash"
    }

    @GetMapping("/view")
    fun stashDetail(
        model: Model,
        authentication: Authentication,
        @RequestParam name: String,
        @RequestParam(defaultValue = "") owner: String,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canViewFiveMStashes) return NO_PERMISSION

        val stash = fiveMStashService.getStash(name, owner) ?: return "redirect:/fivem/stash?notFound"

        model.addAttribute("webUser", webUser)
        model.addAttribute("stash", stash)
        return "fivem/stash-detail"
    }

    /**
     * Ergebnis als Flash-Attribut (`stashMessage`/`stashMessageOk`): die Meldung nennt den Weg
     * (live im Spiel oder Datenbank) und passt nicht in einen Query-Parameter.
     */
    @PostMapping("/remove-item")
    fun postRemoveItem(
        authentication: Authentication,
        redirectAttributes: RedirectAttributes,
        @RequestParam name: String,
        @RequestParam(defaultValue = "") owner: String,
        @RequestParam slot: Int,
        @RequestParam count: Int,
        @RequestParam item: String,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canRemoveItemFromFiveMStash) return NO_PERMISSION

        val stash = fiveMStashService.getStash(name, owner) ?: return "redirect:/fivem/stash?notFound"
        val result = fiveMStashService.removeItem(stash.name, stash.owner, slot, count, item)

        if (result.success) {
            val change = "Item aus Lager entfernt: ${result.count}x ${result.itemName} (Lager „${stash.name}“, Slot $slot, " +
                "${if (result.live) "live im Spiel" else "Datenbank"})"
            // Geteilte Lager gehören keinem Charakter — dort gibt es keine Nutzerakte, es bleibt beim Log.
            logger.info("[STASH] {} by {} — owner: {}", change, webUser.user.username, stash.owner.ifBlank { "—" })
            val hash = stash.ownerName?.let { characterIds.playerLicenseHash(stash.owner) }
            val ownerId = CharacterId.orNull(stash.owner)
            if (hash != null && ownerId != null) {
                characterChangeNoteService.note(hash, ownerId, stash.ownerName, webUser.user, change)
            }
        }

        redirectAttributes.addFlashAttribute("stashMessage", messages.get(result.message))
        redirectAttributes.addFlashAttribute("stashMessageOk", result.success)
        // addAttribute statt String-Verkettung: Spring kodiert Name und Besitzer für die Redirect-URL.
        redirectAttributes.addAttribute("name", stash.name)
        redirectAttributes.addAttribute("owner", stash.owner)
        return "redirect:/fivem/stash/view"
    }
}
