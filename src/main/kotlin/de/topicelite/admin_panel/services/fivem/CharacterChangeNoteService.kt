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
 * Notiz in der Nutzerakte für jede Änderung an einem Charakter (Name, Geburtsdatum, Jobs, Items,
 * Fahrzeuge …). Vorgabe: **jede** Änderung an Chars ist in der Akte nachvollziehbar — vorher schrieben
 * nur Bundle, Löschen, Telefonnummer, Kennzeichen, Lizenz und Char-Slots eine Notiz.
 *
 * Format wie die übrigen Aktions-Notizen: erste Zeile „Was: alt → neu", darunter der Charakter.
 * Ohne Panel-User zur Lizenz (Spieler nie im Panel gewesen) geht die Notiz ins Protokoll des Panels
 * ([GameDataAuditTrail]); das Text-Log nennt die Kennung nur gekürzt (`LogRedaction`).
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

    /** Panel-User zum Lizenz-Hash — derselbe Weg wie `CharacterRouteSupport.affectedUserOf`. */
    fun resolveUser(licenseHash: String?): User? =
        if (licenseHash == null) null else fiveMUserRepository.findUsersByLicense1Id("license:$licenseHash")
            .firstOrNull()?.user?.discordIdLong?.let(DiscordId::orNull)
            ?.let { userService.findByDiscordIdLongOptional(it).orElse(null) }

    /** „Vorname Nachname" laut Schema-Zuordnung — vor der Änderung lesen, sonst steht der neue Name drin. */
    fun charName(id: CharacterId): String? =
        characters.find(id)?.let { "${it.firstName} ${it.lastName}".trim() }

    /**
     * @param charName „Vorname Nachname" zum Zeitpunkt der Änderung; `null`, wenn unbekannt.
     * @param licenseHash Lizenz des Spielers; `null` = unbekannt, dann ins Protokoll des Panels.
     * @param id Charakter-Kennung im Format des Servers, steht so in der Notiz.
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
            // Die Änderung selbst ist durch — eine fehlende Notiz darf sie nicht als Fehler melden.
            logger.warn("[CHAR-NOTE] Note for {} not saved: {}", characterIds.masked(id), e.message)
        }
    }
}
