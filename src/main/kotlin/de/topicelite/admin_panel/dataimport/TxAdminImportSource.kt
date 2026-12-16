package de.topicelite.admin_panel.dataimport

import de.topicelite.admin_panel.gameserver.GameServer
import de.topicelite.admin_panel.gameserver.GameServerFiles
import de.topicelite.admin_panel.gameserver.ServerRoot
import de.topicelite.admin_panel.gameserver.files.FileAccessException
import de.topicelite.admin_panel.i18n.UiMessage
import org.springframework.stereotype.Component

/**
 * txAdmin data for the import: uploaded by hand, or read from a server's txAdmin profile folder
 * (`ServerRoot.TXADMIN_PROFILE`, local or over SSH). Only reads; the result is staged for the preview.
 */
@Component
class TxAdminImportSource(private val files: GameServerFiles, private val staging: ImportStaging) {

    /** @return the staging token. Throws [TxAdminFiles.InvalidFileException] for unreadable files. */
    fun fromUpload(playersDb: ByteArray, admins: ByteArray?, label: String, userId: Long): String =
        staging.stage(ImportSource.TXADMIN, label, userId, TxAdminFiles.readPlayersDb(playersDb), admins?.let(TxAdminFiles::readAdmins).orEmpty())

    /**
     * Reads `data/playersDB.json` and, if present, `admins.json`. Throws [ImportProblem] without file access
     * to the profile, [FileAccessException] when it is unreachable.
     */
    fun fromServer(server: GameServer, userId: Long): String {
        if (!files.isAvailable(server, ServerRoot.TXADMIN_PROFILE)) {
            throw ImportProblem(UiMessage("import.error.no-profile", server.name))
        }
        val profile = files.open(server, ServerRoot.TXADMIN_PROFILE)
        val playersDb = profile.read(PLAYERS_DB, MAX_BYTES)
        val admins = if (profile.exists(ADMINS)) profile.read(ADMINS, MAX_BYTES) else null
        val label = "${server.name}: ${files.location(server, ServerRoot.TXADMIN_PROFILE)}/$PLAYERS_DB"
        return fromUpload(playersDb, admins, label, userId)
    }

    fun profileLocation(server: GameServer): String? =
        if (files.isAvailable(server, ServerRoot.TXADMIN_PROFILE)) files.location(server, ServerRoot.TXADMIN_PROFILE) else null

    companion object {
        const val PLAYERS_DB = "data/playersDB.json"
        const val ADMINS = "admins.json"
        const val MAX_BYTES = 64 * 1024 * 1024
    }
}
