package de.topicelite.admin_panel.dataimport

import de.topicelite.admin_panel.repositories.FiveMUserRepository
import de.topicelite.admin_panel.repositories.UserBanRepository
import de.topicelite.admin_panel.repositories.UserDiscordSanctionRepository
import de.topicelite.admin_panel.repositories.UserNoteRepository
import de.topicelite.admin_panel.repositories.UserRepository
import de.topicelite.admin_panel.repositories.UserTempBanRepository
import de.topicelite.admin_panel.repositories.UserWarnRepository
import de.topicelite.admin_panel.i18n.StoredText
import jakarta.persistence.EntityManager
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component

/**
 * Deletes one ledger entry's row, inside the caller's transaction. A row that is in use since the import
 * stays: a player who has joined the server or logged into the panel, a ban that was copied for ban
 * evasion (the database refuses), and so on. What it keeps, it says in [UndoStep.kept].
 */
@Component
class ImportUndo(
    private val users: UserRepository,
    private val players: FiveMUserRepository,
    private val bans: UserBanRepository,
    private val tempBans: UserTempBanRepository,
    private val warns: UserWarnRepository,
    private val notes: UserNoteRepository,
    private val discordSanctions: UserDiscordSanctionRepository,
    private val entityManager: EntityManager,
) {
    private val logger = LoggerFactory.getLogger(ImportUndo::class.java)

    /**
     * [kept] = why the row stays, as a [StoredText] token (`import.log.kept.*`) for the batch protocol, so every
     * reader sees it in their language; `null` = deleted or already gone.
     */
    data class UndoStep(val kept: String?)

    /** Deleting a row that is already gone is fine (Spring Data ignores a missing id). */
    fun undo(entry: ImportEntry): UndoStep {
        val id = entry.entityId
        val kept = when (entry.kind) {
            ImportEntityKind.BAN -> bans.deleteById(id).let { null }
            ImportEntityKind.TEMP_BAN -> tempBans.deleteById(id).let { null }
            ImportEntityKind.WARN -> warns.deleteById(id).let { null }
            ImportEntityKind.NOTE -> notes.deleteById(id).let { null }
            ImportEntityKind.DISCORD_SANCTION -> discordSanctions.deleteById(id).let { null }
            ImportEntityKind.IDENTIFIER -> removeIdentifier(id, entry.detail.orEmpty())
            ImportEntityKind.FIVEM_USER -> deletePlayer(id)
            ImportEntityKind.USER -> deleteUser(id)
        }
        entityManager.flush()
        return UndoStep(kept)
    }

    private fun removeIdentifier(playerId: Long, identifier: String): String? {
        val player = players.findById(playerId).orElse(null) ?: return null
        if (identifier.startsWith(ImportWriter.HARDWARE_PREFIX)) player.hardwareIds.remove(identifier.removePrefix(ImportWriter.HARDWARE_PREFIX))
        else ImportWriter.collectionOf(player, identifier)?.remove(identifier)
        players.save(player)
        return null
    }

    private fun deletePlayer(playerId: Long): String? {
        val player = players.findById(playerId).orElse(null) ?: return null
        if (player.lastJoin != null) return StoredText.of("import.log.kept.player-joined", player.user.username)
        player.user.fiveMUser = null
        players.delete(player)
        return null
    }

    private fun deleteUser(userId: Long): String? {
        val user = users.findById(userId).orElse(null) ?: return null
        if (user.webUser != null) return StoredText.of("import.log.kept.user-panel-account", user.username)
        if (user.fiveMUser?.lastJoin != null) return StoredText.of("import.log.kept.user-joined", user.username)
        logger.info("Import undo: deleting user {} ({})", user.id, user.discordIdLong)
        users.delete(user)
        return null
    }
}
