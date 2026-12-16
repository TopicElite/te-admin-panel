package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.gameserver.GameDataPage
import de.topicelite.admin_panel.gameschema.CharacterLinks
import de.topicelite.admin_panel.gameschema.CharacterId
import de.topicelite.admin_panel.entities.WebUser
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.models.fiveMDatabase.PhoneAppResult
import de.topicelite.admin_panel.models.fiveMDatabase.PhoneOwner
import de.topicelite.admin_panel.models.fiveMDatabase.PhoneSocialApp
import de.topicelite.admin_panel.services.fivem.FiveMPhoneAppsService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import org.springframework.format.annotation.DateTimeFormat
import org.springframework.http.HttpStatus
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.ui.Model
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.ModelAttribute
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.server.ResponseStatusException
import org.springframework.web.servlet.mvc.support.RedirectAttributes
import java.time.LocalDate

/**
 * Handy-Apps eines Charakters (LB-Phone): `/fivem/character/{id}/phone?tab=…` (Kennung als URL-Token, `CharacterLinks`).
 *
 * Rechte: Ansehen braucht `canViewFiveMCharacterDetails` **und** `canViewFiveMPhoneApps` (private
 * Chats — bewusst ein eigenes Recht), Ändern zusätzlich `canEditFiveMPhoneApps`. Geschrieben wird nur
 * offline; das prüft [FiveMPhoneAppsService] bei jeder Änderung selbst.
 *
 * Meldungen als Flash-Attribut (`phoneAppMessage`/`phoneAppMessageOk`): sie nennen den Backup-Dateinamen.
 */
