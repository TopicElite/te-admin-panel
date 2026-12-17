package de.topicelite.admin_panel.services.fivem

import de.topicelite.admin_panel.discord.DiscordId
import de.topicelite.admin_panel.entities.User
import de.topicelite.admin_panel.entities.UserNote
import de.topicelite.admin_panel.gameschema.CharacterId
import de.topicelite.admin_panel.gameschema.CharacterIds
import de.topicelite.admin_panel.gameschema.GameCharacterRepository
import de.topicelite.admin_panel.repositories.FiveMUserRepository
import de.topicelite.admin_panel.services.database.UserNoteService
import de.topicelite.admin_panel.services.database.UserService
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

/**
 * Note in the user record for every change to a character (name, date of birth, jobs, items, vehicles …), so
 * **every** character change can be traced in the record.
 *
 * Same format as the other action notes: first line "What: old → new", the character below. Without a panel
 * user for the license (player never was in the panel) the note goes to the panel audit log
 * ([GameDataAuditTrail]); the text log names the key only shortened (`LogRedaction`).
 */
@Service
class CharacterChangeNoteService(
    private val fiveMUserRepository: FiveMUserRepository,
    private val userService: UserService,
    private val userNoteService: UserNoteService,
    private val characters: GameCharacterRepository,
    private val characterIds: CharacterIds,
    private val gameDataAudit: GameDataAuditTrail,
) {
    private val logger = LoggerFactory.getLogger(CharacterChangeNoteService::class.java)

    /** Panel user of the license hash, the same way as `CharacterRouteSupport.affectedUserOf`. */
    fun resolveUser(licenseHash: String?): User? =
        if (licenseHash == null) null else fiveMUserRepository.findUsersByLicense1Id("license:$licenseHash")
            .firstOrNull()?.user?.discordIdLong?.let(DiscordId::orNull)
            ?.let { userService.findByDiscordIdLongOptional(it).orElse(null) }

    /** "First Last" from the schema mapping; read it before the change, otherwise it holds the new name. */
    fun charName(id: CharacterId): String? =
        characters.find(id)?.let { "${it.firstName} ${it.lastName}".trim() }

    /**
     * @param charName "First Last" at the time of the change; `null` when unknown.
     * @param licenseHash license of the player; `null` = unknown, then the note goes to the panel audit log.
     * @param id character key in the server's format, as it appears in the note.
     */
    fun note(licenseHash: String?, id: CharacterId, charName: String?, fromUser: User, change: String) {
        val text = "$change\nCharakter: ${charName?.takeIf { it.isNotBlank() } ?: "—"} ($id)"
        try {
            val affected = resolveUser(licenseHash)
            if (affected == null) {
                gameDataAudit.noteWithoutUser(id.value, text, fromUser)
                logger.info("[CHAR-NOTE] No panel user for {} — note kept in the panel audit log", characterIds.masked(id))
                return
            }
            userNoteService.save(UserNote(affectedUser = affected, fromUser = fromUser, note = text))
        } catch (e: Exception) {
            // The change itself went through; a missing note must not report it as failed.
            logger.warn("[CHAR-NOTE] Note for {} not saved: {}", characterIds.masked(id), e.message)
        }
    }
}
