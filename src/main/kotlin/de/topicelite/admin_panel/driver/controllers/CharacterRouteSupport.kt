package de.topicelite.admin_panel.driver.controllers

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.gameschema.CharacterId
import de.topicelite.admin_panel.gameschema.CharacterLinks
import de.topicelite.admin_panel.i18n.PanelMessages
import de.topicelite.admin_panel.repositories.FiveMUserRepository
import de.topicelite.admin_panel.services.database.UserService
import de.topicelite.admin_panel.services.fivem.FiveMUserService
import org.springframework.http.HttpStatus
import org.springframework.web.server.ResponseStatusException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * What the controllers under `/fivem/character/{character}/…` share: the path segment `{character}` is a
 * character id as URL token ([CharacterLinks]); anything else ends with 400. Plus the player behind a
 * character (licence hash, Discord id, panel user) for user notes. Built by each controller, no bean.
 */
class CharacterRouteSupport(
    private val fiveMUserService: FiveMUserService,
    private val fiveMUserRepository: FiveMUserRepository,
    private val userService: UserService,
    private val messages: PanelMessages,
) {
    fun idOf(token: String): CharacterId = idOf(token, messages)

    fun redirectTo(token: String) = "redirect:${CharacterLinks.view(idOf(token))}"

    /** Licence hash of the player behind the character (ESX from the id, QBCore from `players.license`). */
    fun licenseHashOf(token: String): String? = fiveMUserService.licenseHashOf(idOf(token))

    fun discordIdOf(licenseHash: String?): DiscordId? =
        licenseHash?.let { fiveMUserRepository.findUsersByLicense1Id("license:$it") }
            ?.firstOrNull()?.user?.discordIdLong?.let(DiscordId::orNull)

    /** Panel user of the licence (for the user note and the online check over other characters); may be `null`. */
    fun affectedUserOf(licenseHash: String?): User? = userOf(discordIdOf(licenseHash))

    fun userOf(discordId: DiscordId?): User? =
        discordId?.let { userService.findByDiscordIdLongOptional(it).orElse(null) }

    companion object {
        /** The character id behind the path segment `{character}`; anything else is a 400. */
        fun idOf(token: String, messages: PanelMessages): CharacterId =
            CharacterId.fromUrlToken(token) ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, messages.get("fivem.common.invalid-character"))

        /** `base?flag&message=<text>`, the result of the older character forms. */
        fun withMessage(base: String, flag: String, text: String): String =
            "$base?$flag&message=${URLEncoder.encode(text, StandardCharsets.UTF_8)}"
    }
}