@Controller
@GameDataPage
@RequestMapping("/fivem/character/{character}/phone")
class FiveMPhoneAppsController(
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val phoneAppsService: FiveMPhoneAppsService,
    private val messages: PanelMessages,
) {
    companion object {
        val TABS = listOf("contacts", "messages", "accounts", "wallet", "photos")
    }

    @ModelAttribute
    fun requireValidPath(@PathVariable character: String) {
        idOf(character)
    }

    private fun idOf(token: String): CharacterId = CharacterRouteSupport.idOf(token, messages)

    private fun canView(webUser: WebUser) =
        webUser.permissions.canViewFiveMCharacterDetails && webUser.permissions.canViewFiveMPhoneApps

    private fun base(character: String) = "${CharacterLinks.path(idOf(character))}/phone"

    @GetMapping
    fun phone(
        model: Model,
        authentication: Authentication,
        @PathVariable character: String,
        @RequestParam(required = false) tab: String?,
        @RequestParam(required = false) chat: Int?,
        @RequestParam(defaultValue = "0") page: Int,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!canView(webUser)) return NO_PERMISSION
        val owner = phoneAppsService.owner(idOf(character)) ?: return "redirect:/fivem/characters?notFound"
        val activeTab = tab?.takeIf { it in TABS } ?: "contacts"

        model.addAttribute("webUser", webUser)
        model.addAttribute("owner", owner)
        model.addAttribute("tab", activeTab)
        model.addAttribute("canEdit", webUser.permissions.canEditFiveMPhoneApps)
        model.addAttribute("base", base(character))

        val phone = owner.phoneNumber ?: return "fivem/phone"
        // Only the open tab is loaded: messages and photos quickly reach four digits per phone.
        when (activeTab) {
            "contacts" -> model.addAttribute("contacts", phoneAppsService.contacts(phone))
            "messages" -> addMessages(model, phone, chat)
            "accounts" -> addAccounts(model, phone)
            "wallet" -> addWallet(model, phone, owner)
            "photos" -> addPhotos(model, phone, page)
        }
        return "fivem/phone"
    }

    private fun addMessages(model: Model, phone: String, chat: Int?) {
        model.addAttribute("chats", phoneAppsService.chats(phone))
        model.addAttribute("chatLimit", FiveMPhoneAppsService.CHAT_LIMIT)
        if (chat == null) return
        val c = phoneAppsService.chat(phone, chat)
        model.addAttribute("chat", c)
        if (c != null) model.addAttribute("messages", phoneAppsService.messages(phone, chat))
        model.addAttribute("messageLimit", FiveMPhoneAppsService.MESSAGE_LIMIT)
    }

    private fun addAccounts(model: Model, phone: String) {
        model.addAttribute("accounts", phoneAppsService.socialAccounts(phone))
        model.addAttribute("tinder", phoneAppsService.tinder(phone))
        model.addAttribute("passwordMin", FiveMPhoneAppsService.PASSWORD_MIN)
        model.addAttribute("passwordMax", FiveMPhoneAppsService.PASSWORD_MAX)
    }

    private fun addWallet(model: Model, phone: String, owner: PhoneOwner) {
        model.addAttribute("crypto", phoneAppsService.crypto(owner.identifier))
        model.addAttribute("transactions", phoneAppsService.wallet(phone))
        model.addAttribute("walletLimit", FiveMPhoneAppsService.WALLET_LIMIT)
    }

    /** One page of photos; a page number beyond the end shows the last page. */
    private fun addPhotos(model: Model, phone: String, page: Int) {
        val total = phoneAppsService.photoCount(phone)
        val pages = if (total == 0) 0 else (total - 1) / FiveMPhoneAppsService.PHOTO_PAGE_SIZE + 1
        val safePage = page.coerceIn(0, (pages - 1).coerceAtLeast(0))
        model.addAttribute("photos", phoneAppsService.photos(phone, safePage))
        model.addAttribute("photoTotal", total)
        model.addAttribute("photoPage", safePage)
        model.addAttribute("photoPages", pages)
    }

    /**
     * Gemeinsamer Rahmen aller Änderungen: Recht prüfen, Besitzer laden, Ergebnis als Flash-Attribut,
     * zurück auf den Reiter (ggf. mit offenem Chat bzw. Fotoseite).
     */
    private fun change(
        authentication: Authentication,
        ra: RedirectAttributes,
        character: String,
        tab: String,
        extra: Map<String, Any> = emptyMap(),
        action: (PhoneOwner, User) -> PhoneAppResult,
    ): String {
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!canView(webUser) || !webUser.permissions.canEditFiveMPhoneApps) return NO_PERMISSION
        val owner = phoneAppsService.owner(idOf(character)) ?: return "redirect:/fivem/characters?notFound"
        val result = action(owner, webUser.user)
        ra.addFlashAttribute("phoneAppMessage", messages.get(result.message))
        ra.addFlashAttribute("phoneAppMessageOk", result.success)
        ra.addAttribute("tab", tab)
        extra.forEach { (k, v) -> ra.addAttribute(k, v) }
        return "redirect:${base(character)}"
    }

    private fun appOf(app: String): PhoneSocialApp =
        PhoneSocialApp.of(app) ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, messages.get("fivem.phone.unknown-app"))

    @PostMapping("/contact/save")
    fun saveContact(
        authentication: Authentication, ra: RedirectAttributes,
        @PathVariable character: String,
        @RequestParam(required = false) originalNumber: String?,
        @RequestParam number: String,
        @RequestParam(defaultValue = "") firstName: String,
        @RequestParam(defaultValue = "") lastName: String,
        @RequestParam(required = false) email: String?,
        @RequestParam(required = false) address: String?,
        @RequestParam(defaultValue = "false") favourite: Boolean,
    ) = change(authentication, ra, character, "contacts") { owner, user ->
        phoneAppsService.saveContact(owner, user, originalNumber, number, firstName, lastName, email, address, favourite)
    }

    @PostMapping("/contact/delete")
    fun deleteContact(
        authentication: Authentication, ra: RedirectAttributes,
        @PathVariable character: String,
        @RequestParam number: String,
    ) = change(authentication, ra, character, "contacts") { owner, user ->
        phoneAppsService.deleteContact(owner, user, number)
    }

    @PostMapping("/message/edit")
    fun editMessage(
        authentication: Authentication, ra: RedirectAttributes,
        @PathVariable character: String,
        @RequestParam channelId: Int, @RequestParam messageId: Int, @RequestParam content: String,
    ) = change(authentication, ra, character, "messages", mapOf("chat" to channelId)) { owner, user ->
        phoneAppsService.editMessage(owner, user, channelId, messageId, content)
    }

    @PostMapping("/message/delete")
    fun deleteMessage(
        authentication: Authentication, ra: RedirectAttributes,
        @PathVariable character: String,
        @RequestParam channelId: Int, @RequestParam messageId: Int,
    ) = change(authentication, ra, character, "messages", mapOf("chat" to channelId)) { owner, user ->
        phoneAppsService.deleteMessage(owner, user, channelId, messageId)
    }

    @PostMapping("/account/save")
    fun saveAccount(
        authentication: Authentication, ra: RedirectAttributes,
        @PathVariable character: String,
        @RequestParam app: String, @RequestParam username: String,
        @RequestParam(required = false) displayName: String?,
        @RequestParam(required = false) bio: String?,
        @RequestParam(defaultValue = "false") verified: Boolean,
        @RequestParam(name = "private", defaultValue = "false") isPrivate: Boolean,
    ) = change(authentication, ra, character, "accounts") { owner, user ->
        phoneAppsService.saveAccount(owner, user, appOf(app), username, displayName, bio, verified, isPrivate)
    }

    @PostMapping("/account/password")
    fun resetPassword(
        authentication: Authentication, ra: RedirectAttributes,
        @PathVariable character: String,
        @RequestParam app: String, @RequestParam username: String, @RequestParam password: String,
    ) = change(authentication, ra, character, "accounts") { owner, user ->
        phoneAppsService.resetPassword(owner, user, appOf(app), username, password)
    }

    @PostMapping("/account/logout")
    fun logout(
        authentication: Authentication, ra: RedirectAttributes,
        @PathVariable character: String,
        @RequestParam app: String, @RequestParam username: String,
    ) = change(authentication, ra, character, "accounts") { owner, user ->
        phoneAppsService.logout(owner, user, appOf(app), username)
    }

    @PostMapping("/tinder/save")
    fun saveTinder(
        authentication: Authentication, ra: RedirectAttributes,
        @PathVariable character: String,
        @RequestParam name: String,
        @RequestParam(required = false) bio: String?,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) dob: LocalDate?,
        @RequestParam(defaultValue = "false") active: Boolean,
    ) = change(authentication, ra, character, "accounts") { owner, user ->
        phoneAppsService.saveTinder(owner, user, name, bio, dob, active)
    }

    @PostMapping("/crypto/save")
    fun saveCrypto(
        authentication: Authentication, ra: RedirectAttributes,
        @PathVariable character: String,
        @RequestParam coin: String, @RequestParam amount: Double, @RequestParam invested: Int,
    ) = change(authentication, ra, character, "wallet") { owner, user ->
        phoneAppsService.saveCrypto(owner, user, coin, amount, invested)
    }

    @PostMapping("/crypto/delete")
    fun deleteCrypto(
        authentication: Authentication, ra: RedirectAttributes,
        @PathVariable character: String,
        @RequestParam coin: String,
    ) = change(authentication, ra, character, "wallet") { owner, user ->
        phoneAppsService.deleteCrypto(owner, user, coin)
    }

    @PostMapping("/wallet/delete")
    fun deleteWalletTransaction(
        authentication: Authentication, ra: RedirectAttributes,
        @PathVariable character: String,
        @RequestParam id: Int,
    ) = change(authentication, ra, character, "wallet") { owner, user ->
        phoneAppsService.deleteWalletTransaction(owner, user, id)
    }

    @PostMapping("/photo/delete")
    fun deletePhoto(
        authentication: Authentication, ra: RedirectAttributes,
        @PathVariable character: String,
        @RequestParam id: Int, @RequestParam(defaultValue = "0") page: Int,
    ) = change(authentication, ra, character, "photos", mapOf("page" to page)) { owner, user ->
        phoneAppsService.deletePhoto(owner, user, id)
    }
}
