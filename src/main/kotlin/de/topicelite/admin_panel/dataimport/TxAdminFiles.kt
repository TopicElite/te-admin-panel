package de.topicelite.admin_panel.dataimport

import de.topicelite.admin_panel.i18n.UiMessage
import de.topicelite.admin_panel.time.SystemTime
import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import java.time.Instant
import java.time.LocalDateTime

/**
 * Reads txAdmin's `data/playersDB.json` and `admins.json` into [ImportRecord]s. Only the fields the
 * import needs; unknown ones are ignored, so newer txAdmin versions still read.
 */
object TxAdminFiles {

    private val mapper = jacksonObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)

    class InvalidFileException(ui: UiMessage) : ImportProblem(ui)

    data class AdminAccount(val name: String, val discordId: Long?)

    /** All players, bans, temporary bans, warnings and notes of a `playersDB.json`. */
    fun readPlayersDb(bytes: ByteArray): List<ImportRecord> {
        val db = try {
            mapper.readValue<PlayersDb>(bytes)
        } catch (e: Exception) {
            throw InvalidFileException(UiMessage("import.error.invalid-players-db", e.message?.lineSequence()?.firstOrNull().orEmpty()))
        }
        if (db.players.isEmpty() && db.actions.isEmpty()) throw InvalidFileException(UiMessage("import.error.players-db-empty"))
        return db.players.flatMap { it.toRecords() } + db.actions.mapNotNull { it.toRecord() }
    }

    /** Name → Discord id of every admin in `admins.json`. */
    fun readAdmins(bytes: ByteArray): List<AdminAccount> {
        val admins = try {
            mapper.readValue<List<Admin>>(bytes)
        } catch (e: Exception) {
            throw InvalidFileException(UiMessage("import.error.invalid-admins", e.message?.lineSequence()?.firstOrNull().orEmpty()))
        }
        return admins.filter { it.name.isNotBlank() }.map { AdminAccount(it.name.trim(), it.providers?.discord?.id?.toLongOrNull()) }
    }

    private fun time(epochSeconds: Long?): LocalDateTime? =
        epochSeconds?.takeIf { it > 0 }?.let { SystemTime.fromInstant(Instant.ofEpochSecond(it)) }

    @JsonIgnoreProperties(ignoreUnknown = true)
    internal data class PlayersDb(val players: List<Player> = emptyList(), val actions: List<Action> = emptyList())

    @JsonIgnoreProperties(ignoreUnknown = true)
    internal data class Player(
        val license: String = "",
        val ids: List<String> = emptyList(),
        val hwids: List<String> = emptyList(),
        val displayName: String? = null,
        val playTime: Long = 0,
        val tsJoined: Long = 0,
        val notes: Notes? = null,
    ) {
        fun toRecords(): List<ImportRecord> {
            val identifiers = ImportRecord.cleanIdentifiers(ids + listOfNotNull(license.takeIf { it.isNotBlank() }?.let { "license:$it" }))
            val key = license.ifBlank { identifiers.firstOrNull() ?: return emptyList() }
            val player = ImportRecord(
                kind = ImportKind.PLAYER, externalId = "player:$key", identifiers = identifiers, hardwareIds = hwids,
                playerName = displayName, playTimeMinutes = playTime, firstJoin = time(tsJoined),
            )
            val note = notes?.text?.takeIf { it.isNotBlank() }?.let {
                ImportRecord(
                    kind = ImportKind.NOTE, externalId = "note:$key", identifiers = identifiers, playerName = displayName,
                    reason = it.trim(), author = notes.lastAdmin, createdAt = time(notes.tsLastEdit),
                )
            }
            return listOfNotNull(player, note)
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    internal data class Notes(val text: String? = null, val lastAdmin: String? = null, val tsLastEdit: Long? = null)

    @JsonIgnoreProperties(ignoreUnknown = true)
    internal data class Action(
        val id: String = "",
        val type: String = "",
        val ids: List<String> = emptyList(),
        val hwids: List<String> = emptyList(),
        val playerName: String? = null,
        val reason: String? = null,
        val author: String? = null,
        val timestamp: Long = 0,
        /** `false` for a permanent ban, epoch seconds for a temporary one. */
        val expiration: Any? = null,
        val revocation: Revocation? = null,
    ) {
        fun toRecord(): ImportRecord? {
            if (id.isBlank()) return null
            val expires = (expiration as? Number)?.toLong()
            val kind = when (type) {
                "warn" -> ImportKind.WARN
                "ban" -> if (expires != null) ImportKind.TEMP_BAN else ImportKind.BAN
                else -> return null
            }
            val revokedAt = time(revocation?.timestamp)
            return ImportRecord(
                kind = kind, externalId = id, identifiers = ImportRecord.cleanIdentifiers(ids), hardwareIds = hwids,
                playerName = playerName, reason = reason, author = author, createdAt = time(timestamp), expiresAt = time(expires),
                revokedAt = revokedAt, revokedBy = revocation?.author, revoked = revocation?.timestamp != null,
            )
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    internal data class Revocation(val timestamp: Long? = null, val author: String? = null)

    @JsonIgnoreProperties(ignoreUnknown = true)
    internal data class Admin(val name: String = "", val providers: Providers? = null)

    @JsonIgnoreProperties(ignoreUnknown = true)
    internal data class Providers(val discord: Provider? = null)

    @JsonIgnoreProperties(ignoreUnknown = true)
    internal data class Provider(val id: String? = null)
}
