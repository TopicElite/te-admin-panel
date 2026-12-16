package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.discord.discordId
import de.topicelite.admin_panel.entities.UserNote
import de.topicelite.admin_panel.exceptions.UserNotFoundException
import de.topicelite.admin_panel.gameschema.CharacterId
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.models.fiveMDatabase.CharacterNameModel
import de.topicelite.admin_panel.services.database.UserNoteService
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.fivem.CharacterChangeResult
import de.topicelite.admin_panel.services.fivem.FiveMCharSlotService
import de.topicelite.admin_panel.services.fivem.FiveMUserService
import de.topicelite.admin_panel.services.login.DiscordOAuth2Service
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Controller
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.LocalDate

/**
 * Charaktere eines Spielers aus der Akte ändern: Slots (Multichar), Name, Geburtsdatum, Lizenz.
 */
@Controller
class UserCharacterController(
    private val userService: UserService,
    private val userNoteService: UserNoteService,
    private val discordOAuth2Service: DiscordOAuth2Service,
    private val fiveMUserService: FiveMUserService,
    private val fiveMCharSlotService: FiveMCharSlotService,
    private val messages: PanelMessages,
) {

    /**
     * Charakter-Slots eines Spielers setzen — bewusst nur hier im Panel, im IC-Menü gibt es dafür
     * keine Aktion. `@Transactional` ist Pflicht: `licenses1Ids` ist eine LAZY-Collection, und ohne
     * offene Session (`open-in-view=false`) fliegt eine LazyInitializationException.
     */
    @PostMapping("/user/{discordIdLong}/char-slots")
    @Transactional
    fun postCharSlots(
        @PathVariable discordIdLong: Long,
        @RequestParam slots: Int,
        authentication: Authentication,
    ): String {
        val redirectUrl = userView(discordIdLong)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canManageCharSlots) { return "$redirectUrl?noPermissionForCharSlots" }

        if (!fiveMCharSlotService.available()) { return "$redirectUrl?errorCharSlots" }
        if (slots < 1 || slots > FiveMCharSlotService.MAX_SLOTS) { return "$redirectUrl?errorCharSlotsRange" }

        return try {
            val user = userService.getByDiscordIdLong(accountOrNotFound(discordIdLong))
            val licenses = user.fiveMUser?.licenses1Ids?.toList().orEmpty()
            if (licenses.isEmpty()) return "$redirectUrl?errorCharSlotsNoLicense"

            val previous = fiveMCharSlotService.getSlots(licenses)
            val written = fiveMCharSlotService.setSlots(licenses, slots)
            if (written == 0) return "$redirectUrl?errorCharSlots"

            userNoteService.save(
                UserNote(
                    affectedUser = user,
                    fromUser = webUser.user,
                    note = "Charakter-Slots geändert: " +
                        "${previous ?: fiveMCharSlotService.defaultSlots() ?: "Standard"} → $slots",
                )
            )
            Flash.success("user.msg.success-char-slots", redirectUrl)
        } catch (_: UserNotFoundException) {
            "$redirectUrl?errorCharSlots"
        }
    }

    @PostMapping("/user/{discordIdLong}/fivem/character/{identifier}/change/name")
    fun postChangeCharacterName(characterNameModel: CharacterNameModel, @PathVariable discordIdLong: Long, @PathVariable identifier: String, authentication: Authentication): String {
        val redirectUrl = userView(discordIdLong)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canChangeNameForFiveMCharacter) { return "$redirectUrl?noPermissionForChangeName" }

        val affectedUser = userService.findOrCreateForPath(discordIdLong)
        // Checked first, then taken as typed: the service writes to exactly this key.
        val id = CharacterId.orNull(identifier)
        if (affectedUser == null || characterNameModel.firstName == "" || characterNameModel.lastName == "" || id == null || !fiveMUserService.validateIdentifier(identifier)) {
            return "$redirectUrl?errorChangeCharacterName"
        }

        val change = fiveMUserService.changeCharacterName(id, characterNameModel.firstName, characterNameModel.lastName, affectedUser.fiveMUser?.activeId, affectedUser.discordId, webUser.user)
        return changeOutcome(redirectUrl, change, "ChangeCharacterName")
    }

    @PostMapping("/user/{discordIdLong}/fivem/character/{identifier}/change/birthdate")
    fun postChangeCharacterBirthdate(@RequestParam(required = false) newBirthDate: LocalDate?, @PathVariable discordIdLong: Long, @PathVariable identifier: String, authentication: Authentication): String {
        val redirectUrl = userView(discordIdLong)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canChangeBirthdateForFiveMCharacter) { return "$redirectUrl?noPermissionForChangeBirthdate" }

        val affectedUser = userService.findOrCreateForPath(discordIdLong)
        val id = CharacterId.orNull(identifier)
        if (affectedUser == null || id == null || newBirthDate == null || !fiveMUserService.validateIdentifier(identifier)) {
            return "$redirectUrl?errorChangeCharacterBirthdate"
        }

        val change = fiveMUserService.changeCharacterBirthdate(id, newBirthDate, affectedUser.fiveMUser?.activeId, affectedUser.discordId, webUser.user)
        return changeOutcome(redirectUrl, change, "ChangeCharacterBirthdate")
    }

    @PostMapping("/user/{discordIdLong}/fivem/character/change/{oldLicense}licenses")
    fun postChangeCharacterLicenses(@RequestParam(required = false) newLicense: String?, @PathVariable discordIdLong: Long, @PathVariable oldLicense: String, authentication: Authentication): String {
        val redirectUrl = userView(discordIdLong)
        val webUser = discordOAuth2Service.getWebUser(authentication)
        if (!webUser.permissions.canChangeLicenseForFiveMCharacter) { return "$redirectUrl?noPermissionForChangeLicense" }

        val affectedUser = userService.findOrCreateForPath(discordIdLong)
        if (affectedUser == null || newLicense.isNullOrEmpty() || oldLicense == newLicense || !fiveMUserService.validateLicense(newLicense) || !fiveMUserService.validateLicense(oldLicense)) {
            return "$redirectUrl?errorChangeCharacterLicense"
        }

        val change = fiveMUserService.changeCharacterLicenses(oldLicense, newLicense, affectedUser.fiveMUser?.activeId, affectedUser, webUser.user)
        return changeOutcome(redirectUrl, change, "ChangeCharacterLicense")
    }

    /** `?success<action>` bzw. `?error<action>`, dazu die übersetzte Meldung als `&message=`. */
    private fun changeOutcome(redirectUrl: String, change: CharacterChangeResult, action: String): String {
        val encodedMessage = URLEncoder.encode(messages.get(change.message), StandardCharsets.UTF_8)
        val outcome = if (change.ok) "success" else "error"
        return "$redirectUrl?$outcome$action&message=$encodedMessage"
    }

    private fun userView(discordIdLong: Long) = "redirect:/user/$discordIdLong/view"
}
